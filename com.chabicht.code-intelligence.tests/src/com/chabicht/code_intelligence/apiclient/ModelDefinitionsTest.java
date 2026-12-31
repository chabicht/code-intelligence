package com.chabicht.code_intelligence.apiclient;

import static com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType.*;
import static com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningControlMode;
import com.chabicht.codeintelligence.preferences.PreferenceConstants;

class ModelDefinitionsTest {
	@Test
	void rejectsRemovedFallbackField() {
		var error = assertThrows(IllegalArgumentException.class, () -> ModelDefinitions.parse("""
				{"rules":[{"provider":"OPENAI","model":"gpt-6.3-astra",
				  "reasoning":{"fallbacks":{"none":"medium"}}}]}
				"""));
		assertTrue(error.getMessage().contains("rules[0].reasoning.fallbacks"));
	}

	private Map<String, ModelDefinitions> readExamples() throws Exception {
		var guide = Path.of("MODEL_DEFINITIONS.md");
		if (!Files.exists(guide)) guide = Path.of("..").resolve(guide);
		var examples = new HashMap<String, ModelDefinitions>();
		String heading = "";
		StringBuilder json = null;
		for (String line : Files.readAllLines(guide)) {
			if (line.startsWith("##")) heading = line.substring(line.indexOf(' ') + 1);
			if (line.equals("```json")) {
				json = new StringBuilder();
			} else if (json != null && line.equals("```")) {
				assertNull(examples.put(heading, ModelDefinitions.parse(json.toString())), heading);
				json = null;
			} else if (json != null) {
				json.append(line).append('\n');
			}
		}
		assertNull(json, "Unclosed JSON example");
		return examples;
	}

	private ModelDefinitions example(Map<String, ModelDefinitions> examples, String heading) {
		var definitions = examples.remove(heading);
		assertNotNull(definitions, "Missing JSON example under " + heading);
		return definitions;
	}

