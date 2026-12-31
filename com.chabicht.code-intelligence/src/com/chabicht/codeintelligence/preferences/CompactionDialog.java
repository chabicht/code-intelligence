package com.chabicht.codeintelligence.preferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.apiclient.AiModel;
import com.chabicht.code_intelligence.apiclient.AiModelConnection;
import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.CompactionSettings.Strategy;
import com.chabicht.code_intelligence.apiclient.ConnectionFactory;
import com.chabicht.code_intelligence.model.PromptType;

public class CompactionDialog extends Dialog {
	private static final String APPROVALS = "compaction.approvals";
	private final String source;
	private final CompactionSettings inherited;
	private final Button[] overrides = new Button[6];
	private final boolean global;
	private CompactionSettings result;
	private Combo automatic, strategy, prompt;
	private Text threshold, model, keep;
	private Composite panel;

	public CompactionDialog(Shell shell, String source, CompactionSettings inherited, CompactionSettings initial,
			boolean global) {
		super(shell);
		this.source = source;
		this.inherited = inherited;
		this.result = initial;
		this.global = global;
	}

	public CompactionSettings result() { return result; }

	@Override
	protected Control createDialogArea(Composite parent) {
		getShell().setText(global ? "Compaction preferences" : "Compaction for " + source);
		panel = new Composite(parent, SWT.NONE);
		panel.setLayout(new GridLayout(3, false));
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		var effective = inherited.overlay(result);
		if (!global) note("Check a setting to override it for this chat and model. Uncheck to inherit.");
		automatic = choice(0, "Automatic", result.automatic(), effective.automatic() ? "Enabled" : "Disabled",
				"Enabled", "Disabled");
		threshold = field(1, "Trigger (%)", result.thresholdPercent(), effective.thresholdPercent().toString());
		strategy = choice(2, "Strategy", result.strategy(), effective.strategy().name(), "AUTO", "PORTABLE", "NATIVE");
		model = field(3, "Summary model", result.model(), effective.model());
		model.setMessage("Current model or connection/model");
		button(panel, "Browse models…", () -> {
			if (!model.isEnabled()) {
				overrides[3].setSelection(true);
				model.setEnabled(true);
			}
			browse(model);
		});
		List<String> prompts = new ArrayList<>();
		prompts.add("Built-in handoff");
		Activator.getDefault().loadPromptTemplates().stream()
				.filter(p -> p.isEnabled() && p.getType() == PromptType.COMPACTION)
				.forEach(p -> prompts.add(p.getName()));
		if (!inherited.prompt().isEmpty() && !prompts.contains(inherited.prompt())) prompts.add(inherited.prompt());
		if (!effective.prompt().isEmpty() && !prompts.contains(effective.prompt())) prompts.add(effective.prompt());
		prompt = choice(4, "Prompt", result.prompt(), effective.prompt().isEmpty() ? prompts.get(0) : effective.prompt(),
				prompts.toArray(String[]::new));
		keep = field(5, "Retain recent turns", result.keepRecentTurns(), effective.keepRecentTurns().toString());
		note("Auto prefers native compaction when available. Choosing a summary model or prompt uses Portable. "
				+ "Native continuations keep a local copy of the original context even if you delete the source chat.");
		button(panel, "Test compaction…", () -> {
			try {
				new CompactionTestDialog(getShell(), source, values(), null, global).open();
			} catch (RuntimeException e) {
				MessageDialog.openError(getShell(), "Compaction", e.getMessage());
			}
		});
		if (global) button(panel, "Revoke all transfer approvals", () -> {
			Activator.getDefault().getPreferenceStore().setToDefault(APPROVALS);
			MessageDialog.openInformation(getShell(), "Compaction", "Transfer approvals revoked.");
		});
		return panel;
	}

