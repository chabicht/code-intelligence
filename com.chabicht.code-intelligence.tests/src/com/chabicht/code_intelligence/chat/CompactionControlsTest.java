package com.chabicht.code_intelligence.chat;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.chabicht.code_intelligence.apiclient.CompactionSettings;
import com.chabicht.code_intelligence.apiclient.ContextBudget;

class CompactionControlsTest {
	@Test
	@EnabledIfEnvironmentVariable(named = "DISPLAY", matches = ".+")
	void paintBothThemesAndTriggerManualCompaction() {
		var display = Display.getDefault();
		display.syncExec(() -> {
			var shell = new Shell(display);
			var calls = new AtomicInteger();
			try {
				shell.setLayout(new GridLayout());
				for (boolean dark : new boolean[] { false, true }) {
					var composer = new Composite(shell, SWT.NONE);
					composer.setLayout(new GridLayout(2, false));
					composer.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
					var input = new Text(composer, SWT.BORDER);
					input.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
					new org.eclipse.swt.widgets.Button(composer, SWT.PUSH);
					var controls = new CompactionControls(shell, composer, dark, 40, calls::incrementAndGet);
					shell.setSize(480, 420);
					shell.layout(true, true);
					var row = controls.status.getParent();
					assertEquals(input.getBounds().x, row.getBounds().x);
					assertEquals(input.getBounds().width, row.getBounds().width);
					assertTrue(row.getBounds().y >= input.getBounds().y + input.getBounds().height);
					assertEquals(26, controls.compactButton.getImage().getBounds().width);
					controls.compactButton.notifyListeners(SWT.Selection, null);
					controls.progress("Summarizing part 1 of 2");
					assertTrue(controls.status.getText().contains("Compacting"));
					assertTrue(controls.status.getText().contains("1 of 2"));
					controls.showContext();
					assertFalse(controls.status.getText().contains("Compacting"));
					controls.update(CompactionSettings.DEFAULT, new ContextBudget(100, "Runtime", false), 10);
					var bar = controls.contextBar;
					var bounds = bar.getClientArea();
					var image = new Image(display, bounds.width, bounds.height);
					var event = new Event();
					event.gc = new GC(image);
					try {
						controls.update(CompactionSettings.DEFAULT, new ContextBudget(0, "Unknown", false), 1);
						assertTrue(controls.status.getText().contains("unknown"));
						assertTrue(controls.status.getToolTipText().contains("Manual"));
						bar.notifyListeners(SWT.Paint, event);
						for (var fill : new int[] { 30, 80, 98 }) {
							controls.update(CompactionSettings.DEFAULT, new ContextBudget(100, "Runtime", false), fill);
							bar.notifyListeners(SWT.Paint, event);
							assertTrue(bar.getToolTipText().contains("80%"));
							int expected = fill == 30 ? SWT.COLOR_DARK_GREEN : fill == 80 ? SWT.COLOR_DARK_YELLOW : SWT.COLOR_RED;
							assertEquals(display.getSystemColor(expected), event.gc.getBackground());
						}
					} finally {
						event.gc.dispose();
						image.dispose();
					}
				}
				assertEquals(2, calls.get());
			} finally {
				shell.dispose();
			}
		});
	}
}
