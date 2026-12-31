package com.chabicht.code_intelligence.apiclient;

import static com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType.*;
import static com.chabicht.code_intelligence.model.ChatConversation.Role.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.CustomConfigurationParameters;
import com.chabicht.code_intelligence.model.ChatHistoryEntry;
import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.apiclient.CompactionSettings.Strategy;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.*;
import com.chabicht.code_intelligence.model.DefaultPrompts;
import com.chabicht.codeintelligence.preferences.CompactionDialog;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

class CompactionTest {
	private static final String OPEN = """
			{"choices":[{"finish_reason":"stop","message":{"content":"Resume here"}}]}
			""";
	private static final String WINDOW = """
			[{"type":"message","role":"user","content":"original"},{"type":"compaction","encrypted_content":"opaque"},
			{"type":"message","role":"assistant","content":"last"}]
			""";
	private HttpServer server;
	private final List<JsonObject> requests = new CopyOnWriteArrayList<>();
	private volatile String response = OPEN;
	private volatile String path, beta;
	private volatile int status = 200;
	private final CountDownLatch received = new CountDownLatch(1);
	private final CountDownLatch release = new CountDownLatch(1);
	private volatile boolean delay;
	private volatile String running = "{\"models\":[{\"name\":\"coder:latest\",\"context_length\":2048}]}";

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			try (exchange) {
				String uri = exchange.getRequestURI().getPath();
				String body;
				int code = 200;
				if (exchange.getRequestMethod().equals("GET")) {
					body = switch (uri) {
					case "/api/ps" -> running;
					case "/models/coder" -> "{\"max_input_tokens\":5000,\"capabilities\":{\"compaction\":{\"supported\":true}}}";
					default -> "{\"inputTokenLimit\":6000}";
					};
				} else {
					path = uri;
					beta = exchange.getRequestHeaders().getFirst("anthropic-beta");
					requests.add(JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
							StandardCharsets.UTF_8)).getAsJsonObject());
					received.countDown();
					if (delay) {
						try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { return; }
					}
					body = response;
					if (uri.equals("/responses/compact") && response.equals(OPEN)) code = 404;
					else if (uri.equals("/responses") && response.equals(OPEN))
						body = "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"fallback\"}]}]}";
					else code = status;
				}
				byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(code, bytes.length);
				exchange.getResponseBody().write(bytes);
			}
		});
		server.start();
	}

	@AfterEach
	void stop() {
		release.countDown();
		server.stop(0);
	}

	private AiModelConnection model(ApiType type) {
		var connection = new AiApiConnection();
		connection.setName("Local");
		connection.setEnabled(true);
		connection.setType(type);
		connection.setBaseUri("http://127.0.0.1:" + server.getAddress().getPort());
		return new AiModelConnection(connection, type == GEMINI ? "models/gem" : "coder") {
			@Override
			public ModelProfile profile() {
				return ModelDefinitions.parse("""
						{"rules":[{"provider":"OPENAI_RESPONSES","compaction":{"nativeSupported":true}}]}
						""").resolve(connection, getModelName());
			}
		};
	}

	private ChatMessage batch(String id) {
		var call = new FunctionCall(id, "read", "{\"path\":\"Example.java\"}");
		var result = new FunctionResult(id, "read");
		result.setResultJson("unresolved-" + id);
		var batch = new FunctionCallBatch(id);
		batch.addCall(call);
		batch.setResultForCall(0, result);
		batch.setExecutionComplete(true);
		var m = new ChatMessage(ASSISTANT, "<think>private</think>Evidence");
		m.setFunctionCallBatch(batch);
		m.setThinkingContent("hidden");
		m.setMetadata("openai_response_id", "stale");
		return m;
	}

	private ChatConversation history() {
		var chat = new ChatConversation();
		chat.setConversationId(UUID.randomUUID());
		chat.addOrReplaceSystemMessage("system only");
		var message = new ChatMessage(USER, "Code and edits. ".repeat(70));
		message.getContext().add(new MessageContext("File.java", 1, 1, "line1"));
		chat.addMessage(message, false);
		chat.addMessage(batch("first"), false);
		chat.addMessage(new ChatMessage(TOOL_SUMMARY, "ui only"), false);
		chat.getCompactionOverrides().put("Local/coder", CompactionSettings.DEFAULT);
		return chat;
	}

	private ChatConversation compact(ChatConversation chat, AiModelConnection model, Strategy strategy, boolean active)
			throws Exception {
		return Compaction.run(chat, model, model, new CompactionSettings(true, 80, strategy, "", "", 0, null, null),
				"Summarize", active, null, s -> {});
	}

	@Test
	void portableProtocolsAreToolFreeAndPreserveSource() throws Exception {
		for (var type : ApiType.values()) {
			response = switch (type) {
			case OPENAI, XAI -> OPEN;
			case GEMINI -> """
					{"candidates":[{"finishReason":"STOP","content":{"parts":[{"thought":true,"text":"hide"},{"text":"Resume here"}]}}]}
					""";
			case OLLAMA -> """
					{"done":true,"message":{"content":"<think>secret</think>Resume here"}}
					""";
			case ANTHROPIC -> """
					{"stop_reason":"end_turn","content":[{"type":"text","text":"Resume here"}]}
					""";
			case OPENAI_RESPONSES -> """
					{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"Resume here"}]}]}
					""";
			};
			var chat = history();
			var next = compact(chat, model(type), Strategy.PORTABLE, false);
			assertEquals(4, chat.getMessages().size());
			assertNotEquals(chat.getConversationId(), next.getConversationId());
			assertEquals(chat.getConversationId(), next.getSourceConversationId());
			assertEquals(2, next.getMessages().size());
			assertEquals("system only", next.getMessages().get(0).getContent());
			assertEquals("Resume here", next.getMessages().get(1).getContent());
			assertTrue(next.isHandoff(next.getMessages().get(1)));
			assertEquals(chat.getCompactionOverrides(), Compaction.copy(next).getCompactionOverrides());
			var req = requests.get(requests.size() - 1);
			switch (type) {
			case OPENAI, XAI -> {
				assertFalse(req.has("max_completion_tokens"));
				assertFalse(req.has("max_tokens"));
			}
			case OPENAI_RESPONSES -> assertFalse(req.has("max_output_tokens"));
			case OLLAMA -> assertFalse(req.getAsJsonObject("options").has("num_predict"));
			case GEMINI -> assertFalse(req.getAsJsonObject("generationConfig").has("maxOutputTokens"));
			case ANTHROPIC -> assertEquals(16384, req.get("max_tokens").getAsInt());
			}
			assertFalse(req.has("tools"));
			assertFalse(req.has("previous_response_id"));
			for (String needle : List.of("unresolved-first", "Example.java", "File.java", "Evidence", "Summarize"))
				assertTrue(req.toString().contains(needle), type + " " + needle);
			for (String needle : List.of("private", "hidden", "ui only", "system only", "stale"))
				assertFalse(req.toString().contains(needle), needle);
		}
		assertEquals(6, requests.size());
	}

	@Test
	void activeTurnAndLatestBatchRemainVerbatim() throws Exception {
		var chat = history();
		chat.addMessage(new ChatMessage(USER, "active"), false);
		chat.addMessage(batch("middle"), false);
		chat.addMessage(batch("latest"), false);
		var next = compact(chat, model(OPENAI), Strategy.AUTO, true);
		assertEquals(4, next.getMessages().size());
		assertEquals("active", next.getMessages().get(2).getContent());
		var last = next.getMessages().get(3);
		assertTrue(last.getFunctionCallBatch().orElseThrow().isExecutionComplete());
		assertEquals("latest", last.getFunctionCallBatch().get().getBatchId());
		assertNull(last.getMetadata("openai_response_id"));
		assertTrue(requests.get(0).toString().contains("unresolved-middle"));
		assertFalse(requests.get(0).toString().contains("unresolved-latest"));
		assertEquals(3, Compaction.split(chat, 1, false).retained().size());
	}

	@Test
	void nativeReplayAndRepeatedSwitchUseFlatPrefix() throws Exception {
		var source = model(OPENAI_RESPONSES);
		response = "{\"output\":" + WINDOW + "}";
		var next = compact(history(), source, Strategy.AUTO, false);
		assertEquals("/responses/compact", path);
		assertEquals(JsonParser.parseString(WINDOW), JsonParser.parseString(next.getNativeWindow()));
		next.addMessage(new ChatMessage(USER, "later ".repeat(100)), false);
		var repeated = Compaction.copy(compact(next, source, Strategy.AUTO, false));
		var input = requests.get(1).getAsJsonArray("input");
		assertEquals(4, input.size());
		assertEquals("opaque", input.get(1).getAsJsonObject().get("encrypted_content").getAsString());
		assertEquals(3, repeated.getOriginalPrefix().size());
		assertFalse(Compaction.prepare(repeated, source));
		assertTrue(Compaction.prepare(repeated, model(OPENAI)));
		assertFalse(Compaction.prepare(repeated, model(OPENAI)));
		assertNull(repeated.getNativeWindow());
		assertEquals(4, repeated.getMessages().size());
		assertEquals("later ".repeat(100), repeated.getMessages().get(3).getContent());
		assertNull(repeated.getMessages().get(2).getMetadata("openai_response_id"));
	}

	@Test
	void signedAnthropicWindowIsReplayedWithoutDisplayMessage() throws Exception {
		var model = model(ANTHROPIC);
		response = """
				{"stop_reason":"compaction","content":[{"type":"compaction","signature":"signed","content":"Resume"}]}
				""";
		var next = compact(history(), model, Strategy.AUTO, false);
		assertEquals("compact-2026-09-04", beta);
		assertEquals(16384, requests.get(0).get("max_tokens").getAsInt());
		assertEquals("summarize", requests.get(0).getAsJsonObject("compaction").get("type").getAsString());
		var replay = ((AbstractApiClient) model.getConn().getApiClient()).chatRequest("coder", next, 123);
		assertEquals(123, replay.get("max_tokens").getAsInt());
		assertEquals(1, replay.getAsJsonArray("messages").size());
		assertEquals(JsonParser.parseString(next.getNativeWindow()), replay.getAsJsonArray("messages").get(0));
		response = response.replace("signed", "");
		assertThrows(IOException.class, () -> compact(history(), model, Strategy.AUTO, false));
	}

	@Test
	void ollamaUpdatesOneHandoffAndRespectsRuntimeLimit() throws Exception {
		var source = model(OLLAMA);
		assertEquals(2048, ContextBudget.resolve(source, true).capacity());
		assertEquals(6000, ContextBudget.resolve(model(GEMINI), true).capacity());
		var chat = history();
		chat.addMessage(new ChatMessage(USER, "more code ".repeat(1100)), false);
		response = "{\"done\":true,\"message\":{\"content\":\"progress\"}}";
		compact(chat, source, Strategy.AUTO, false);
		assertTrue(requests.size() > 2);
		assertTrue(requests.get(1).toString().contains("Previous handoff"));
		for (var request : requests) assertEquals(new com.google.gson.JsonPrimitive(false), request.get("think"));
		assertTrue(requests.stream().noneMatch(r -> r.getAsJsonObject("options").has("num_predict")));
	}

	@Test
	void sparseRulesResetAndApprovalScope() throws Exception {
		var rules = ModelDefinitions.parse("""
				{"rules":[{"provider":"OLLAMA","compaction":{"model":"Local/qwen","keepRecentTurns":1,"thresholdPercent":73}},
				{"provider":"OLLAMA","model":"coder","compaction":{"automatic":false,"keepRecentTurns":0}}]}
				""");
		var config = CompactionSettings.DEFAULT.overlay(rules.resolve(OLLAMA, null, null, "coder").compaction());
		assertEquals(73, config.thresholdPercent());
		assertFalse(config.automatic());
		assertEquals(0, config.keepRecentTurns());
		assertEquals("Local/qwen", config.model());
		var reset = config.overlay(new CompactionSettings(true, null, null, "", null, null, null, null));
		assertEquals("", reset.model());
		assertSame(DefaultPrompts.COMPACTION_PROMPT, reset.instructions(model(OLLAMA)));
		for (String invalid : List.of("\"thresholdPercent\":101", "\"thresholdPercent\":0", "\"keepRecentTurns\":-1",
				"\"model\":\"bad\"", "\"strategy\":\"BAD\"", "\"images\":42", "\"unknown\":true")) {
			assertThrows(IllegalArgumentException.class, () -> ModelDefinitions.parse(
					"{\"rules\":[{\"provider\":\"OLLAMA\",\"compaction\":{" + invalid + "}}]}"));
		}
		var a = model(OPENAI);
		var b = model(OLLAMA);
		String key = CompactionDialog.pairing(a, b);
		assertNotEquals(key, CompactionDialog.pairing(b, a));
		b.getConn().setBaseUri("http://other");
		assertNotEquals(key, CompactionDialog.pairing(a, b));
		assertEquals(Strategy.PORTABLE, Compaction.strategy(config, new ContextBudget(100, "test", true)));
		assertThrows(IllegalArgumentException.class, () -> Compaction.strategy(config.overlay(
				new CompactionSettings(null, null, Strategy.NATIVE, null, null, null, null, null)),
				new ContextBudget(0, "", false)));
	}

	@Test
	void estimatesThresholdAndImages() throws Exception {
		var config = CompactionSettings.DEFAULT;
		var budget = new ContextBudget(1000, "test", false);
		assertFalse(budget.triggers(799, config));
		assertTrue(budget.triggers(800, config));
		assertFalse(ContextBudget.resolve(model(OPENAI), false).triggers(100000, config));
		assertEquals(800, ContextBudget.smaller(800, 900));
		assertTrue(ContextBudget.text("漢字") > ContextBudget.text("ab"));
		assertTrue(ContextBudget.text("{}[]") > ContextBudget.text("abcd"));
		var chat = history();
		var m = chat.getMessages().get(1);
		int before = ContextBudget.estimate(model(OPENAI), chat);
		m.getImageAttachments().add(new ImageAttachment("test.png", "image/png", "YWJj", 800, 900, 3));
		assertTrue(ContextBudget.estimate(model(OPENAI), chat) > before + 500);
		assertTrue(Compaction.chunks(List.of(m), 1800, false).get(0).getContent().contains("visual content omitted"));
		assertEquals(1, Compaction.chunks(List.of(m), 1800, true).get(0).getImageAttachments().size());
		AbstractApiClient.recordContextOverflow(m, "context_length_exceeded");
		assertEquals(true, m.getMetadata("context_overflow"));
	}

	@Test
	void coldOllamaModelRefreshesAfterFirstReply() throws Exception {
		var source = model(OLLAMA);
		running = "{\"models\":[]}";
		var cold = ContextBudget.resolve(source, true);
		assertEquals(0, cold.capacity());
		assertTrue(cold.source().contains("did not list"));
		running = "{\"models\":[{\"name\":\"other\",\"model\":\"coder:latest\",\"context_length\":8192}]}";
		ContextBudget.afterResponse(source);
		assertEquals(8192, ContextBudget.resolve(source, true).capacity());
	}

	@Test
	void anthropicCompactionRespectsLowerModelOutputLimit() throws Exception {
		var model = new AiModelConnection(model(ANTHROPIC).getConn(), "coder") {
			@Override
			public ModelProfile profile() {
				return ModelDefinitions.parse("""
						{"rules":[{"provider":"ANTHROPIC","tokenLimits":{"output":8192}}]}
						""").resolve(getConn(), getModelName());
			}
		};
		response = """
				{"stop_reason":"end_turn","content":[{"type":"text","text":"Resume here"}]}
				""";
		compact(history(), model, Strategy.PORTABLE, false);
		assertEquals(8192, requests.get(0).get("max_tokens").getAsInt());
	}

	@Test
	void explicitOutputPresetsSurviveCompaction() throws Exception {
		var presets = CustomConfigurationParameters.getInstance();
		var original = presets.getMap();
		try {
			presets.setMap(Map.of("Local", Map.of("CHAT", "{\"max_completion_tokens\":12000}")));
			response = OPEN;
			compact(history(), model(OPENAI), Strategy.PORTABLE, false);
			assertEquals(12000, requests.get(0).get("max_completion_tokens").getAsInt());
			presets.setMap(Map.of("Local", Map.of("CHAT", "{\"max_tokens\":8192}")));
			response = """
					{"stop_reason":"max_tokens","content":[]}
					""";
			var error = assertThrows(IOException.class, () -> compact(history(), model(ANTHROPIC), Strategy.PORTABLE, false));
			assertTrue(error.getMessage().contains("output limit: 8192"));
			assertEquals(8192, requests.get(1).get("max_tokens").getAsInt());
		} finally {
			presets.setMap(original);
		}
	}

	@Test
	void truncatedOutputReportsProviderLimitAndUsage() {
		response = """
				{"choices":[{"finish_reason":"length","message":{"content":"discard me"}}],
				 "usage":{"prompt_tokens":743,"completion_tokens":4096,"completion_tokens_details":{"reasoning_tokens":3100}}}
				""";
		var error = assertThrows(IOException.class, () -> compact(history(), model(OPENAI), Strategy.PORTABLE, false));
		for (String text : List.of("Local/coder", "part 1 of 1", "finish_reason = length", "The provider chose the output limit.",
				"Input: 743", "Output: 4096", "Reasoning: 3100")) assertTrue(error.getMessage().contains(text), text);
		assertFalse(error.getMessage().contains("discard me"));
		response = "{\"done\":true,\"done_reason\":\"length\",\"eval_count\":512}";
		error = assertThrows(IOException.class, () -> compact(history(), model(OLLAMA), Strategy.PORTABLE, false));
		assertTrue(error.getMessage().contains("The provider chose the output limit."));
		assertTrue(error.getMessage().contains("Output: 512"));
	}

	@Test
	void failureNeverMutatesHistory() throws Exception {
		var chat = history();
		for (var bad : List.of(OPEN.replace("stop", "length"), OPEN.replace("Resume here", ""),
				OPEN.replace("Resume here", "x".repeat(5000)))) {
			response = bad;
			assertThrows(IOException.class, () -> compact(chat, model(OPENAI), Strategy.AUTO, false));
		}
		status = 503;
		assertThrows(IOException.class, () -> compact(chat, model(OPENAI), Strategy.AUTO, false));
		assertEquals("stale", chat.getMessages().get(2).getMetadata("openai_response_id"));
		assertEquals(4, chat.getMessages().size());
	}

	@Test
	void autoFallsBackButForcedNativeNeverChangesStrategies() throws Exception {
		var source = model(OPENAI_RESPONSES);
		var next = compact(history(), source, Strategy.AUTO, false);
		assertEquals("fallback", next.getMessages().get(1).getContent());
		assertEquals(2, requests.size());
		assertThrows(IOException.class, () -> compact(history(), source, Strategy.NATIVE, false));
		assertEquals(3, requests.size());
	}

	@Test
	void protectedPendingInputFailsBeforeTransfer() {
		var source = model(OLLAMA);
		var pending = new ChatMessage(USER, "too long ".repeat(2000));
		var error = assertThrows(IOException.class, () -> Compaction.run(history(), source, source,
				CompactionSettings.DEFAULT, "handoff", false, pending, s -> {}));
		assertTrue(error.getMessage().contains("pending work"));
		assertTrue(requests.isEmpty());
	}

	@Test
	void savedOverridesAndDraftStayIndependent() throws Exception {
		var chat = history();
		var source = model(OPENAI);
		var pending = new ChatMessage(USER, "pending draft");
		pending.getImageAttachments().add(new ImageAttachment("draft.png", "image/png", "YWJj", 4, 4, 3));
		var next = Compaction.run(chat, source, source, CompactionSettings.DEFAULT, "handoff", false, pending, s -> {});
		assertFalse(requests.get(0).toString().contains("pending draft"));
		assertFalse(requests.get(0).toString().contains("draft.png"));
		assertEquals(1, pending.getImageAttachments().size());
		var loaded = Compaction.copy(next);
		loaded.addMessage(pending, false);
		loaded.getMessages().get(1).setContent("Edited");
		Compaction.invalidateReplay(loaded);
		assertEquals("pending draft", loaded.getMessages().get(2).getContent());
		assertEquals("Resume here", next.getMessages().get(1).getContent());
		assertEquals(source.deployment(), loaded.getDeployment());
		assertEquals(chat.getCompactionOverrides(), loaded.getCompactionOverrides());
		assertThrows(IllegalArgumentException.class, () -> CompactionSettings.DEFAULT.overlay(
				new CompactionSettings(null, null, null, null, "missing prompt", null, null, null)).instructions(source));
	}

	@Test
	void officialCapacityStaysScopedToProviderDomain() {
		var defs = ModelDefinitions.bundled();
		assertEquals(400000, defs.resolve(OPENAI_RESPONSES, "A", "api.openai.com", "gpt-5.2").contextWindow());
		assertNull(defs.resolve(OPENAI_RESPONSES, "B", "example.org", "gpt-5.2").contextWindow());
	}

	@Test
	void archivedNativeChatCanBeDeletedWithoutBreakingContinuation() throws Exception {
		var history = new Activator() {
			private List<ChatHistoryEntry> entries = List.of();

			@Override
			public List<ChatHistoryEntry> loadChatHistory() { return entries; }

			@Override
			public void saveChatHistory(List<ChatHistoryEntry> value) { entries = List.copyOf(value); }
		};
		var source = history();
		source.setConversationId(null);
		response = "{\"output\":" + WINDOW + "}";
		var next = compact(source, model(OPENAI_RESPONSES), Strategy.AUTO, false);
		history.saveContinuation(source, next);
		assertEquals(2, history.loadChatHistory().size());
		assertNotNull(next.getSourceConversationId());
		assertEquals(source.getConversationId(), next.getSourceConversationId());
		history.saveChatHistory(history.loadChatHistory().subList(0, 1));
		var restored = Compaction.copy(history.loadChatHistory().get(0).getConversation());
		assertTrue(Compaction.prepare(restored, model(OPENAI)));
		assertEquals(source.getMessages().get(1).getContent(), restored.getMessages().get(1).getContent());
		int size = ContextBudget.estimate(model(OPENAI), restored);
		assertTrue(new ContextBudget(size - 1, "small", false).triggers(size, CompactionSettings.DEFAULT));
		assertFalse(new ContextBudget(size * 2, "large", false).triggers(size, CompactionSettings.DEFAULT));
	}

	@Test
	void manualCompactionResumesOnceWithTheHandoffAsInput() throws Exception {
		var source = model(OLLAMA);
		var manual = new CompactionRequest(source, null, false);
		var plan = manual.plan(history(), CompactionSettings.DEFAULT, false);
		assertTrue(plan.compact());
		response = "{\"done\":true,\"message\":{\"content\":\"handoff\"}}";
		var next = manual.execute(plan, s -> {});
		var sends = new java.util.concurrent.atomic.AtomicInteger();
		manual.resume(sends::incrementAndGet);
		manual.resume(sends::incrementAndGet);
		assertEquals(1, sends.get());
		var replay = ((AbstractApiClient) source.getConn().getApiClient()).chatRequest("coder", next, 123);
		var messages = replay.getAsJsonArray("messages");
		assertEquals(2, messages.size());
		assertEquals("user", messages.get(1).getAsJsonObject().get("role").getAsString());
		assertEquals("handoff", messages.get(1).getAsJsonObject().get("content").getAsString());
	}

	@Test
	void manualNativeContinuationEndsWithAUserTurn() throws Exception {
		var source = model(ANTHROPIC);
		response = """
				{"stop_reason":"compaction","content":[{"type":"compaction","signature":"signed","content":"Resume"}]}
				""";
		var manual = new CompactionRequest(source, null, false);
		var next = manual.execute(manual.plan(history(), CompactionSettings.DEFAULT, false), s -> {});
		var replay = ((AbstractApiClient) source.getConn().getApiClient()).chatRequest("coder", next, 123);
		var messages = replay.getAsJsonArray("messages");
		assertEquals(2, messages.size());
		assertEquals(JsonParser.parseString(next.getNativeWindow()), messages.get(0));
		assertEquals("user", messages.get(1).getAsJsonObject().get("role").getAsString());
	}

	@Test
	void automaticRequestsResumeOnce() throws Exception {
		var chat = history();
		var source = model(OLLAMA);
		var settings = CompactionSettings.DEFAULT.overlay(new CompactionSettings(true, 10, null, null, null, null, null, null));
		var sends = new java.util.concurrent.atomic.AtomicInteger();
		var draft = new ChatMessage(USER, "draft");
		var send = new CompactionRequest(source, draft, false);
		var skip = send.plan(chat, CompactionSettings.DEFAULT, false);
		assertFalse(skip.compact());
		assertSame(chat, send.execute(skip, s -> fail(s)));
		assertTrue(send.plan(chat, settings, false).compact());
		chat.addMessage(draft, false);
		chat.addMessage(batch("pending"), false);
		var tools = new CompactionRequest(source, null, true);
		var plan = tools.plan(chat, settings, false);
		assertTrue(plan.compact());
		response = "{\"done\":true,\"message\":{\"content\":\"handoff\"}}";
		var next = tools.execute(plan, s -> {});
		assertEquals("draft", next.getMessages().get(2).getContent());
		assertEquals("pending", next.getMessages().get(3).getFunctionCallBatch().get().getBatchId());
		tools.resume(sends::incrementAndGet);
		tools.resume(sends::incrementAndGet);
		assertEquals(1, sends.get());
		assertEquals(1, requests.size());
	}

	@Test
	void interruptStopsInFlightCall() throws Exception {
		delay = true;
		var task = new FutureTask<>(() -> compact(history(), model(OPENAI), Strategy.AUTO, false));
		var thread = new Thread(task);
		thread.start();
		assertTrue(received.await(5, TimeUnit.SECONDS));
		task.cancel(true);
		thread.join(2000);
		assertFalse(thread.isAlive());
		assertTrue(task.isCancelled());
	}
}
