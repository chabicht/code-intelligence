package com.chabicht.code_intelligence.apiclient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.ChatOption;
import com.chabicht.code_intelligence.model.ChatConversation.ImageAttachment;
import com.chabicht.code_intelligence.model.ChatConversation.Role;
import com.chabicht.code_intelligence.model.PromptType;
import com.chabicht.code_intelligence.util.ReasoningSplitter;
import com.google.gson.JsonObject;

/** Local estimates, optionally bounded by deployment metadata. Zero denotes unknown capacity. */
public record ContextBudget(int capacity, String source, boolean nativeSupported) {
	private record Metadata(int limit, boolean nativeSupported, long expires, String problem) {
		Metadata(int limit, boolean nativeSupported, long expires) {
			this(limit, nativeSupported, expires, null);
		}
	}
	private static final Map<String, Metadata> CACHE = new ConcurrentHashMap<>();

	/** A first response can load a previously idle model before a negative /api/ps cache entry expires. */
	public static void afterResponse(AiModelConnection model) {
		if (model.getConn().getType() == ApiType.OLLAMA)
			CACHE.computeIfPresent(model.deployment(), (key, info) -> info.limit == 0 ? null : info);
	}

	public boolean triggers(int tokens, CompactionSettings settings) {
		return settings.automatic() && capacity > 0 && tokens * 100L >= (long) capacity * settings.thresholdPercent();
	}

	public static ContextBudget resolve(AiModelConnection model, boolean refresh) throws InterruptedException {
		var profile = model.profile();
		ApiType api = model.getConn().getType();
		int ceiling = smaller(profile.contextWindow(), profile.input());
		int runtime = 0;
		boolean supported = false;
		String label = "Model definitions";
		String problem = null;
		if (api == ApiType.OLLAMA) {
			var preset = ((AbstractApiClient) model.getConn().getApiClient()).createFromPresets(PromptType.CHAT);
			runtime = number(preset.getAsJsonObject("options"), "num_ctx");
			label = "Ollama options.num_ctx";
		}
		if (runtime == 0 && (api == ApiType.OLLAMA || api == ApiType.GEMINI || api == ApiType.ANTHROPIC)) {
			var info = CACHE.get(model.deployment());
			if (refresh && (info == null || info.expires < System.currentTimeMillis())) {
				info = metadata(model);
				CACHE.put(model.deployment(), info);
			}
			if (info != null) {
				runtime = info.limit;
				problem = info.problem;
				supported = info.nativeSupported;
				label = api == ApiType.OLLAMA ? "Ollama /api/ps" : "Provider metadata";
			}
		}
		if (profile.compaction().nativeSupported() != null) supported = profile.compaction().nativeSupported();
		if (api != ApiType.OPENAI_RESPONSES && api != ApiType.ANTHROPIC) supported = false;
		if (runtime == 0 || ceiling > 0 && ceiling <= runtime) label = "Model definitions";
		int capacity = smaller(ceiling, runtime);
		if (capacity == 0) {
			String hint = api == ApiType.OLLAMA ? "Set CHAT options.num_ctx or tokenLimits.contextWindow in Model Definitions."
					: "Set tokenLimits.contextWindow in Model Definitions.";
			label = model.id() + " (" + api.getName() + ")\n" + (problem == null ? "" : problem + "\n") + hint;
		}
		return new ContextBudget(capacity, label, supported);
	}

	static int smaller(Integer a, Integer b) {
		if (a == null || a <= 0) return b == null ? 0 : Math.max(0, b);
		return b == null || b <= 0 ? a : Math.min(a, b);
	}

