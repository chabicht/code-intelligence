package com.chabicht.code_intelligence.chat;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.LocalResourceManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ProgressBar;

import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.ContextBudget;

final class CompactionControls {
	final Button compactButton;
	final Canvas contextBar;
	final Label status;
	private final Composite row, meter;
	private final ProgressBar activity;
	private final StackLayout stack = new StackLayout();
	private int fill = -1, marker;
	private String description;

	CompactionControls(Composite toolbar, Composite composer, boolean dark, int buttonSize, Runnable run) {
		compactButton = new Button(toolbar, SWT.PUSH);
		var resources = new LocalResourceManager(JFaceResources.getResources(), toolbar);
		compactButton.setImage(resources.create(ImageDescriptor.createFromFile(getClass(),
				String.format("/icons/compactor_%s.png", dark ? "dark" : "light"))));
		var buttonData = new GridData(SWT.FILL, SWT.TOP, false, false);
		buttonData.widthHint = buttonData.heightHint = buttonSize;
		compactButton.setLayoutData(buttonData);
		compactButton.setToolTipText("Compact conversation and continue automatically in a new chat");
		compactButton.addListener(SWT.Selection, e -> run.run());

		row = new Composite(composer, SWT.NONE);
		var layout = new GridLayout(2, false);
		layout.marginHeight = layout.marginWidth = 0;
		row.setLayout(layout);
		var data = new GridData(SWT.FILL, SWT.CENTER, true, false);
		data.widthHint = 0;
		row.setLayoutData(data);
		status = new Label(row, SWT.NONE);
		status.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		meter = new Composite(row, SWT.NONE);
		meter.setLayout(stack);
		var size = new GridData(SWT.FILL, SWT.CENTER, true, false);
		size.heightHint = 10;
		size.widthHint = 0;
		meter.setLayoutData(size);
		activity = new ProgressBar(meter, SWT.HORIZONTAL | SWT.INDETERMINATE);
		contextBar = new Canvas(meter, SWT.BORDER | SWT.DOUBLE_BUFFERED);
		contextBar.addPaintListener(e -> {
			if (fill < 0) return;
			var bounds = contextBar.getClientArea();
			int color = fill >= 95 ? SWT.COLOR_RED : fill >= marker ? SWT.COLOR_DARK_YELLOW : SWT.COLOR_DARK_GREEN;
			e.gc.setBackground(contextBar.getDisplay().getSystemColor(color));
			e.gc.fillRectangle(0, 0, bounds.width * fill / 100, bounds.height);
			int x = (bounds.width - 1) * marker / 100;
			e.gc.drawLine(x, 0, x, bounds.height);
		});
		showContext();
	}

	void progress(String phase) {
		status.setText("Compacting… " + phase);
		status.setToolTipText("Use Stop to cancel compaction.");
		compactButton.setToolTipText(status.getText());
		stack.topControl = activity;
		row.layout(true, true);
	}

	void showContext() {
		status.setText(description == null ? "Checking context size…" : fill < 0 ? "Context size unknown" : "Context");
		status.setToolTipText(description);
		compactButton.setToolTipText("Compact conversation and continue automatically in a new chat");
		stack.topControl = fill < 0 ? null : contextBar;
		contextBar.setToolTipText(description);
		row.layout(true, true);
		contextBar.redraw();
	}

	void update(CompactionSettings config, ContextBudget budget, int tokens) {
		marker = config.thresholdPercent();
		fill = budget.capacity() == 0 ? -1 : (int) Math.min(100, 100L * tokens / budget.capacity());
		description = budget.source()
				+ (fill < 0 ? "\nManual compaction available." : " (" + budget.capacity() + " tokens) • Estimated fill")
				+ "\nAutomatic compaction " + (config.automatic() && fill >= 0 ? "on" : "off")
				+ " • Threshold " + marker + "%";
		showContext();
	}

	void unknownBudget(Exception e) {
		fill = -1;
		description = "Could not estimate context. " + e.getMessage();
		showContext();
	}
}
