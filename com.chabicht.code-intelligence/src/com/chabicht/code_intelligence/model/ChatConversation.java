package com.chabicht.code_intelligence.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.commons.lang3.StringUtils;

import com.chabicht.code_intelligence.apiclient.CompactionSettings;

/**
 * A conversation with a chat model, displayed in the chat view.
 */
public class ChatConversation {
	/**
	 * Role a chat message can have.
	 */
	public static enum Role {
		SYSTEM, USER, ASSISTANT, TOOL_SUMMARY;
	}

	public static enum RangeType {
		LINE("line", "l"), OFFSET("offset", "o");

		private String name;
		private String shorthand;

		private RangeType(String name, String shorthand) {
			this.name = name;
			this.shorthand = shorthand;
		}

		public String getName() {
			return name;
		}

		public String getShorthand() {
			return shorthand;
		}
	}

	public static enum ChatOption {
		REASONING_ENABLED, REASONING_BUDGET_TOKENS, REASONING_EFFORT, TOOLS_ENABLED, TOOL_PROFILE;
	}

	/**
	 * Context information added to a message.
	 */
	public static class MessageContext {
		private final UUID uuid;
		private final String fileName;
		private final RangeType rangeType;
		private final int start;
		private final int end;
		private final String instructionsBefore;
		private final String content;
		private final String instructionsAfter;

		public MessageContext(String fileName, int startLine, int endLine, String content) {
			this(fileName, RangeType.LINE, startLine, endLine, content);
		}

		public MessageContext(String fileName, RangeType rangeType, int start, int end, String content) {
			this(UUID.randomUUID(), fileName, rangeType, start, end, "", content, "");
		}

		public MessageContext(UUID uuid, String fileName, RangeType rangeType, int start, int end,
				String instructionsBefore, String content, String instructionsAfter) {
			this.uuid = uuid;
			this.fileName = fileName;
			this.rangeType = rangeType;
			this.start = start;
			this.end = end;
			this.instructionsBefore = instructionsBefore;
			this.content = content;
			this.instructionsAfter = instructionsAfter;
		}

		public boolean isDuplicate(MessageContext other) {
			if (other != null && StringUtils.equals(this.getFileName(), other.getFileName())
					&& this.getRangeType().equals(other.getRangeType()) && this.getStart() == other.getStart()
					&& this.getEnd() == other.getEnd()) {
				return true;
			}
			return false;
		}

		public UUID getUuid() {
			return uuid;
		}

		public String getFileName() {
			return fileName;
		}

		public RangeType getRangeType() {
			return rangeType;
		}

		public int getStart() {
			return start;
		}

		public int getEnd() {
			return end;
		}

		public String getContent() {
			return content;
		}

		public String getLabel() {
			return this.fileName + ":" + getShortRangeDescription();
		}

		public String getDescriptor(boolean prefixLineNumbers) {
			StringBuilder sb = new StringBuilder().append(this.getFileName()).append(" ")
					.append(this.getRangeDescription());
			if (prefixLineNumbers) {
				sb.append(" (CAUTION! Each line is prefixed with the line number"
						+ " followed by a colon and a space. These are added for your convenience."
						+ " Make sure to remove them before you cite code for the user or call tools.)");
			}
			return sb.append("\n").toString();
		}

		public String compile() {
			return compile(true);
		}

		public String compile(boolean prefixLineNumbers) {
			StringBuilder sb = new StringBuilder();
			if (StringUtils.isNotBlank(instructionsBefore)) {
				sb.append(instructionsBefore);
			}
			sb.append("```").append(getDescriptor(prefixLineNumbers))
					.append(prefixLineNumbers ? getPrefixedContent() : getContent()).append("\n```\n");
			if (StringUtils.isNotBlank(instructionsAfter)) {
				sb.append(instructionsAfter);
			}
			return sb.toString();
		}

