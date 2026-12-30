package com.chabicht.codeintelligence.preferences;

import static org.junit.jupiter.api.Assertions.*;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

class ModelDefinitionsDialogTest {
	@Test
	@EnabledIfEnvironmentVariable(named = "DISPLAY", matches = ".+")
	void invalidEditsCannotReplaceWorkingDefinitions() {
		Display display = Display.getDefault();
		display.syncExec(() -> {
			Shell parent = new Shell(display);
			try {
				var dialog = new ModelDefinitionsDialog(parent, "{\"rules\":[]}");
				dialog.create();
				dialog.editor.setText("{\"rules\":[{\"provider\":\"INVALID\"}]}");
				assertFalse(dialog.getShell().getDefaultButton().isEnabled());
				assertTrue(dialog.getErrorMessage().contains("rules[0].provider"));
				assertEquals("{\"rules\":[]}", dialog.result());
				dialog.editor.setText("");
				assertTrue(dialog.getShell().getDefaultButton().isEnabled());
				dialog.okPressed();
				assertEquals("", dialog.result());
			} finally {
				parent.dispose();
			}
		});
	}
}
