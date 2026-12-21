/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.preferences;

import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;

public final class CommitSelectionPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {
  private Text paths;

  @Override public void init(IWorkbench workbench) {
    setPreferenceStore(SVNUIPlugin.getPlugin().getPreferenceStore());
    setDescription(Policy.bind("CommitSelection.description"));
  }

  @Override protected Control createContents(Composite parent) {
    Composite box = new Composite(parent, SWT.NONE);
    box.setLayout(new GridLayout());
    new Label(box, SWT.NONE).setText(Policy.bind("CommitSelection.folders"));
    paths = new Text(box, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
    GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
    data.heightHint = paths.getLineHeight() * 6;
    paths.setLayoutData(data);
    paths.addModifyListener(e -> validate());
    paths.setText(getPreferenceStore().getString(ISVNUIConstants.PREF_COMMIT_UNCHECKED_FOLDERS));
    return box;
  }

  private void validate() {
    int invalidLine = new CommitSelectionRules(paths.getText()).invalidLine();
    setErrorMessage(invalidLine == 0 ? null : Policy.bind("CommitSelection.invalid", Integer.toString(invalidLine)));
    setValid(invalidLine == 0);
  }

  @Override protected void performDefaults() {
    paths.setText(getPreferenceStore().getDefaultString(ISVNUIConstants.PREF_COMMIT_UNCHECKED_FOLDERS));
    super.performDefaults();
  }

  @Override public boolean performOk() {
    validate();
    if (!isValid()) return false;
    getPreferenceStore().setValue(ISVNUIConstants.PREF_COMMIT_UNCHECKED_FOLDERS, paths.getText());
    SVNUIPlugin.getPlugin().savePluginPreferences();
    return true;
  }
}