		private String getPrefixedContent() {
			if (this.content == null) {
				return "";
			}

			String[] lines = this.content.split("\\r?\\n", -1);

			// Determine the width for line number padding based on the 'end' line number.
			// 'this.end' is the last line number of the context.
			// Line numbers are expected to be 1-based and positive.
			int maxLineNumberForFormatting = this.end;
			int maxLineNumberLength = String.valueOf(maxLineNumberForFormatting).length();
			if (maxLineNumberLength <= 0) { // Should not happen with positive line numbers
				maxLineNumberLength = 1;
			}

			java.util.List<String> prefixedLines = new java.util.ArrayList<>();
			for (int i = 0; i < lines.length; i++) {
				// Calculate the current line number
				int currentLineNumber = this.start + i;

				// Format the line number prefix (e.g., " 9: ", " 10: ", "100: ")
				String prefix = String.format("%" + maxLineNumberLength + "d: ", currentLineNumber);

				prefixedLines.add(prefix + lines[i]);
			}

			return String.join("\n", prefixedLines);
		}

		public String getRangeDescription() {
			return rangeType.getName() + " " + start + " to " + end;
		}

		public String getShortRangeDescription() {
			return rangeType.getShorthand() + start + "-" + end;
		}

		@Override
		public String toString() {
			return "MessageContext [fileName=" + fileName + ", startLine=" + start + ", endLine=" + end
					+ ", content:\n  ===\n" + content + "\n  ===\n";
		}
	}

	public static class ImageAttachment {
		public static final String MEDIA_TYPE_PNG = "image/png";
		public static final String MEDIA_TYPE_JPEG = "image/jpeg";

		private final UUID uuid;
		private final String displayName;
		private final String mediaType;
		private final String base64Data;
		private final int width;
		private final int height;
		private final long byteSize;

		public ImageAttachment(String displayName, String mediaType, String base64Data, int width, int height,
				long byteSize) {
			this(UUID.randomUUID(), displayName, mediaType, base64Data, width, height, byteSize);
		}

		public ImageAttachment(UUID uuid, String displayName, String mediaType, String base64Data, int width, int height,
				long byteSize) {
			if (uuid == null) {
				throw new IllegalArgumentException("Image attachment UUID must not be null.");
			}
			if (StringUtils.isBlank(displayName)) {
				throw new IllegalArgumentException("Image attachment display name must not be blank.");
			}
			if (!MEDIA_TYPE_PNG.equals(mediaType) && !MEDIA_TYPE_JPEG.equals(mediaType)) {
				throw new IllegalArgumentException("Only PNG and JPEG images are supported.");
			}
			if (StringUtils.isBlank(base64Data)) {
				throw new IllegalArgumentException("Image attachment data must not be blank.");
			}
			if (width < 0 || height < 0) {
				throw new IllegalArgumentException("Image dimensions must not be negative.");
			}
			if (byteSize < 0) {
				throw new IllegalArgumentException("Image byte size must not be negative.");
			}
			this.uuid = uuid;
			this.displayName = displayName;
			this.mediaType = mediaType;
			this.base64Data = base64Data;
			this.width = width;
			this.height = height;
			this.byteSize = byteSize;
		}

		public UUID getUuid() {
			return uuid;
		}

		public String getDisplayName() {
			return displayName;
		}

		public String getMediaType() {
			return mediaType;
		}

		public String getBase64Data() {
			return base64Data;
		}

		public int getWidth() {
			return width;
		}

		public int getHeight() {
			return height;
		}

		public long getByteSize() {
			return byteSize;
		}

		public String getDataUrl() {
			return "data:" + mediaType + ";base64," + base64Data;
		}
	}

	/**
	 * Message in a Chat.
	 */
	public static class ChatMessage {
		private final UUID id;
		private final Role role;
		private String content;
		private final List<MessageContext> context = new ArrayList<>();
		private List<ImageAttachment> imageAttachments = new ArrayList<>();
		private final List<UUID> summarizedToolCallIds = new ArrayList<>();

		private Optional<FunctionCallBatch> functionCallBatch = Optional.empty();

		// Fields for thinking/reasoning content
		private String thinkingContent;
		private boolean isThinkingComplete;
		private Map<String, Object> metadata = new HashMap<>();

