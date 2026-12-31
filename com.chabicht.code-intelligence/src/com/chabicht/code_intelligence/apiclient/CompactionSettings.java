package com.chabicht.code_intelligence.apiclient;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.DefaultPrompts;
import com.chabicht.code_intelligence.model.PromptType;
import com.chabicht.code_intelligence.util.ModelUtil;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;

/** A null property inherits. Empty strings explicitly select the current model or built-in prompt. */
public record CompactionSettings(Boolean automatic, Integer thresholdPercent, Strategy strategy, String model,
		String prompt, Integer keepRecentTurns, Boolean nativeSupported, Boolean images) {
	public enum Strategy { AUTO, PORTABLE, NATIVE }

	public static final String PREFERENCE = "compaction.settings";
	public static final CompactionSettings EMPTY = new CompactionSettings(null, null, null, null, null, null, null, null);
	public static final CompactionSettings DEFAULT = new CompactionSettings(true, 80, Strategy.AUTO, "", "", 0, null, true);

	public CompactionSettings {
		if (thresholdPercent != null && (thresholdPercent < 1 || thresholdPercent > 100))
			throw new IllegalArgumentException("thresholdPercent must be between 1 and 100");
		if (keepRecentTurns != null && keepRecentTurns < 0)
			throw new IllegalArgumentException("keepRecentTurns must be nonnegative");
		if (model != null && !model.isEmpty() && ModelUtil.getProviderModelTuple(model).isEmpty())
			throw new IllegalArgumentException("Expected connectionName/modelId for the summary model");
	}

	public CompactionSettings overlay(CompactionSettings patch) {
		if (patch == null) return this;
		return new CompactionSettings(patch.automatic == null ? automatic : patch.automatic,
				patch.thresholdPercent == null ? thresholdPercent : patch.thresholdPercent,
				patch.strategy == null ? strategy : patch.strategy, patch.model == null ? model : patch.model,
				patch.prompt == null ? prompt : patch.prompt,
				patch.keepRecentTurns == null ? keepRecentTurns : patch.keepRecentTurns,
				patch.nativeSupported == null ? nativeSupported : patch.nativeSupported,
				patch.images == null ? images : patch.images);
	}

	public static CompactionSettings global() {
		var plugin = Activator.getDefault();
		if (plugin == null) return DEFAULT;
		try {
			return DEFAULT.overlay(new Gson().fromJson(
					plugin.getPreferenceStore().getString(PREFERENCE), CompactionSettings.class));
		} catch (JsonParseException | IllegalArgumentException e) {
			Activator.logError("Invalid compaction preferences. Reset Compaction preferences.", e);
			return DEFAULT.overlay(new CompactionSettings(false, null, null, null, null, null, null, null));
		}
	}

	public static CompactionSettings resolve(AiModelConnection source, ChatConversation chat) {
		return global().overlay(source.profile().compaction()).overlay(chat.getCompactionOverrides().get(source.id()));
	}

	public AiModelConnection destination(AiModelConnection source) {
		if (model.isEmpty() || source.id().equals(model)) return source;
		var target = ConnectionFactory.forChat(model);
		if (!target.getConn().isEnabled()) throw new IllegalArgumentException("Disabled connection for " + model);
		return target;
	}

	public String instructions(AiModelConnection source) {
		if (prompt.isEmpty()) return DefaultPrompts.COMPACTION_PROMPT;
		return Activator.getDefault().loadPromptTemplates().stream()
				.filter(p -> p.getType() == PromptType.COMPACTION && p.isEnabled() && prompt.equals(p.getName())
						&& p.isApplicable(source.getConn().getName(), source.getModelName()))
				.map(p -> p.getPrompt()).filter(s -> s != null && !s.isBlank()).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Missing, disabled or inapplicable compaction prompt: " + prompt));
	}
}
