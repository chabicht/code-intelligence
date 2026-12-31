package com.chabicht.code_intelligence.apiclient;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import com.chabicht.code_intelligence.apiclient.CompactionSettings.Strategy;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.Role;

/** One preflight per send or completed batch. A manual run has no pending request. */
public final class CompactionRequest {
	private final AiModelConnection model;
	private final ChatMessage pending;
	private final boolean active;
	private final AtomicBoolean resumed = new AtomicBoolean();

	public CompactionRequest(AiModelConnection model, ChatMessage pending, boolean active) {
		this.model = model;
		this.pending = pending;
		this.active = active;
	}

	public boolean manual() {
		return pending == null && !active;
	}

	public void resume(Runnable send) {
		if (resumed.compareAndSet(false, true)) send.run();
	}

	public record Plan(ChatConversation staged, AiModelConnection target, CompactionSettings config,
			boolean expanded, boolean over, boolean compact) {}

	/** Never expand or clear provider state in the live conversation before the user accepts. */
	public Plan plan(ChatConversation original, CompactionSettings config, boolean force) throws InterruptedException {
		boolean expanded = original.getNativeWindow() != null && !model.deployment().equals(original.getDeployment());
		var staged = expanded ? Compaction.copy(original) : original;
		if (expanded) Compaction.prepare(staged, model);
		var budget = ContextBudget.resolve(model, true);
		int tokens = Compaction.estimateWithPending(model, staged, pending);
		boolean over = expanded && budget.capacity() > 0 && tokens >= budget.capacity();
		boolean compact = manual() || force || over || (!expanded && budget.triggers(tokens, config));
		if (over && config.strategy() == Strategy.AUTO) {
			config = config.overlay(new CompactionSettings(null, null, Strategy.PORTABLE, null, null, null, null, null));
		}
		return new Plan(staged, compact ? config.destination(model) : model, config, expanded, over, compact);
	}

	public ChatConversation execute(Plan plan, Consumer<String> progress) throws IOException, InterruptedException {
		if (!plan.compact()) return plan.staged();
		var next = Compaction.run(plan.staged(), model, plan.target(), plan.config(), plan.config().instructions(model),
				active, pending, progress);
		// Portable handoffs are already user turns. Native windows and retained replies can end on the assistant.
		var messages = next.getMessages();
		if (manual() && messages.get(messages.size() - 1).getRole() == Role.ASSISTANT) {
			next.addMessage(new ChatMessage(Role.USER,
					"Continue the previous task from the handoff. Ask for clarification if needed."), false);
			int capacity = ContextBudget.resolve(model, true).capacity();
			if (capacity > 0 && ContextBudget.estimate(model, next) >= capacity)
				throw new IOException("The continuation exceeds the context. Retain fewer turns or use a larger model.");
		}
		return next;
	}
}