		protected ChatMessage() {
			id = UUID.randomUUID();
			role = Role.USER;
		}

		public ChatMessage(Role role, String content) {
			id = UUID.randomUUID();
			this.role = role;
			this.content = content;
		}

		public UUID getId() {
			return id;
		}

		public String getContent() {
			return content;
		}

		public void setContent(String content) {
			this.content = content;
		}

		public Role getRole() {
			return role;
		}

		public List<MessageContext> getContext() {
			return context;
		}

		public List<ImageAttachment> getImageAttachments() {
			if (imageAttachments == null) {
				imageAttachments = new ArrayList<>();
			}
			return imageAttachments;
		}

		public List<UUID> getSummarizedToolCallIds() {
			return summarizedToolCallIds;
		}

		public List<FunctionCallBatch.FunctionCallItem> getCallableFunctionItems() {
			List<FunctionCallBatch.FunctionCallItem> callableItems = new ArrayList<>();

			if (getFunctionCallBatch().isPresent()) {
				for (FunctionCallBatch.FunctionCallItem item : getFunctionCallBatch().get().getItems()) {
					if (item != null && item.getCall() != null) {
						callableItems.add(item);
					}
				}
			}
			return callableItems;
		}

		public boolean hasFunctionCalls() {
			return !getCallableFunctionItems().isEmpty();
		}

		public String getToolCallDetailsAsMarkdown() {
			return getToolCallDetailsAsMarkdown(2, ToolCallDetail.DETAILED);
		}

		/**
		 * Renders the tool calls of this message as markdown.
		 *
		 * @param headingLevel heading level for the "Tool Call" headings; parameters and
		 *                     results are rendered one level deeper
		 * @param detail       how much of each call to render
		 */
		public String getToolCallDetailsAsMarkdown(int headingLevel, ToolCallDetail detail) {
			if (detail == ToolCallDetail.OFF) {
				return "";
			}

			List<FunctionCallBatch.FunctionCallItem> callableItems = getCallableFunctionItems();
			if (callableItems.isEmpty()) {
				return "";
			}

			int subHeadingLevel = headingLevel + 1;
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < callableItems.size(); i++) {
				FunctionCallBatch.FunctionCallItem item = callableItems.get(i);
				FunctionCall call = item.getCall();
				FunctionResult result = item.getResult();

				sb.append("\n\n> ").append(headingPrefix(headingLevel)).append("🛠️ Tool Call");
				if (callableItems.size() > 1) {
					sb.append(" ").append(i + 1).append("/").append(callableItems.size());
				}
				sb.append(" ").append(call.getFunctionName()).append("\n");
				sb.append(call.getParamsAsMarkdown(subHeadingLevel, detail));

				if (result != null) {
					sb.append(result.getResultsAsMarkdown(subHeadingLevel, detail));
				}
			}
			return sb.toString();
		}

		public Optional<FunctionCallBatch> getFunctionCallBatch() {
			return functionCallBatch;
		}

		public void setFunctionCallBatch(Optional<FunctionCallBatch> functionCallBatch) {
			this.functionCallBatch = (functionCallBatch != null) ? functionCallBatch : Optional.empty();
		}

		public void setFunctionCallBatch(FunctionCallBatch functionCallBatch) {
			this.functionCallBatch = Optional.ofNullable(functionCallBatch);
		}

		/**
		 * Gets the thinking/reasoning content of this message.
		 * 
		 * <p>
		 * This field is used only for reasoning content that is sent "out of band" via
		 * the API. This is the case for e.g. the Anthropic API, where the original
		 * thinking content must be reconstructed for subsequent calls.
		 * 
		 * @return the thinking content
		 */
		public String getThinkingContent() {
			return thinkingContent;
		}

		/**
		 * Sets the thinking/reasoning content of this message.
		 * 
		 * <p>
		 * This field is used only for reasoning content that is sent "out of band" via
		 * the API. This is the case for e.g. the Anthropic API, where the original
		 * thinking content must be reconstructed for subsequent calls.
		 * 
		 * @param thinkingContent the thinking content to set
		 */
		public void setThinkingContent(String thinkingContent) {
			this.thinkingContent = thinkingContent;
		}

