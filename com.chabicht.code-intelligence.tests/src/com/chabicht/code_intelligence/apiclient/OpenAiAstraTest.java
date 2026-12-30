package com.chabicht.code_intelligence.apiclient;

import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.REASONING_EFFORT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.Role;
import com.chabicht.code_intelligence.model.CompletionPrompt;
import com.chabicht.code_intelligence.model.PromptType;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

class OpenAiAstraTest {
	private static final String MODEL = "gpt-6.3-astra";
	private final CompletableFuture<JsonObject> request = new CompletableFuture<>();
	private HttpServer server;

	@Test
	void earlierAstraModelsUseDefaultForUnsupportedEfforts() {
		for (ApiType api : new ApiType[] { ApiType.OPENAI, ApiType.OPENAI_RESPONSES }) {
			for (String model : new String[] { "gpt-6-astra", "gpt-6.2-astra-2026-11-01" }) {
				assertEquals(ReasoningEffort.DEFAULT, profile(api, model).normalize(ReasoningEffort.NONE));
				assertEquals(ReasoningEffort.DEFAULT, profile(api, model).normalize(ReasoningEffort.MINIMAL));
			}
		}
	}

	@Test
	void earlierAstraCaptionNormalizesPresetAndDropsTemperature() throws Exception {
		new OpenAiResponsesApiClient(connection(ApiType.OPENAI_RESPONSES)) {
			@Override
			protected JsonObject createFromPresets(PromptType prompt) {
				return JsonParser.parseString("""
						{"reasoning":{"effort":"none","summary":"auto"}}
						""").getAsJsonObject();
			}
		}.caption("gpt-6.2-astra", "hello");
		assertResponsesOmitsEffort("caption");
		assertFalse(request.get().has("temperature"));
	}

	@Test
	void mistralPreservesExplicitLimit() throws Exception {
		new OpenAiApiClient(connection(ApiType.OPENAI)) {
			@Override
			protected JsonObject createFromPresets(PromptType prompt) {
				return JsonParser.parseString("""
						{"max_completion_tokens":123}
						""").getAsJsonObject();
			}
		}.performCompletion("my-Mistral-alias", new CompletionPrompt(1, "Hello", Map.of()));
		assertEquals(123, request.get(5, TimeUnit.SECONDS).get("max_completion_tokens").getAsInt());
	}

	@Test
	void responsesChatOmitsNone() throws Exception {
		chat(ApiType.OPENAI_RESPONSES, ReasoningEffort.NONE);
		assertResponsesOmitsEffort("Chat effort");
	}

	@Test
	void chatCompletionsOmitsNone() throws Exception {
		chat(ApiType.OPENAI, ReasoningEffort.NONE);
		assertChatCompletionsOmitsEffort();
	}

	@Test
	void responsesInstructOmitsRejectedPreset() throws Exception {
		// Sanitized live HTTP 400 from POST /v1/responses.
		try (var reader = new InputStreamReader(getClass().getResourceAsStream("astra-responses-none.json"),
				StandardCharsets.UTF_8)) {
			JsonObject capture = JsonParser.parseReader(reader).getAsJsonObject();
			JsonObject preset = new JsonObject();
			preset.add("reasoning", capture.getAsJsonObject("request").get("reasoning"));
			preset.getAsJsonObject("reasoning").addProperty("summary", "auto");
			instruct(ApiType.OPENAI_RESPONSES, preset);
			assertResponsesOmitsEffort(capture.get("response").toString());
		}
	}

	@Test
	void chatCompletionsInstructOmitsNonePreset() throws Exception {
		// Chat Completions validation follows the documented contract (live probe returned 429).
		JsonObject preset = new JsonObject();
		preset.addProperty("reasoning_effort", "none");
		instruct(ApiType.OPENAI, preset);
		assertChatCompletionsOmitsEffort();
	}

	@Test
	void modelDefaultOmitsEffort() throws Exception {
		chat(ApiType.OPENAI_RESPONSES, ReasoningEffort.DEFAULT);
		assertFalse(request.get(5, TimeUnit.SECONDS).getAsJsonObject("reasoning").has("effort"));
	}