	private void note(String text) {
		Label label = new Label(panel, SWT.WRAP);
		var data = new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1);
		data.widthHint = 470;
		label.setLayoutData(data);
		label.setText(text);
	}

	static void button(Composite parent, String name, Runnable action) {
		Button button = new Button(parent, SWT.PUSH);
		button.setText(name);
		button.addListener(SWT.Selection, e -> action.run());
		button.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 3, 1));
	}

	static void browse(Text field) {
		List<AiModel> models = new ArrayList<>();
		for (var connection : ConnectionFactory.getApis()) {
			if (!connection.isEnabled()) continue;
			try {
				models.addAll(connection.getApiClient().getModels());
			} catch (RuntimeException e) {
				Activator.logError("Could not load models for " + connection.getName(), e);
			}
		}
		var dialog = new ModelSelectionDialog(field.getShell(), models);
		if (dialog.open() == OK) {
			var m = dialog.getSelectedModel();
			field.setText(m.getApiConnection().getName() + "/" + m.getId());
		}
	}

	private void label(int i, String name, Object value) {
		var check = overrides[i] = new Button(panel, SWT.CHECK);
		check.setSelection(value != null);
		check.setVisible(!global);
		check.setToolTipText("Override " + name);
		new Label(panel, SWT.NONE).setText(name);
	}

	private void bind(int i, Control field) {
		var data = new GridData(SWT.FILL, SWT.CENTER, true, false);
		data.widthHint = 260;
		field.setLayoutData(data);
		field.setEnabled(global || overrides[i].getSelection());
		overrides[i].addListener(SWT.Selection, e -> {
			boolean enabled = overrides[i].getSelection();
			field.setEnabled(enabled);
			if (!enabled) {
				switch (i) {
				case 0 -> automatic.select(inherited.automatic() ? 0 : 1);
				case 1 -> threshold.setText(inherited.thresholdPercent().toString());
				case 2 -> strategy.setText(inherited.strategy().name());
				case 3 -> model.setText(inherited.model());
				case 4 -> prompt.select(inherited.prompt().isEmpty() ? 0 : prompt.indexOf(inherited.prompt()));
				case 5 -> keep.setText(inherited.keepRecentTurns().toString());
				}
			}
		});
	}

	private Combo choice(int i, String name, Object value, String display, String... items) {
		label(i, name, value);
		Combo combo = new Combo(panel, SWT.READ_ONLY);
		combo.setItems(items);
		combo.setText(display);
		bind(i, combo);
		return combo;
	}

	private Text field(int i, String name, Object value, String display) {
		label(i, name, value);
		Text field = new Text(panel, SWT.BORDER);
		field.setText(display);
		bind(i, field);
		return field;
	}

	private boolean selected(int i) { return global || overrides[i].getSelection(); }

	private CompactionSettings values() {
		return new CompactionSettings(selected(0) ? automatic.getSelectionIndex() == 0 : null,
				selected(1) ? Integer.valueOf(threshold.getText().trim()) : null,
				selected(2) ? Strategy.valueOf(strategy.getText()) : null,
				selected(3) ? model.getText().trim() : null,
				selected(4) ? (prompt.getSelectionIndex() == 0 ? "" : prompt.getText()) : null,
				selected(5) ? Integer.valueOf(keep.getText().trim()) : null, null, null);
	}

	@Override
	protected void okPressed() {
		try {
			var value = values();
			var settings = inherited.overlay(value);
			if (!settings.model().isEmpty()) ConnectionFactory.forChat(settings.model());
			if (!global) settings.instructions(ConnectionFactory.forChat(source));
			result = value;
			super.okPressed();
		} catch (RuntimeException e) {
			MessageDialog.openError(getShell(), "Compaction settings", e.getMessage());
		}
	}

	public static String pairing(AiModelConnection source, AiModelConnection target) {
		try {
			String pair = source.deployment() + "\0" + target.deployment();
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pair.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean approve(Shell shell, AiModelConnection source, AiModelConnection target, boolean images) {
		if (source.getConn().getName().equals(target.getConn().getName())) return true;
		var store = Activator.getDefault().getPreferenceStore();
		String key = pairing(source, target);
		String saved = store.getString(APPROVALS);
		if (saved.contains(key)) return true;
		if (!MessageDialog.openQuestion(shell, "Allow compaction across connections?",
				"Send conversation text, file context, tool calls and results" + (images ? " and images" : "")
				+ " from " + source.id() + " (" + source.getConn().getBaseUri() + ") to " + target.id()
				+ " (" + target.getConn().getBaseUri() + ")?\n\nApproval includes future images for this pairing. "
				+ "Revoke access in Compaction preferences.")) return false;
		store.setValue(APPROVALS, saved + key + "\n");
		return true;
	}
}