	@Test
	void documentedOverridesResolveAsDescribed() throws Exception {
		var examples = readExamples();
		var responses = example(examples, "Try a connection override");
		var work = responses.resolve(OPENAI_RESPONSES, "Work", null, "gpt-6.3-astra");
		assertEquals(DEFAULT, work.normalize(NONE));
		assertEquals(DEFAULT, work.normalize(MAX));
		assertEquals(128000, work.contextWindow());
		assertEquals(MAX, responses.resolve(OPENAI_RESPONSES, "Team", null, "gpt-6.3-astra").normalize(MAX));

		var family = example(examples, "How rules combine")
				.resolve(OPENAI, "Lab", "gateway.example.org", "org/coder-7");
		assertEquals(8192, family.output());
		assertEquals(32768, family.contextWindow());
		assertFalse(family.emitStrictToolFlag());
		assertFalse(family.autoOutputLimit());

		var local = example(examples, "Self-hosted Ollama");
		var workstation = local.resolve(OLLAMA, "Workstation", null, "gpt-oss:120b");
		assertEquals(List.of(DEFAULT, LOW, MEDIUM, HIGH), workstation.efforts());
		assertEquals(DEFAULT, workstation.normalize(NONE));
		var coder = local.resolve(OLLAMA, "Workstation", null, "qwen3-coder:30b");
		assertEquals(List.of(DEFAULT), coder.efforts());
		assertEquals(32768, coder.contextWindow());
		assertEquals(HIGH, local.resolve(OLLAMA, "Lab", null, "qwen3-coder:30b").normalize(HIGH));

		var fireworks = example(examples, "Fireworks Chat Completions");
		String gpt = "accounts/fireworks/models/gpt-oss-120b";
		var oss = fireworks.resolve(OPENAI, "Fireworks", "api.fireworks.ai", gpt);
		assertEquals(List.of(DEFAULT, LOW, HIGH), oss.efforts());
		assertEquals(131072, oss.contextWindow());
		assertEquals(16000, oss.output());
		assertFalse(oss.emitStrictToolFlag());
		var deepseek = fireworks.resolve(OPENAI, "Fireworks", "api.fireworks.ai",
				"accounts/fireworks/models/deepseek-v4-pro");
		assertEquals(1000000, deepseek.contextWindow());
		assertEquals(32000, deepseek.output());
		assertFalse(deepseek.emitStrictToolFlag());
		assertNull(fireworks.resolve(OPENAI, "Fireworks", "api.fireworks.ai", "gpt-oss-120b").output());
		assertNull(fireworks.resolve(OPENAI, "Other", "api.fireworks.ai", gpt).output());

		var server = example(examples, "Local Chat Completions server")
				.resolve(OPENAI, "Local GPU", "127.0.0.1", "local-coder");
		assertEquals(List.of(DEFAULT), server.efforts());
		assertFalse(server.autoOutputLimit());

		var host = example(examples, "Hosted OpenAI-compatible API");
		var hosted = host.resolve(OPENAI, "Cloud", "eu.inference.example.com", "acme/code-pro");
		assertEquals(List.of(DEFAULT, LOW, HIGH), hosted.efforts());
		assertFalse(hosted.temperature());
		assertFalse(hosted.topP());
		assertFalse(hosted.emitStrictToolFlag());
		assertTrue(host.resolve(OPENAI, "Cloud", "other.example.com", "acme/code-pro").temperature());
		assertTrue(host.resolve(OPENAI, "Cloud", "eu.inference.example.com", "acme/other").temperature());

		var proxy = example(examples, "Fireworks behind a proxy");
		assertFalse(proxy.resolve(OPENAI, "Fireworks proxy", "proxy.example.org", gpt).emitStrictToolFlag());
		assertTrue(proxy.resolve(OPENAI, "Other", "proxy.example.org", gpt).emitStrictToolFlag());

		var alias = example(examples, "One alias on two OpenAI APIs");
		assertEquals(DEFAULT, alias.resolve(OPENAI, "Chat", null, "team-coder").normalize(MAX));
		assertEquals(MAX, alias.resolve(OPENAI_RESPONSES, "Responses", null, "team-coder").normalize(MAX));

		var claude = example(examples, "Anthropic gateway aliases");
		assertEquals(ReasoningControlMode.TOKEN_BUDGET, claude.resolve(ANTHROPIC, "Claude gateway", null, "legacy").mode());
		var adaptive = claude.resolve(ANTHROPIC, "Claude gateway", null, "current");
		assertEquals(ReasoningControlMode.EFFORT, adaptive.mode());
		assertEquals(List.of(DEFAULT, MEDIUM, HIGH), adaptive.efforts());
		assertFalse(adaptive.temperature() || adaptive.topP() || adaptive.topK());

		var limits = example(examples, "Gemini and xAI token limits");
		var gemini = limits.resolve(GEMINI, "Google", null, "models/gemini-example");
		assertEquals(64000, gemini.input());
		assertEquals(ReasoningControlMode.TOKEN_BUDGET, gemini.mode());
		var xai = limits.resolve(XAI, "Research", null, "grok-example");
		assertEquals(4096, xai.output());
		assertEquals(ReasoningControlMode.NONE, xai.mode());
		var localChat = example(examples, "Conversation compaction").resolve(OLLAMA, "Local", null, "qwen4");
		assertEquals(65536, localChat.contextWindow());
		assertEquals(75, localChat.compaction().thresholdPercent());
		assertEquals(CompactionSettings.Strategy.PORTABLE, localChat.compaction().strategy());
		var qwen = example(examples, "Ollama with Qwen 4 for chat and Granite 4.2 for compaction")
				.resolve(OLLAMA, "Local", null, "qwen4");
		assertEquals("Local/granite4.2:3b", qwen.compaction().model());
		assertEquals(CompactionSettings.Strategy.PORTABLE, qwen.compaction().strategy());
		assertEquals(HIGH, qwen.normalize(HIGH));
		assertTrue(examples.isEmpty(), "Untested examples " + examples.keySet());
	}

	@Test
	void preferenceChangesApplyToExistingClientsAndRecoverOnReset() {
		var store = Activator.getDefault().getPreferenceStore();
		String key = PreferenceConstants.MODEL_DEFINITIONS;
		String previous = store.getString(key);
		AiApiConnection connection = new AiApiConnection();
		connection.setName("Work");
		connection.setType(OPENAI_RESPONSES);
		var client = new OpenAiResponsesApiClient(connection);
		String model = "gpt-6.3-astra";
		try {
			store.setValue(key, """
					{"rules":[{"provider":"OPENAI_RESPONSES","connection":"Work","model":"gpt-6.3-astra",
					  "reasoning":{"efforts":["low","high"]}}]}
					""");
			assertEquals(DEFAULT, client.modelProfile(model).normalize(MAX));
			store.setValue(key, "{bad");
			assertEquals(MAX, client.modelProfile(model).normalize(MAX));
			store.setToDefault(key);
			assertEquals(MAX, client.modelProfile(model).normalize(MAX));
		} finally {
			store.setValue(key, previous);
		}
	}