		/**
		 * Checks if the thinking process is complete.
		 * 
		 * <p>
		 * This field is used only for reasoning content that is sent "out of band" via
		 * the API. This is the case for e.g. the Anthropic API, where the original
		 * thinking content must be reconstructed for subsequent calls.
		 * 
		 * @return true if thinking is complete, false otherwise
		 */
		public boolean isThinkingComplete() {
			return isThinkingComplete;
		}

		/**
		 * Sets whether the thinking process is complete.
		 * 
		 * <p>
		 * This field is used only for reasoning content that is sent "out of band" via
		 * the API. This is the case for e.g. the Anthropic API, where the original
		 * thinking content must be reconstructed for subsequent calls.
		 * 
		 * @param isThinkingComplete true if thinking is complete, false otherwise
		 */
		public void setThinkingComplete(boolean isThinkingComplete) {
			this.isThinkingComplete = isThinkingComplete;
		}

		/**
		 * Gets the metadata map for this message. This can be used to store
		 * API-specific properties that need to be preserved across calls.
		 * 
		 * <p>
		 * Examples include signature fields, cache control, or other provider-specific
		 * data that must be echoed back in subsequent requests.
		 * 
		 * @return the metadata map
		 */
		public Map<String, Object> getMetadata() {
			return metadata;
		}

		/**
		 * Sets a metadata property for this message.
		 * 
		 * <p>
		 * This field is used to store API-specific data that needs to be preserved and
		 * sent back in subsequent calls.
		 * 
		 * @param key   the metadata key
		 * @param value the metadata value
		 */
		public void setMetadata(String key, Object value) {
			this.metadata.put(key, value);
		}

		/**
		 * Gets a specific metadata property.
		 * 
		 * @param key the metadata key
		 * @return the metadata value, or null if not present
		 */
		public Object getMetadata(String key) {
			return this.metadata.get(key);
		}

		@Override
		public String toString() {
			StringBuilder sb = new StringBuilder("ChatMessage {").append("\n");
			sb.append("  id=").append(id);
			sb.append(", role=").append(role).append("\n");
			sb.append("  content:\n  ===\n").append(content).append("\n  ===\n");
			if (StringUtils.isNotBlank(thinkingContent)) {
				sb.append("  thinkingContent:\n  ===\n").append(thinkingContent).append("\n  ===\n");
				sb.append("  isThinkingComplete=").append(isThinkingComplete).append("\n");
				if (!metadata.isEmpty()) {
					sb.append("  metadata=").append(toDiagnosticMetadata()).append("\n");
				}
			}
			if (context != null && !context.isEmpty()) {
				sb.append("  context=").append(context).append("\n");
			} else {
				sb.append(", context=[]");
			}
			sb.append(" }");
			if (functionCallBatch.isPresent()) {
				FunctionCallBatch batch = functionCallBatch.get();
				sb.append(",\n  functionCallBatch={batchId=").append(batch.getBatchId());
				sb.append(", items=").append(batch.getItems().size());
				sb.append(", executionComplete=").append(batch.isExecutionComplete());
				if (StringUtils.isNotBlank(batch.getThoughtSignature())) {
					sb.append(", thoughtSignature=").append(batch.getThoughtSignature());
				}
				sb.append("}");
			}
			sb.append("\n");
			return sb.toString();
		}

