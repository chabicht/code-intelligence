package com.chabicht.code_intelligence.apiclient;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.PromptType;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Non-streaming, interruptible calls. No chat listeners, caption generation or tool dispatch. */
final class CompactionApi {
	static final String BETA = "compact-2026-09-04";
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final AiModelConnection model;
	private final ApiType type;

	CompactionApi(AiModelConnection model) {
		this.model = model;
		type = model.getConn().getType();
	}

	static final class Rejected extends IOException {
		private static final long serialVersionUID = 1L;
		final int status;

		Rejected(int status, String body) {
			super("HTTP " + status + " — " + body.substring(0, Math.min(body.length(), 400)));
			this.status = status;
		}

		boolean unsupported() {
			return status == 400 || status == 404 || status == 413 || status == 422 || status == 501;
		}
	}

	JsonObject request(String path, JsonObject body, boolean beta) throws IOException, InterruptedException {
		var conn = model.getConn();
		String base = conn.getBaseUri();
		if (base == null || base.isBlank()) base = type.getDefaultBaseUri();
		var builder = HttpRequest.newBuilder(URI.create(base.replaceFirst("/+$", "") + "/" + path))
				.timeout(body == null ? Duration.ofSeconds(5) : Duration.ofMinutes(10));
		if (body != null) builder.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString()));
		if (type == ApiType.ANTHROPIC) {
			builder.header("anthropic-version", "2023-06-01");
			if (beta) builder.header("anthropic-beta", BETA);
		}
		String key = conn.getApiKey();
		if (key != null && !key.isBlank()) {
			switch (type) {
			case ANTHROPIC -> builder.header("x-api-key", key);
			case GEMINI -> builder.header("x-goog-api-key", key);
			default -> builder.header("Authorization", "Bearer " + key);
			}
		}
		var response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() / 100 != 2) throw new Rejected(response.statusCode(), response.body());
		var json = JsonParser.parseString(response.body()).getAsJsonObject();
		if (json.has("error") && !json.get("error").isJsonNull()) throw new IOException(json.get("error").toString());
		return json;
	}

	private JsonObject build(ChatConversation chat) {
		var client = (AbstractApiClient) model.getConn().getApiClient();
		int limit = 0;
		if (type == ApiType.ANTHROPIC) {
			// Messages requires max_tokens even for native compaction.
			var preset = client.createFromPresets(PromptType.CHAT);
			limit = client.hasNonNullProperty(preset, "max_tokens")
					? preset.get("max_tokens").getAsInt()
					: ContextBudget.smaller(16384, model.profile().output());
		}
		JsonObject body = client.chatRequest(model.getModelName(), chat, limit);
		for (String key : List.of("previous_response_id", "conversation", "stream_options", "context_management",
				"compaction", "background", "stream", "prompt")) body.remove(key);
		return body;
	}

	String summarize(ChatMessage input, String part) throws IOException, InterruptedException {
		ChatConversation chat = new ChatConversation();
		chat.addMessage(input, false);
		var body = build(chat);
		for (String key : List.of("tools", "functions", "tool_choice", "function_call", "parallel_tool_calls",
				"toolConfig", "tool_config", "instructions", "system", "system_instruction", "systemInstruction",
				"response_format")) body.remove(key);
		if (type != ApiType.GEMINI) body.addProperty("stream", false);
		String path = switch (type) {
		case OPENAI, XAI -> {
			if (string(body, "max_completion_tokens").isEmpty()) body.remove("max_completion_tokens");
			if (body.has("max_completion_tokens") || string(body, "max_tokens").isEmpty()) body.remove("max_tokens");
			yield "chat/completions";
		}
		case OPENAI_RESPONSES -> "responses";
		case ANTHROPIC -> "messages";
		case GEMINI -> model.getModelName() + ":generateContent";
		case OLLAMA -> {
			body.addProperty("think", false);
			yield "api/chat";
		}
		};
		JsonObject result = request(path, body, false);
		StringBuilder text = new StringBuilder();
		switch (type) {
		case OPENAI, XAI -> {
			var choice = result.getAsJsonArray("choices").get(0).getAsJsonObject();
			if ("length".equalsIgnoreCase(string(choice, "finish_reason")))
				throw truncated(part, body, result, "finish_reason = length");
			require(choice, "finish_reason", "stop");
			text.append(string(choice.getAsJsonObject("message"), "content"));
		}
		case OLLAMA -> {
			if ("length".equalsIgnoreCase(string(result, "done_reason")))
				throw truncated(part, body, result, "done_reason = length");
			require(result, "done", "true");
			if (result.has("done_reason")) require(result, "done_reason", "stop");
			text.append(string(result.getAsJsonObject("message"), "content"));
		}
		case OPENAI_RESPONSES -> {
			if ("incomplete".equals(string(result, "status")) && result.has("incomplete_details")
					&& result.get("incomplete_details").isJsonObject()
					&& "max_output_tokens".equals(string(result.getAsJsonObject("incomplete_details"), "reason")))
				throw truncated(part, body, result, "max_output_tokens");
			require(result, "status", "completed");
			for (var item : result.getAsJsonArray("output")) {
				var obj = item.getAsJsonObject();
				if ("message".equals(string(obj, "type"))) append(text, obj, "content", "output_text");
			}
		}
		case ANTHROPIC -> {
			if ("max_tokens".equals(string(result, "stop_reason")))
				throw truncated(part, body, result, "stop_reason = max_tokens");
			require(result, "stop_reason", "end_turn");
			append(text, result, "content", "text");
		}
		case GEMINI -> {
			var candidate = result.getAsJsonArray("candidates").get(0).getAsJsonObject();
			if ("MAX_TOKENS".equals(string(candidate, "finishReason")))
				throw truncated(part, body, result, "finishReason = MAX_TOKENS");
			require(candidate, "finishReason", "STOP");
			append(text, candidate.getAsJsonObject("content"), "parts", null);
		}
		}
		String handoff = com.chabicht.code_intelligence.util.ReasoningSplitter.split(text.toString()).getMessage();
		if (handoff.isBlank()) throw new IOException("The summary was empty. Check the model and output limit.");
		return handoff.strip();
	}

	private IOException truncated(String part, JsonObject body, JsonObject result, String reason) {
		String cap = switch (type) {
		case OPENAI, XAI -> body.has("max_completion_tokens") ? string(body, "max_completion_tokens") : string(body, "max_tokens");
		case OPENAI_RESPONSES -> string(body, "max_output_tokens");
		case ANTHROPIC -> string(body, "max_tokens");
		case GEMINI -> string(body.getAsJsonObject("generationConfig"), "maxOutputTokens");
		case OLLAMA -> string(body.getAsJsonObject("options"), "num_predict");
		};
		var message = new StringBuilder(model.id()).append(" (").append(type.getName()).append(") stopped generating ")
				.append(part).append(" at a token limit (").append(reason).append("). The incomplete handoff was discarded.\n\n");
		message.append(cap.isEmpty() ? "The provider chose the output limit."
				: "Requested summary output limit: " + cap + " tokens.");
		var usage = type == ApiType.OLLAMA ? result : result.get(type == ApiType.GEMINI ? "usageMetadata" : "usage");
		if (usage != null && usage.isJsonObject()) {
			var counts = usage.getAsJsonObject();
			appendCount(message, counts, "Input", "prompt_tokens", "input_tokens", "prompt_eval_count", "promptTokenCount");
			appendCount(message, counts, "Output", "completion_tokens", "output_tokens", "eval_count", "candidatesTokenCount");
			if (counts.has("completion_tokens_details") && counts.get("completion_tokens_details").isJsonObject())
				appendCount(message, counts.getAsJsonObject("completion_tokens_details"), "Reasoning", "reasoning_tokens");
		}
		message.append("\n\nTry a compaction prompt that asks for a shorter handoff or choose another summary model. "
				+ "Check the summary model’s provider limits and CHAT preset.");
		return new IOException(message.toString());
	}

	private static void appendCount(StringBuilder message, JsonObject counts, String label, String... keys) {
		for (String key : keys) {
			String count = string(counts, key);
			if (count.matches("[0-9]+")) {
				message.append("\n").append(label).append(": ").append(count).append(" tokens.");
				return;
			}
		}
	}

	private static void append(StringBuilder text, JsonObject obj, String key, String type) {
		for (JsonElement part : obj.getAsJsonArray(key)) {
			JsonObject block = part.getAsJsonObject();
			if (type == null ? !"true".equals(string(block, "thought")) : type.equals(string(block, "type")))
				text.append(string(block, "text"));
		}
	}

	private static String string(JsonObject obj, String key) {
		return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : "";
	}

	private static void require(JsonObject obj, String key, String expected) throws IOException {
		String value = string(obj, key);
		if (!expected.equals(value)) throw new IOException("Incomplete compaction (" + key + " = " + value
				+ "). Check the context and output limits.");
	}

	record Window(String json, String display) {}

	Window compact(ChatConversation prefix) throws IOException, InterruptedException {
		var body = build(prefix);
		if (type == ApiType.OPENAI_RESPONSES) {
			JsonObject request = new JsonObject();
			for (String key : List.of("model", "input", "instructions"))
				if (body.has(key)) request.add(key, body.get(key));
			var output = request("responses/compact", request, false).getAsJsonArray("output");
			boolean found = false;
			for (var item : output) {
				var obj = item.getAsJsonObject();
				if ("compaction".equals(string(obj, "type"))) {
					if (string(obj, "encrypted_content").isBlank()) throw new IOException("Empty encrypted compaction item");
					found = true;
				}
			}
			if (!found) throw new IOException("Missing encrypted compaction item");
			return new Window(output.toString(), "Encrypted OpenAI continuation. The original context is stored locally for model switching.");
		}
		JsonObject config = new JsonObject();
		config.addProperty("type", "summarize");
		body.add("compaction", config);
		var result = request("messages", body, true);
		if ("max_tokens".equals(string(result, "stop_reason")))
			throw truncated("the native summary", body, result, "stop_reason = max_tokens");
		require(result, "stop_reason", "compaction");
		var content = result.getAsJsonArray("content");
		var block = content.get(0).getAsJsonObject();
		require(block, "type", "compaction");
		if (content.size() != 1 || string(block, "signature").isBlank() || string(block, "content").isBlank())
			throw new IOException("Missing signed compaction block");
		JsonObject assistant = new JsonObject();
		assistant.addProperty("role", "assistant");
		assistant.add("content", content);
		return new Window(assistant.toString(), string(block, "content"));
	}
}
