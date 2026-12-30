package com.chabicht.code_intelligence.chat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.apiclient.AiApiConnection;
import com.chabicht.code_intelligence.apiclient.ModelDefinitions;
import com.chabicht.code_intelligence.apiclient.ModelProfile;

import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningControlMode;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort;

public class ChatSettingsTest {
	private ChatSettings settingsFor(ApiType api) {
		AiApiConnection connection = new AiApiConnection();
		connection.setName("Work");
		connection.setType(api);
		ChatSettings settings = new ChatSettings() {
			@Override
			List<AiApiConnection> connections() {
				return List.of(connection);
			}
		};
		settings.setModel("Work/example");
		return settings;
	}

	private ModelProfile profile(ApiType api) {
		return ModelDefinitions.bundled().resolve(api, null, null, null);
	}

	@Test
	void savedEffortIsNormalizedWhenSwitchingModels() {
		ChatSettings settings = settingsFor(ApiType.OPENAI);
		settings.setModel("Work/gpt-6.3-astra");
		settings.setReasoningEffort(ReasoningEffort.NONE);
		assertEquals(ReasoningEffort.DEFAULT, settings.getEffectiveReasoningEffort());
		assertEquals(List.of(ReasoningEffort.DEFAULT, ReasoningEffort.LOW, ReasoningEffort.MEDIUM,
				ReasoningEffort.HIGH, ReasoningEffort.XHIGH), settings.getModelProfile().efforts());
		for (ReasoningEffort choice : settings.getModelProfile().efforts()) {
			settings.setReasoningEffort(choice);
			assertEquals(choice, settings.getEffectiveReasoningEffort());
		}
		settings.setReasoningEffort(ReasoningEffort.NONE);
		settings.setModel("Work/other");
		assertEquals(ReasoningEffort.NONE, settings.getEffectiveReasoningEffort());
	}

	@Test
	void getReasoningControlModeUsesConnectionTypeFamilies() {
		assertEquals(ReasoningControlMode.EFFORT, profile(ApiType.OPENAI).mode());
		assertEquals(ReasoningControlMode.EFFORT, profile(ApiType.OPENAI_RESPONSES).mode());
		assertEquals(ReasoningControlMode.EFFORT, profile(ApiType.ANTHROPIC).mode());
		assertEquals(ReasoningControlMode.TOKEN_BUDGET, profile(ApiType.GEMINI).mode());
		assertEquals(ReasoningControlMode.OLLAMA_EFFORT, profile(ApiType.OLLAMA).mode());
		assertEquals(ReasoningControlMode.NONE, profile(ApiType.XAI).mode());
	}

	@Test
	void getReasoningControlModeUsesEffortForFableAndTokenBudgetForLegacyAnthropicModels() {
		assertEquals(ReasoningControlMode.EFFORT,
				ModelDefinitions.bundled().resolve(ApiType.ANTHROPIC, null, null, "claude-fable-5").mode());
		assertEquals(ReasoningControlMode.EFFORT,
				ModelDefinitions.bundled().resolve(ApiType.ANTHROPIC, null, null, "claude-unlisted-6").mode());
		assertEquals(ReasoningControlMode.TOKEN_BUDGET,
				ModelDefinitions.bundled().resolve(ApiType.ANTHROPIC, null, null, "claude-sonnet-4-5").mode());
	}

	@Test
	void getSupportedReasoningEffortsRestrictsOllamaChoices() {
		assertArrayEquals(
				new ReasoningEffort[] { ReasoningEffort.DEFAULT, ReasoningEffort.NONE, ReasoningEffort.LOW,
						ReasoningEffort.MEDIUM, ReasoningEffort.HIGH },
				profile(ApiType.OLLAMA).efforts().toArray());
		assertArrayEquals(
				new ReasoningEffort[] { ReasoningEffort.DEFAULT, ReasoningEffort.NONE, ReasoningEffort.MINIMAL,
						ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH,
						ReasoningEffort.MAX },
				profile(ApiType.OPENAI).efforts().toArray());
	}

	@Test
	void getSupportedReasoningEffortsAnthropicEffortExcludesNoneAndMinimal() {
		assertArrayEquals(
				new ReasoningEffort[] { ReasoningEffort.DEFAULT, ReasoningEffort.LOW, ReasoningEffort.MEDIUM,
						ReasoningEffort.HIGH, ReasoningEffort.XHIGH, ReasoningEffort.MAX },
				profile(ApiType.ANTHROPIC).efforts().toArray());
	}

	@Test
	void normalizeReasoningEffortDefaultsUnsupportedOllamaValues() {
		assertEquals(ReasoningEffort.DEFAULT,
				profile(ApiType.OLLAMA).normalize(ReasoningEffort.MINIMAL));
		assertEquals(ReasoningEffort.DEFAULT,
				profile(ApiType.OLLAMA).normalize(ReasoningEffort.XHIGH));
		assertEquals(ReasoningEffort.DEFAULT,
				profile(ApiType.OLLAMA).normalize(ReasoningEffort.MAX));
		assertEquals(ReasoningEffort.DEFAULT,
				profile(ApiType.OLLAMA).normalize(null));
		assertEquals(ReasoningEffort.HIGH,
				profile(ApiType.OPENAI).normalize(ReasoningEffort.HIGH));
	}

	@Test
	void isReasoningSupportedAndEnabledUsesExplicitEffortForOpenAiStyleConnections() {
		ChatSettings settings = settingsFor(ApiType.OPENAI);

		settings.setReasoningEffort(ReasoningEffort.DEFAULT);
		assertFalse(settings.isReasoningSupportedAndEnabled());

		settings.setReasoningEffort(ReasoningEffort.NONE);
		assertTrue(settings.isReasoningSupportedAndEnabled());

		settings.setReasoningEffort(ReasoningEffort.HIGH);
		assertTrue(settings.isReasoningSupportedAndEnabled());
	}

	@Test
	void isReasoningSupportedAndEnabledUsesCheckboxForTokenBudgetConnections() {
		ChatSettings settings = settingsFor(ApiType.GEMINI);

		settings.setReasoningEnabled(false);
		assertFalse(settings.isReasoningSupportedAndEnabled());

		settings.setReasoningEnabled(true);
		assertTrue(settings.isReasoningSupportedAndEnabled());
	}

	@Test
	void isReasoningSupportedAndEnabledUsesExplicitEffortForOllamaConnections() {
		ChatSettings settings = settingsFor(ApiType.OLLAMA);

		settings.setReasoningEffort(ReasoningEffort.DEFAULT);
		assertFalse(settings.isReasoningSupportedAndEnabled());

		settings.setReasoningEffort(ReasoningEffort.NONE);
		assertTrue(settings.isReasoningSupportedAndEnabled());

		settings.setReasoningEffort(ReasoningEffort.XHIGH);
		assertEquals(ReasoningEffort.DEFAULT, settings.getEffectiveReasoningEffort());
		assertFalse(settings.isReasoningSupportedAndEnabled());
	}
}