	private static int number(JsonObject obj, String key) {
		if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return 0;
		try {
			return Math.max(0, Integer.parseInt(obj.get(key).getAsString()));
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}

	private static Metadata metadata(AiModelConnection model) throws InterruptedException {
		var api = new CompactionApi(model);
		String name = model.getModelName();
		long now = System.currentTimeMillis();
		try {
			switch (model.getConn().getType()) {
			case OLLAMA:
				for (var item : api.request("api/ps", null, false).getAsJsonArray("models")) {
					var obj = item.getAsJsonObject();
					if (matches(obj, "name", name) || matches(obj, "model", name)) {
						int size = number(obj, "context_length");
						if (size > 0) return new Metadata(size, false, now + 15000);
						return new Metadata(0, false, now + 5000, "Ollama /api/ps did not report context_length.");
					}
				}
				return new Metadata(0, false, now + 5000, "Ollama /api/ps did not list this model as running.");
			case GEMINI:
				return new Metadata(number(api.request(name, null, false), "inputTokenLimit"), false, now + 3600000);
			case ANTHROPIC:
				var obj = api.request("models/" + name, null, true);
				var caps = obj.getAsJsonObject("capabilities");
				var compact = caps == null ? null : caps.get("compaction");
				boolean supported = compact != null && (compact.isJsonPrimitive() ? compact.getAsBoolean()
						: compact.isJsonObject() && compact.getAsJsonObject().has("supported")
						&& compact.getAsJsonObject().get("supported").getAsBoolean());
				return new Metadata(number(obj, "max_input_tokens"), supported, now + 3600000);
			default:
				break;
			}
		} catch (java.io.IOException | RuntimeException error) {
			// Report discovery failures without exposing response bodies or blocking ordinary sends.
			String reason = error instanceof CompactionApi.Rejected r ? "HTTP " + r.status : error.getClass().getSimpleName();
			String endpoint = model.getConn().getType() == ApiType.OLLAMA ? "Ollama /api/ps" : "Provider metadata";
			return new Metadata(0, false, now + 5000, endpoint + " unavailable (" + reason + ").");
		}
		return new Metadata(0, false, now + 5000);
	}

	private static boolean matches(JsonObject model, String field, String name) {
		if (!model.has(field) || !model.get(field).isJsonPrimitive()) return false;
		String id = model.get(field).getAsString();
		return id.equals(name) || id.equals(name + ":latest") || name.equals(id + ":latest");
	}

	public static int text(String s) {
		if (s == null) return 0;
		long quarters = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			quarters += weight(c);
		}
		return (int) ((quarters + 3) / 4);
	}

	static int weight(int cp) {
		return cp > 127 ? 5 * Character.charCount(cp) : Character.isLetter(cp) || cp == ' ' ? 1 : 2;
	}

	static int image(ImageAttachment image) {
		return 85 + 170 * Math.max(1, (image.getWidth() + 511) / 512) * Math.max(1, (image.getHeight() + 511) / 512);
	}

	static String transcript(ChatMessage message) {
		StringBuilder result = new StringBuilder(message.getRole().name()).append(": ")
				.append(message.getRole() == Role.ASSISTANT ? ReasoningSplitter.split(message.getContent()).getMessage()
						: ChatMessagePayloadUtil.compileMessageContent(message));
		message.getFunctionCallBatch().ifPresent(batch -> {
			for (var item : batch.getItems()) {
				var call = item.getCall();
				var output = item.getResult();
				if (call != null) result.append("\nCALL ").append(call.getFunctionName()).append(" ").append(call.getArgsJson());
				if (output != null) result.append("\nRESULT ").append(output.getFunctionName()).append(" ").append(output.getResultJson());
			}
		});
		return result.append("\n").toString();
	}

	public static int estimate(AiModelConnection model, ChatConversation chat) {
		var empty = new ChatConversation();
		for (ChatOption option : new ChatOption[] { ChatOption.TOOLS_ENABLED, ChatOption.TOOL_PROFILE }) {
			if (chat.getOptions().containsKey(option)) empty.getOptions().put(option, chat.getOptions().get(option));
		}
		var req = ((AbstractApiClient) model.getConn().getApiClient()).chatRequest(model.getModelName(), empty, 1);
		int tokens = 4;
		for (String key : new String[] { "tools", "functions", "instructions", "system" })
			if (req.has(key)) tokens += text(req.get(key).toString());
		for (var m : chat.getMessages()) {
			if (m.getRole() == Role.TOOL_SUMMARY) continue;
			if (chat.isHandoff(m) && chat.getNativeWindow() != null) {
				tokens += text(chat.getNativeWindow());
				continue;
			}
			tokens += 5 + text(transcript(m));
			for (var image : m.getImageAttachments()) tokens += image(image);
		}
		return tokens;
	}
}
