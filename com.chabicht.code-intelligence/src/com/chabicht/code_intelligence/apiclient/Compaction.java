package com.chabicht.code_intelligence.apiclient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.chabicht.code_intelligence.apiclient.CompactionSettings.Strategy;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.ImageAttachment;
import com.chabicht.code_intelligence.model.ChatConversation.Role;
import com.chabicht.code_intelligence.util.GsonUtil;

/** Stages a continuation on a detached copy. Only the caller can publish it. */
public final class Compaction {
	private Compaction() {}

	public static ChatConversation copy(ChatConversation chat) {
		var gson = GsonUtil.createGson();
		var copy = gson.fromJson(gson.toJsonTree(chat), ChatConversation.class);
		// The heterogeneous options map contains enums which Gson otherwise reads as strings.
		copy.getOptions().putAll(chat.getOptions());
		return copy;
	}

	public static void invalidateReplay(ChatConversation chat) {
		for (var m : chat.getMessages()) {
			m.getMetadata().keySet().removeAll(List.of("openai_response_id", "openai_response_replay_items_json",
					"anthropic_signature", "gemini_thought_signature"));
			m.getFunctionCallBatch().ifPresent(b -> b.setThoughtSignature(null));
		}
	}

	public static boolean prepare(ChatConversation chat, AiModelConnection model) {
		if (model.deployment().equals(chat.getDeployment())) return false;
		boolean expanded = chat.getNativeWindow() != null;
		if (expanded) {
			var messages = chat.getMessages();
			int index = messages.indexOf(messages.stream().filter(chat::isHandoff).findFirst().orElseThrow());
			messages.remove(index);
			messages.addAll(index, chat.getOriginalPrefix());
			chat.setNativeWindow(null, null);
			chat.setHandoff(null);
		}
		invalidateReplay(chat);
		chat.setDeployment(model.deployment());
		return expanded;
	}

	record Split(List<ChatMessage> prefix, List<ChatMessage> retained) {}

	static Split split(ChatConversation chat, int keep, boolean active) {
		var history = chat.getMessages().stream().filter(m -> m.getRole() != Role.SYSTEM
				&& m.getRole() != Role.TOOL_SUMMARY).toList();
		int boundary = history.size();
		int batch = -1;
		int request = -1;
		for (int i = history.size() - 1; i >= 0; i--) {
			var m = history.get(i);
			if (active && request < 0 && batch < 0 && m.hasFunctionCalls()) batch = i;
			if (m.getRole() != Role.USER || chat.isHandoff(m)) continue;
			if (active && request < 0) {
				request = i;
			} else if (keep > 0) {
				keep--;
				boundary = i;
			} else break;
		}
		var prefix = new ArrayList<ChatMessage>();
		var retained = new ArrayList<ChatMessage>();
		for (int i = 0; i < history.size(); i++) {
			(i >= boundary || i == request || i == batch ? retained : prefix).add(history.get(i));
		}
		return new Split(prefix, retained);
	}

	public static boolean containsImages(ChatConversation chat) {
		return chat.getMessages().stream().anyMatch(ChatMessagePayloadUtil::hasImageAttachments)
				|| chat.getOriginalPrefix() != null
				&& chat.getOriginalPrefix().stream().anyMatch(ChatMessagePayloadUtil::hasImageAttachments);
	}

	public static boolean eligible(ChatConversation chat, int keep) {
		return split(chat, keep, false).prefix.stream().anyMatch(m -> !chat.isHandoff(m));
	}

	public static Strategy strategy(CompactionSettings settings, ContextBudget budget) {
		boolean custom = !settings.prompt().isEmpty() || !settings.model().isEmpty();
		if (settings.strategy() == Strategy.NATIVE && (custom || !budget.nativeSupported()))
			throw new IllegalArgumentException(custom ? "Native compaction cannot use a custom model or prompt."
					: "Native compaction is unavailable for this deployment. Choose Auto or Portable.");
		return !custom && settings.strategy() != Strategy.PORTABLE && budget.nativeSupported()
				? Strategy.NATIVE : Strategy.PORTABLE;
	}

