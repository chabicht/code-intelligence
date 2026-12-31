package com.chabicht.code_intelligence.chat;

import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.REASONING_BUDGET_TOKENS;
import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.REASONING_EFFORT;
import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.REASONING_ENABLED;
import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.TOOLS_ENABLED;
import static com.chabicht.code_intelligence.model.ChatConversation.ChatOption.TOOL_PROFILE;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.apache.commons.beanutils.BeanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.StringEscapeUtils;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.eclipse.core.databinding.observable.list.IListChangeListener;
import org.eclipse.core.databinding.observable.list.ListDiffEntry;
import org.eclipse.core.databinding.observable.list.WritableList;
import org.eclipse.jdt.core.ToolFactory;
import org.eclipse.jdt.core.formatter.CodeFormatter;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.LocalResourceManager;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.TextViewer;
import org.eclipse.jface.text.TextViewerUndoManager;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.browser.ProgressListener;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.FileTransfer;
import org.eclipse.swt.dnd.ImageTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FormAttachment;
import org.eclipse.swt.layout.FormData;
import org.eclipse.swt.layout.FormLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Sash;
import org.eclipse.text.edits.MalformedTreeException;
import org.eclipse.text.edits.TextEdit;
import org.eclipse.text.undo.DocumentUndoManagerRegistry;
import org.eclipse.text.undo.IDocumentUndoManager;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.Tuple;
import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.Compaction;
import com.chabicht.code_intelligence.apiclient.CompactionRequest;
import com.chabicht.code_intelligence.apiclient.ContextBudget;
import com.chabicht.codeintelligence.preferences.CompactionDialog;
import com.chabicht.code_intelligence.apiclient.AiModelConnection;
import com.chabicht.code_intelligence.apiclient.ConnectionFactory;
import com.chabicht.code_intelligence.chat.tools.FunctionCallSession;
import com.chabicht.code_intelligence.chat.tools.FunctionCallSession.BatchExecutionReport;
import com.chabicht.code_intelligence.chat.tools.FunctionCallSession.ChangeApplicationResult;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatListener;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.FunctionCall;
import com.chabicht.code_intelligence.model.ChatConversation.FunctionCallBatch;
import com.chabicht.code_intelligence.model.ChatConversation.FunctionCallBatch.FunctionCallItem;
import com.chabicht.code_intelligence.model.ChatConversation.FunctionParamValue;
import com.chabicht.code_intelligence.model.ChatConversation.FunctionResult;
import com.chabicht.code_intelligence.model.ChatConversation.ImageAttachment;
import com.chabicht.code_intelligence.model.ChatConversation.MessageContext;
import com.chabicht.code_intelligence.model.ChatConversation.RangeType;
import com.chabicht.code_intelligence.model.ChatConversation.Role;
import com.chabicht.code_intelligence.model.ChatHistoryEntry;
import com.chabicht.code_intelligence.model.PromptTemplate;
import com.chabicht.code_intelligence.model.PromptType;
import com.chabicht.code_intelligence.model.ToolCallDetail;
import com.chabicht.code_intelligence.util.Log;
import com.chabicht.code_intelligence.util.MarkdownUtil;
import com.chabicht.code_intelligence.util.ReasoningSplitter;
import com.chabicht.code_intelligence.util.ReasoningSplitter.MessageContentWithReasoning;
import com.chabicht.code_intelligence.util.ModelUtil;
import com.chabicht.code_intelligence.util.ThemeUtil;
import com.chabicht.codeintelligence.preferences.PreferenceConstants;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

public class ChatView extends ViewPart {
	private static final int MIN_UPPER_HEIGHT = 210;
	private static final int MIN_LOWER_HEIGHT = 158;
	private static final int BUTTON_SIZE = 40;
	private static final int ATTACHMENT_COMP_HEIGHT = 30;
	private static final long MESSAGE_UPDATE_THROTTLE_MS = 150L;
	private static final DateTimeFormatter PASTED_IMAGE_NAME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	private static final WritableList<MessageContext> externallyAddedContext = new WritableList<>();
	private static final WritableList<ImageAttachment> externallyAddedImages = new WritableList<>();

	private final ExecutorService executorService = Executors.newSingleThreadExecutor();

	private final ChatSettings settings = new ChatSettings();
	private final ScheduledExecutorService messageRenderExecutor = Executors.newSingleThreadScheduledExecutor();
	private final Map<UUID, Long> messageCallbackGenerations = new ConcurrentHashMap<>();
	private final AtomicLong chatSessionGeneration = new AtomicLong();
	private final ImageAttachmentFactory imageAttachmentFactory = new ImageAttachmentFactory();
	private volatile boolean disposed;

	LocalResourceManager resources = new LocalResourceManager(JFaceResources.getResources());

	private ChatComponent chat;

	private TextViewer tvUserInput;
	private IDocument userInput;

	private Font buttonSymbolFont;
	private Font smallButtonSymbolFont;
	private Image paperclipImage;
	private Image broomImage;
	private Image scrollImage;
	private Image copyImage;
	private Image imageAttachmentImage;
	private String paperclipBase64;

	private ChatConversation conversation;

	private Parser markdownParser = MarkdownUtil.createParser();
	private HtmlRenderer markdownRenderer = MarkdownUtil.createRenderer();

	private Button btnSend;
	private AiModelConnection connection;

	private Composite cmpAttachments;
	private Button btnSettings;
	private Button btnHistory;

	private FunctionCallSession functionCallSession = new FunctionCallSession();

	private interface RenderAwareChatListener extends ChatListener {
		CompletableFuture<Void> queueMessageRender(ChatMessage message, boolean forceImmediate);

		void clearMessageRenderQueue();
	}

