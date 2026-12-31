package com.chabicht.codeintelligence.preferences;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.stream.Stream;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.chabicht.code_intelligence.apiclient.CompactionSettings;

@EnabledIfEnvironmentVariable(named = "DISPLAY", matches = ".+")
class CompactionDialogTest {
	private static Stream<Control> descendants(Composite parent) {
		return Arrays.stream(parent.getChildren()).flatMap(c -> c instanceof Composite composite
				? Stream.concat(Stream.of(c), descendants(composite)) : Stream.of(c));
	}

	@Test
	void inheritedFieldsAndEditablePreview() {
		var display = Display.getDefault();
		display.syncExec(() -> {
			var parent = new Shell(display);
			try {
				var initial = new CompactionSettings(null, 65, null, null, null, 2, null, null);
				var dialog = new CompactionDialog(parent, "Local/test", CompactionSettings.DEFAULT, initial, false);
				dialog.create();
				var fields = descendants(dialog.getShell()).filter(Text.class::isInstance).map(Text.class::cast).toList();
				assertEquals("65", fields.get(0).getText());
				assertFalse(fields.get(1).isEnabled());
				assertEquals("2", fields.get(2).getText());
				var reset = descendants(dialog.getShell()).filter(Button.class::isInstance).map(Button.class::cast)
						.filter(b -> "Override Trigger (%)".equals(b.getToolTipText())).findFirst().orElseThrow();
				reset.setSelection(false);
				reset.notifyListeners(SWT.Selection, null);
				assertEquals("80", fields.get(0).getText());
				assertFalse(fields.get(0).isEnabled());
				dialog.close();

				var preview = new CompactionTestDialog(parent, "Local/test", CompactionSettings.DEFAULT, null, true);
				preview.create();
				var sample = descendants(preview.getShell()).filter(Text.class::isInstance).map(Text.class::cast)
						.filter(t -> t.getText().contains("StoreTest.parallelWrites")).findFirst().orElseThrow();
				var buttons = descendants(preview.getShell()).filter(Button.class::isInstance).map(Button.class::cast).toList();
				assertTrue(sample.getEditable());
				assertTrue(sample.getText().contains("StoreTest.parallelWrites"));
				sample.setText("User: updated");
				buttons.stream().filter(b -> b.getText().equals("Cancel request")).findFirst().orElseThrow()
						.notifyListeners(SWT.Selection, null);
				assertFalse(buttons.stream().filter(b -> b.getText().equals("Run test")).findFirst().orElseThrow().isEnabled());
				preview.close();
			} finally {
				parent.dispose();
			}
		});
	}
}