	public static ChatConversation run(ChatConversation source, AiModelConnection model, AiModelConnection target,
			CompactionSettings settings, String prompt, boolean active, ChatMessage pending, Consumer<String> progress)
			throws IOException, InterruptedException {
		var next = generate(source, model, target, settings, prompt, active, pending, progress);
		if (ContextBudget.estimate(model, next) >= ContextBudget.estimate(model, source))
			throw new IOException("Compaction did not reduce the estimated context. Try a shorter prompt or retain fewer turns.");
		return next;
	}

	/** Samples can legitimately be shorter than the handoff. Never publish a sample as a continuation. */
	public static ChatConversation sample(ChatConversation source, AiModelConnection model, AiModelConnection target,
			CompactionSettings settings, String prompt, Consumer<String> progress) throws IOException, InterruptedException {
		return generate(source, model, target, settings, prompt, false, null, progress);
	}

	private static ChatConversation generate(ChatConversation source, AiModelConnection model, AiModelConnection target,
			CompactionSettings settings, String prompt, boolean active, ChatMessage pending, Consumer<String> progress)
			throws IOException, InterruptedException {
		checkCanceled();
		var chat = copy(source);
		prepare(chat, model);
		var budget = ContextBudget.resolve(model, true);
		var split = split(chat, settings.keepRecentTurns(), active);

		var next = new ChatConversation();
		next.setConversationId(UUID.randomUUID());
		next.setSourceConversationId(source.getConversationId());
		next.setCaption((chat.getCaption() == null ? "Chat" : chat.getCaption()) + " (continued)");
		next.setDeployment(model.deployment());
		next.getOptions().putAll(source.getOptions());
		next.getCompactionOverrides().putAll(source.getCompactionOverrides());
		var system = chat.getMessages().stream().filter(m -> m.getRole() == Role.SYSTEM).toList();
		next.getMessages().addAll(system);
		next.getMessages().addAll(split.retained);
		int protectedSize = estimateWithPending(model, next, pending);
		if (budget.capacity() > 0 && protectedSize >= budget.capacity())
			throw new IOException("The system prompt, tools, retained turns and pending work alone fill the context. Reduce them or use a larger model.");

		if (split.prefix.isEmpty())
			throw new IOException("No older messages to compact. Reduce retained turns or shorten the pending request.");
		var prefix = new ArrayList<ChatMessage>();
		for (var m : split.prefix) {
			if (chat.isHandoff(m) && chat.getNativeWindow() != null) prefix.addAll(chat.getOriginalPrefix());
			else prefix.add(m);
		}
		CompactionApi.Window window = null;
		if (strategy(settings, budget) == Strategy.NATIVE) {
			chat.getMessages().clear();
			chat.getMessages().addAll(system);
			chat.getMessages().addAll(split.prefix);
			if (budget.capacity() == 0 || ContextBudget.estimate(model, chat) < budget.capacity()) {
				progress.accept("Requesting native compaction");
				try {
					window = new CompactionApi(model).compact(chat);
				} catch (CompactionApi.Rejected e) {
					if (!e.unsupported() || settings.strategy() == Strategy.NATIVE) throw e;
				}
			} else if (settings.strategy() == Strategy.NATIVE) {
				throw new IOException("History exceeds the native context. Use Portable for incremental compaction.");
			}
		}
		ChatMessage handoff;
		if (window != null) {
			next.setNativeWindow(window.json(), prefix);
			handoff = new ChatMessage(Role.ASSISTANT, window.display());
		} else {
			var targetBudget = ContextBudget.resolve(target, true);
			int available = budget.capacity() == 0 ? 4096 : budget.capacity() - protectedSize;
			String summary = portable(target, targetBudget, prefix, prompt, available, progress);
			handoff = new ChatMessage(Role.USER, summary);
		}
		checkCanceled();
		next.setHandoff(handoff);
		next.getMessages().add(system.size(), handoff);
		// A retained response ID would recover the entire discarded prefix.
		for (var m : next.getMessages()) m.getMetadata().remove("openai_response_id");
		if (budget.capacity() > 0 && estimateWithPending(model, next, pending) >= budget.capacity())
			throw new IOException("The handoff and pending work still exceed the context. Shorten the request or use a larger model.");
		return next;
	}

	public static int estimateWithPending(AiModelConnection model, ChatConversation chat, ChatMessage pending) {
		int tokens = ContextBudget.estimate(model, chat);
		if (pending == null) return tokens;
		return tokens + 5 + ContextBudget.text(ContextBudget.transcript(pending))
				+ pending.getImageAttachments().stream().mapToInt(ContextBudget::image).sum();
	}

