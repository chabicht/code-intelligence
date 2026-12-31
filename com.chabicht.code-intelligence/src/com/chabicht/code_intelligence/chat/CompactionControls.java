package com.chabicht.code_intelligence.chat;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.LocalResourceManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.ContextBudget;

final class CompactionControls {
	final Button compactButton;
	final Canvas contextBar;
	private int fill = -1, marker;

	CompactionControls(Composite parent, boolean dark, int buttonSize, Runnable run) {
		var controls = new Composite(parent, SWT.NONE);
		var layout = new GridLayout(1, false);
		layout.marginHeight = layout.marginWidth = 0;
		controls.setLayout(layout);
		controls.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
		compactButton = new Button(controls, SWT.PUSH);
		var resources = new LocalResourceManager(JFaceResources.getResources(), controls);
		compactButton.setImage(resources.create(ImageDescriptor.createFromFile(getClass(),
				String.format("/icons/compactor_%s.png", dark ? "dark" : "light"))));
		compactButton.setLayoutData(new GridData(buttonSize, buttonSize));
		compactButton.setToolTipText("Compact conversation into a new chat");
		compactButton.addListener(SWT.Selection, e -> run.run());
		contextBar = new Canvas(controls, SWT.BORDER | SWT.DOUBLE_BUFFERED);
		contextBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		((GridData) contextBar.getLayoutData()).heightHint = 10;
		contextBar.addPaintListener(e -> {
			var size = contextBar.getClientArea();
			var display = contextBar.getDisplay();
			if (fill < 0) {
				for (int x = -10; x < size.width; x += 6) e.gc.drawLine(x, size.height, x + 10, 0);
				return;
			}
			int color = fill >= 95 ? SWT.COLOR_RED : fill >= marker ? SWT.COLOR_DARK_YELLOW : SWT.COLOR_DARK_GREEN;
			e.gc.setBackground(display.getSystemColor(color));
			e.gc.fillRectangle(0, 0, size.width * fill / 100, size.height);
			int x = (size.width - 1) * marker / 100;
			e.gc.drawLine(x, 0, x, size.height);
		});
	}

	void update(CompactionSettings config, ContextBudget budget, int tokens) {
		marker = config.thresholdPercent();
		fill = budget.capacity() == 0 ? -1 : (int) Math.min(100, 100L * tokens / budget.capacity());
		String tooltip = "Estimated context fill • " + budget.source()
				+ (fill < 0 ? ". Manual compaction available" : " (" + budget.capacity() + " tokens)")
				+ "\nAutomatic compaction " + (config.automatic() && fill >= 0 ? "on" : "off")
				+ " • Threshold " + marker + "%";
		contextBar.setToolTipText(tooltip);
		contextBar.redraw();
	}

	void unknownBudget(Exception e) {
		fill = -1;
		contextBar.setToolTipText("Context unknown. " + e.getMessage());
		contextBar.redraw();
	}
}
