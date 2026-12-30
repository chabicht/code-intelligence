package com.chabicht.code_intelligence.apiclient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningControlMode;

public class AnthropicModelCapabilitiesTest {
	private ModelProfile profile(String model) {
		return ModelDefinitions.bundled().resolve(AiApiConnection.ApiType.ANTHROPIC, null, null, model);
	}

	@Test
	void fable5UsesAdaptiveThinkingByDefault() {
		ModelProfile caps = profile("claude-fable-5");
		assertEquals(ReasoningControlMode.EFFORT, caps.mode());
		assertTrue(caps.temperature() && caps.topP() && caps.topK());
	}

	@Test
	void unlistedNewerModelUsesAdaptiveThinking() {
		ModelProfile caps = profile("claude-sonnet-5-20270101");
		assertEquals(ReasoningControlMode.EFFORT, caps.mode());
		assertTrue(caps.temperature() && caps.topP() && caps.topK());
	}

	@Test
	void opus47RemainsAdaptiveOnlyForSamplingParameters() {
		ModelProfile caps = profile("claude-opus-4-7");
		assertEquals(ReasoningControlMode.EFFORT, caps.mode());
		assertFalse(caps.temperature());
		assertFalse(caps.topP());
		assertFalse(caps.topK());
	}

	@Test
	void opus46UsesAdaptiveThinking() {
		ModelProfile caps = profile("claude-opus-4-6");
		assertEquals(ReasoningControlMode.EFFORT, caps.mode());
		assertTrue(caps.temperature() && caps.topP() && caps.topK());
	}

	@Test
	void claude40Through45AreLegacy() {
		for (int minorVersion = 0; minorVersion <= 5; minorVersion++) {
			ModelProfile caps = profile("claude-opus-4-" + minorVersion + "-20250929");
			assertFalse(caps.mode() == ReasoningControlMode.EFFORT);
			assertTrue(caps.mode() == ReasoningControlMode.TOKEN_BUDGET);
			assertTrue(caps.temperature() && caps.topP() && caps.topK());
		}
	}

	@Test
	void claude3ModelIsLegacy() {
		ModelProfile caps = profile("claude-3-5-sonnet-20241022");
		assertFalse(caps.mode() == ReasoningControlMode.EFFORT);
		assertTrue(caps.mode() == ReasoningControlMode.TOKEN_BUDGET);
		assertTrue(caps.temperature() && caps.topP() && caps.topK());
	}

	@Test
	void nullModelIdDefaultsToAdaptiveThinking() {
		ModelProfile caps = profile(null);
		assertEquals(ReasoningControlMode.EFFORT, caps.mode());
		assertTrue(caps.temperature() && caps.topP() && caps.topK());
	}
}