	private RenderAwareChatListener chatListener = new RenderAwareChatListener() {
		private final MessageRenderQueue<MessageRenderSnapshot> messageRenderQueue = new MessageRenderQueue<>(
				MESSAGE_UPDATE_THROTTLE_MS, messageRenderExecutor, this::messageContentToHtml,
				this::postRenderedMessageUpdate, Activator::logError);

		@Override
		public CompletableFuture<Void> queueMessageRender(ChatMessage message, boolean forceImmediate) {
			return queueMessageUpdate(message, forceImmediate);
		}

		@Override
		public void clearMessageRenderQueue() {
			messageRenderQueue.clear();
		}

		@Override
		public void onMessageUpdated(ChatMessage message) {
			if (!isCurrentMessageCallback(message)) {
				return;
			}
			queueMessageUpdate(message, false);
		}

		@Override
		public void onMessageAdded(ChatMessage message, boolean updating) {
			if (updating && Role.ASSISTANT.equals(message.getRole())) {
				messageCallbackGenerations.put(message.getId(), chatSessionGeneration.get());
			}
			MessageRenderSnapshot snapshot = createMessageRenderSnapshot(message, true);
			String label = conversation.isHandoff(message) ? "<strong>Continuation handoff</strong><br>" : "";
			String initialHtml = label + buildInitialMessageHtml(snapshot);
			var owner = conversation;
			Display display = Display.getDefault();
			if (display == null || display.isDisposed()) {
				return;
			}
			display.asyncExec(() -> {
				if (chat == null || chat.isDisposed()) {
					return;
				}
				if (owner != conversation) return;
				chat.addMessage(snapshot.getId(), snapshot.getRole().name().toLowerCase(), initialHtml, updating);
			});
		}

		@Override
		public void onFunctionCall(ChatMessage message) {
			if (!isCurrentMessageCallback(message)) {
				return;
			}
			if (message.getFunctionCallBatch().isEmpty()) {
				return;
			}

			message.setMetadata("tool_execution_state", "queued");
			functionCallSession.enqueueBatch(message);
			logDebugBatchQueuedInView(message);
			queueMessageUpdate(message, true);
		}

		private String getReexecuteIconBase64() {
			// Material Design "replay" icon, fill #333333
			return "PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIGhlaWdodD0iMjRweCIgdmlld0JveD0iMCAwIDI0IDI0IiB3aWR0aD0iMjRweCIgZmlsbD0iIzMzMzMzMyI+PHBhdGggZD0iTTAgMGgyNHYyNEgweiIgZmlsbD0ibm9uZSIvPjxwYXRoIGQ9Ik0xMiA1VjFMNyA2bDUgNVY3YzMuMzEgMCA2IDIuNjkgNiA2cy0yLjY5IDYtNiA2LTYtMi42OS02LTZINGMwIDQuNDIgMy41OCA4IDggOHM4LTMuNTggOC04LTMuNTgtOC04LTh6Ii8+PC9zdmc+";
		}

		private String getAttachmentIconHtml() {
			String dataUrl = "data:image/png;base64," + paperclipBase64;
			return String.format("<img src=\"%s\" style=\"width: 15px; height: 25px;\"/>", dataUrl);
		}

		private String getImageAttachmentIconHtml() {
			String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"18\" height=\"18\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"#333333\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect x=\"3\" y=\"3\" width=\"18\" height=\"18\" rx=\"2\"/><circle cx=\"8.5\" cy=\"8.5\" r=\"1.5\"/><path d=\"M21 15l-5-5L5 21\"/></svg>";
			String dataUrl = "data:image/svg+xml;base64,"
					+ Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
			return String.format("<img src=\"%s\" style=\"width: 18px; height: 18px;\"/>", dataUrl);
		}

		private String buildInitialMessageHtml(MessageRenderSnapshot message) {
			String combinedHtml = messageContentToHtml(message) + "\n" + attachmentsToHtml(message.getAttachments());

			if (Role.SYSTEM.equals(message.getRole())) {
				combinedHtml = "<details><summary>System Prompt</summary>" + combinedHtml + "</details>";
			}

			return combinedHtml;
		}

		private String attachmentsToHtml(List<AttachmentRenderSnapshot> attachments) {
			if (attachments.isEmpty()) {
				return "";
			}

			StringBuilder attachmentHtml = new StringBuilder();
			for (AttachmentRenderSnapshot attachment : attachments) {
				String attachmentIcon = attachment.getKind() == AttachmentKind.IMAGE ? getImageAttachmentIconHtml()
						: getAttachmentIconHtml();
				attachmentHtml.append(String.format(
						"<span id=\"%s\" class=\"attachment-container\">"
								+ "<span class=\"attachment-icon\">%s</span>"
								+ "<span class=\"tooltip\">%s</span>" + "</span>",
						attachment.getElementId(), attachmentIcon, StringEscapeUtils.escapeHtml4(attachment.getLabel())));
			}
			return attachmentHtml.toString();
		}

		private String messageContentToHtml(MessageRenderSnapshot message) {
			if (message.getRole() == Role.TOOL_SUMMARY) { // Add this new block
				return toolSummaryToHtml(message);
			}
			MessageContentWithReasoning thoughtsAndMessage = splitThoughtsFromMessage(message);


			String thinkHtml = "";
			if (StringUtils.isNotBlank(thoughtsAndMessage.getThoughts())) {
				thinkHtml = String.format("<details%s><summary>%s</summary><blockquote>%s</blockquote></details>",
						thoughtsAndMessage.isEndOfReasoningReached() ? "" : " open",
						thoughtsAndMessage.isEndOfReasoningReached() ? "Thoughts" : "Thinking...",
						markdownRenderer.render(markdownParser.parse(thoughtsAndMessage.getThoughts())));
			}

			String functionCallHtml = messageToolUseToHtml(message);

			String messageHtml = markdownRenderer.render(markdownParser.parse(thoughtsAndMessage.getMessage()));
			String combinedHtml = thinkHtml + messageHtml + functionCallHtml;
			return combinedHtml;
		}

		private String messageToolUseToHtml(MessageRenderSnapshot message) {
			if (message.getFunctionCallBatch().isEmpty()) {
				return "";
			}

			FunctionCallBatch batch = message.getFunctionCallBatch().get();
			List<FunctionCallItem> callableItems = batch.getItems().stream()
					.filter(item -> item != null && item.getCall() != null).collect(Collectors.toList());
			if (callableItems.isEmpty()) {
				return "";
			}

			StringBuilder batchHtml = new StringBuilder();
			for (int i = 0; i < callableItems.size(); i++) {
				FunctionCallItem item = callableItems.get(i);
				FunctionCall call = item.getCall();
				FunctionResult result = item.getResult();
				boolean hasFunctionResult = result != null;
				if (!hasFunctionResult) {
					result = new FunctionResult(call.getId(), call.getFunctionName());
				}

				String summaryLabel = String.format("Function call %d/%d: %s", i + 1, callableItems.size(),
						call.getFunctionName());
				batchHtml.append(renderFunctionCallHtml(message, call, result, hasFunctionResult, summaryLabel, false));
			}
			batchHtml.append(renderBatchReexecuteActionHtml(message));
			return batchHtml.toString();
		}

		private String renderFunctionCallHtml(MessageRenderSnapshot message, FunctionCall call, FunctionResult result,
				boolean hasFunctionResult, String summaryLabel, boolean includeReexecuteAction) {
			StringBuilder paramsTable = new StringBuilder("<div class=\"function-params-container\">");
			paramsTable.append("<div class=\"params-header\">Parameters</div>");
			for (Map.Entry<String, FunctionParamValue> entry : call.getPrettyParams().entrySet()) {
				String paramName = entry.getKey();
				FunctionParamValue paramValue = entry.getValue();
				String displayValue;
				if (paramValue.isMarkdown()) {
					displayValue = markdownRenderer
							.render(markdownParser.parse("```\n" + paramValue.getValue() + "\n```"));
				} else {
					displayValue = StringEscapeUtils.escapeHtml4(paramValue.getValue());
				}
				paramsTable.append(
						String.format("<div class=\"param-name\">%s</div><div class=\"param-value\">%s</div>",
								StringEscapeUtils.escapeHtml4(paramName), displayValue));
			}
			paramsTable.append("</div>");

			StringBuilder resultTable = new StringBuilder();
			resultTable.append("<div class=\"function-results-container\">");
			resultTable.append("<div class=\"results-header\">Results</div>");
			if (!result.getPrettyResults().isEmpty()) {
				for (Map.Entry<String, FunctionParamValue> entry : result.getPrettyResults().entrySet()) {
					String resultName = entry.getKey();
					FunctionParamValue resultValue = entry.getValue();
					String displayValue;
					if (resultValue.isMarkdown()) {
						displayValue = markdownRenderer.render(markdownParser.parse(resultValue.getValue()));
					} else {
						displayValue = StringEscapeUtils.escapeHtml4(resultValue.getValue());
					}
					resultTable.append(
							String.format("<div class=\"result-name\">%s</div><div class=\"result-value\">%s</div>",
									StringEscapeUtils.escapeHtml4(resultName), displayValue));
				}
			} else if (!hasFunctionResult) {
				resultTable
						.append("<div class=\"result-name\">status</div><div class=\"result-value\">Queued</div>");
			} else {
				resultTable
						.append("<div class=\"result-name\">status</div><div class=\"result-value\">Completed</div>");
			}
			resultTable.append("</div>");

			String rawArgsJson = "";
			if (StringUtils.isNotBlank(call.getArgsJson())) {
				rawArgsJson = markdownRenderer
						.render(markdownParser.parse("```json\n" + prettyPrintJson(call.getArgsJson()) + "\n```"));
			}
			String rawResultJson = "";
			if (StringUtils.isNotBlank(result.getResultJson())) {
				rawResultJson = markdownRenderer
						.render(markdownParser.parse("```json\n" + prettyPrintJson(result.getResultJson()) + "\n```"));
			}

			String rawJsonSection = "";
			if (StringUtils.isNotBlank(rawArgsJson) || StringUtils.isNotBlank(rawResultJson)) {
				rawJsonSection = "<details><summary>Raw JSON</summary>";
				if (StringUtils.isNotBlank(rawArgsJson)) {
					rawJsonSection += "<blockquote><p>Args:</p>" + rawArgsJson + "</blockquote>";
				}
				if (StringUtils.isNotBlank(rawResultJson)) {
					rawJsonSection += "<blockquote><p>Result:</p>" + rawResultJson + "</blockquote>";
				}
				rawJsonSection += "</details>";
			}

			String actionsHtml = "";
			if (includeReexecuteAction) {
				actionsHtml = renderToolActionHtml(message, "Re-execute Function Call", "Re-execute", "Re-execute");
			}

			return String.format("<details class=\"function-call-details\"><summary>%s</summary>"
					+ "<blockquote>%s%s%s%s</blockquote></details>", StringEscapeUtils.escapeHtml4(summaryLabel),
					paramsTable.toString(), resultTable.toString(), rawJsonSection, actionsHtml);
		}

		private String renderBatchReexecuteActionHtml(MessageRenderSnapshot message) {
			int callableItemCount = 0;
			if (message != null && message.getFunctionCallBatch().isPresent()) {
				callableItemCount = (int) message.getFunctionCallBatch().get().getItems().stream()
						.filter(item -> item != null && item.getCall() != null).count();
			}
			String label = callableItemCount > 1 ? "Re-execute Batch" : "Re-execute";
			String title = callableItemCount > 1 ? "Re-execute all tool calls in this message"
					: "Re-execute Function Call";
			return renderToolActionHtml(message, title, label, label);
		}

		private String renderToolActionHtml(MessageRenderSnapshot message, String title, String alt, String label) {
			boolean disabled = isChatFlowBusy();
			String effectiveTitle = disabled ? "Tool execution is currently busy" : title;
			String disabledAttribute = disabled ? " disabled" : "";
			String actionButtonHtml = String.format(
					"<button class=\"tool-action-button\" title=\"%s\" onclick=\"reexecuteFunctionCallJs('%s', this)\"%s>"
							+ "<img src=\"data:image/svg+xml;base64,%s\" alt=\"%s\" style=\"width:16px; height:16px; vertical-align: middle;\"> %s"
							+ "</button>",
					StringEscapeUtils.escapeHtml4(effectiveTitle), message.getId(), disabledAttribute, getReexecuteIconBase64(),
					StringEscapeUtils.escapeHtml4(alt), StringEscapeUtils.escapeHtml4(label));
			return "<div class=\"tool-actions\">" + actionButtonHtml + "</div>";
		}

		private String toolSummaryToHtml(MessageRenderSnapshot message) {
			String contentHtml = markdownRenderer.render(markdownParser.parse(message.getContent()));

			// Create a "Re-execute All" button
			String actions = renderToolActionHtml(message, "Re-execute all previous tool calls", "Re-execute All",
					"Re-execute All");

			return String.format("<div class=\"tool-summary\">%s%s</div>", contentHtml, actions);
		}

		private CompletableFuture<Void> queueMessageUpdate(ChatMessage message, boolean forceImmediate) {
			return queueMessageUpdate(createMessageRenderSnapshot(message, false), forceImmediate);
		}

		private CompletableFuture<Void> queueMessageUpdate(MessageRenderSnapshot snapshot, boolean forceImmediate) {
			return messageRenderQueue.queue(snapshot.getId(), snapshot, forceImmediate);
		}

		private CompletableFuture<Void> postRenderedMessageUpdate(UUID messageId, String messageHtml) {
			CompletableFuture<Void> applied = new CompletableFuture<>();
			Display display = Display.getDefault();
			if (display == null || display.isDisposed()) {
				applied.complete(null);
				return applied;
			}
			display.asyncExec(() -> {
				try {
					if (chat == null || chat.isDisposed() || !chat.isMessageKnown(messageId)) {
						applied.complete(null);
						return;
					}
					chat.updateMessage(messageId, messageHtml);
				} catch (RuntimeException e) {
					Activator.logError("Error updating rendered chat message " + messageId, e);
				} finally {
					applied.complete(null);
				}
			});
			return applied;
		}

		private MessageRenderSnapshot createMessageRenderSnapshot(ChatMessage message, boolean includeAttachments) {
			List<AttachmentRenderSnapshot> attachments = new ArrayList<>();
			if (includeAttachments) {
				for (MessageContext context : message.getContext()) {
					attachments.add(AttachmentRenderSnapshot.forContext(context));
				}
				for (ImageAttachment image : message.getImageAttachments()) {
					attachments.add(AttachmentRenderSnapshot.forImage(image));
				}
			}

			return new MessageRenderSnapshot(message.getId(), message.getRole(), StringUtils.defaultString(message.getContent()),
					message.getThinkingContent(), message.isThinkingComplete(),
					copyFunctionCallBatch(message.getFunctionCallBatch()), attachments);
		}

		private Optional<FunctionCallBatch> copyFunctionCallBatch(Optional<FunctionCallBatch> functionCallBatch) {
			if (functionCallBatch == null || functionCallBatch.isEmpty()) {
				return Optional.empty();
			}

			FunctionCallBatch originalBatch = functionCallBatch.get();
			FunctionCallBatch copiedBatch = new FunctionCallBatch(originalBatch.getBatchId());
			copiedBatch.setThoughtSignature(originalBatch.getThoughtSignature());
			copiedBatch.setExecutionComplete(originalBatch.isExecutionComplete());

			List<FunctionCallItem> copiedItems = new ArrayList<>();
			for (FunctionCallItem item : originalBatch.getItems()) {
				if (item == null) {
					copiedItems.add(null);
					continue;
				}
				copiedItems.add(new FunctionCallItem(copyFunctionCall(item.getCall()), copyFunctionResult(item.getResult())));
			}
			copiedBatch.setItems(copiedItems);
			return Optional.of(copiedBatch);
		}

		private FunctionCall copyFunctionCall(FunctionCall functionCall) {
			if (functionCall == null) {
				return null;
			}

			FunctionCall copiedCall = new FunctionCall(functionCall.getId(), functionCall.getFunctionName(),
					functionCall.getArgsJson());
			copiedCall.setPrettyParams(copyFunctionParamValues(functionCall.getPrettyParams()));
			return copiedCall;
		}

		private FunctionResult copyFunctionResult(FunctionResult functionResult) {
			if (functionResult == null) {
				return null;
			}

			FunctionResult copiedResult = new FunctionResult(functionResult.getId(), functionResult.getFunctionName());
			copiedResult.setResultJson(functionResult.getResultJson());
			copiedResult.setPrettyResults(copyFunctionParamValues(functionResult.getPrettyResults()));
			return copiedResult;
		}

		private Map<String, FunctionParamValue> copyFunctionParamValues(Map<String, FunctionParamValue> values) {
			Map<String, FunctionParamValue> copiedValues = new LinkedHashMap<>();
			if (values == null) {
				return copiedValues;
			}

			for (Map.Entry<String, FunctionParamValue> entry : values.entrySet()) {
				FunctionParamValue value = entry.getValue();
				copiedValues.put(entry.getKey(),
						value == null ? null : new FunctionParamValue(value.getValue(), value.isMarkdown()));
			}
			return copiedValues;
		}

		@Override
		public void onChatResponseFinished(ChatMessage message) {
			if (!isCurrentMessageCallback(message)) {
				return;
			}

			final long generation = chatSessionGeneration.get();
			final ChatConversation callbackConversation = conversation;
			final FunctionCallSession callbackSession = functionCallSession;
			final AiModelConnection callbackConnection = connection;
			if (callbackConnection != null) ContextBudget.afterResponse(callbackConnection);

			queueMessageUpdate(message, true)
					.thenCompose(ignored -> {
						if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
							return CompletableFuture.completedFuture(null);
						}
						return callbackSession.executePendingBatchesSequentiallyInBackground();
					})
					.thenAccept(batchReport -> {
						if (batchReport == null || !isCurrentChatSession(generation, callbackConversation, callbackSession)) {
							return;
						}

						if (batchReport.isCanceled()) {
							runOnUiThread(() -> {
								if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
									return;
								}
								callbackSession.clearPendingChanges();
								chat.markMessageFinished(message.getId());
								btnSend.setText("\u25B6");
								if (connection == callbackConnection) {
									connection = null;
								}
								addConversationToHistory();
							});
							return;
						}

						boolean hasExecutedToolCalls = batchReport.getCallsExecuted() > 0;
						logDebugBatchExecutionReport(batchReport);

						List<CompletableFuture<Void>> toolResultFlushes = new ArrayList<>();
						for (ChatMessage updatedMessage : batchReport.getUpdatedMessages()) {
							updatedMessage.setMetadata("tool_execution_state", "completed");
							toolResultFlushes.add(queueMessageUpdate(updatedMessage, true));
						}

						CompletableFuture.allOf(toolResultFlushes.toArray(new CompletableFuture[toolResultFlushes.size()]))
								.thenRun(() -> runOnUiThread(() -> {
									if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
										return;
									}

									if (!hasExecutedToolCalls) {
										chat.markMessageFinished(message.getId());
										boolean overflow = Boolean.TRUE.equals(message.getMetadata("context_overflow"));
										if (overflow || StringUtils.isBlank(message.getContent())) {
											String reason = overflow ? "The provider reported a context overflow."
													: "The provider returned no text. Check the provider logs and context size.";
											if (MessageDialog.openQuestion(getSite().getShell(), "Compact and retry?",
													reason + "\nCompact the conversation and retry this request?")) {
												callbackConversation.getMessages().remove(message);
												displayContinuation(callbackConversation);
												beginRequest(null, true, true);
												return;
											}
										}
										btnSend.setText("\u25B6");

										if (connection == callbackConnection) {
											connection = null;
										}

										if (isDebugPromptLoggingEnabled()) {
											Activator.logInfo(callbackConversation.toString());
										}

										applyPendingChanges(callbackSession, callbackConversation);

										addConversationToHistory();
									} else {
										boolean applyChangesImmediately = FunctionCallSession.isYoloModeEnabled()
												|| !Activator.getDefault().getPreferenceStore().getBoolean(
														PreferenceConstants.CHAT_TOOLS_APPLY_DEFERRED_ENABLED);
										if (applyChangesImmediately && callbackSession.hasPendingChanges()) {
											List<UUID> changedMessageIds = new ArrayList<>(
													callbackSession.getMessagesWithPendingChanges());
											ChangeApplicationResult res = callbackSession.applyPendingChanges();
											if (res != ChangeApplicationResult.SUCCESS) {
												// Tell the model (and the transcript) that the changes it
												// prepared did not make it to disk after all.
												CompletableFuture<Void> corrections = correctChangeResults(
														callbackSession, callbackConversation, changedMessageIds, res);
												if (res == ChangeApplicationResult.CANCEL) {
													// The user deliberately declined: stop the run.
													corrections.thenRun(() -> runOnUiThread(() -> abortChat()));
													return;
												}
												corrections.thenRun(() -> runOnUiThread(() -> {
													if (!isCurrentChatSession(generation, callbackConversation,
															callbackSession)) {
														return;
													}
													chat.markMessageFinished(message.getId());
													logDebugContinuationRequestBuilt(batchReport);
													sendFunctionResult(callbackConversation, callbackConnection);
												}));
												return;
											}
										}
										chat.markMessageFinished(message.getId());
										logDebugContinuationRequestBuilt(batchReport);
										sendFunctionResult(callbackConversation, callbackConnection);
									}
								}))
								.exceptionally(t -> {
									Activator.logError("Final tool-result render flush failed", t);
									runOnUiThread(() -> {
										if (isCurrentChatSession(generation, callbackConversation, callbackSession)) {
											chat.markMessageFinished(message.getId());
											btnSend.setText("\u25B6");
											if (connection == callbackConnection) {
												connection = null;
											}
										}
									});
									return null;
								});
					})
					.exceptionally(t -> {
						Activator.logError("Tool execution failed", t);
						runOnUiThread(() -> {
							if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
								return;
							}
							abortChat();
							chat.markMessageFinished(message.getId());
						});
						return null;
					});
		}
	};

	private enum AttachmentKind {
		CONTEXT, IMAGE
	}

	private static final class AttachmentRenderSnapshot {
		private final String elementId;
		private final String label;
		private final AttachmentKind kind;

		private AttachmentRenderSnapshot(String elementId, String label, AttachmentKind kind) {
			this.elementId = elementId;
			this.label = label;
			this.kind = kind;
		}

		private static AttachmentRenderSnapshot forContext(MessageContext context) {
			return new AttachmentRenderSnapshot("attachment:" + context.getUuid(), context.getLabel(),
					AttachmentKind.CONTEXT);
		}

		private static AttachmentRenderSnapshot forImage(ImageAttachment image) {
			String label = image.getDisplayName() + " (" + image.getWidth() + "x" + image.getHeight() + ")";
			return new AttachmentRenderSnapshot("image:" + image.getUuid(), label, AttachmentKind.IMAGE);
		}

		public String getElementId() {
			return elementId;
		}

		public String getLabel() {
			return label;
		}

		public AttachmentKind getKind() {
			return kind;
		}
	}

	private static final class MessageRenderSnapshot {
		private final UUID id;
		private final Role role;
		private final String content;
		private final String thinkingContent;
		private final boolean isThinkingComplete;
		private final Optional<FunctionCallBatch> functionCallBatch;
		private final List<AttachmentRenderSnapshot> attachments;

		private MessageRenderSnapshot(UUID id, Role role, String content, String thinkingContent, boolean isThinkingComplete, Optional<FunctionCallBatch> functionCallBatch,
				List<AttachmentRenderSnapshot> attachments) {
			this.id = id;
			this.role = role;
			this.content = content;
			this.thinkingContent = thinkingContent;
			this.isThinkingComplete = isThinkingComplete;
			this.functionCallBatch = functionCallBatch == null ? Optional.empty() : functionCallBatch;
			this.attachments = attachments == null ? new ArrayList<>() : attachments;
		}

		public UUID getId() {
			return id;
		}

		public Role getRole() {
			return role;
		}

		public String getContent() {
			return content;
		}

		public String getThinkingContent() {
			return thinkingContent;
		}

		public boolean isThinkingComplete() {
			return isThinkingComplete;
		}

		public Optional<FunctionCallBatch> getFunctionCallBatch() {
			return functionCallBatch;
		}

		public List<AttachmentRenderSnapshot> getAttachments() {
			return attachments;
		}
	}

	public void reexecute(String messageUuidString) {
		if (conversation == null || this.functionCallSession == null || this.chat == null) {
			System.err.println(
					"ChatView: Required components (conversation, functionCallSession, chatComponent) not available for re-execute.");
			return;
		}

		UUID messageUuid = UUID.fromString(messageUuidString);

		ChatMessage messageToReexecute = conversation.getMessages().stream().filter(m -> m.getId().equals(messageUuid))
				.findFirst().orElse(null);

		if (messageToReexecute != null) {
			if (messageToReexecute.getFunctionCallBatch().isPresent()) {
				reexecuteToolBatch(messageUuidString);
				return;
			}

			if (messageToReexecute.getSummarizedToolCallIds() != null
					&& !messageToReexecute.getSummarizedToolCallIds().isEmpty()) {
				reexecuteToolSummary(messageUuidString);
			}
		}
	}

	private void reexecuteToolBatch(String messageUuidString) {
		if (conversation == null || this.functionCallSession == null || this.chat == null) {
			System.err.println(
					"ChatView: Required components (conversation, functionCallSession, chatComponent) not available for re-execute.");
			return;
		}

		UUID messageUuid = UUID.fromString(messageUuidString);

		ChatMessage messageToReexecute = conversation.getMessages().stream().filter(m -> m.getId().equals(messageUuid))
				.findFirst().orElse(null);

		if (messageToReexecute == null || messageToReexecute.getFunctionCallBatch().isEmpty()) {
			Log.logError("ChatView: Cannot re-execute batch. Message not found or no function call batch present for UUID: "
					+ messageUuidString);
			return;
		}

		FunctionCallBatch batch = messageToReexecute.getFunctionCallBatch().get();
		boolean hasCallableItems = batch.getItems().stream().anyMatch(item -> item != null && item.getCall() != null);
		if (!hasCallableItems) {
			Log.logError("ChatView: Cannot re-execute batch. No callable batch items found for UUID: " + messageUuidString);
			return;
		}

		if (isChatFlowBusy()) {
			Log.logInfo("ChatView: Ignoring re-execute request because chat/tool execution is already running.");
			return;
		}

		Log.logInfo("ChatView: Re-executing tool batch for message UUID: " + messageUuidString);
		final long generation = chatSessionGeneration.get();
		final ChatConversation callbackConversation = conversation;
		final FunctionCallSession callbackSession = functionCallSession;

		callbackSession.clearPendingChanges();
		messageToReexecute.setMetadata("tool_execution_state", "queued");
		runOnUiThread(() -> {
			compactionControls.compactButton.setEnabled(false);
			btnSend.setText("\u23F9");
		});
		if (chatListener != null) {
			chatListener.onMessageUpdated(messageToReexecute);
		}

		callbackSession.executeBatchInBackground(messageToReexecute)
				.thenAccept(report -> {
					if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
						return;
					}
					messageToReexecute.setMetadata("tool_execution_state", "completed");
					logDebugBatchExecutionReport(report);

					CompletableFuture<Void> renderFlush = CompletableFuture.completedFuture(null);
					if (chatListener != null) {
						renderFlush = chatListener.queueMessageRender(messageToReexecute, true);
					} else {
						Log.logError("ChatView: chatListener is null, cannot update message view for batch re-execute.");
					}

					renderFlush.thenRun(() -> runOnUiThread(() -> {
						if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
							return;
						}
						if (!report.isCanceled() && callbackSession.hasPendingChanges()) {
							applyPendingChangesAndCorrectResults(callbackSession, callbackConversation);
						}
						btnSend.setText("\u25B6");
						refreshCompaction();
					}));
				})
				.exceptionally(t -> {
					Log.logError("ChatView: Failed to re-execute tool batch.", t);
					runOnUiThread(() -> {
						if (isCurrentChatSession(generation, callbackConversation, callbackSession)) {
							btnSend.setText("\u25B6");
							refreshCompaction();
						}
					});
					return null;
				});
	}

	private void reexecuteToolSummary(String summaryMessageUuidString) {
		if (conversation == null || this.functionCallSession == null) {
			Log.logError("Cannot re-execute summary: conversation or session is null.");
			return;
		}

		UUID summaryMessageUuid = UUID.fromString(summaryMessageUuidString);
		ChatMessage summaryMessage = conversation.getMessages().stream()
				.filter(m -> m.getId().equals(summaryMessageUuid) && m.getRole() == Role.TOOL_SUMMARY).findFirst()
				.orElse(null);

		if (summaryMessage == null) {
			Log.logError("Could not find TOOL_SUMMARY message with UUID: " + summaryMessageUuidString);
			return;
		}

		if (isChatFlowBusy()) {
			Log.logInfo("ChatView: Ignoring summary re-execute request because chat/tool execution is already running.");
			return;
		}

		final long generation = chatSessionGeneration.get();
		final ChatConversation callbackConversation = conversation;
		final FunctionCallSession callbackSession = functionCallSession;

		// 1. IMPORTANT: Clear any changes from the previous run.
		callbackSession.clearPendingChanges();

		List<UUID> idsToReexecute = summaryMessage.getSummarizedToolCallIds();
		Log.logInfo("Re-executing tool summary for " + idsToReexecute.size() + " tool calls.");

		List<ChatMessage> messagesToReexecute = new ArrayList<>();
		for (UUID messageId : idsToReexecute) {
			ChatMessage messageToReexecute = callbackConversation.getMessages().stream()
					.filter(m -> m.getId().equals(messageId)).findFirst().orElse(null);
			if (messageToReexecute != null && messageToReexecute.getFunctionCallBatch().isPresent()) {
				messageToReexecute.setMetadata("tool_execution_state", "queued");
				messagesToReexecute.add(messageToReexecute);
				if (chatListener != null) {
					chatListener.onMessageUpdated(messageToReexecute);
				}
			}
		}

		if (messagesToReexecute.isEmpty()) {
			Log.logInfo("Re-execution skipped because no referenced tool call batches could be found.");
			return;
		}

		runOnUiThread(() -> {
			compactionControls.compactButton.setEnabled(false);
			btnSend.setText("\u23F9");
		});
		callbackSession.executeBatchesInBackground(messagesToReexecute)
				.thenAccept(report -> {
					if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
						return;
					}
					logDebugBatchExecutionReport(report);
					List<CompletableFuture<Void>> renderFlushes = new ArrayList<>();
					for (ChatMessage updatedMessage : report.getUpdatedMessages()) {
						updatedMessage.setMetadata("tool_execution_state", "completed");
						if (chatListener != null) {
							renderFlushes.add(chatListener.queueMessageRender(updatedMessage, true));
						}
					}

					if (report.isCanceled()) {
						for (ChatMessage message : messagesToReexecute) {
							if (chatListener != null) {
								renderFlushes.add(chatListener.queueMessageRender(message, true));
							}
						}
					}

					CompletableFuture.allOf(renderFlushes.toArray(new CompletableFuture[renderFlushes.size()]))
							.thenRun(() -> runOnUiThread(() -> {
								if (!isCurrentChatSession(generation, callbackConversation, callbackSession)) {
									return;
								}
								if (!report.isCanceled() && callbackSession.hasPendingChanges()) {
									applyPendingChangesAndCorrectResults(callbackSession, callbackConversation);
								} else if (!report.isCanceled()) {
									Log.logInfo("Re-execution finished, but no pending changes were generated.");
								}
								btnSend.setText("\u25B6");
								refreshCompaction();
							}));
				})
				.exceptionally(t -> {
					Log.logError("ChatView: Failed to re-execute tool summary.", t);
					runOnUiThread(() -> {
						if (isCurrentChatSession(generation, callbackConversation, callbackSession)) {
							btnSend.setText("\u25B6");
							refreshCompaction();
						}
					});
					return null;
				});
	}

	private void clearAllPendingChanges() {
		if (this.functionCallSession != null) {
			this.functionCallSession.clearPendingChanges();
			Log.logInfo("All pending changes cleared by user action.");
		}
	}

	private void sendFunctionResult(ChatConversation conversationToContinue, AiModelConnection connectionToUse) {
		if (connectionToUse == null || conversationToContinue == null) {
			Log.logError("ChatView: Cannot send function result continuation because connection or conversation is null.");
			return;
		}

		if (connectionToUse.isChatPending()) {
			connectionToUse.abortChat();
		}

		beginRequest(null, true, false);
	}

	private void logDebugBatchQueuedInView(ChatMessage message) {
		if (!isDebugPromptLoggingEnabled() || message == null || message.getFunctionCallBatch().isEmpty()) {
			return;
		}
		FunctionCallBatch batch = message.getFunctionCallBatch().get();
		Activator.logInfo(String.format("multi-tool queued (view): messageId=%s, batchId=%s, calls=%d, callRefs=%s",
				message.getId(), batch.getBatchId(), countCallableItems(batch), buildCallRefsSummary(batch)));
	}

	private void logDebugBatchExecutionReport(BatchExecutionReport report) {
		if (!isDebugPromptLoggingEnabled() || report == null) {
			return;
		}
		Activator.logInfo(String.format("multi-tool execution report (view): batches=%d, callsExecuted=%d, callsFailed=%d",
				report.getBatchesExecuted(), report.getCallsExecuted(), report.getCallsFailed()));
	}

	private void logDebugContinuationRequestBuilt(BatchExecutionReport report) {
		if (!isDebugPromptLoggingEnabled()) {
			return;
		}
		UUID conversationId = conversation != null ? conversation.getConversationId() : null;
		Activator.logInfo(String.format(
				"multi-tool continuation built: conversationId=%s, batches=%d, callsExecuted=%d, callsFailed=%d",
				conversationId, report != null ? report.getBatchesExecuted() : 0,
				report != null ? report.getCallsExecuted() : 0, report != null ? report.getCallsFailed() : 0));
	}

	private int countCallableItems(FunctionCallBatch batch) {
		if (batch == null) {
			return 0;
		}
		return (int) batch.getItems().stream().filter(item -> item != null && item.getCall() != null).count();
	}

	private String buildCallRefsSummary(FunctionCallBatch batch) {
		if (batch == null) {
			return "[]";
		}
		String summary = batch.getItems().stream().filter(item -> item != null && item.getCall() != null).map(item -> {
			FunctionCall call = item.getCall();
			String name = StringUtils.defaultIfBlank(call.getFunctionName(), "unknown");
			String id = StringUtils.defaultIfBlank(call.getId(), "no-id");
			return name + "#" + id;
		}).collect(Collectors.joining(", "));
		return "[" + summary + "]";
	}

	protected String prettyPrintJson(String jsonString) {
		JsonElement json = JsonParser.parseString(jsonString);

		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		String prettyJson = gson.toJson(json);

		return prettyJson;
	}

	private void addConversationToHistory() {
		btnSettings.setEnabled(true);
		btnSend.setToolTipText("Send message (Ctrl + Enter)");
		refreshCompaction();
		addCaptionForConversationInBackgroundAndAddToHistory(conversation);
	}

	private void addCaptionForConversationInBackgroundAndAddToHistory(ChatConversation conversation) {
		if (StringUtils.isBlank(conversation.getCaption())) {
			executorService.submit(() -> { // Use a thread pool
				try {
					String combinedMessages = conversation.getMessages().stream().map(ChatMessage::getContent)
							.collect(Collectors.joining("\n"));
					String localCaption = buildLocalCaptionFallback(conversation, combinedMessages);
					if (localCaption != null) {
						conversation.setCaption(localCaption);
						Activator.getDefault().addOrUpdateChatHistory(conversation);
						return;
					}

					String caption = ConnectionFactory.forCompletions().caption(combinedMessages);

					// Replace all line breaks in the caption, then replace all multiple
					// white spaces to " ".
					caption = caption.replace("\n", " ").replaceAll("\\s+", " ");

					conversation.setCaption(caption);

					// Update the chat history *after* the caption is set. Crucially, this must
					// happen *after* the setCaption call, and still within the background thread.
					Activator.getDefault().addOrUpdateChatHistory(conversation);

				} catch (Exception e) {
					Activator.logError(e.getMessage(), e);
					// Consider adding more specific error handling here. For example, you might
					// want to set a default caption, or display an error message to the user.
				}
			});
		} else {
			// If there is already caption, update the history.
			Activator.getDefault().addOrUpdateChatHistory(conversation);
		}
	}

	private String buildLocalCaptionFallback(ChatConversation conversation, String combinedMessages) {
		if (StringUtils.isNotBlank(combinedMessages)) {
			return null;
		}
		for (ChatMessage message : conversation.getMessages()) {
			for (ImageAttachment image : message.getImageAttachments()) {
				return StringUtils.abbreviate("Image chat: " + image.getDisplayName(), 80);
			}
		}
		return conversation.getMessages().isEmpty() ? null : "Untitled chat";
	}

	private boolean isDebugPromptLoggingEnabled() {
		return Activator.getDefault().getPreferenceStore().getBoolean(PreferenceConstants.DEBUG_LOG_PROMPTS);
	}

	public ChatView() {
		buttonSymbolFont = resources.create(JFaceResources.getDefaultFontDescriptor().setHeight(18));
		smallButtonSymbolFont = resources.create(JFaceResources.getDefaultFontDescriptor().setHeight(8));

		paperclipImage = resources.create(ImageDescriptor.createFromFile(this.getClass(),
				String.format("/icons/paperclip_%s.png", ThemeUtil.isDarkTheme() ? "dark" : "light")));
		createPaperclipBase64();
		imageAttachmentImage = createImageAttachmentImage();

		broomImage = resources.create(ImageDescriptor.createFromFile(this.getClass(),
				String.format("/icons/broom_%s.png", ThemeUtil.isDarkTheme() ? "dark" : "light")));

		scrollImage = resources.create(ImageDescriptor.createFromFile(this.getClass(),
				String.format("/icons/scroll_%s.png", ThemeUtil.isDarkTheme() ? "dark" : "light")));

		copyImage = resources.create(ImageDescriptor.createFromFile(this.getClass(),
				String.format("/icons/copy_%s.png", ThemeUtil.isDarkTheme() ? "dark" : "light")));
	}

	@Override
	public void createPartControl(Composite parent) {
		// Use FormLayout for the main container
		FormLayout formLayout = new FormLayout();
		formLayout.marginWidth = 0;
		formLayout.marginHeight = 0;
		formLayout.spacing = 0;

		final Composite outer = new Composite(parent, SWT.NONE);
		outer.setLayout(formLayout);
		outer.setLayoutData(GridDataFactory.fillDefaults().grab(true, true).create()); // Use parent's layout data if
																						// needed

		// --- Upper part: Chat and buttons ---
		Composite upperComposite = new Composite(outer, SWT.NONE);
		// Use GridLayout for the upper part's internal layout
		GridLayout gl_upperComposite = new GridLayout(2, false);
		gl_upperComposite.marginHeight = 0;
		gl_upperComposite.marginWidth = 0; // Add marginWidth 0
		upperComposite.setLayout(gl_upperComposite);

		chat = new ChatComponent(upperComposite, SWT.BORDER);
		chat.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 4));

		Button btnClear = new Button(upperComposite, SWT.NONE);
		btnClear.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				clearChat();
			}
		});
		GridData gd_btnClear = new GridData(SWT.FILL, SWT.TOP, false, false, 1, 1); // Fill horizontally
		gd_btnClear.heightHint = BUTTON_SIZE;
		gd_btnClear.widthHint = BUTTON_SIZE;
		btnClear.setLayoutData(gd_btnClear);
		btnClear.setToolTipText("Clear conversation");
		btnClear.setImage(broomImage);
		btnClear.setFont(buttonSymbolFont);

		btnHistory = new Button(upperComposite, SWT.NONE);
		btnHistory.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				List<ChatHistoryEntry> chatHistory = Activator.getDefault().loadChatHistory();
				ChatHistoryDialog dlg = new ChatHistoryDialog(getSite().getShell(), chatHistory);
				if (dlg.open() == Dialog.OK) {
					ChatHistoryEntry entry = dlg.getSelectedEntry();
					if (entry != null) {
						ChatConversation c = entry.getConversation();
						if (dlg.getResultMode() == ChatHistoryDialog.ResultMode.REUSE_AS_NEW) {
							c.setConversationId(null);
							c.setCaption(null);
						}
						if (c.getSourceConversationId() == null && updateSystemPrompt(c)) Compaction.invalidateReplay(c);
						replaceChat(c);
					}
				}
			}
		});
		GridData gd_btnHistory = new GridData(SWT.FILL, SWT.TOP, false, false, 1, 1); // Fill horizontally
		gd_btnHistory.widthHint = BUTTON_SIZE;
		gd_btnHistory.heightHint = BUTTON_SIZE;
		btnHistory.setLayoutData(gd_btnHistory);
		btnHistory.setImage(scrollImage);
		btnHistory.setToolTipText("Recent Conversations");
		btnHistory.setFont(buttonSymbolFont);

		// Copy All button
		Button btnCopyAll = new Button(upperComposite, SWT.NONE);
		btnCopyAll.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				copyEntireChatToClipboard();
			}
		});
		GridData gd_btnCopyAll = new GridData(SWT.FILL, SWT.TOP, false, false, 1, 1);
		gd_btnCopyAll.heightHint = BUTTON_SIZE;
		gd_btnCopyAll.widthHint = BUTTON_SIZE;
		btnCopyAll.setLayoutData(gd_btnCopyAll);
		btnCopyAll.setToolTipText("Copy entire conversation to clipboard (right-click for options)");
		btnCopyAll.setImage(copyImage);
		btnCopyAll.setFont(smallButtonSymbolFont);
		addCopyOptionsMenu(btnCopyAll);

		// --- Sash ---
		final Sash sash = new Sash(outer, SWT.HORIZONTAL);

		// --- Lower part: Input and buttons ---
		Composite lowerComposite = new Composite(outer, SWT.NONE);
		// Use GridLayout for the lower part's internal layout
		GridLayout gl_lowerComposite = new GridLayout(2, false);
		gl_lowerComposite.marginBottom = 5;
		gl_lowerComposite.marginHeight = 0;
		gl_lowerComposite.marginWidth = 0; // Add marginWidth 0
		lowerComposite.setLayout(gl_lowerComposite);

		cmpAttachments = new Composite(lowerComposite, SWT.NONE);
		GridData gd_cmpAttachments = new GridData(SWT.FILL, SWT.FILL, false, false, 1, 1);
		gd_cmpAttachments.heightHint = ATTACHMENT_COMP_HEIGHT;
		cmpAttachments.setLayoutData(gd_cmpAttachments);
		RowLayout layoutCmpAttachments = new RowLayout(SWT.HORIZONTAL);
		layoutCmpAttachments.marginTop = 0;
		layoutCmpAttachments.marginBottom = 0;
		layoutCmpAttachments.center = true; // Center items vertically
		cmpAttachments.setLayout(layoutCmpAttachments);
		new Label(lowerComposite, SWT.NONE); // empty label for the second column

		tvUserInput = new TextViewer(lowerComposite, SWT.BORDER | SWT.V_SCROLL | SWT.MULTI | SWT.WRAP) {
			@Override
			protected StyledText createTextWidget(Composite parent, int styles) {
				StyledText textWidget = super.createTextWidget(parent, styles);

				// Hack: Make sure we capture the CTRL+Enter hotkey before the text widget.
				// Hack: Make sure we capture the hotkey before the text widget.
				textWidget.getDisplay().addFilter(SWT.KeyDown, event -> handleChatInputKey(event, textWidget, true));
				textWidget.getDisplay().addFilter(SWT.KeyUp, event -> handleChatInputKey(event, textWidget, false));

				return textWidget;
			}
		};
		tvUserInput.getTextWidget().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 2));
		installImageDropSupport(tvUserInput.getTextWidget());
		installImageDropSupport(cmpAttachments);

		btnSettings = new Button(lowerComposite, SWT.NONE);
		btnSettings.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				ChatSettingsDialog dlg = new ChatSettingsDialog(Display.getCurrent().getActiveShell(), settings);
				dlg.compactionOverrides.putAll(conversation.getCompactionOverrides());
				if (dlg.open() == Dialog.OK) {
					try {
						BeanUtils.copyProperties(settings, dlg.getSettings());
						conversation.getCompactionOverrides().clear();
						conversation.getCompactionOverrides().putAll(dlg.compactionOverrides);
						if (conversation.getConversationId() != null) Activator.getDefault().addOrUpdateChatHistory(conversation);
						refreshCompaction();
						// Save tool profile to preferences
						Activator.getDefault().getPreferenceStore().setValue(PreferenceConstants.CHAT_TOOL_PROFILE,
								settings.getToolProfile().name());
					} catch (IllegalAccessException | InvocationTargetException ex) {
						Activator.logError(ex.getMessage(), ex);
					}
				}
			}
		});
		GridData gd_btnSettings = new GridData(SWT.RIGHT, SWT.TOP, false, false, 1, 1);
		gd_btnSettings.widthHint = BUTTON_SIZE;
		gd_btnSettings.heightHint = BUTTON_SIZE;
		btnSettings.setLayoutData(gd_btnSettings);
		btnSettings.setText("\u2699"); // Gear ⚙️
		btnSettings.setToolTipText("Settings");
		btnSettings.setFont(buttonSymbolFont);

		// Send button (moved below settings button)
		btnSend = new Button(lowerComposite, SWT.NONE);
		btnSend.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				sendMessageOrAbortChat();
			}
		});
		// Place send button bottom-right of its cell
		GridData gd_btnSend = new GridData(SWT.RIGHT, SWT.BOTTOM, false, false, 1, 1);
		gd_btnSend.heightHint = BUTTON_SIZE;
		gd_btnSend.widthHint = BUTTON_SIZE;
		btnSend.setLayoutData(gd_btnSend);
		btnSend.setToolTipText("Send message (Ctrl + Enter)");
		btnSend.setText("\u25B6"); // Play ▶️
		btnSend.setFont(buttonSymbolFont);

		compactionControls = new CompactionControls(upperComposite, lowerComposite,
				ThemeUtil.isDarkTheme(), BUTTON_SIZE, () -> {
			if (!isChatFlowBusy()) beginRequest(null, false, true);
		});

		// --- Configure FormLayout Attachments ---

		FormData fd_upperComposite = new FormData();
		fd_upperComposite.top = new FormAttachment(0, 0); // Attach to top of outer
		fd_upperComposite.left = new FormAttachment(0, 0); // Attach to left of outer
		fd_upperComposite.right = new FormAttachment(100, 0); // Attach to right of outer
		fd_upperComposite.bottom = new FormAttachment(sash, 0, SWT.TOP); // Attach bottom to sash top
		upperComposite.setLayoutData(fd_upperComposite);

		FormData fd_lowerComposite = new FormData();
		fd_lowerComposite.top = new FormAttachment(sash, 0, SWT.BOTTOM); // Attach top to sash bottom
		fd_lowerComposite.left = new FormAttachment(0, 0); // Attach to left of outer
		fd_lowerComposite.right = new FormAttachment(100, 0); // Attach to right of outer
		fd_lowerComposite.bottom = new FormAttachment(100, 0); // Attach to bottom of outer
		lowerComposite.setLayoutData(fd_lowerComposite);

		// Initial position of the sash: Start at 70% down (example)
		final FormData fd_sash = new FormData();
		fd_sash.top = new FormAttachment(70); // Example: Start at 70% down
		fd_sash.left = new FormAttachment(0, 0);
		fd_sash.right = new FormAttachment(100, 0);
		sash.setLayoutData(fd_sash);

		// --- Sash Listener for Resizing ---
		sash.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent event) {
				// The event.y is the proposed new top coordinate of the sash within the outer
				// composite.
				int outerHeight = outer.getClientArea().height;
				int sashHeight = getSashHeight(sash);
				int proposedTop = event.y;
				int newSashTop = calculateConstrainedSashTop(proposedTop, outerHeight, sashHeight);
				applySashPositionUpdate(sash, outer, newSashTop, false); // Apply immediately for drag
			}
		});

		// --- Outer Composite Resize Listener ---
		outer.addControlListener(new ControlAdapter() {
			@Override
			public void controlResized(ControlEvent e) {
				// Recalculate sash position to prioritize keeping the lower composite
				// at least MIN_LOWER_HEIGHT, letting the upper composite resize,
				// while still respecting MIN_UPPER_HEIGHT.
				int outerHeight = outer.getClientArea().height;
				int sashHeight = getSashHeight(sash);

				// Calculate the target top position for the sash to keep the lower part at its
				// minimum height
				int targetSashTop = outerHeight - MIN_LOWER_HEIGHT - sashHeight;

				// Determine the new sash top position, constrained by min/max heights.
				int newSashTop = calculateConstrainedSashTop(targetSashTop, outerHeight, sashHeight);

				// Apply the update, using asyncExec to avoid potential layout loops during
				// resize storm.
				applySashPositionUpdate(sash, outer, newSashTop, true);
			}
		});

		// --- Initialization ---
		init();
		initUserInputControl();
		initListeners();

		conversation = createNewChatConversation();
		conversation.addListener(chatListener);
		refreshCompaction();
		Runnable refresh = this::refreshCompaction;
		tvUserInput.getTextWidget().addModifyListener(e -> {
			Display.getCurrent().timerExec(-1, refresh);
			Display.getCurrent().timerExec(350, refresh);
		});

		// Initial layout trigger after controls are created
		Display.getCurrent().asyncExec(() -> {
			if (!outer.isDisposed()) {
				// Trigger the resize listener logic to set the initial sash position correctly
				// based on the new priority (lower height fixed, upper resizes).
				outer.layout(true, true);
			}
		});
	}

	/**
	 * Calculates a reasonable height for the sash, providing a default if needed.
	 * 
	 * @param sash The sash control.
	 * @return The sash height.
	 */
	private int getSashHeight(Sash sash) {
		int sashHeight = sash.getSize().y;
		// Ensure sashHeight is reasonable if not yet sized
		if (sashHeight <= 0) {
			sashHeight = 5; // Default sash height estimate
		}
		return sashHeight;
	}

	/**
	 * Calculates the constrained top position for the sash based on minimum
	 * heights.
	 *
	 * @param proposedTop The desired top position (e.g., from dragging or
	 *                    calculation).
	 * @param outerHeight The current height of the container holding the sash and
	 *                    composites.
	 * @param sashHeight  The height of the sash itself.
	 * @return The calculated top position, clamped within the allowed bounds.
	 */
	private int calculateConstrainedSashTop(int proposedTop, int outerHeight, int sashHeight) {
		// Calculate constraints based on outer height and minimum pane heights
		int minSashTop = MIN_UPPER_HEIGHT;
		int maxSashTop = outerHeight - MIN_LOWER_HEIGHT - sashHeight;

		// Clamp the proposed position
		int newSashTop = Math.max(minSashTop, Math.min(proposedTop, maxSashTop));

		// Ensure the calculated position is valid even in extreme cases (very small
		// outerHeight)
		// If min heights conflict (MIN_UPPER + MIN_LOWER + sash > outerHeight),
		// prioritize MIN_UPPER.
		if (newSashTop > maxSashTop) {
			newSashTop = minSashTop;
		}
		// Final clamp to handle potential negative results if mins are very large
		newSashTop = Math.max(minSashTop, Math.min(newSashTop, maxSashTop));

		return newSashTop;
	}

	/**
	 * Applies the calculated sash position update if it has changed.
	 *
	 * @param sash       The sash control.
	 * @param outer      The containing composite that needs re-layout.
	 * @param newSashTop The new top position (offset from the top) for the sash.
	 * @param useAsync   Whether to perform the layout update asynchronously
	 *                   (recommended for resize events).
	 */
	private void applySashPositionUpdate(Sash sash, Composite outer, int newSashTop, boolean useAsync) {
		if (sash == null || sash.isDisposed() || outer == null || outer.isDisposed()) {
			return; // Don't proceed if controls are disposed
		}

		FormData currentSashData = (FormData) sash.getLayoutData();
		if (currentSashData == null || currentSashData.top == null) {
			// Layout data might not be fully initialized yet, skip adjustment
			// Or, if it's null, create a new one (though it should exist)
			if (currentSashData == null) {
				currentSashData = new FormData();
				sash.setLayoutData(currentSashData);
			}
			// Set initial attachment relative to top
			currentSashData.top = new FormAttachment(0, newSashTop);
			currentSashData.left = new FormAttachment(0, 0); // Ensure left/right are set
			currentSashData.right = new FormAttachment(100, 0);
			performLayout(outer, useAsync);
			return;
		}

		// Get the current sash top offset if it's already set relative to the top
		// (numerator == 0)
		int currentSashTopOffset = -1;
		if (currentSashData.top.numerator == 0) {
			currentSashTopOffset = currentSashData.top.offset;
		}

		// Only update layout if the calculated position is different from the current
		// one,
		// or if the current attachment isn't relative to the top (needs fixing).
		if (newSashTop != currentSashTopOffset || currentSashData.top.numerator != 0) {
			// Update sash position using FormAttachment relative to top (0)
			currentSashData.top = new FormAttachment(0, newSashTop);
			// Re-layout the outer composite to apply the change
			performLayout(outer, useAsync);
		}
	}

	/**
	 * Performs the layout operation, optionally using asyncExec.
	 * 
	 * @param control  The control to layout.
	 * @param useAsync True to use asyncExec, false otherwise.
	 */
	private void performLayout(final Composite control, boolean useAsync) {
		if (control == null || control.isDisposed()) {
			return;
		}
		if (useAsync) {
			Display.getCurrent().asyncExec(() -> {
				if (!control.isDisposed()) {
					control.layout(true, true);
				}
			});
		} else {
			control.layout(true, true);
		}
	}

	private void handleChatInputKey(Event event, StyledText textWidget, boolean isKeyDown) {
		// Only act if the event happened on our specific text widget
		if (event.widget != textWidget) {
			return;
		}

		boolean submitOnEnter = Activator.getDefault().getPreferenceStore()
				.getBoolean(PreferenceConstants.CHAT_SUBMIT_ON_ENTER);

		boolean isEnter = (event.keyCode == SWT.CR || event.keyCode == SWT.KEYPAD_CR);
		boolean isV = (event.keyCode == 'v' || event.keyCode == 'V');
		boolean isShift = (event.stateMask & SWT.SHIFT) != 0;
		// SWT.MOD1 maps to Command on macOS and Ctrl on Windows/Linux
		boolean isModifier = (event.stateMask & SWT.MOD1) != 0;

		System.out.println(String.format("Key: %s %s %s", isKeyDown ? "down" : "up", isModifier, isV));

		boolean shouldSubmit = false;

		if (submitOnEnter) {
			// Mode: Enter submits, Shift+Enter adds newline
			if (isEnter && !isShift) {
				shouldSubmit = true;
			}
		} else {
			// Mode: Enter adds newline, Ctrl/Cmd+Enter submits (Default)
			if (isEnter && isModifier) {
				shouldSubmit = true;
			}
		}

		if (shouldSubmit) {
			event.doit = false; // Consume the event to prevent newline insertion
			if (isKeyDown) {
				sendMessageOrAbortChat();
			}
		}

		if (isModifier && isV && !isKeyDown) {
			boolean shouldConsumePaste = addClipboardImages();
			if (shouldConsumePaste) {
				event.doit = false;
			}
		}
	}

	private void initUserInputControl() {
		userInput = new Document();
		tvUserInput.setDocument(userInput);

		TextViewerUndoManager undoManager = new TextViewerUndoManager(50);
		tvUserInput.setUndoManager(undoManager);
		undoManager.connect(tvUserInput);

		tvUserInput.getTextWidget().addKeyListener(new KeyAdapter() {
			@Override
			public void keyReleased(KeyEvent e) {
				if ((e.stateMask & SWT.CTRL) != 0) {
					switch (e.keyCode) {
					case 'z':
					case 'Z':
						if (undoManager.undoable()) {
							undoManager.undo();
						}
						e.doit = false;
						break;
					case 'y':
					case 'Y':
						if (undoManager.redoable()) {
							undoManager.redo();
						}
						e.doit = false;
						break;
					}
				}
			}
		});
	}

	private boolean addClipboardImages() {
		Clipboard clipboard = new Clipboard(Display.getDefault());
		try {
			ImageData imageData = (ImageData) clipboard.getContents(ImageTransfer.getInstance());
			String[] filePaths = (String[]) clipboard.getContents(FileTransfer.getInstance());
			String clipboardText = (String) clipboard.getContents(TextTransfer.getInstance());
			boolean shouldPreserveTextPaste = shouldPreserveClipboardText(clipboardText, filePaths);
			boolean hasImageOrFiles = imageData != null || (filePaths != null && filePaths.length > 0);
			if (!hasImageOrFiles) {
				return false;
			}

			List<String> failures = new ArrayList<>();
			if (imageData != null) {
				addPastedImageData(imageData, failures);
			}
			addImageFiles(filePaths, failures);
			showImageIngestionFailures(failures);
			return !shouldPreserveTextPaste;
		} finally {
			clipboard.dispose();
		}
	}

	private boolean shouldPreserveClipboardText(String clipboardText, String[] filePaths) {
		if (StringUtils.isBlank(clipboardText)) {
			return false;
		}
		if (filePaths == null || filePaths.length == 0) {
			return true;
		}

		String[] lines = clipboardText.trim().replace("\r\n", "\n").replace('\r', '\n').split("\n");
		int nonBlankLineCount = 0;
		int matchingPathCount = 0;
		for (String line : lines) {
			String candidate = StringUtils.trimToNull(line);
			if (candidate == null) {
				continue;
			}
			nonBlankLineCount++;
			if (matchesClipboardFilePath(candidate, filePaths)) {
				matchingPathCount++;
			}
		}
		return nonBlankLineCount == 0 || matchingPathCount != nonBlankLineCount;
	}

	private boolean matchesClipboardFilePath(String candidate, String[] filePaths) {
		for (String filePath : filePaths) {
			if (StringUtils.isBlank(filePath)) {
				continue;
			}
			File file = new File(filePath);
			if (candidate.equals(filePath) || candidate.equals(file.toURI().toString())) {
				return true;
			}
		}
		return false;
	}

	private void addPastedImageData(ImageData imageData, List<String> failures) {
		try {
			addImageAttachment(imageAttachmentFactory.fromImageData(imageData, createPastedImageDisplayName()));
		} catch (IllegalArgumentException e) {
			failures.add("Pasted image: " + e.getMessage());
		}
	}

	private String createPastedImageDisplayName() {
		return "pasted-image-" + LocalDateTime.now().format(PASTED_IMAGE_NAME_FORMAT) + ".png";
	}

	private void installImageDropSupport(Control control) {
		DropTarget dropTarget = new DropTarget(control, DND.DROP_COPY | DND.DROP_DEFAULT);
		dropTarget.setTransfer(new Transfer[] { FileTransfer.getInstance() });
		dropTarget.addDropListener(new DropTargetAdapter() {
			@Override
			public void dragEnter(DropTargetEvent event) {
				updateDropDetail(event);
			}

			@Override
			public void dragOperationChanged(DropTargetEvent event) {
				updateDropDetail(event);
			}

			@Override
			public void dragOver(DropTargetEvent event) {
				updateDropDetail(event);
			}

			@Override
			public void drop(DropTargetEvent event) {
				if (!FileTransfer.getInstance().isSupportedType(event.currentDataType)
						|| !(event.data instanceof String[] filePaths)) {
					event.detail = DND.DROP_NONE;
					return;
				}
				List<String> failures = new ArrayList<>();
				addImageFiles(filePaths, failures);
				showImageIngestionFailures(failures);
			}
		});
	}

	private void updateDropDetail(DropTargetEvent event) {
		if (FileTransfer.getInstance().isSupportedType(event.currentDataType)) {
			event.detail = DND.DROP_COPY;
		} else {
			event.detail = DND.DROP_NONE;
		}
	}

	private void addImageFiles(String[] filePaths, List<String> failures) {
		if (filePaths == null) {
			return;
		}
		for (String filePath : filePaths) {
			if (StringUtils.isBlank(filePath)) {
				continue;
			}
			File file = new File(filePath);
			try {
				addImageAttachment(imageAttachmentFactory.fromFile(file));
			} catch (IllegalArgumentException e) {
				failures.add(file.getName() + ": " + e.getMessage());
			}
		}
	}

	private void showImageIngestionFailures(List<String> failures) {
		if (failures == null || failures.isEmpty()) {
			return;
		}
		MessageDialog.openError(getSite().getShell(), "Unsupported Image",
				"Could not add image attachments:\n\n" + String.join("\n", failures));
	}

	private void init() {
		String defaultModel = Activator.getDefault().getPreferenceStore()
				.getString(PreferenceConstants.CHAT_MODEL_NAME);
		settings.setModel(defaultModel);

		if (StringUtils.isNotBlank(defaultModel)) {
			Optional<Tuple<String, String>> modelOpt = ModelUtil.getProviderModelTuple(defaultModel);
			modelOpt.ifPresent(m -> {
				String connectionName = m.getFirst();
				String modelId = m.getSecond();
				Activator.getDefault().loadPromptTemplates().stream()
						.filter(pt -> PromptType.CHAT.equals(pt.getType()) && pt.isUseByDefault()
								&& pt.isApplicable(connectionName, modelId))
						.findFirst().ifPresent(settings::setPromptTemplate);
			});
		}
	}

	private void initListeners() {
		Activator.getDefault().addPropertyChangeListener("configuration", e -> {
			// Reset settings, e.g. the chat model.
			if (disposed) return;
			if (compactionJob != null) stopCompaction();
			init();
			refreshCompaction();
		});

		settings.addPropertyChangeListener("promptTemplate", e -> {
			updateSystemPrompt();
		});

		IListChangeListener<? super MessageContext> listChangeListener = e -> {
			for (ListDiffEntry<? extends MessageContext> diff : e.diff.getDifferences()) {
				MessageContext ctx = diff.getElement();
				if (diff.isAddition()) {
					addPendingContextChip(ctx);
				} else {
					removeAttachmentLabel(ctx);
				}
			}
		};
		externallyAddedContext.addListChangeListener(listChangeListener);
		externallyAddedContext.addListChangeListener(e -> refreshCompaction());
		externallyAddedImages.addListChangeListener(e -> refreshCompaction());

		IListChangeListener<? super ImageAttachment> imageListChangeListener = e -> {
			for (ListDiffEntry<? extends ImageAttachment> diff : e.diff.getDifferences()) {
				ImageAttachment image = diff.getElement();
				if (diff.isAddition()) {
					addPendingImageChip(image);
				} else {
					removeAttachmentLabel(image);
				}
			}
		};
		externallyAddedImages.addListChangeListener(imageListChangeListener);

		// Add context menu listener to the attachment composite itself
		cmpAttachments.addMenuDetectListener(event -> {
			Menu contextMenu = new Menu(cmpAttachments.getShell(), SWT.POP_UP);
			MenuItem clearAllItem = new MenuItem(contextMenu, SWT.NONE);
			clearAllItem.setText("Clear All");
			clearAllItem.addListener(SWT.Selection, evt -> {
				if (!externallyAddedContext.isEmpty()) {
					externallyAddedContext.clear();
				}
				if (!externallyAddedImages.isEmpty()) {
					externallyAddedImages.clear();
				}
			});
			// Disable if list is already empty
			clearAllItem.setEnabled(!externallyAddedContext.isEmpty() || !externallyAddedImages.isEmpty());

			contextMenu.setLocation(event.x, event.y);
			contextMenu.setVisible(true);
		});

		chat.addProgressListener(ProgressListener.completedAdapter(event -> {
			final Browser bChat = chat.getBrowser();
			final BrowserFunction function = new OnClickFunction(bChat, "elementClicked");
			bChat.execute(ONCLICK_LISTENER);
//			bChat.addLocationListener(new LocationAdapter() {
//				@Override
//				public void changed(LocationEvent event) {
//					bChat.removeLocationListener(this);
//					function.dispose();
//				}
//			});
		}));

		// Add this LocationListener to intercept link clicks
		chat.addLocationListener(new LocationAdapter() {
			@Override
			public void changing(LocationEvent event) {
				String url = event.location;
				if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
					// Prevent navigation within the embedded browser
					event.doit = false;

					// Open the link in the default system browser
					if (MessageDialog.openConfirm(Display.getCurrent().getActiveShell(), "Open Hyperlink?", String
							.format("Do you want to open the link to %s in the system's default browser?", url))) {
						Program.launch(url);
					}
				}
			}
		});
	}

	private void updateSystemPrompt() {
		ChatConversation chatToUpdate = conversation;
		boolean changed = updateSystemPrompt(chatToUpdate);
		if (changed) {
			Compaction.invalidateReplay(conversation);
			displayContinuation(conversation);
		}
	}

	private boolean updateSystemPrompt(ChatConversation chatToUpdate) {
		PromptTemplate promptTemplate = settings.getPromptTemplate();
		String templateString = promptTemplate == null ? null : promptTemplate.getPrompt();

		// Replace system prompt if neccessary.
		boolean changed;
		if (StringUtils.isBlank(templateString)) {
			changed = chatToUpdate.removeSystemMessage();
		} else {
			changed = chatToUpdate.addOrReplaceSystemMessage(templateString);
		}
		return changed;
	}

	private void addPendingContextChip(MessageContext ctx) {
		Label label = new Label(cmpAttachments, SWT.NONE);
		label.setToolTipText(ctx.getLabel());
		label.setData(ctx);
		label.setImage(paperclipImage);
		label.setLayoutData(new RowData(15, 25));
		addPendingAttachmentMenu(label);
		label.addMouseListener(MouseListener.mouseDoubleClickAdapter(ev -> {
			MessageContextDialog dlg = new MessageContextDialog(getSite().getShell(), ctx);
			dlg.open();
		}));
		cmpAttachments.layout();
	}

	private void addPendingImageChip(ImageAttachment image) {
		Label label = new Label(cmpAttachments, SWT.NONE);
		label.setToolTipText(image.getDisplayName() + " (" + image.getWidth() + "x" + image.getHeight() + ")");
		label.setData(image);
		label.setImage(imageAttachmentImage);
		label.setLayoutData(new RowData(18, 18));
		addPendingAttachmentMenu(label);
		label.addMouseListener(MouseListener.mouseDoubleClickAdapter(ev -> openImageAttachmentDialog(image)));
		cmpAttachments.layout();
	}

	private void addPendingAttachmentMenu(Label label) {
		label.addMenuDetectListener(event -> {
			Menu contextMenu = new Menu(cmpAttachments.getShell(), SWT.POP_UP);
			MenuItem deleteItem = new MenuItem(contextMenu, SWT.NONE);
			deleteItem.setText("Delete");
			deleteItem.addListener(SWT.Selection, evt -> {
				Object data = label.getData();
				if (data instanceof MessageContext context) {
					externallyAddedContext.remove(context);
					cmpAttachments.layout();
				} else if (data instanceof ImageAttachment image) {
					externallyAddedImages.remove(image);
					cmpAttachments.layout();
				}
			});

			contextMenu.setLocation(event.x, event.y);
			contextMenu.setVisible(true);
		});
	}

	private void removeAttachmentLabel(Object attachment) {
		if (cmpAttachments != null && !cmpAttachments.isDisposed() && cmpAttachments.getChildren() != null) {
			Control[] children = cmpAttachments.getChildren();
			for (int i = children.length - 1; i >= 0; i--) {
				Control child = children[i];
				if (child.getData() == attachment) {
					child.dispose();
				}
			}
		}
	}

	@Override
	public void setFocus() {
		if (tvUserInput != null && tvUserInput.getTextWidget() != null && !tvUserInput.getTextWidget().isDisposed()) {
			tvUserInput.getTextWidget().setFocus();
		}
	}

	private final ExecutorService compactionWorker = Executors.newSingleThreadExecutor();
	private java.util.concurrent.Future<?> compactionJob;
	private CompactionControls compactionControls;
	private volatile long meterVersion;

	private void refreshCompaction() {
		if (disposed || compactionControls == null || compactionControls.compactButton.isDisposed()
				|| conversation == null) return;
		long version = ++meterVersion;
		compactionControls.compactButton.setEnabled(false);
		if (isChatFlowBusy()) return;
		try {
			var source = ConnectionFactory.forChat(settings.getModel());
			var config = CompactionSettings.resolve(source, conversation);
			compactionControls.compactButton.setEnabled(Compaction.eligible(conversation, config.keepRecentTurns()));
			ChatMessage draft = new ChatMessage(Role.USER, userInput.get());
			draft.getContext().addAll(externallyAddedContext);
			draft.getImageAttachments().addAll(externallyAddedImages);
			var snapshot = new ChatConversation();
			snapshot.getMessages().addAll(conversation.getMessages());
			snapshot.getOptions().put(TOOLS_ENABLED, settings.isToolsEnabled());
			snapshot.getOptions().put(TOOL_PROFILE, settings.getToolProfile());
			for (var m : snapshot.getMessages()) if (conversation.isHandoff(m)) snapshot.setHandoff(m);
			snapshot.setNativeWindow(conversation.getNativeWindow(), conversation.getOriginalPrefix());
			snapshot.setDeployment(conversation.getDeployment());
			compactionWorker.submit(() -> {
				try {
					if (version != meterVersion) return;
					var view = snapshot;
					if (snapshot.getNativeWindow() != null && !source.deployment().equals(snapshot.getDeployment())) {
						view = Compaction.copy(snapshot);
						Compaction.prepare(view, source);
					}
					var budget = ContextBudget.resolve(source, true);
					int tokens = Compaction.estimateWithPending(source, view, hasMessagePayload(draft) ? draft : null);
					runOnUiThread(() -> {
						if (disposed || version != meterVersion) return;
						compactionControls.update(config, budget, tokens);
					});
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} catch (RuntimeException e) {
					runOnUiThread(() -> { if (!disposed && version == meterVersion) compactionControls.unknownBudget(e); });
				}
			});
		} catch (RuntimeException e) {
			compactionControls.unknownBudget(e);
		}
	}

	private void beginRequest(ChatMessage pending, boolean active, boolean force) {
		AiModelConnection model = active ? connection : ConnectionFactory.forChat(settings.getModel());
		var request = new CompactionRequest(model, pending, active);
		var original = conversation;
		var session = functionCallSession;
		long generation = chatSessionGeneration.incrementAndGet();
		var config = CompactionSettings.resolve(model, original);
		meterVersion++;
		compactionControls.compactButton.setEnabled(false);
		btnSettings.setEnabled(false);
		if (request.manual() || force) compactionControls.progress("Preparing");
		btnSend.setText("\u23F9");
		var display = btnSend.getDisplay();
		compactionJob = compactionWorker.submit(() -> {
			try {
				var plan = request.plan(original, config, force);
				var target = plan.target();
				if (plan.compact()) runOnUiThread(() -> {
					if (isCurrentChatSession(generation, original, session)) compactionControls.progress("Preparing");
				});
				boolean[] allowed = { true };
				if (plan.expanded() || target != model) {
					display.syncExec(() -> {
						allowed[0] = isCurrentChatSession(generation, original, session)
								&& (!plan.expanded() || MessageDialog.openQuestion(getSite().getShell(), "Switch model",
										"Native context belongs to a different deployment. Restore the locally saved history for "
										+ model.id() + (plan.over() ? " and compact it to fit?" : "?")))
								&& CompactionDialog.approve(getSite().getShell(), model, target,
										Compaction.containsImages(plan.staged()));
					});
				}
				if (!allowed[0]) {
					runOnUiThread(() -> { if (isCurrentChatSession(generation, original, session)) stopCompaction(); });
					return;
				}
				var result = request.execute(plan, status -> runOnUiThread(() -> {
					if (isCurrentChatSession(generation, original, session)) {
						compactionControls.progress(status);
						btnSend.setToolTipText(status + " • Click to cancel");
						getViewSite().getActionBars().getStatusLineManager().setMessage(status);
					}
				}));
				runOnUiThread(() -> {
					if (!isCurrentChatSession(generation, original, session)) return;
					try {
						if (plan.compact()) Activator.getDefault().saveContinuation(original, result);
					} catch (RuntimeException e) {
						compactionFailed(e, pending, active, force, model, request);
						return;
					}
					if (result != original) displayContinuation(result);
					if (request.manual()) stopCompaction();
					else request.resume(() -> dispatch(model, pending));
				});
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				runOnUiThread(() -> {
					if (isCurrentChatSession(generation, original, session)) compactionFailed(e, pending, active, force, model, request);
				});
			}
		});
	}

	private void compactionFailed(Exception e, ChatMessage pending, boolean active, boolean force,
			AiModelConnection model, CompactionRequest request) {
		compactionControls.showContext();
		String reason = StringUtils.defaultIfBlank(e.getMessage(), "Malformed provider response. Check the model configuration.");
		if (request.manual()) {
			stopCompaction();
			MessageDialog.openError(getSite().getShell(), "Could not compact conversation", reason);
			return;
		}
		int choice = new MessageDialog(getSite().getShell(), "Could not compact conversation", null, reason,
				MessageDialog.WARNING, new String[] { "Retry", "Send once without compaction", "Stop" }, 2).open();
		if (choice == 0) beginRequest(pending, active, force);
		else if (choice == 1) request.resume(() -> dispatch(model, pending));
		else stopCompaction();
	}

	private void displayContinuation(ChatConversation next) {
		conversation.removeListener(chatListener);
		chatListener.clearMessageRenderQueue();
		messageCallbackGenerations.clear();
		conversation = next;
		conversation.addListener(chatListener);
		chat.clearMessages();
		for (var message : next.getMessages()) next.notifyMessageAdded(message, false);
	}

	private void dispatch(AiModelConnection model, ChatMessage pending) {
		compactionJob = null;
		compactionControls.showContext();
		getViewSite().getActionBars().getStatusLineManager().setMessage(null);
		btnSend.setToolTipText("Stop response");
		if (Compaction.prepare(conversation, model)) displayContinuation(conversation);
		connection = model;
		if (pending != null) {
			externallyAddedContext.removeAll(pending.getContext());
			externallyAddedImages.removeAll(pending.getImageAttachments());
			if (userInput.get().equals(pending.getContent())) userInput.set("");
			conversation.addMessage(pending, true);
		}
		try {
			model.chat(conversation, settings.getMaxResponseTokens());
		} catch (RuntimeException e) {
			stopCompaction();
			MessageDialog.openError(getSite().getShell(), "Chat request failed", e.getMessage());
		}
	}

	private void stopCompaction() {
		chatSessionGeneration.incrementAndGet();
		if (compactionJob != null) compactionJob.cancel(true);
		compactionJob = null;
		compactionControls.showContext();
		connection = null;
		btnSettings.setEnabled(true);
		btnSend.setText("\u25B6");
		btnSend.setToolTipText("Send message (Ctrl + Enter)");
		getViewSite().getActionBars().getStatusLineManager().setMessage(null);
		refreshCompaction();
	}

	private void editHandoff(ChatMessage message) {
		var dialog = new org.eclipse.jface.dialogs.InputDialog(getSite().getShell(), "Edit continuation handoff",
				"Changes apply to future requests. Later messages and the draft are preserved.", message.getContent(),
				value -> value.isBlank() ? "The handoff cannot be empty." : null) {
			@Override
			protected int getInputTextStyle() { return SWT.MULTI | SWT.WRAP | SWT.BORDER | SWT.V_SCROLL; }

			@Override
			protected Control createDialogArea(Composite parent) {
				var area = super.createDialogArea(parent);
				var data = new GridData(SWT.FILL, SWT.FILL, true, true);
				data.widthHint = 620;
				data.heightHint = 330;
				getText().setLayoutData(data);
				return area;
			}
		};
		if (dialog.open() == Dialog.OK) {
			message.setContent(dialog.getValue());
			Compaction.invalidateReplay(conversation);
			displayContinuation(conversation);
			Activator.getDefault().addOrUpdateChatHistory(conversation);
			refreshCompaction();
		}
	}

	private boolean isChatFlowBusy() {
		return compactionJob != null || connection != null
				|| (functionCallSession != null && functionCallSession.isToolExecutionRunning());
	}

	private void sendMessageOrAbortChat() {
		if (compactionJob != null) {
			stopCompaction();
			return;
		}
		if (isChatFlowBusy()) {
			boolean toolExecutionWasRunning = functionCallSession != null && functionCallSession.isToolExecutionRunning();
			abortChat();

			// Preserve the old behavior for aborting model responses, but do not apply
			// changes immediately while a tool job is being canceled. The job may not have
			// observed cancellation yet, so applying here would race with pending changes
			// still being produced by the background job.
			if (!toolExecutionWasRunning) {
				applyPendingChanges();
			}
			return;
		}

		ChatMessage chatMessage = new ChatMessage(Role.USER, userInput.get());

		String consoleSelection = ConsolePageParticipant.getSelectedText();
		if (StringUtils.isNotBlank(consoleSelection)) {
			Point selectionRange = Optional.ofNullable(ConsolePageParticipant.getSelectionRange()).orElse(new Point(0, 0));
			String consoleName = Optional.ofNullable(ConsolePageParticipant.getConsoleName()).orElse("Console Log");
			externallyAddedContext.add(new MessageContext(consoleName, RangeType.OFFSET, selectionRange.x,
					selectionRange.x + selectionRange.y, consoleSelection));
		}

		externallyAddedContext.forEach(ctx -> addContextToMessageIfNotDuplicate(chatMessage, ctx));
		addSelectionAsContext(chatMessage);
		chatMessage.getImageAttachments().addAll(externallyAddedImages);

		if (!hasMessagePayload(chatMessage)) {
			return;
		}

		conversation.getOptions().put(REASONING_ENABLED, settings.isReasoningSupportedAndEnabled());
		conversation.getOptions().put(REASONING_BUDGET_TOKENS, settings.getReasoningTokens());
		conversation.getOptions().put(REASONING_EFFORT, settings.getEffectiveReasoningEffort());
		conversation.getOptions().put(TOOLS_ENABLED, settings.isToolsEnabled());
		conversation.getOptions().put(TOOL_PROFILE, settings.getToolProfile());

		beginRequest(chatMessage, false, false);
	}

	private boolean hasMessagePayload(ChatMessage chatMessage) {
		return StringUtils.isNotBlank(chatMessage.getContent()) || !chatMessage.getContext().isEmpty()
				|| !chatMessage.getImageAttachments().isEmpty();
	}


	private void runOnUiThread(Runnable runnable) {
		Display display = Display.getDefault();
		if (display == null || display.isDisposed() || runnable == null) {
			return;
		}
		if (Display.getCurrent() == display) {
			runnable.run();
		} else {
			display.asyncExec(runnable);
		}
	}

	private boolean isCurrentChatSession(long generation, ChatConversation expectedConversation,
			FunctionCallSession expectedSession) {
		return !disposed && chatSessionGeneration.get() == generation && conversation == expectedConversation
				&& functionCallSession == expectedSession && chat != null && !chat.isDisposed();
	}

	private boolean isCurrentMessageCallback(ChatMessage message) {
		if (disposed || message == null) {
			return false;
		}
		Long messageGeneration = messageCallbackGenerations.get(message.getId());
		return messageGeneration == null || messageGeneration.longValue() == chatSessionGeneration.get();
	}

	private void resetToolSessionForNewConversation() {
		FunctionCallSession oldSession = functionCallSession;
		if (oldSession != null) {
			oldSession.cancelToolExecution();
			if (!oldSession.isToolExecutionRunning()) {
				oldSession.clearPendingChanges();
			}
		}
		functionCallSession = new FunctionCallSession();
	}

	private void abortChat() {
		if (connection != null) {
			connection.abortChat();
		}
		if (functionCallSession != null) {
			functionCallSession.cancelToolExecution();
		}
		chatSessionGeneration.incrementAndGet();

		runOnUiThread(() -> {
			chat.markAllMessagesFinished();

			// Set text to "▶️"
			btnSend.setText("\u25B6");
		});

		connection = null;
		addConversationToHistory();
	}

	public void editChat(String messageUuidString) {
		Display.getDefault().syncExec(() -> {
			if (isChatFlowBusy()) {
				Log.logInfo("ChatView: Ignoring edit request because chat/tool execution is already running.");
				return;
			}

			UUID messageUuid = UUID.fromString(messageUuidString);
			for (var message : conversation.getMessages()) {
				if (messageUuid.equals(message.getId()) && conversation.isHandoff(message)) {
					if (conversation.getNativeWindow() == null) editHandoff(message);
					return;
				}
			}
			Compaction.invalidateReplay(conversation);
			getExternallyAddedContext().clear();
			getExternallyAddedImages().clear();

			ChatConversation oldConvo = conversation;
			List<ChatMessage> messages = oldConvo.getMessages();

			int editIndex = -1;
			for (int i = messages.size() - 1; i >= 0; i--) {
				if (messageUuid.equals(messages.get(i).getId())) {
					editIndex = i;
					break;
				}
			}

			if (editIndex < 0) {
				Log.logError("ChatView: Cannot edit message. Message not found for UUID: " + messageUuidString);
				return;
			}

			ChatMessage msgToEdit = messages.get(editIndex);

			// Treat the conversation as new history-wise, but only after we know the edit is valid.
			conversation.setConversationId(null);

			for (int i = messages.size() - 1; i >= editIndex; i--) {
				messages.remove(i);
			}

			replaceChat(oldConvo);

			userInput.set(StringUtils.defaultString(msgToEdit.getContent()));
			getExternallyAddedContext().addAll(msgToEdit.getContext());
			getExternallyAddedImages().addAll(msgToEdit.getImageAttachments());
		});
	}

	private void addSelectionAsContext(ChatMessage chatMessage) {
		IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		if (window == null) {
			return;
		}
		IWorkbenchPage page = window.getActivePage();
		if (page == null) {
			return;
		}
		IEditorPart editor = page.getActiveEditor();
		if (editor == null || !(editor instanceof ITextEditor)) {
			return;
		}
		ITextEditor textEditor = (ITextEditor) editor;
		ISelectionProvider selectionService = textEditor.getSelectionProvider();
		ISelection selection = selectionService.getSelection();
		if (!selection.isEmpty() && selection instanceof ITextSelection textSelection) {
			String selectedText = textSelection.getText();
			if (StringUtils.isBlank(selectedText)) {
				return;
			}

			IEditorInput editorInput = textEditor.getEditorInput();
			String fileName;
			if (editorInput instanceof IFileEditorInput fi) {
				fileName = fi.getFile().getFullPath().toString();
			} else {
				fileName = editorInput.getName();
			}

			int startLine = textSelection.getStartLine();
			int endLine = textSelection.getEndLine();
			addContextToMessageIfNotDuplicate(chatMessage, fileName, RangeType.LINE, startLine + 1, endLine + 1,
					selectedText);
		}
	}

	public void addContextToMessageIfNotDuplicate(ChatMessage chatMessage, String fileName, RangeType rangeType,
			int start, int end, String selectedText) {
		MessageContext newCtx = new MessageContext(fileName, rangeType, start, end, selectedText);
		addContextToMessageIfNotDuplicate(chatMessage, newCtx);
	}

	private void addContextToMessageIfNotDuplicate(ChatMessage chatMessage, MessageContext newCtx) {
		boolean duplicate = false;
		for (MessageContext ctx : chatMessage.getContext()) {
			if (newCtx.isDuplicate(ctx)) {
				duplicate = true;
			}
		}
		if (!duplicate) {
			chatMessage.getContext().add(newCtx);
		}
	}

	private void clearChatInternal(ChatConversation replacement) {
		if (compactionJob != null) stopCompaction();
		btnSettings.setEnabled(true);
		chatSessionGeneration.incrementAndGet();

		if (connection != null) {
			connection.abortChat();
			connection = null;
		}
		resetToolSessionForNewConversation();
		conversation.removeListener(chatListener);
		conversation = replacement;
		conversation.addListener(chatListener);
		externallyAddedContext.clear();
		externallyAddedImages.clear();
		chatListener.clearMessageRenderQueue();
		messageCallbackGenerations.clear();
		chat.reset();
		userInput.set("");
		refreshCompaction();

		if (!replacement.getMessages().isEmpty()) {
			ProgressAdapter listener = new ProgressAdapter() {
				@Override
				public void completed(ProgressEvent event) {
					if (conversation != replacement) {
						chat.removeProgressListener(this);
						return;
					}
					List<ChatMessage> messages = new ArrayList<>(replacement.getMessages());
					messages.forEach(m -> conversation.notifyMessageAdded(m, false));
					chat.removeProgressListener(this);
				}
			};
			chat.addProgressListener(listener);
		}
	}

	private void clearChat() {
		clearChatInternal(createNewChatConversation());
	}

	private void replaceChat(ChatConversation replacement) {
		clearChatInternal(replacement);

		// Sync current settings into loaded conversation (for backward compatibility
		// with conversations saved before new options were added)
		conversation.getOptions().put(REASONING_ENABLED, settings.isReasoningSupportedAndEnabled());
		conversation.getOptions().put(REASONING_BUDGET_TOKENS, settings.getReasoningTokens());
		conversation.getOptions().put(REASONING_EFFORT, settings.getEffectiveReasoningEffort());
		conversation.getOptions().put(TOOLS_ENABLED, settings.isToolsEnabled());
		conversation.getOptions().put(TOOL_PROFILE, settings.getToolProfile());
	}

	private ChatConversation createNewChatConversation() {
		ChatConversation res = new ChatConversation();

		if (settings.getPromptTemplate() != null) {
			res.addOrReplaceSystemMessage(settings.getPromptTemplate().getPrompt());
		}

		return res;
	}

	private static List<MessageContext> getExternallyAddedContext() {
		return externallyAddedContext;
	}

	private static List<ImageAttachment> getExternallyAddedImages() {
		return externallyAddedImages;
	}

	public static void addContext(MessageContext newCtx) {
		boolean isDuplicate = false;
		for (MessageContext ctx : getExternallyAddedContext()) {
			isDuplicate |= newCtx.isDuplicate(ctx);
		}
		if (!isDuplicate) {
			getExternallyAddedContext().add(newCtx);
		}
	}

	public static void addImageAttachment(ImageAttachment imageAttachment) {
		if (imageAttachment != null) {
			getExternallyAddedImages().add(imageAttachment);
		}
	}

	private class OnClickFunction extends BrowserFunction {

		public OnClickFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments[0] instanceof String str && !StringUtils.isBlank(str)) {
				if (str.startsWith("edit:")) {
					String messageUuid = str.substring("edit:".length());
					editChat(messageUuid);
				} else if (str.startsWith("copy:")) {
					String messageUuid = str.substring("copy:".length());
					copyMessageToClipboard(messageUuid);
				} else if (str.startsWith("apply:")) {
					String encodedCode = str.substring("apply:".length());
					applyCodeToEditor(encodedCode);
				} else if (str.startsWith("attachment:")) { // Add this case
					String attachmentUuid = str.substring("attachment:".length());
					openAttachmentDialog(attachmentUuid);
				} else if (str.startsWith("image:")) {
					String imageUuid = str.substring("image:".length());
					openImageAttachmentDialog(imageUuid);
				} else if (str.startsWith("reexecute:")) {
					String messageUuid = str.substring("reexecute:".length());
					reexecute(messageUuid);
				}
			}
			return null;
		}
	}

	private void openAttachmentDialog(String attachmentUuid) {
		MessageContext ctx = findContextByUuid(attachmentUuid);
		if (ctx != null) {
			MessageContextDialog dlg = new MessageContextDialog(getSite().getShell(), ctx);
			dlg.open();
		}
	}

	private void openImageAttachmentDialog(String imageUuid) {
		ImageAttachment image = findImageAttachmentByUuid(imageUuid);
		openImageAttachmentDialog(image);
	}

	private void openImageAttachmentDialog(ImageAttachment image) {
		if (image != null) {
			ImageAttachmentDialog dlg = new ImageAttachmentDialog(getSite().getShell(), image);
			dlg.open();
		}
	}

	private MessageContext findContextByUuid(String uuidString) {
		try {
			UUID uuid = UUID.fromString(uuidString);
			for (ChatMessage message : conversation.getMessages()) { // Access messages directly
				for (MessageContext ctx : message.getContext()) {
					if (uuid.equals(ctx.getUuid())) {
						return ctx;
					}
				}
			}
		} catch (IllegalArgumentException e) {
			Activator.logError("Invalid UUID format: " + uuidString, e);
		}
		return null;
	}

	private ImageAttachment findImageAttachmentByUuid(String uuidString) {
		try {
			UUID uuid = UUID.fromString(uuidString);
			for (ChatMessage message : conversation.getMessages()) {
				for (ImageAttachment image : message.getImageAttachments()) {
					if (uuid.equals(image.getUuid())) {
						return image;
					}
				}
			}
		} catch (IllegalArgumentException e) {
			Activator.logError("Invalid UUID format: " + uuidString, e);
		}
		return null;
	}

	public void copyMessageToClipboard(String messageUuidString) {
		UUID messageUuid = UUID.fromString(messageUuidString);

		// Find the message with the given UUID
		Optional<ChatMessage> messageOpt = conversation.getMessages().stream()
				.filter(msg -> messageUuid.equals(msg.getId())).findFirst();

		if (messageOpt.isPresent()) {
			ChatMessage message = messageOpt.get();

			// Copy to clipboard using SWT
			Clipboard clipboard = new Clipboard(Display.getDefault());
			TextTransfer textTransfer = TextTransfer.getInstance();

			clipboard.setContents(new Object[] { ChatMarkdownExporter.exportMessage(message) },
					new Transfer[] { textTransfer });
			clipboard.dispose();
		}
	}

	/**
	 * Copies the entire chat conversation to clipboard in markdown format. Includes
	 * all messages with their roles, content, context, and tool calls.
	 */
	/**
	 * Attaches the context menu that configures what {@link #copyEntireChatToClipboard()}
	 * puts on the clipboard.
	 */
	private void addCopyOptionsMenu(Button btnCopyAll) {
		btnCopyAll.addMenuDetectListener(event -> {
			IPreferenceStore store = Activator.getDefault().getPreferenceStore();
			Menu menu = new Menu(btnCopyAll.getShell(), SWT.POP_UP);

			MenuItem reasoningItem = new MenuItem(menu, SWT.CHECK);
			reasoningItem.setText("Include reasoning");
			reasoningItem.setSelection(store.getBoolean(PreferenceConstants.CHAT_COPY_INCLUDE_REASONING));
			reasoningItem.addListener(SWT.Selection, evt -> store
					.setValue(PreferenceConstants.CHAT_COPY_INCLUDE_REASONING, reasoningItem.getSelection()));

			new MenuItem(menu, SWT.SEPARATOR);

			ToolCallDetail currentDetail = ToolCallDetail
					.fromString(store.getString(PreferenceConstants.CHAT_COPY_TOOL_CALL_DETAIL), ToolCallDetail.DETAILED);
			for (ToolCallDetail detail : ToolCallDetail.values()) {
				MenuItem detailItem = new MenuItem(menu, SWT.RADIO);
				detailItem.setText("Tool calls: " + detail.name().toLowerCase());
				detailItem.setSelection(detail == currentDetail);
				detailItem.addListener(SWT.Selection, evt -> {
					if (detailItem.getSelection()) {
						store.setValue(PreferenceConstants.CHAT_COPY_TOOL_CALL_DETAIL, detail.name());
					}
				});
			}

			menu.setLocation(event.x, event.y);
			menu.setVisible(true);
		});
	}

	public void copyEntireChatToClipboard() {
		String markdown = ChatMarkdownExporter.exportConversation(conversation, new Date(),
				ChatCopyOptions.fromPreferences());
		if (StringUtils.isBlank(markdown)) {
			// Optionally show a message that there's nothing to copy
			return;
		}

		// Copy to clipboard
		Clipboard clipboard = new Clipboard(Display.getDefault());
		TextTransfer textTransfer = TextTransfer.getInstance();
		clipboard.setContents(new Object[] { markdown }, new Transfer[] { textTransfer });
		clipboard.dispose();

		// Optional: Show confirmation message
		// You could add a status bar message or toast notification here
	}

	/**
	 * Formats the role enum to a user-friendly string for markdown headers.
	 */
	private String formatRoleHeader(Role role) {
		switch (role) {
		case USER:
			return "User";
		case ASSISTANT:
			return "Assistant";
		case SYSTEM:
			return "System";
		case TOOL_SUMMARY:
			return "Tool Summary";
		default:
			return role.toString();
		}
	}

	/**
	 * Applies code from the chat to the current editor, minimizing undo steps.
	 * <p>
	 * The implementation reduces undo/redo fragmentation by:
	 * <ul>
	 * <li>Wrapping all changes in a single compound operation via
	 * DocumentUndoManagerRegistry</li>
	 * <li>Using a two-phase formatting approach where text is formatted in memory
	 * first</li>
	 * <li>Applying the formatted result as a single document edit rather than
	 * multiple edits</li>
	 * </ul>
	 * This ensures that code application and formatting appear as one atomic
	 * operation in the editor's undo history, improving usability.
	 * 
	 * @param encodedCode URL-encoded string containing the code to apply
	 */
	public void applyCodeToEditor(String encodedCode) {
		try {
			String codeContent = java.net.URLDecoder.decode(encodedCode, StandardCharsets.UTF_8.name());

			// Get the active editor
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window == null) {
				return;
			}

			IWorkbenchPage page = window.getActivePage();
			if (page == null) {
				return;
			}

			IEditorPart editor = page.getActiveEditor();
			if (editor == null || !(editor instanceof ITextEditor)) {
				return;
			}

			ITextEditor textEditor = (ITextEditor) editor;
			IDocument document = textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());

			if (document == null) {
				return;
			}

			// Get the current selection or cursor position
			ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
			if (selectionProvider == null) {
				return;
			}

			ISelection selection = selectionProvider.getSelection();
			if (selection instanceof ITextSelection) {
				ITextSelection textSelection = (ITextSelection) selection;

				final int offset;
				final int length;

				if (textSelection.getLength() > 0) {
					// Replace the selected text
					offset = textSelection.getOffset();
					length = textSelection.getLength();
				} else {
					// Insert at cursor position
					offset = textSelection.getOffset();
					length = 0;
				}

				// Execute the edit on the UI thread
				Display.getDefault().asyncExec(() -> {
					try {
						// Get undo manager to create a single undoable operation
						IDocumentUndoManager undoManager = DocumentUndoManagerRegistry.getDocumentUndoManager(document);

						// Store original length
						int originalDocumentLength = document.getLength();

						// Begin a single compound change
						undoManager.beginCompoundChange();

						try {
							// Apply the code change
							document.replace(offset, length, codeContent);

							// Format the code using a non-document-modifying approach
							String formattedText = getFormattedText(document.get(), offset, codeContent.length());
							if (formattedText != null) {
								// Apply the formatted text as a single change
								document.replace(offset, codeContent.length(), formattedText);
							} else {
								// Fallback to traditional formatting if above fails
								formatCode(document, offset, codeContent.length());
							}

							// Calculate the formatted region's size
							int formattedLength = document.getLength() - (originalDocumentLength - length);

							// Select the entire applied and formatted code
							textEditor.selectAndReveal(offset, formattedLength);
						} finally {
							// End the compound change
							undoManager.endCompoundChange();
						}
					} catch (BadLocationException e) {
						Activator.logError("Error applying code to editor", e);
					}
				});
			}
		} catch (Exception e) {
			Activator.logError("Error processing code application", e);
		}
	}

	/**
	 * Gets formatted text without directly modifying the document. This allows us
	 * to apply the formatting as a single edit operation.
	 * 
	 * @param documentContent The full document content
	 * @param offset          The offset of the text to format
	 * @param length          The length of text to format
	 * @return Formatted text or null if formatting failed
	 */
	private String getFormattedText(String documentContent, int offset, int length) {
		try {
			CodeFormatter formatter = ToolFactory.createCodeFormatter(null);
			if (formatter != null) {
				TextEdit edit = formatter.format(CodeFormatter.K_COMPILATION_UNIT, documentContent, offset, length, 0,
						null);
				if (edit != null) {
					// Create a document with the same content to apply the edits to
					Document tempDocument = new Document(documentContent);
					edit.apply(tempDocument);

					// Extract only the formatted region
					return tempDocument.get(offset, length + (tempDocument.getLength() - documentContent.length()));
				}
			}
		} catch (Exception e) {
			Activator.logError("Error in getFormattedText", e);
		}
		return null;
	}

	/**
	 * Fallback formatting method - applies edits directly to the document
	 */
	private void formatCode(IDocument document, int offset, int length) {
		CodeFormatter formatter = ToolFactory.createCodeFormatter(null);
		if (formatter != null) {
			TextEdit edit = formatter.format(CodeFormatter.K_COMPILATION_UNIT, document.get(), offset, length, 0, null);
			if (edit != null) {
				try {
					edit.apply(document);
				} catch (MalformedTreeException | BadLocationException e) {
					Activator.logError("Error formatting code", e);
				}
			}
		}
	}

	private MessageContentWithReasoning splitThoughtsFromMessage(ChatMessage message) {
		return ReasoningSplitter.split(message);
	}

	private MessageContentWithReasoning splitThoughtsFromMessage(MessageRenderSnapshot message) {
		return ReasoningSplitter.split(message.getContent(), message.getThinkingContent(),
				message.isThinkingComplete());
	}

	private MessageContentWithReasoning splitThoughtsFromMessage(String content) {
		return ReasoningSplitter.split(content);
	}

	@Override
	public void dispose() {
		disposed = true;
		compactionWorker.shutdownNow();
		chatSessionGeneration.incrementAndGet();

		if (connection != null) {
			connection.abortChat();
			connection = null;
		}
		if (functionCallSession != null) {
			functionCallSession.cancelToolExecution();
			if (!functionCallSession.isToolExecutionRunning()) {
				functionCallSession.clearPendingChanges();
			}
		}

		chatListener.clearMessageRenderQueue();
		messageCallbackGenerations.clear();
		messageRenderExecutor.shutdownNow();
		executorService.shutdownNow();
		if (imageAttachmentImage != null && !imageAttachmentImage.isDisposed()) {
			imageAttachmentImage.dispose();
		}
		super.dispose();
	}

	private Image createImageAttachmentImage() {
		Image image = new Image(Display.getDefault(), 18, 18);
		GC gc = new GC(image);
		try {
			gc.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));
			gc.fillRectangle(0, 0, 18, 18);
			gc.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
			gc.drawRectangle(1, 1, 15, 15);
			gc.drawOval(4, 4, 3, 3);
			gc.drawLine(2, 15, 7, 10);
			gc.drawLine(7, 10, 11, 13);
			gc.drawLine(11, 13, 16, 7);
		} finally {
			gc.dispose();
		}
		return image;
	}

	private void createPaperclipBase64() {
		ImageData imageData = paperclipImage.getImageData();
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		org.eclipse.swt.graphics.ImageLoader imageLoader = new org.eclipse.swt.graphics.ImageLoader();
		imageLoader.data = new ImageData[] { imageData };
		imageLoader.save(baos, SWT.IMAGE_PNG);

		paperclipBase64 = java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
	}

	private static final String APPLY_FAILED_MESSAGE = "The change could NOT be applied; the file is unchanged. "
			+ "Do not assume your edit took effect.";
	private static final String APPLY_REJECTED_MESSAGE = "You rejected these changes; the files are unchanged.";

	/**
	 * Corrects the recorded tool results after applying the accumulated changes did
	 * not succeed, so neither the model nor a resumed conversation is left with
	 * results claiming a change that never reached the file, and re-renders the
	 * affected messages.
	 *
	 * @return a future that completes once the corrected messages have been
	 *         rendered.
	 */
	private CompletableFuture<Void> correctChangeResults(FunctionCallSession session,
			ChatConversation targetConversation, List<UUID> changedMessageIds, ChangeApplicationResult res) {
		if (res == ChangeApplicationResult.SUCCESS || session == null || targetConversation == null
				|| changedMessageIds == null || changedMessageIds.isEmpty()) {
			return CompletableFuture.completedFuture(null);
		}

		boolean rejected = res == ChangeApplicationResult.CANCEL;
		Set<UUID> ids = new HashSet<>(changedMessageIds);
		List<ChatMessage> messages = targetConversation.getMessages().stream().filter(m -> ids.contains(m.getId()))
				.collect(Collectors.toList());

		List<ChatMessage> modified = session.overwriteChangeResults(messages, rejected ? "Rejected" : "Error",
				rejected ? "Rejected by User" : "Apply Failed",
				rejected ? APPLY_REJECTED_MESSAGE : APPLY_FAILED_MESSAGE);

		if (chatListener == null) {
			return CompletableFuture.completedFuture(null);
		}

		List<CompletableFuture<Void>> flushes = new ArrayList<>();
		for (ChatMessage modifiedMessage : modified) {
			flushes.add(chatListener.queueMessageRender(modifiedMessage, true));
		}
		return CompletableFuture.allOf(flushes.toArray(new CompletableFuture[flushes.size()]));
	}

	/**
	 * Applies the pending changes of a session that has no continuation to the
	 * model, correcting the recorded results if the apply failed or was rejected.
	 */
	private void applyPendingChangesAndCorrectResults(FunctionCallSession session,
			ChatConversation targetConversation) {
		List<UUID> changedMessageIds = new ArrayList<>(session.getMessagesWithPendingChanges());
		ChangeApplicationResult res = session.applyPendingChanges();
		correctChangeResults(session, targetConversation, changedMessageIds, res);
	}

	private void applyPendingChanges() {
		applyPendingChanges(functionCallSession, conversation);
	}

	private void applyPendingChanges(FunctionCallSession session, ChatConversation targetConversation) {
		if (session == null || targetConversation == null) {
			return;
		}

		// Apply pending changes after all function calls are done.
		if (session.hasPendingChanges()) {
			// 1. Identify the sequence of tool calls that just finished.
			Set<UUID> messagesWithPendingChanges = new HashSet<>(session.getMessagesWithPendingChanges());
			List<ChatMessage> toolCallSequence = new ArrayList<>();
			targetConversation.getMessages().stream().filter(m -> messagesWithPendingChanges.contains(m.getId()))
					.forEach(toolCallSequence::add);

			// 2. Create the new TOOL_SUMMARY message
			// Get the detailed summary from the session
			String summaryContent = session.getPendingChangesSummary();
			ChatMessage summaryMessage = new ChatMessage(Role.TOOL_SUMMARY, summaryContent);

			// 3. Populate the summary message with the IDs of the calls
			for (ChatMessage msg : toolCallSequence) {
				if (msg.hasFunctionCalls()) {
					summaryMessage.getSummarizedToolCallIds().add(msg.getId());
				}
			}

			// 4. Add the summary message to the conversation
			targetConversation.addMessage(summaryMessage, false); // false because it's a final message

			// 5. Trigger the refactoring dialog as before
			applyPendingChangesAndCorrectResults(session, targetConversation);
		}
	}

	private String ONCLICK_LISTENER = "document.onmousedown = function(e) {" + "if (!e) {e = window.event;} "
			+ "if (e) {var target = e.target || e.srcElement; " + "var elementId = target.id ? target.id : 'no-id';"
			+ "elementClicked(elementId);}}";
}