		private Map<String, Object> toDiagnosticMetadata() {
			Map<String, Object> diagnosticMetadata = new LinkedHashMap<>();
			for (Map.Entry<String, Object> entry : metadata.entrySet()) {
				if (entry.getKey() != null && entry.getKey().startsWith("openai_response_replay")) {
					diagnosticMetadata.put(entry.getKey(), "<omitted>");
				} else {
					diagnosticMetadata.put(entry.getKey(), entry.getValue());
				}
			}
			return diagnosticMetadata;
		}
	}

	public static class FunctionCall {
		private final String id; // Generated by API
		private final String functionName;
		private final String argsJson;
		private Map<String, FunctionParamValue> prettyParams;

		public FunctionCall(String id, String functionName, String functionArgsJson) {
			this.id = id;
			this.functionName = functionName;
			this.argsJson = functionArgsJson;
			this.prettyParams = new LinkedHashMap<>(); // LinkedHashMap to preserve order
		}

		public String getId() {
			return id;
		}

		public String getFunctionName() {
			return functionName;
		}

		public String getArgsJson() {
			return argsJson;
		}

		public Map<String, FunctionParamValue> getPrettyParams() {
			return prettyParams;
		}

		public void setPrettyParams(Map<String, FunctionParamValue> prettyParams) {
			this.prettyParams = prettyParams;
		}

		public void addPrettyParam(String name, String value, boolean isMarkdown) {
			prettyParams.put(name, new FunctionParamValue(value, isMarkdown));
		}

		public String getParamsAsMarkdown() {
			return getParamsAsMarkdown(3, ToolCallDetail.DETAILED);
		}

		public String getParamsAsMarkdown(int headingLevel, ToolCallDetail detail) {
			if (getPrettyParams().isEmpty()) {
				return "";
			}
			StringBuilder sb = new StringBuilder("> ").append(headingPrefix(headingLevel)).append("Parameters\n");
			for (Map.Entry<String, FunctionParamValue> entry : getPrettyParams().entrySet()) {
				appendValue(sb, entry.getKey(), entry.getValue(), detail);
			}
			return sb.toString();
		}

		@Override
		public String toString() {
			return "FunctionCall [id=" + id + ", functionName=" + functionName + ", argsJson=" + argsJson + "]";
		}
	}

	public static class FunctionResult {
		private final String id;
		private final String functionName;
		private String resultJson;
		private Map<String, FunctionParamValue> prettyResults;

		public FunctionResult(String id, String functionName) {
			this.id = id;
			this.functionName = functionName;
			this.prettyResults = new LinkedHashMap<>();
		}

		public String getId() {
			return id;
		}

		public String getFunctionName() {
			return functionName;
		}

		public String getResultJson() {
			return resultJson;
		}

		public void setResultJson(String resultJson) {
			this.resultJson = resultJson;
		}

		public Map<String, FunctionParamValue> getPrettyResults() {
			return prettyResults;
		}

		public void setPrettyResults(Map<String, FunctionParamValue> prettyResults) {
			this.prettyResults = prettyResults;
		}

		public void addPrettyResult(String name, String value, boolean isMarkdown) {
			prettyResults.put(name, new FunctionParamValue(value, isMarkdown));
		}

		public String getResultsAsMarkdown() {
			return getResultsAsMarkdown(3, ToolCallDetail.DETAILED);
		}

		public String getResultsAsMarkdown(int headingLevel, ToolCallDetail detail) {
			if (getPrettyResults().isEmpty()) {
				return "";
			}
			StringBuilder sb = new StringBuilder("> ").append(headingPrefix(headingLevel)).append("Results\n");
			for (Map.Entry<String, FunctionParamValue> entry : getPrettyResults().entrySet()) {
				appendValue(sb, entry.getKey(), entry.getValue(), detail);
			}
			return sb.toString();
		}
	}

	public static class FunctionCallBatch {
		public static class FunctionCallItem {
			private FunctionCall call;
			private FunctionResult result;

			public FunctionCallItem() {
			}

			public FunctionCallItem(FunctionCall call, FunctionResult result) {
				this.call = call;
				this.result = result;
			}

			public FunctionCall getCall() {
				return call;
			}

			public void setCall(FunctionCall call) {
				this.call = call;
			}

			public FunctionResult getResult() {
				return result;
			}

			public void setResult(FunctionResult result) {
				this.result = result;
			}
		}

		private String batchId;
		private List<FunctionCallItem> items = new ArrayList<>();
		private String thoughtSignature;
		private boolean executionComplete;

		public FunctionCallBatch() {
			this(UUID.randomUUID().toString());
		}

		public FunctionCallBatch(String batchId) {
			this.batchId = StringUtils.isNotBlank(batchId) ? batchId : UUID.randomUUID().toString();
		}

		public String getBatchId() {
			return batchId;
		}

		public void setBatchId(String batchId) {
			this.batchId = StringUtils.isNotBlank(batchId) ? batchId : UUID.randomUUID().toString();
		}

		public List<FunctionCallItem> getItems() {
			if (items == null) {
				items = new ArrayList<>();
			}
			return items;
		}

		public void setItems(List<FunctionCallItem> items) {
			this.items = (items != null) ? new ArrayList<>(items) : new ArrayList<>();
		}

		// Compatibility helper while migrating old call sites.
		public List<FunctionCall> getCalls() {
			List<FunctionCall> calls = new ArrayList<>();
			for (FunctionCallItem item : getItems()) {
				if (item != null && item.getCall() != null) {
					calls.add(item.getCall());
				}
			}
			return calls;
		}

		// Compatibility helper while migrating old call sites.
		public void setCalls(List<FunctionCall> calls) {
			List<FunctionCall> safeCalls = (calls != null) ? calls : new ArrayList<>();
			List<FunctionResult> existingResults = getResults();
			getItems().clear();
			for (int i = 0; i < safeCalls.size(); i++) {
				FunctionResult existingResult = i < existingResults.size() ? existingResults.get(i) : null;
				getItems().add(new FunctionCallItem(safeCalls.get(i), existingResult));
			}
		}

		// Compatibility helper while migrating old call sites.
		public void setResults(List<FunctionResult> results) {
			List<FunctionResult> safeResults = (results != null) ? results : new ArrayList<>();
			List<FunctionCallItem> safeItems = getItems();
			for (int i = 0; i < safeItems.size(); i++) {
				FunctionCallItem item = safeItems.get(i);
				if (item == null) {
					item = new FunctionCallItem();
					safeItems.set(i, item);
				}
				item.setResult(i < safeResults.size() ? safeResults.get(i) : null);
			}
			for (int i = safeItems.size(); i < safeResults.size(); i++) {
				safeItems.add(new FunctionCallItem(null, safeResults.get(i)));
			}
		}

		// Compatibility helper while migrating old call sites.
		public List<FunctionResult> getResults() {
			List<FunctionResult> results = new ArrayList<>();
			for (FunctionCallItem item : getItems()) {
				if (item != null && item.getResult() != null) {
					results.add(item.getResult());
				}
			}
			return results;
		}

		public String getThoughtSignature() {
			return thoughtSignature;
		}

		public void setThoughtSignature(String thoughtSignature) {
			this.thoughtSignature = thoughtSignature;
		}

		public boolean isExecutionComplete() {
			return executionComplete;
		}

		public void setExecutionComplete(boolean executionComplete) {
			this.executionComplete = executionComplete;
		}

		public void addCall(FunctionCall call) {
			if (call != null) {
				getItems().add(new FunctionCallItem(call, null));
			}
		}

		public void addResult(FunctionResult result) {
			if (result == null) {
				return;
			}
			for (FunctionCallItem item : getItems()) {
				if (item != null && item.getResult() == null) {
					item.setResult(result);
					return;
				}
			}
			getItems().add(new FunctionCallItem(null, result));
		}

		public void setResultForCall(int callIndex, FunctionResult result) {
			if (callIndex < 0 || result == null || callIndex >= getItems().size()) {
				return;
			}
			FunctionCallItem item = getItems().get(callIndex);
			if (item == null) {
				item = new FunctionCallItem();
				getItems().set(callIndex, item);
			}
			item.setResult(result);
		}
	}

	public static class FunctionParamValue {
		private final String value;
		private final boolean isMarkdown;

		public FunctionParamValue(String value, boolean isMarkdown) {
			this.value = value;
			this.isMarkdown = isMarkdown;
		}

		public String getValue() {
			return value;
		}

		public boolean isMarkdown() {
			return isMarkdown;
		}

		public void appendMarkdown(StringBuilder sb, String key) {
			String value = this.getValue();
			String contentIndent = "  "; // Indentation for content lines under the key, relative to the key's base
											// indent.

			sb.append(">  **").append(key).append(":** ");

			if (this.isMarkdown()) {
				boolean isAlreadyCodeBlock = value.trim().startsWith("```") && value.trim().endsWith("```");
				sb.append("\n"); // Markdown content always starts on a new line after "key: "
				if (isAlreadyCodeBlock) {
					// Value is already a complete ```code block```
					// Indent each line of the existing code block
					for (String line : value.split("\\r?\\n")) {
						sb.append("> ").append(contentIndent).append(line).append("\n");
					}
				} else {
					// Value is markdown, but not a pre-formatted code block. Wrap it.
					for (String line : value.split("\\r?\\n")) {
						sb.append(contentIndent).append("> ").append(line).append("\n");
					}
				}
			} else {
				// Not originally markdown
				boolean isShort = value.length() < 120 && !value.contains("\n");
				boolean isNumeric = false;
				try {
					Double.parseDouble(value);
					isNumeric = true;
				} catch (NumberFormatException e) {
					// Not a number
				}

				if (isNumeric || isShort) {
					// Simple, single-line value, append directly after "key: "
					sb.append(value).append("  \n");
				} else {
					// Longer, non-markdown text, format as blockquote on new lines
					sb.append("\n"); // Start blockquote on a new line after "key: "
					for (String line : value.split("\\r?\\n")) {
						sb.append("> ").append(contentIndent).append("> ").append(line).append("\n");
					}
				}
			}
		}

		/**
		 * Appends a compact form of this value: short single-line values are kept
		 * verbatim, bulky ones are replaced by a placeholder stating what was omitted.
		 */
		public void appendBriefMarkdown(StringBuilder sb, String key) {
			String value = StringUtils.defaultString(this.getValue());

			sb.append(">   **").append(key).append(":** ");

			if (isShortValue(value)) {
				sb.append(value).append("  \n");
			} else {
				int lines = value.split("\\r?\\n").length;
				sb.append("_(omitted, ").append(lines).append(lines == 1 ? " line)_" : " lines)_").append("  \n");
			}
		}

		private static boolean isShortValue(String value) {
			return value.length() < 120 && !value.contains("\n");
		}
	}

	/** e.g. {@code "### "} for level 3. */
	private static String headingPrefix(int level) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < Math.max(1, level); i++) {
			sb.append("#");
		}
		return sb.append(" ").toString();
	}

	private static void appendValue(StringBuilder sb, String key, FunctionParamValue value, ToolCallDetail detail) {
		if (detail == ToolCallDetail.BRIEF) {
			value.appendBriefMarkdown(sb, key);
		} else {
			value.appendMarkdown(sb, key);
		}
	}

	private UUID conversationId;
	private Map<String, CompactionSettings> compactionOverrides = new HashMap<>();
	private UUID sourceConversationId;
	private UUID handoffId;
	private String deployment;
	private String nativeWindow;
	private List<ChatMessage> originalPrefix;

	public Map<String, CompactionSettings> getCompactionOverrides() {
		return compactionOverrides;
	}

	public UUID getSourceConversationId() { return sourceConversationId; }
	public void setSourceConversationId(UUID id) { sourceConversationId = id; }
	public boolean isHandoff(ChatMessage message) { return message.getId().equals(handoffId); }
	public void setHandoff(ChatMessage message) { handoffId = message == null ? null : message.getId(); }
	public String getDeployment() { return deployment; }
	public void setDeployment(String value) { deployment = value; }
	public String getNativeWindow() { return nativeWindow; }
	public List<ChatMessage> getOriginalPrefix() { return originalPrefix; }
	public void setNativeWindow(String json, List<ChatMessage> prefix) {
		nativeWindow = json;
		originalPrefix = prefix;
	}

	private String caption;
	private final List<ChatMessage> messages = new ArrayList<>();
	private final Map<ChatOption, Object> options = new HashMap<>();

	// --- Notification mechanism added below ---

	/**
	 * Listener interface for conversation updates.
	 */
	public interface ChatListener {
		/**
		 * Called when a chat message is added.
		 *
		 * @param message  the updated message.
		 * @param updating true if the message is still being updated (streamed).
		 */
		void onMessageAdded(ChatMessage message, boolean updating);

		/**
		 * Called when a chat message is updated.
		 *
		 * @param message the updated message.
		 */
		void onMessageUpdated(ChatMessage message);

		/**
		 * Called when the model requests a function call. This happens when the model's
		 * response includes a function call instruction instead of or in addition to
		 * regular text content.
		 * 
		 * @param message The function details are in message.functionCallBatch, with
		 *                message.functionCall remaining as a temporary compatibility
		 *                shim.
		 */
		void onFunctionCall(ChatMessage message);

		/**
		 * Called when an async chat response finished updating the message.
		 *
		 * @param message the message that finished updating.
		 */
		void onChatResponseFinished(ChatMessage message);
	}

	private final transient List<ChatListener> listeners = new CopyOnWriteArrayList<>();

	/**
	 * Adds a listener to receive conversation updates.
	 *
	 * @param listener the listener to add.
	 */
	public void addListener(ChatListener listener) {
		listeners.add(listener);
	}

	/**
	 * Removes a previously added listener.
	 *
	 * @param listener the listener to remove.
	 */
	public void removeListener(ChatListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Adds a new message to the conversation and notifies listeners.
	 *
	 * @param message the message to add.
	 */
	public void addMessage(ChatMessage message, boolean updating) {
		messages.add(message);
		notifyMessageAdded(message, updating);
	}

	/**
	 * Adds or updates the system prompt message if the prompt is different from the
	 * message content already present.
	 * 
	 * @param prompt The new system prompt.
	 * @return TRUE if the prompt was updated.
	 */
	public boolean addOrReplaceSystemMessage(String prompt) {
		boolean addMessage = false;
		boolean changed = false;
		if (!messages.isEmpty()) {
			ChatMessage first = messages.get(0);
			if (Role.SYSTEM.equals(first.getRole())) {
				if (!StringUtils.equals(prompt, first.getContent())) {
					first.setContent(prompt);
					changed = true;
				}
			} else {
				addMessage = true;
			}
		} else {
			addMessage = true;
		}

		if (addMessage) {
			ChatMessage message = new ChatMessage(Role.SYSTEM, prompt);
			messages.add(0, message);
			changed = true;
		}

		return changed;
	}

	public boolean removeSystemMessage() {
		if (messages.isEmpty()) {
			return false;
		}

		ChatMessage first = messages.get(0);
		if (Role.SYSTEM.equals(first.getRole())) {
			messages.remove(first);
			return true;
		}

		return false;
	}

	/**
	 * Notifies listeners that an existing message has been updated.
	 *
	 * @param message the message that was updated.
	 */
	public void notifyMessageUpdated(ChatMessage message) {
		for (ChatListener listener : listeners) {
			if (listener != null) {
				listener.onMessageUpdated(message);
			}
		}
	}

	public void notifyChatResponseFinished(ChatMessage message) {
		for (ChatListener listener : listeners) {
			if (listener != null) {
				listener.onChatResponseFinished(message);
			}
		}
	}

	public void notifyMessageAdded(ChatMessage message, boolean updating) {
		for (ChatListener listener : listeners) {
			if (listener != null) {
				listener.onMessageAdded(message, updating);
			}
		}
	}

	public void notifyFunctionCalled(ChatMessage message) {
		for (ChatListener listener : listeners) {
			if (listener != null) {
				listener.onFunctionCall(message);
			}
		}
	}

	/**
	 * Returns the list of messages in the conversation.
	 *
	 * @return the messages.
	 */
	public List<ChatMessage> getMessages() {
		return messages;
	}

	public Map<ChatOption, Object> getOptions() {
		return options;
	}

	public UUID getConversationId() {
		return conversationId;
	}

	public void setConversationId(UUID conversationId) {
		this.conversationId = conversationId;
	}

	public String getCaption() {
		return caption;
	}

	public void setCaption(String caption) {
		this.caption = caption;
	}

	@Override
	public String toString() {
		return "ChatConversation [\n" + messages + "\n]";
	}
}
