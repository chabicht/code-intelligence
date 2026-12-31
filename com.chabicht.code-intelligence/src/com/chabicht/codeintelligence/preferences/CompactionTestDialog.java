package com.chabicht.codeintelligence.preferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.chabicht.code_intelligence.apiclient.Compaction;
import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.CompactionSettings.Strategy;
import com.chabicht.code_intelligence.apiclient.ConnectionFactory;
import com.chabicht.code_intelligence.apiclient.ContextBudget;
import com.chabicht.code_intelligence.model.ChatConversation;
import com.chabicht.code_intelligence.model.ChatConversation.ChatMessage;
import com.chabicht.code_intelligence.model.ChatConversation.Role;

final class CompactionTestDialog extends Dialog {
	private final ExecutorService worker = Executors.newSingleThreadExecutor();
	private final String initialModel, editedPrompt;
	private final CompactionSettings settings;
	private final boolean global;
	private Text model, sample, output;
	private Button run;
	private Future<?> job;
	private int generation;

	CompactionTestDialog(Shell shell, String source, CompactionSettings settings, String editedPrompt, boolean global) {
		super(shell);
		setShellStyle(getShellStyle() | SWT.RESIZE);
		this.initialModel = source;
		this.settings = settings;
		this.editedPrompt = editedPrompt;
		this.global = global;
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		getShell().setText("Test compaction");
		Composite panel = new Composite(parent, SWT.NONE);
		panel.setLayout(new GridLayout(3, false));
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		new Label(panel, SWT.NONE).setText("Source model");
		model = new Text(panel, SWT.BORDER);
		model.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		model.setText(initialModel == null ? "" : initialModel);
		button(panel, "Browse…", () -> CompactionDialog.browse(model));
		sample = area(panel, SWT.NONE, 140);
		sample.setText("""
				User: Fix duplicate writes in src/cache/Store.java. Keep the public API and use ./mvn.sh -q verify.
				Assistant: I replaced containsKey followed by put with putIfAbsent in Store.write.
				CALL edit_file {"path":"src/cache/Store.java","old":"map.put(k,v)","new":"map.putIfAbsent(k,v)"}
				RESULT {"changed":true}
				CALL run_tests {"class":"StoreTest"}
				RESULT StoreTest.parallelWrites failed: expected 1 but was 2 at StoreTest.java:82.
				Assistant: I checked that the map is a ConcurrentHashMap. Two workers still construct the value
				before insertion. No change to the factory yet. Check whether computeIfAbsent is safe for recursive
				loads. The full test suite has not run and the working tree has unrelated changes in README.md.
				""");
		button(panel, "Preview request", () -> start(false));
		run = button(panel, "Run test", () -> start(true));
		button(panel, "Cancel request", this::cancel);
		output = area(panel, SWT.READ_ONLY, 230);
		output.setText("Preview the destination, instructions and sample before running. This test never saves history.");
		model.addModifyListener(e -> cancel());
		sample.addModifyListener(e -> cancel());
		run.setEnabled(false);
		panel.addDisposeListener(e -> worker.shutdownNow());
		return panel;
	}

	private Button button(Composite panel, String title, Runnable action) {
		Button b = new Button(panel, SWT.PUSH);
		b.setText(title);
		b.addListener(SWT.Selection, e -> action.run());
		return b;
	}

	private Text area(Composite panel, int flags, int height) {
		var text = new Text(panel, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | flags);
		var data = new GridData(SWT.FILL, SWT.FILL, true, true, 3, 1);
		data.widthHint = 620;
		data.heightHint = height;
		text.setLayoutData(data);
		return text;
	}

	private void cancel() {
		generation++;
		if (job != null) job.cancel(true);
		run.setEnabled(false);
		output.setText("Preview the current sample before running.");
	}

	private void start(boolean execute) {
		cancel();
		int id = generation;
		var display = getShell().getDisplay();
		String sourceId = model.getText();
		String input = sample.getText();
		output.setText("Checking model…");
		job = worker.submit(() -> {
			try {
				long start = System.nanoTime();
				var source = ConnectionFactory.forChat(sourceId);
				var rules = source.profile().compaction();
				var config = global ? CompactionSettings.DEFAULT.overlay(settings).overlay(rules)
						: CompactionSettings.global().overlay(rules).overlay(settings);
				if (editedPrompt != null) config = config.overlay(new CompactionSettings(null, null, Strategy.PORTABLE,
						null, "Edited prompt", 0, null, null));
				String prompt = editedPrompt == null ? config.instructions(source) : editedPrompt;
				if (prompt.isBlank() || input.isBlank()) throw new IllegalArgumentException("Provide instructions and a sample.");
				var target = config.destination(source);
				var strategy = Compaction.strategy(config, ContextBudget.resolve(source, true));
				if (!execute) {
					String preview = strategy + "   " + source.id() + " → " + target.id() + "\n\n"
							+ (strategy == Strategy.NATIVE ? "Provider-managed compaction" : prompt) + "\n\n" + input;
					display.asyncExec(() -> {
						if (output.isDisposed() || generation != id) return;
						output.setText(preview);
						run.setEnabled(true);
					});
					return;
				}
				boolean[] approved = { false };
				display.syncExec(() -> {
					if (!output.isDisposed() && generation == id)
						approved[0] = CompactionDialog.approve(getShell(), source, target, false);
				});
				if (!approved[0]) {
					show(id, "Transfer canceled.", display);
					return;
				}
				var chat = new ChatConversation();
				for (var part : input.split("(?m)(?=^(?:User|Assistant): )")) {
					boolean assistant = part.startsWith("Assistant: ");
					chat.addMessage(new ChatMessage(assistant ? Role.ASSISTANT : Role.USER,
							part.replaceFirst("^(User|Assistant): ", "")), false);
				}
				var next = Compaction.sample(chat, source, target, config, prompt, s -> show(id, s, display));
				var handoff = next.getMessages().stream().filter(next::isHandoff).findFirst().orElseThrow();
				show(id, (next.getNativeWindow() == null ? "Portable" : "Native") + " • Estimated tokens "
						+ ContextBudget.estimate(source, chat) + " → " + ContextBudget.estimate(source, next)
						+ " • " + (System.nanoTime() - start) / 1000000 + " ms\n\n" + handoff.getContent(), display);
			} catch (Exception e) {
				show(id, "Could not compact sample. " + e.getMessage(), display);
			}
		});
	}

	private void show(int id, String message, org.eclipse.swt.widgets.Display display) {
		display.asyncExec(() -> {
			if (!output.isDisposed() && generation == id) output.setText(message);
		});
	}
}