	private static void checkCanceled() throws InterruptedException {
		if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
	}

	private static String portable(AiModelConnection target, ContextBudget budget, List<ChatMessage> messages,
			String prompt, int available, Consumer<String> progress) throws IOException, InterruptedException {
		if (prompt == null || prompt.isBlank()) throw new IOException("Compaction instructions cannot be empty.");
		int capacity = budget.capacity() == 0 ? 16384 : budget.capacity();
		// Reserve space for both handoffs when splitting history. This is only a planning estimate.
		int reserve = Math.min(available, ContextBudget.smaller(Math.min(4096, capacity / 4), target.profile().output()));
		int room = capacity - 128 - ContextBudget.text(prompt) - 2 * reserve;
		if (room < 64 || reserve < 32) throw new IOException("Insufficient room for instructions and summary. Choose a larger context.");
		var api = new CompactionApi(target);
		boolean vision = !Boolean.FALSE.equals(target.profile().compaction().images());
		var chunks = chunks(messages, room, vision);
		String summary = "";
		for (int i = 0; i < chunks.size(); i++) {
			checkCanceled();
			String part = "part " + (i + 1) + " of " + chunks.size();
			progress.accept("Summarizing " + part);
			var chunk = chunks.get(i);
			String instructions = prompt + (summary.isEmpty() ? "" :
					"\nUpdate the cumulative handoff with the next excerpt. Return the complete revised handoff.\nPrevious handoff:\n" + summary);
			int excerptSize = ContextBudget.text(chunk.getContent())
					+ chunk.getImageAttachments().stream().mapToInt(ContextBudget::image).sum();
			if (ContextBudget.text(instructions) + excerptSize + reserve + 64 > capacity)
				throw new IOException("Cumulative handoff exceeds the remaining window.");
			chunk.setContent(instructions + "\n\nConversation excerpt:\n" + chunk.getContent());
			try {
				summary = api.summarize(chunk, part);
			} catch (CompactionApi.Rejected e) {
				if (!e.unsupported() || chunk.getImageAttachments().isEmpty()) throw e;
				chunk.setContent(chunk.getContent() + "\nVisual content omitted (model rejected images).");
				chunk.getImageAttachments().clear();
				summary = api.summarize(chunk, part);
			}
		}
		return summary;
	}

	static List<ChatMessage> chunks(List<ChatMessage> messages, int room, boolean vision) {
		List<ChatMessage> result = new ArrayList<>();
		StringBuilder buffer = new StringBuilder();
		List<ImageAttachment> images = new ArrayList<>();
		int remaining = room;
		for (var message : messages) {
			String text = ContextBudget.transcript(message);
			for (int offset = 0; offset < text.length();) {
				if (remaining < 16) {
					flush(result, buffer, images);
					remaining = room;
				}
				if (offset > 0) {
					String label = message.getRole() + " continued: ";
					buffer.append(label);
					remaining -= ContextBudget.text(label);
				}
				int end = offset;
				long quarters = 0;
				while (end < text.length() && quarters <= (remaining - 3) * 4L) {
					int cp = text.codePointAt(end);
					quarters += ContextBudget.weight(cp);
					end += Character.charCount(cp);
				}
				buffer.append(text, offset, end);
				remaining -= (quarters + 3) / 4;
				offset = end;
			}
			for (var image : message.getImageAttachments()) {
				String label = "\nImage: " + image.getDisplayName();
				boolean include = vision && ContextBudget.image(image) + ContextBudget.text(label) <= room;
				if (!include) label += " (visual content omitted)";
				int size = ContextBudget.text(label) + (include ? ContextBudget.image(image) : 0);
				if (size > remaining) {
					flush(result, buffer, images);
					remaining = room;
				}
				buffer.append(label);
				if (include) images.add(image);
				remaining -= size;
			}
		}
		flush(result, buffer, images);
		return result;
	}

	private static void flush(List<ChatMessage> result, StringBuilder buffer, List<ImageAttachment> images) {
		if (buffer.isEmpty()) return;
		var chunk = new ChatMessage(Role.USER, buffer.toString());
		chunk.getImageAttachments().addAll(images);
		result.add(chunk);
		buffer.setLength(0);
		images.clear();
	}
}