	@Test
	void responsesPreservesMax() throws Exception {
		chat(ApiType.OPENAI_RESPONSES, ReasoningEffort.MAX);
		assertEquals("max", responsesReasoning().get("effort").getAsString());
	}

	@Test
	void chatCompletionsOmitsUnsupportedMax() throws Exception {
		chat(ApiType.OPENAI, ReasoningEffort.MAX);
		assertChatCompletionsOmitsEffort();
	}

	@Test
	void onlyAstraAndItsSnapshotsDefaultUnsupportedEfforts() {
		for (ApiType api : new ApiType[] { ApiType.OPENAI, ApiType.OPENAI_RESPONSES }) {
			assertEquals(ReasoningEffort.DEFAULT, profile(api, MODEL + "-2026-12-01").normalize(ReasoningEffort.MINIMAL));
			assertEquals(ReasoningEffort.LOW, profile(api, MODEL).normalize(ReasoningEffort.LOW));
			assertEquals(ReasoningEffort.NONE, profile(api, "gpt-5.4").normalize(ReasoningEffort.NONE));
			assertEquals(ReasoningEffort.NONE, profile(api, MODEL + "-custom").normalize(ReasoningEffort.NONE));
		}
	}

	private ModelProfile profile(ApiType api, String model) {
		return ModelDefinitions.bundled().resolve(api, null, null, model);
	}

	private void chat(ApiType type, ReasoningEffort effort) throws Exception {
		ChatConversation chat = new ChatConversation();
		chat.getOptions().put(REASONING_EFFORT, effort);
		chat.addMessage(new ChatMessage(Role.USER, "Reply only OK"), false);
		connection(type).getApiClient().performChat(MODEL, chat, 64);
	}

	private void instruct(ApiType type, JsonObject preset) throws Exception {
		AiApiConnection connection = connection(type);
		IAiApiClient client = type == ApiType.OPENAI_RESPONSES ? new OpenAiResponsesApiClient(connection) {
			@Override
			protected JsonObject createFromPresets(PromptType prompt) {
				assertEquals(PromptType.INSTRUCT, prompt);
				return preset.deepCopy();
			}
		} : new OpenAiApiClient(connection) {
			@Override
			protected JsonObject createFromPresets(PromptType prompt) {
				assertEquals(PromptType.INSTRUCT, prompt);
				return preset.deepCopy();
			}
		};
		client.performCompletion(MODEL, new CompletionPrompt(1, "Reply only OK", Map.of()));
	}

	private void assertResponsesOmitsEffort(String message) throws Exception {
		assertFalse(responsesReasoning().has("effort"), message);
	}

	private JsonObject responsesReasoning() throws Exception {
		JsonObject body = request.get(5, TimeUnit.SECONDS);
		assertFalse(body.has("reasoning_effort"));
		JsonObject reasoning = body.getAsJsonObject("reasoning");
		assertEquals("auto", reasoning.get("summary").getAsString());
		return reasoning;
	}

	private void assertChatCompletionsOmitsEffort() throws Exception {
		JsonObject body = request.get(5, TimeUnit.SECONDS);
		assertFalse(body.has("reasoning"));
		assertFalse(body.has("reasoning_effort"));
	}

	private AiApiConnection connection(ApiType type) throws Exception {
		boolean responses = type == ApiType.OPENAI_RESPONSES;
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext(responses ? "/responses" : "/chat/completions", exchange -> {
			try (exchange) {
				JsonObject body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
						StandardCharsets.UTF_8)).getAsJsonObject();
				// Synthetic successful replies. Only the outbound payload is under test.
				String reply = responses ? "{\"output_text\":\"OK\"}" : "{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}";
				if (body.has("stream") && body.get("stream").getAsBoolean()) {
					reply = "data: [DONE]\n\n";
				}
				byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, bytes.length);
				exchange.getResponseBody().write(bytes);
				request.complete(body);
			}
		});
		server.start();
		AiApiConnection connection = new AiApiConnection();
		connection.setName("astra-test");
		connection.setType(type);
		connection.setBaseUri("http://127.0.0.1:" + server.getAddress().getPort());
		return connection;
	}

	@AfterEach
	void stopServer() {
		if (server != null) {
			server.stop(0);
		}
	}
}
