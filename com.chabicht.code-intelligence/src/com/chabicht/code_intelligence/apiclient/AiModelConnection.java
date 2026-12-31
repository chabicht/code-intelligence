package com.chabicht.code_intelligence.apiclient;

import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.CompletionPrompt;
import com.chabicht.code_intelligence.model.CompletionResult;

public class AiModelConnection {
	private final AiApiConnection conn;
	private final String modelName;

	public AiModelConnection(AiApiConnection conn, String modelName) {
		this.conn = conn;
		this.modelName = modelName;
	}

	public AiApiConnection getConn() {
		return conn;
	}

	public String getModelName() {
		return modelName;
	}

	public String id() {
		return conn.getName() + "/" + modelName;
	}

	public String deployment() {
		return conn.getType() + "\n" + conn.getName() + "\n" + conn.getBaseUri() + "\n" + modelName;
	}

	public ModelProfile profile() {
		return ModelDefinitions.current().resolve(conn, modelName);
	}

	public CompletionResult complete(CompletionPrompt completionPrompt) {
		return conn.performCompletion(modelName, completionPrompt);
	}

	public void chat(ChatConversation chat, int maxResponseTokens) {
		conn.performChat(modelName, chat, maxResponseTokens);
	}

	public String caption(String content) {
		return conn.caption(modelName, content);
	}

	public void abortChat() {
		conn.abortChat();
	}

	public boolean isChatPending() {
		return conn.isChatPending();
	}
}
