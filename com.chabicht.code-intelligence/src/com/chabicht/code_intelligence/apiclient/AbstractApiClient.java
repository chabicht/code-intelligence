package com.chabicht.code_intelligence.apiclient;

import java.util.Map;
import java.util.Map.Entry;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.CustomConfigurationParameters;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.PromptType;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public abstract class AbstractApiClient {
	/** Build without streaming or appending a placeholder. Zero leaves optional output limits to presets or the provider. */
	abstract JsonObject chatRequest(String modelName, ChatConversation chat, int maxResponseTokens);


	protected final AiApiConnection apiConnection;
	protected final transient Gson gson = initGson();

	private static Gson initGson() {
		Activator activator = Activator.getDefault();
		return activator != null ? activator.createGson() : new Gson();
	}

	public AbstractApiClient(AiApiConnection apiConnection) {
		super();
		this.apiConnection = apiConnection;
	}

	protected static void recordContextOverflow(ChatMessage message, String error) {
		String lower = error.toLowerCase(java.util.Locale.ROOT);
		if (lower.contains("context_length_exceeded") || lower.contains("maximum context length")
				|| lower.contains("prompt is too long") || lower.contains("exceeds the context")
				|| lower.contains("input token count exceeds") || lower.contains("context window exceeded")) {
			message.setMetadata("context_overflow", true);
		}
	}

	protected ModelProfile modelProfile(String model) {
		return ModelDefinitions.current().resolve(apiConnection, model);
	}

	/** Apply restrictions after merging presets, request defaults and chat options. */
	protected void applyModelProfile(ModelProfile profile, JsonObject request, String container, String key) {
		if (!profile.temperature()) request.remove("temperature");
		if (!profile.topP()) request.remove("top_p");
		if (!profile.topK()) request.remove("top_k");

		JsonElement target = container == null ? request : request.get(container);
		if (target == null || !target.isJsonObject()) return;
		JsonObject object = target.getAsJsonObject();
		JsonElement value = object.get(key);
		if (value == null || !value.isJsonPrimitive()) return;
		for (ReasoningEffort effort : ReasoningEffort.values()) {
			if (value.getAsString().equals(effort.getApiValue())) {
				ReasoningEffort effective = profile.normalize(effort);
				if (effective == ReasoningEffort.DEFAULT) {
					object.remove(key);
					if (container != null && object.size() == 0) request.remove(container);
				} else {
					object.addProperty(key, effective.getApiValue());
				}
				return;
			}
		}
	}

	protected JsonObject createFromPresets(PromptType type) {
		Map<String, String> customConfig = CustomConfigurationParameters.getInstance().get(apiConnection.getName());
		if (customConfig.containsKey(type.name())) {
			return gson.fromJson(customConfig.get(type.name()), JsonObject.class);
		} else {
			return new JsonObject();
		}
	}

	protected JsonObject getOrAddJsonObject(JsonObject req, String propertyName) {
		if (req == null || propertyName == null) {
			return new JsonObject();
		}

		if (hasNonNullProperty(req, propertyName) && req.get(propertyName).isJsonObject()) {
			return req.getAsJsonObject(propertyName);
		}

		JsonObject res = new JsonObject();
		req.add(propertyName, res);
		return res;
	}

	protected void setPropertyIfNotPresent(JsonObject object, String propertyName, Number number) {
		if (!hasNonNullProperty(object, propertyName)) {
			object.addProperty(propertyName, number);
		}
	}

	protected boolean hasNonNullProperty(JsonObject object, String propertyName) {
		return object != null && propertyName != null && object.has(propertyName)
				&& !object.get(propertyName).isJsonNull();
	}

	protected void patchMissingProperties(JsonObject target, JsonObject patch) {
		for (Entry<String, JsonElement> e : patch.entrySet()) {
			if (!target.has(e.getKey())) {
				target.add(e.getKey(), e.getValue());
			} else if (target.get(e.getKey()).isJsonObject() && e.getValue().isJsonObject()) {
				patchMissingProperties(target.get(e.getKey()).getAsJsonObject(), e.getValue().getAsJsonObject());
			}
		}
	}

}
