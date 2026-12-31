package com.chabicht.code_intelligence.apiclient;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.*;

/** Opt-in smoke test. Only synthetic data is sent. */
@EnabledIfEnvironmentVariable(named = "CI47_OLLAMA_URL", matches = "https?://.+")
class OllamaCompactionLiveTest {
	@Test
	void compactEditingSession() throws Exception {
		var connection = new AiApiConnection();
		connection.setType(ApiType.OLLAMA);
		connection.setName("Synthetic compaction test");
		connection.setEnabled(true);
		connection.setBaseUri(System.getenv("CI47_OLLAMA_URL"));
		var model = new AiModelConnection(connection, System.getenv("CI47_OLLAMA_MODEL"));
		var chat = new ChatConversation();
		chat.setConversationId(UUID.randomUUID());
		chat.addOrReplaceSystemMessage("Help edit Java code.");
		chat.addMessage(new ChatMessage(Role.USER, "Fix the duplicate cache writes. Keep public APIs stable. "
				+ "Preserve the exact unresolved error code CACHE-409 and path src/cache/Store.java."), false);
		for (int i = 0; i < 60; i++) {
			var message = new ChatMessage(Role.ASSISTANT, "Reproduced CACHE-409 with worker " + i);
			var batch = new FunctionCallBatch("batch-" + i);
			batch.addCall(new FunctionCall("read-" + i, "read_file", "{\"path\":\"src/cache/Store.java\"}"));
			var result = new FunctionResult("read-" + i, "read_file");
			result.setResultJson("class Store { private Map<String, Value> map = new ConcurrentHashMap<>(); "
					+ "public Value get(String key) { if (!map.containsKey(key)) { map.put(key, factory.load(key)); } "
					+ "return map.get(key); } } // Parallel test still failing, factory invoked twice.");
			batch.setResultForCall(0, result);
			batch.setExecutionComplete(true);
			message.setFunctionCallBatch(batch);
			chat.addMessage(message, false);
		}
		chat.addMessage(new ChatMessage(Role.ASSISTANT, "I have not changed Store.get yet. Check recursive loads first."), false);
		var budget = ContextBudget.resolve(model, true);
		int before = ContextBudget.estimate(model, chat);
		System.out.println("Ollama context " + budget + ", estimate before " + before);
		var pending = new ChatMessage(Role.USER, "What should I check next?");
		var automatic = budget.triggers(Compaction.estimateWithPending(model, chat, pending), CompactionSettings.DEFAULT);
		var request = new CompactionRequest(model, automatic ? pending : null, false);
		var plan = request.plan(chat, CompactionSettings.DEFAULT, false);
		assertTrue(plan.compact());
		System.out.println("Compaction trigger: " + (automatic ? "automatic" : "manual"));
		var next = request.execute(plan, System.out::println);
		var summary = next.getMessages().get(1).getContent();
		System.out.println("Estimate after " + ContextBudget.estimate(model, next) + "\n" + summary);
		assertTrue(summary.contains("CACHE-409"));
		assertTrue(summary.contains("src/cache/Store.java"));
		assertEquals(63, chat.getMessages().size());
		assertEquals(2, next.getMessages().size());
		var resumes = new AtomicInteger();
		request.resume(resumes::incrementAndGet);
		assertEquals(automatic ? 1 : 0, resumes.get());
	}
}