	@Test
	void bothCompatibilityRulesCanMatchWithoutLeakingToSimilarHosts() {
		var registry = ModelDefinitions.bundled();
		var both = registry.resolve(OPENAI, "Work", "api.fireworks.ai", "org/Mistral-test");
		assertFalse(both.autoOutputLimit());
		assertFalse(both.emitStrictToolFlag());
		assertTrue(registry.resolve(OPENAI, "Work", "notfireworks.ai", "mistral").emitStrictToolFlag());
		assertTrue(registry.resolve(OPENAI_RESPONSES, "Work", "fireworks.ai", "mistral").autoOutputLimit());
	}

	@Test
	void connectionThenExactThenFileOrderResolvePerProperty() {
		var registry = ModelDefinitions.parse("""
				{"rules":[
				  {"provider":"OPENAI","connection":"Work","modelPattern":"org/.*","tokenLimits":{"contextWindow":100}},
				  {"provider":"OPENAI","model":"org/test","tokenLimits":{"contextWindow":200,"input":80}},
				  {"provider":"OPENAI","model":"org/test","tokenLimits":{"input":90}},
				  {"provider":"OPENAI","modelPattern":"org/.*","tokenLimits":{"input":10,"output":20}}
				]}
				""");
		var p = registry.resolve(OPENAI, "Work", null, "org/test");
		assertEquals(100, p.contextWindow());
		assertEquals(90, p.input());
		assertEquals(20, p.output());
		assertEquals(200, registry.resolve(OPENAI, "work", null, "org/test").contextWindow());
		assertNull(registry.resolve(OPENAI, "Work", null, "other/org/test").input());
	}

	@Test
	void overridesReplaceEffortListAndKeepSupportedChoices() {
		var registry = ModelDefinitions.parse("""
				{"rules":[{"provider":"OPENAI","reasoning":{"efforts":["low","high"]}}]}
				""");
		var profile = registry.resolve(OPENAI, null, null, "gpt-6.3-astra");
		assertEquals(HIGH, profile.normalize(HIGH));
		assertEquals(DEFAULT, profile.normalize(NONE));
		assertEquals(DEFAULT, profile.normalize(MINIMAL));
		assertEquals(DEFAULT, profile.normalize(MAX));
		assertEquals(DEFAULT, profile.normalize(DEFAULT));
		assertThrows(UnsupportedOperationException.class, () -> profile.efforts().clear());
	}

	@Test
	void errorsIdentifyRuleAndField() {
		for (String field : new String[] { "modelPattern", "bogus", "tokenLimits", "reasoning", "sampling" }) {
			var error = assertThrows(IllegalArgumentException.class, () ->
					ModelDefinitions.parse("{\"rules\":[{\"provider\":\"OPENAI\",\"" + field + "\":\"[\"}]}"));
			assertTrue(error.getMessage().contains("rules[0]." + field), error.getMessage());
		}
	}

	@Test
	void rejectsInvalidValues() {
		for (String rule : new String[] {
				"\"reasoning\":{\"efforts\":[\"low\",\"low\"]}",
				"\"reasoning\":{\"mode\":\"TOKEN_BUDGET\"}", "\"tokenLimits\":{\"input\":0}",
				"\"tokenLimits\":{\"input\":1.5}", "\"tokenLimits\":{\"output\":\"20\"}",
				"\"sampling\":{\"temperature\":\"false\"}", "\"model\":\"x\",\"modelPattern\":\".*\"" }) {
			assertThrows(IllegalArgumentException.class, () ->
					ModelDefinitions.parse("{\"rules\":[{\"provider\":\"OPENAI\"," + rule + "}]}"), rule);
		}
		assertThrows(IllegalArgumentException.class, () -> ModelDefinitions.parse("{bad"));
	}
}
