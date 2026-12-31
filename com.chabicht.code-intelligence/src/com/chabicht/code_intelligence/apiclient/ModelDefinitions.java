package com.chabicht.code_intelligence.apiclient;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.apiclient.AiApiConnection.ApiType;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningControlMode;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort;
import com.chabicht.codeintelligence.preferences.PreferenceConstants;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

/** Rules are parsed once and applied from lowest to highest priority. */
public final class ModelDefinitions {
	private static final TypeAdapter<JsonElement> JSON = new Gson().getAdapter(JsonElement.class);
	private static final ModelDefinitions BUNDLED = loadBundled();
	private final List<Rule> rules;
	private static String lastJson;
	private static ModelDefinitions current;

	/** Re-read the preference on lookup so long-lived clients see Apply and Restore Defaults. */
	public static synchronized ModelDefinitions current() {
		var plugin = Activator.getDefault();
		if (plugin == null) return BUNDLED;
		String json = plugin.getPreferenceStore().getString(PreferenceConstants.MODEL_DEFINITIONS);
		if (!json.equals(lastJson)) {
			try {
				current = parse(json);
			} catch (IllegalArgumentException e) {
				current = BUNDLED;
				Activator.logError("Invalid model definitions. Using bundled rules. " + e.getMessage(), e);
			}
			lastJson = json;
		}
		return current;
	}

	private ModelDefinitions(List<Rule> rules) {
		this.rules = List.copyOf(rules);
	}

