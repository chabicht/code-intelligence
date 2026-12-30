package com.chabicht.codeintelligence.preferences;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;

import com.chabicht.code_intelligence.Activator;
import com.chabicht.code_intelligence.apiclient.ModelDefinitions;

class ModelDefinitionsDialog extends TitleAreaDialog {
	private String result;
	Text editor;

	ModelDefinitionsDialog(Shell parent, String initial) {
		super(parent);
		result = initial;
		setShellStyle(getShellStyle() | SWT.RESIZE);
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite area = (Composite) super.createDialogArea(parent);
		getShell().setText("Model definitions");
		if (PlatformUI.isWorkbenchRunning()) {
			PlatformUI.getWorkbench().getHelpSystem().setHelp(getShell(), Activator.PLUGIN_ID + ".model_definitions");
		}
		setTitle("Model definitions");
		setMessage("Override bundled rules for your models and connections. Clear the editor to restore defaults.");
		editor = new Text(area, SWT.MULTI | SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
		editor.setFont(JFaceResources.getTextFont());
		GridData layout = new GridData(SWT.FILL, SWT.FILL, true, true);
		layout.widthHint = 650;
		layout.heightHint = 320;
		layout.horizontalIndent = 10;
		editor.setLayoutData(layout);
		editor.setText(result.isBlank() ? "{\n  \"rules\": [\n  ]\n}" : result);
		return area;
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent) {
		super.createButtonsForButtonBar(parent);
		editor.addModifyListener(event -> validate());
		validate();
	}

	private boolean validate() {
		String error = null;
		try {
			ModelDefinitions.parse(editor.getText());
		} catch (IllegalArgumentException e) {
			error = e.getMessage();
		}
		setErrorMessage(error);
		getButton(IDialogConstants.OK_ID).setEnabled(error == null);
		return error == null;
	}

	@Override
	protected void okPressed() {
		if (!validate()) return;
		result = editor.getText();
		super.okPressed();
	}

	String result() {
		return result;
	}
}
