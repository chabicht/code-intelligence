package com.chabicht.code_intelligence.chat;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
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
					var controls = new CompactionControls(shell, dark, 40, calls::incrementAndGet);
					shell.pack();
					assertEquals(26, controls.compactButton.getImage().getBounds().width);
					controls.compactButton.notifyListeners(SWT.Selection, null);
					var bar = controls.contextBar;
					var bounds = bar.getClientArea();
					var image = new Image(display, bounds.width, bounds.height);
					var event = new Event();
					event.gc = new GC(image);
					try {
						controls.update(CompactionSettings.DEFAULT, new ContextBudget(0, "Unknown", false), 1);
						assertTrue(bar.getToolTipText().contains("Manual"));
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