	private static ModelDefinitions loadBundled() {
		try (var stream = ModelDefinitions.class.getResourceAsStream("model-definitions.json")) {
			if (stream == null) {
				throw new IllegalStateException("Missing model-definitions.json");
			}
			return new ModelDefinitions(readRules(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
		} catch (IOException e) {
			throw new IllegalStateException("Cannot load model definitions", e);
		}
	}

	public static ModelDefinitions bundled() {
		return BUNDLED;
	}

	public static ModelDefinitions parse(String json) {
		if (json.isBlank()) {
			return BUNDLED;
		}
		List<Rule> combined = new ArrayList<>(BUNDLED.rules);
		combined.addAll(readRules(json));
		return new ModelDefinitions(combined);
	}

	public ModelProfile resolve(AiApiConnection connection, String model) {
		String host = null;
		if (connection.getBaseUri() != null) {
			try {
				host = URI.create(connection.getBaseUri()).getHost();
			} catch (IllegalArgumentException ignored) {
				// An unfinished connection has no usable endpoint selector.
			}
		}
		return resolve(connection.getType(), connection.getName(), host, model);
	}

	public ModelProfile resolve(ApiType api, String name, String host, String model) {
		Values result = new Values();
		for (Rule rule : rules) {
			if (rule.matches(api, name, host, model)) {
				result.merge(rule.values);
			}
		}
		return result.profile();
	}

	private record Rule(ApiType provider, String connection, String domain, String id, Pattern pattern, Values values) {
		// Stable sort preserves file order. A connection outweighs all other selectors.
		int priority() {
			return (connection == null ? 0 : 8) + (id != null ? 4 : pattern != null ? 2 : 0) + (domain == null ? 0 : 1);
		}

		boolean matches(ApiType api, String name, String host, String model) {
			return provider == api && (connection == null || connection.equals(name))
					&& (id == null || id.equals(model))
					&& (pattern == null || model != null && pattern.matcher(model).matches())
					&& (domain == null || host != null && (host.equalsIgnoreCase(domain)
							|| host.toLowerCase(Locale.ROOT).endsWith("." + domain)));
		}
	}

	// Null means inherit. Only the result of merging all matching rules escapes the registry.
	private static final class Values {
		ReasoningControlMode mode;
		List<ReasoningEffort> efforts;
		Boolean temperature, topP, topK, autoLimit, strict;
		Integer contextWindow, input, output;
		CompactionSettings compaction = CompactionSettings.EMPTY;

		void merge(Values patch) {
			compaction = compaction.overlay(patch.compaction);
			if (patch.mode != null) mode = patch.mode;
			if (patch.efforts != null) efforts = patch.efforts;
			if (patch.temperature != null) temperature = patch.temperature;
			if (patch.topP != null) topP = patch.topP;
			if (patch.topK != null) topK = patch.topK;
			if (patch.autoLimit != null) autoLimit = patch.autoLimit;
			if (patch.strict != null) strict = patch.strict;
			if (patch.contextWindow != null) contextWindow = patch.contextWindow;
			if (patch.input != null) input = patch.input;
			if (patch.output != null) output = patch.output;
		}

		ModelProfile profile() {
			if (mode != ReasoningControlMode.EFFORT && mode != ReasoningControlMode.OLLAMA_EFFORT) {
				efforts = List.of();
			}
			return new ModelProfile(mode == null ? ReasoningControlMode.NONE : mode, efforts,
					!Boolean.FALSE.equals(temperature), !Boolean.FALSE.equals(topP), !Boolean.FALSE.equals(topK),
					!Boolean.FALSE.equals(autoLimit), !Boolean.FALSE.equals(strict), contextWindow, input, output, compaction);
		}
	}

	private static List<Rule> readRules(String json) {
		try (var reader = new JsonReader(new StringReader(json))) {
			JsonObject root = object(JSON.read(reader), "root", "rules");
			if (reader.peek() != JsonToken.END_DOCUMENT || !root.has("rules") || !root.get("rules").isJsonArray()) {
				throw invalid("rules", "expected an array of rules");
			}
			List<Rule> result = new ArrayList<>();
			for (JsonElement item : root.getAsJsonArray("rules")) {
				result.add(readRule(item, "rules[" + result.size() + "]"));
			}
			result.sort(Comparator.comparingInt(Rule::priority));
			return result;
		} catch (IOException | JsonParseException e) {
			throw new IllegalArgumentException("Invalid JSON — " + e.getMessage(), e);
		}
	}

	private static Rule readRule(JsonElement item, String path) {
		JsonObject rule = object(item, path, "provider", "connection", "model", "modelPattern", "endpointDomain",
				"reasoning", "sampling", "compatibility", "tokenLimits", "compaction");
		ApiType api = choice(ApiType.class, string(rule.get("provider"), path + ".provider"), path + ".provider");
		String connection = optional(rule, "connection", path);
		String domain = optional(rule, "endpointDomain", path);
		if (domain != null) {
			if (!domain.matches("[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*")) {
				throw invalid(path + ".endpointDomain", "expected a host name");
			}
			domain = domain.toLowerCase(Locale.ROOT);
		}
		String id = optional(rule, "model", path);
		Pattern pattern = null;
		if (rule.has("modelPattern")) {
			if (id != null) throw invalid(path + ".modelPattern", "choose either model or modelPattern");
			try {
				pattern = Pattern.compile(optional(rule, "modelPattern", path));
			} catch (PatternSyntaxException e) {
				throw invalid(path + ".modelPattern", e.getDescription());
			}
		}
		Values values = new Values();
		if (rule.has("reasoning")) {
			readReasoning(rule.get("reasoning"), path + ".reasoning", api, values);
		}
		if (rule.has("sampling")) {
			String key = path + ".sampling";
			if (api != ApiType.ANTHROPIC && api != ApiType.OPENAI && api != ApiType.OPENAI_RESPONSES) {
				throw invalid(key, "unsupported provider");
			}
			JsonObject sampling = object(rule.get("sampling"), key, "temperature", "topP", "topK");
			values.temperature = bool(sampling, "temperature", key);
			values.topP = bool(sampling, "topP", key);
			values.topK = bool(sampling, "topK", key);
		}
		if (rule.has("compatibility")) {
			String key = path + ".compatibility";
			if (api != ApiType.OPENAI) throw invalid(key, "requires OPENAI");
			JsonObject compat = object(rule.get("compatibility"), key, "outputTokenParameter", "emitStrictToolFlag");
			values.strict = bool(compat, "emitStrictToolFlag", key);
			if (compat.has("outputTokenParameter")) {
				values.autoLimit = switch (optional(compat, "outputTokenParameter", key)) {
				case "DEFAULT" -> true;
				case "OMIT" -> false;
				default -> throw invalid(key + ".outputTokenParameter", "expected DEFAULT or OMIT");
				};
			}
		}
		if (rule.has("tokenLimits")) {
			String key = path + ".tokenLimits";
			JsonObject limits = object(rule.get("tokenLimits"), key, "contextWindow", "input", "output");
			values.contextWindow = limit(limits, "contextWindow", key);
			values.input = limit(limits, "input", key);
			values.output = limit(limits, "output", key);
		}
		if (rule.has("compaction")) {
			String key = path + ".compaction";
			JsonObject c = object(rule.get("compaction"), key, "automatic", "thresholdPercent", "strategy",
					"model", "prompt", "keepRecentTurns", "nativeSupported", "images");
			String strategy = optional(c, "strategy", key);
			try {
				values.compaction = new CompactionSettings(bool(c, "automatic", key), limit(c, "thresholdPercent", key),
						strategy == null ? null : choice(CompactionSettings.Strategy.class, strategy, key + ".strategy"),
						optional(c, "model", key), optional(c, "prompt", key),
						limit(c, "keepRecentTurns", key), bool(c, "nativeSupported", key), bool(c, "images", key));
			} catch (IllegalArgumentException e) {
				throw invalid(key, e.getMessage());
			}
		}
		return new Rule(api, connection, domain, id, pattern, values);
	}

	private static void readReasoning(JsonElement element, String path, ApiType api, Values values) {
		JsonObject reasoning = object(element, path, "mode", "efforts");
		Set<ReasoningControlMode> modes = switch (api) {
		case OPENAI, OPENAI_RESPONSES -> Set.of(ReasoningControlMode.EFFORT);
		case ANTHROPIC -> Set.of(ReasoningControlMode.EFFORT, ReasoningControlMode.TOKEN_BUDGET);
		case OLLAMA -> Set.of(ReasoningControlMode.OLLAMA_EFFORT);
		case GEMINI -> Set.of(ReasoningControlMode.TOKEN_BUDGET);
		case XAI -> Set.of(ReasoningControlMode.NONE);
		};
		if (reasoning.has("mode")) {
			values.mode = choice(ReasoningControlMode.class, optional(reasoning, "mode", path), path + ".mode");
			if (!modes.contains(values.mode)) throw invalid(path + ".mode", "expected " + modes);
		}
		if ((api == ApiType.GEMINI || api == ApiType.XAI || values.mode == ReasoningControlMode.TOKEN_BUDGET)
				&& reasoning.has("efforts")) {
			throw invalid(path, "efforts require an effort control");
		}
		if (reasoning.has("efforts")) {
			String key = path + ".efforts";
			JsonElement list = reasoning.get("efforts");
			if (!list.isJsonArray()) throw invalid(key, "expected an array");
			values.efforts = new ArrayList<>(List.of(ReasoningEffort.DEFAULT));
			for (JsonElement entry : list.getAsJsonArray()) {
				var effort = effort(string(entry, key), key);
				checkSupported(api, effort, key);
				if (values.efforts.contains(effort)) throw invalid(key, "duplicate effort");
				values.efforts.add(effort);
			}
		}
	}

	private static void checkSupported(ApiType api, ReasoningEffort effort, String path) {
		if (api == ApiType.OLLAMA && !Set.of(ReasoningEffort.NONE, ReasoningEffort.LOW, ReasoningEffort.MEDIUM,
				ReasoningEffort.HIGH).contains(effort)) {
			throw invalid(path, "Ollama supports none, low, medium and high");
		}
	}

	private static ReasoningEffort effort(String value, String path) {
		for (var effort : ReasoningEffort.values()) {
			if (value.equals(effort.getApiValue())) return effort;
		}
		throw invalid(path, "unknown effort " + value);
	}

	private static <E extends Enum<E>> E choice(Class<E> type, String value, String path) {
		try {
			return Enum.valueOf(type, value);
		} catch (IllegalArgumentException e) {
			throw invalid(path, "expected one of " + List.of(type.getEnumConstants()));
		}
	}

	private static JsonObject object(JsonElement value, String path, String... allowed) {
		if (!value.isJsonObject()) throw invalid(path, "expected an object");
		JsonObject object = value.getAsJsonObject();
		for (String key : object.keySet()) {
			if (!List.of(allowed).contains(key)) throw invalid(path + "." + key, "unknown field");
		}
		return object;
	}

	private static String optional(JsonObject obj, String key, String path) {
		return obj.has(key) ? string(obj.get(key), path + "." + key) : null;
	}

	private static String string(JsonElement value, String path) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
				|| value.getAsString().isBlank()) throw invalid(path, "expected a nonempty string");
		return value.getAsString();
	}

	private static Boolean bool(JsonObject obj, String key, String path) {
		JsonElement value = obj.get(key);
		if (value == null) return null;
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw invalid(path + "." + key, "expected true or false");
		}
		return value.getAsBoolean();
	}

	private static Integer limit(JsonObject obj, String key, String path) {
		JsonElement value = obj.get(key);
		if (value == null) return null;
		if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
			try {
				int number = Integer.parseInt(value.getAsString());
				if (number > 0 || number == 0 && key.equals("keepRecentTurns")) return number;
			} catch (NumberFormatException ignored) {
				// Report the field below.
			}
		}
		throw invalid(path + "." + key, "expected a positive integer up to 2147483647");
	}

	private static IllegalArgumentException invalid(String path, String message) {
		return new IllegalArgumentException(path + " — " + message);
	}
}
