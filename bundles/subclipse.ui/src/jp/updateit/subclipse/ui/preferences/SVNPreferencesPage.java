/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.preferences;

import java.io.File;
import java.util.function.Function;
import java.util.function.Predicate;
import org.eclipse.jface.dialogs.MessageDialogWithToggle;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.FocusAdapter;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.ISVNCoreConstants;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.util.Util;
import jp.updateit.subclipse.ui.IHelpContextIds;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;

/**
 * SVN Preference Page
 *
 * <p>Allows the configuration of SVN specific options.
 */
public class SVNPreferencesPage extends PreferencePage implements IWorkbenchPreferencePage {

  private Button showCompareRevisionInDialog;
  private Button fetchChangePathOnDemand;
  private Button showTagsInRemoteHistory;
  private Button showOutOfDateFolders;
  private Button useJavaHLCommitHack;
  private Button shareNestedProjects;
  private Button warnOnCommitToTagPath;
  private Button ignoreHiddenChanges;
  private Button ignoreManagedDerivedResources;
  private Button ignoreRefreshSvnStatusCache;
  private Button removeOnReplace;
  private Text logEntriesToFetchText;
  private Button defaultConfigLocationRadio;
  private Button useDirectoryLocationRadio;
  private Text directoryLocationText;
  private String configError;
  private Button browseConfigDirButton;
  private Button commitOnlyChangesetResources;

  private Button quickDiffAnnotateYes;
  private Button quickDiffAnnotateNo;
  private Button quickDiffAnnotatePrompt;

  private Button resourcesWithErrorsYes;
  private Button resourcesWithErrorsNo;
  private Button resourcesWithErrorsPrompt;

  private Button resourcesWithWarningsYes;
  private Button resourcesWithWarningsNo;
  private Button resourcesWithWarningsPrompt;

  public SVNPreferencesPage() {
    setDescription(Policy.bind("SVNPreferencePage.description")); // $NON-NLS-1$
  }

  /**
   * Utility method that creates a label instance and sets the default layout data.
   *
   * @param parent the parent for the new label
   * @param text the text for the new label
   * @return the new label
   */
  private Label createLabel(Composite parent, String text, int horizontalSpan) {
    Label label = new Label(parent, SWT.LEFT);
    label.setText(text);
    GridData data = new GridData();
    data.horizontalSpan = horizontalSpan;
    data.horizontalAlignment = GridData.FILL;
    label.setLayoutData(data);
    return label;
  }

  /**
   * Creates an new checkbox instance and sets the default layout data.
   *
   * @param group the composite in which to create the checkbox
   * @param label the string to set into the checkbox
   * @return the new checkbox
   */
  private Button createCheckBox(Composite group, String label) {
    Button button = new Button(group, SWT.CHECK | SWT.LEFT);
    button.setText(label);
    GridData data = new GridData();
    data.horizontalSpan = 2;
    button.setLayoutData(data);
    return button;
  }

  private Button createRadio(Composite group, String label, int horizontalSpan) {
    Button button = new Button(group, SWT.RADIO);
    button.setText(label);
    GridData data = new GridData();
    data.horizontalSpan = horizontalSpan;
    button.setLayoutData(data);
    return button;
  }

  /** @see PreferencePage#createContents(Composite) */
  protected Control createContents(Composite parent) {

    // create the composite
    Composite composite = new Composite(parent, SWT.NULL);
    GridData gridData = new GridData(GridData.FILL_HORIZONTAL);
    composite.setLayoutData(gridData);
    GridLayout layout = new GridLayout();
    layout.numColumns = 2;
    composite.setLayout(layout);

    showCompareRevisionInDialog =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.showCompareMergeInSync")); // $NON-NLS-1$

    //		showUnadded = createCheckBox(composite, Policy.bind("SVNPreferencePage.showUnadded"));
    // //$NON-NLS-1$
    //
    //		selectUnadded = createCheckBox(composite, Policy.bind("SVNPreferencePage.selectUnadded"));
    // //$NON-NLS-1$

    removeOnReplace =
        createCheckBox(composite, Policy.bind("SVNPreferencePage.removeOnReplace")); // $NON-NLS-1$

    fetchChangePathOnDemand =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.fetchChangePathOnDemand")); // $NON-NLS-1$

    showTagsInRemoteHistory =
        createCheckBox(composite, Policy.bind("SVNPreferencePage.showTags")); // $NON-NLS-1$

    showOutOfDateFolders =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.showOutOfDateFolders")); // $NON-NLS-1$

    useJavaHLCommitHack =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.useJavaHLCommitHack")); // $NON-NLS-1$

    shareNestedProjects =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.shareNestedProjects")); // $NON-NLS-1$

    warnOnCommitToTagPath =
        createCheckBox(
            composite, Policy.bind("SVNPreferencePage.warnOnCommitToTagPath")); // $NON-NLS-1$

    ignoreHiddenChanges =
        createCheckBox(composite, Policy.bind("SVNPreferencesPage.0")); // $NON-NLS-1$

    boolean isHiddenSupported;
    try {
      isHiddenSupported = Util.isHiddenSupported();
    } catch (NoSuchMethodException e1) {
      isHiddenSupported = false;
    }
    ignoreHiddenChanges.setVisible(isHiddenSupported);

    ignoreManagedDerivedResources =
        createCheckBox(composite, Policy.bind("SVNPreferencesPage.1")); // $NON-NLS-1$

    ignoreRefreshSvnStatusCache =
        createCheckBox(composite, Policy.bind("SVNPreferencesPage.2")); // $NON-NLS-1$
    commitOnlyChangesetResources = createCheckBox(composite, Policy.bind("SVNPreferencesPage.3")); // $NON-NLS-1$

    createLabel(composite, "", 2); // $NON-NLS-1$

    createLabel(composite, Policy.bind("SVNPreferencePage.logEntriesToFetch"), 1); // $NON-NLS-1$
    logEntriesToFetchText = new Text(composite, SWT.BORDER);
    gridData = new GridData();
    gridData.widthHint = 40;
    logEntriesToFetchText.setLayoutData(gridData);

    createLabel(composite, "", 2); // $NON-NLS-1$

    Group group = new Group(composite, SWT.NONE);
    group.setText(Policy.bind("SVNPreferencePage.useQuickdiffAnnotateGroup")); // $NON-NLS-1$
    group.setLayout(new GridLayout(3, true));
    group.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false, 2, 1));

    quickDiffAnnotateYes = createRadio(group, Policy.bind("yes"), 1); // $NON-NLS-1$
    quickDiffAnnotateNo = createRadio(group, Policy.bind("no"), 1); // $NON-NLS-1$
    quickDiffAnnotatePrompt = createRadio(group, Policy.bind("prompt"), 1); // $NON-NLS-1$

    Group groupErrors = new Group(composite, SWT.NONE);
    groupErrors.setText(Policy.bind("SVNPreferencePage.commitWithErrors")); // $NON-NLS-1$
    groupErrors.setLayout(new GridLayout(3, true));
    groupErrors.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false, 2, 1));
    resourcesWithErrorsYes = createRadio(groupErrors, Policy.bind("yes"), 1); // $NON-NLS-1$
    resourcesWithErrorsNo = createRadio(groupErrors, Policy.bind("no"), 1); // $NON-NLS-1$
    resourcesWithErrorsPrompt = createRadio(groupErrors, Policy.bind("prompt"), 1); // $NON-NLS-1$

    Group groupWarnings = new Group(composite, SWT.NONE);
    groupWarnings.setText(Policy.bind("SVNPreferencePage.commitWithWarnings")); // $NON-NLS-1$
    groupWarnings.setLayout(new GridLayout(3, true));
    groupWarnings.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false, 2, 1));
    resourcesWithWarningsYes = createRadio(groupWarnings, Policy.bind("yes"), 1); // $NON-NLS-1$
    resourcesWithWarningsNo = createRadio(groupWarnings, Policy.bind("no"), 1); // $NON-NLS-1$
    resourcesWithWarningsPrompt =
        createRadio(groupWarnings, Policy.bind("prompt"), 1); // $NON-NLS-1$

    createLabel(composite, "", 2); // $NON-NLS-1$

    // JavaHL is required; opening Preferences must not load the native library.
    group = new Group(composite, SWT.NONE);
    group.setText(Policy.bind("SVNPreferencePage.svnjavahl")); // $NON-NLS-1$
    gridData = new GridData(GridData.FILL_HORIZONTAL);
    gridData.horizontalSpan = 2;
    group.setLayoutData(gridData);
    group.setLayout(new GridLayout());
    Label javaHlHelp = new Label(group, SWT.WRAP);
    javaHlHelp.setText(Policy.bind("SVNPreferencePage.javahlRequired")); // $NON-NLS-1$
    GridData javaHlHelpLayout = new GridData(GridData.FILL_HORIZONTAL);
    javaHlHelpLayout.widthHint = 360;
    javaHlHelp.setLayoutData(javaHlHelpLayout);

    createLabel(composite, "", 2); // $NON-NLS-1$

    // group for config location
    group = new Group(composite, SWT.NULL);
    group.setText(Policy.bind("SVNPreferencePage.configurationLocation")); // $NON-NLS-1$
    gridData = new GridData(GridData.FILL_HORIZONTAL);
    gridData.horizontalSpan = 2;
    group.setLayoutData(gridData);
    layout = new GridLayout();
    layout.numColumns = 3;
    group.setLayout(layout);
    defaultConfigLocationRadio =
        createRadio(
            group, Policy.bind("SVNPreferencePage.useDefaultConfigLocation"), 3); // $NON-NLS-1$
    useDirectoryLocationRadio =
        createRadio(group, Policy.bind("SVNPreferencePage.useDirectoryConfig"), 1); // $NON-NLS-1$
    directoryLocationText = new Text(group, SWT.SINGLE | SWT.BORDER);
    gridData = new GridData();
    gridData.horizontalAlignment = GridData.FILL;
    gridData.widthHint = 200;
    gridData.grabExcessHorizontalSpace = true;
    directoryLocationText.setLayoutData(gridData);
    directoryLocationText.setEditable(false);
    browseConfigDirButton = new Button(group, SWT.NONE);
    browseConfigDirButton.setText(Policy.bind("SVNPreferencePage.browseDirectory")); // $NON-NLS-1$

    Listener configUpdateEnablements =
        new Listener() {
          public void handleEvent(Event event) {
            browseConfigDirButton.setEnabled(useDirectoryLocationRadio.getSelection());
            verifyValidation();
          }
        };
    defaultConfigLocationRadio.addListener(SWT.Selection, configUpdateEnablements);
    useDirectoryLocationRadio.addListener(SWT.Selection, configUpdateEnablements);
    browseConfigDirButton.addSelectionListener(
        new SelectionAdapter() {
          public void widgetSelected(SelectionEvent event) {
            DirectoryDialog directoryDialog = new DirectoryDialog(getShell(), SWT.OPEN);
            String res = directoryDialog.open();
            if (res != null) {
              directoryLocationText.setText(res);
            }
            verifyValidation();
          }
        });

    loadPreferences(false);
    verifyValidation();

    FocusListener focusListener =
        new FocusAdapter() {
          public void focusGained(FocusEvent e) {
            ((Text) e.getSource()).selectAll();
          }

          public void focusLost(FocusEvent e) {
            ((Text) e.getSource()).setText(((Text) e.getSource()).getText());
          }
        };
    logEntriesToFetchText.addFocusListener(focusListener);
    logEntriesToFetchText.addModifyListener(event -> updateValidationMessage());

    PlatformUI.getWorkbench()
        .getHelpSystem()
        .setHelp(getControl(), IHelpContextIds.SVN_PREFERENCE_DIALOG);

    return composite;
  }

  /** Load controls only. Restore Defaults must not modify preferences until Apply or OK. */
  private void loadPreferences(boolean defaults) {
    final IPreferenceStore store = getPreferenceStore();
    var core = SVNProviderPlugin.getPlugin().getPluginPreferences();
    var legacyUi = SVNUIPlugin.getPlugin().getPluginPreferences();
    Predicate<String> uiFlag = defaults ? store::getDefaultBoolean : store::getBoolean;
    Predicate<String> coreFlag = defaults ? core::getDefaultBoolean : core::getBoolean;
    Function<String, String> uiValue = defaults ? store::getDefaultString : store::getString;

    showCompareRevisionInDialog.setSelection(uiFlag.test(ISVNUIConstants.PREF_SHOW_COMPARE_REVISION_IN_DIALOG));
    fetchChangePathOnDemand.setSelection(uiFlag.test(ISVNUIConstants.PREF_FETCH_CHANGE_PATH_ON_DEMAND));
    showTagsInRemoteHistory.setSelection(uiFlag.test(ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE));
    showOutOfDateFolders.setSelection(coreFlag.test(ISVNCoreConstants.PREF_SHOW_OUT_OF_DATE_FOLDERS));
    useJavaHLCommitHack.setSelection(uiFlag.test(ISVNUIConstants.PREF_USE_JAVAHL_COMMIT_HACK));
    shareNestedProjects.setSelection(coreFlag.test(ISVNCoreConstants.PREF_SHARE_NESTED_PROJECTS));
    String skipTagWarning = ISVNUIConstants.PREF_COMMIT_TO_TAGS_PATH_WITHOUT_WARNING;
    warnOnCommitToTagPath.setSelection(
        !(defaults ? legacyUi.getDefaultBoolean(skipTagWarning) : legacyUi.getBoolean(skipTagWarning)));
    ignoreHiddenChanges.setSelection(coreFlag.test(ISVNCoreConstants.PREF_IGNORE_HIDDEN_CHANGES));
    ignoreManagedDerivedResources.setSelection(coreFlag.test(ISVNCoreConstants.PREF_IGNORE_MANAGED_DERIVED_RESOURCES));
    ignoreRefreshSvnStatusCache.setSelection(coreFlag.test(ISVNCoreConstants.PREF_IGNORE_REFRESH_SVN_STATUS_CACHE));
    commitOnlyChangesetResources.setSelection(uiFlag.test(ISVNUIConstants.PREF_COMMIT_ONLY_CHANGESET_RESOURCES));
    removeOnReplace.setSelection(uiFlag.test(ISVNUIConstants.PREF_REMOVE_UNADDED_RESOURCES_ON_REPLACE));

    String historyLimit = ISVNUIConstants.PREF_LOG_ENTRIES_TO_FETCH;
    logEntriesToFetchText.setText(Integer.toString(defaults ? store.getDefaultInt(historyLimit) : store.getInt(historyLimit)));
    selectMode(uiValue.apply(ISVNUIConstants.PREF_USE_QUICKDIFFANNOTATE),
        quickDiffAnnotateYes, quickDiffAnnotateNo, quickDiffAnnotatePrompt);
    selectMode(uiValue.apply(ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_ERRORS),
        resourcesWithErrorsYes, resourcesWithErrorsNo, resourcesWithErrorsPrompt);
    selectMode(uiValue.apply(ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_WARNINGS),
        resourcesWithWarningsYes, resourcesWithWarningsNo, resourcesWithWarningsPrompt);

    String configLocation = uiValue.apply(ISVNUIConstants.PREF_SVNCONFIGDIR);
    directoryLocationText.setText(configLocation);
    if (configLocation.equals("")) { // $NON-NLS-1$
      defaultConfigLocationRadio.setSelection(true);
      useDirectoryLocationRadio.setSelection(false);
      browseConfigDirButton.setEnabled(false);
    } else {
      defaultConfigLocationRadio.setSelection(false);
      useDirectoryLocationRadio.setSelection(true);
      browseConfigDirButton.setEnabled(true);
    }
  }

  private static void selectMode(String mode, Button yes, Button no, Button prompt) {
    yes.setSelection(MessageDialogWithToggle.ALWAYS.equals(mode));
    no.setSelection(MessageDialogWithToggle.NEVER.equals(mode));
    prompt.setSelection(MessageDialogWithToggle.PROMPT.equals(mode));
  }

  /** @see IWorkbenchPreferencePage#init(IWorkbench) */
  public void init(IWorkbench workbench) {}

  /**
   * OK was clicked. Store the SVN preferences.
   *
   * @return whether it is okay to close the preference page
   */
  public boolean performOk() {
    verifyValidation();
    if (!isValid()) return false;
    final IPreferenceStore store = getPreferenceStore();
    // save show compare revision in dialog pref
    store.setValue(
        ISVNUIConstants.PREF_SHOW_COMPARE_REVISION_IN_DIALOG,
        showCompareRevisionInDialog.getSelection());

    store.setValue(
        ISVNUIConstants.PREF_FETCH_CHANGE_PATH_ON_DEMAND, fetchChangePathOnDemand.getSelection());

    store.setValue(
        ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE, showTagsInRemoteHistory.getSelection());

    if (SVNProviderPlugin.getPlugin()
            .getPluginPreferences()
            .getBoolean(ISVNCoreConstants.PREF_SHOW_OUT_OF_DATE_FOLDERS)
        != showOutOfDateFolders.getSelection()) {
      SVNProviderPlugin.getPlugin()
          .getPluginPreferences()
          .setValue(
              ISVNCoreConstants.PREF_SHOW_OUT_OF_DATE_FOLDERS, showOutOfDateFolders.getSelection());
      SVNUIPlugin.getPlugin()
          .getShowOutOfDateFoldersAction()
          .setChecked(showOutOfDateFolders.getSelection());
    }

    SVNProviderPlugin.getPlugin()
        .getPluginPreferences()
        .setValue(ISVNCoreConstants.PREF_SHARE_NESTED_PROJECTS, shareNestedProjects.getSelection());

    SVNUIPlugin.getPlugin()
        .getPluginPreferences()
        .setValue(
            ISVNUIConstants.PREF_COMMIT_TO_TAGS_PATH_WITHOUT_WARNING,
            !warnOnCommitToTagPath.getSelection());

    SVNProviderPlugin.getPlugin()
        .getPluginPreferences()
        .setValue(ISVNCoreConstants.PREF_IGNORE_HIDDEN_CHANGES, ignoreHiddenChanges.getSelection());

    SVNProviderPlugin.getPlugin()
        .getPluginPreferences()
        .setValue(
            ISVNCoreConstants.PREF_IGNORE_MANAGED_DERIVED_RESOURCES,
            ignoreManagedDerivedResources.getSelection());

    SVNProviderPlugin.getPlugin()
        .getPluginPreferences()
        .setValue(
            ISVNCoreConstants.PREF_IGNORE_REFRESH_SVN_STATUS_CACHE,
            ignoreRefreshSvnStatusCache.getSelection());

    store.setValue(ISVNUIConstants.PREF_COMMIT_ONLY_CHANGESET_RESOURCES, commitOnlyChangesetResources.getSelection());

    //		store.setValue(ISVNUIConstants.PREF_SHOW_UNADDED_RESOURCES_ON_COMMIT,
    // showUnadded.getSelection());

    store.setValue(ISVNUIConstants.PREF_USE_JAVAHL_COMMIT_HACK, useJavaHLCommitHack.getSelection());

    // save select unadded resources on commit pref
    //		store.setValue(ISVNUIConstants.PREF_SELECT_UNADDED_RESOURCES_ON_COMMIT,
    // selectUnadded.getSelection());

    // save remove unadded resources on replace
    store.setValue(
        ISVNUIConstants.PREF_REMOVE_UNADDED_RESOURCES_ON_REPLACE, removeOnReplace.getSelection());

    if (quickDiffAnnotateYes.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_USE_QUICKDIFFANNOTATE, MessageDialogWithToggle.ALWAYS);
    } else if (quickDiffAnnotateNo.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_USE_QUICKDIFFANNOTATE, MessageDialogWithToggle.NEVER);
    } else if (quickDiffAnnotatePrompt.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_USE_QUICKDIFFANNOTATE, MessageDialogWithToggle.PROMPT);
    }

    if (resourcesWithErrorsYes.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_ERRORS, MessageDialogWithToggle.ALWAYS);
    } else if (resourcesWithErrorsNo.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_ERRORS, MessageDialogWithToggle.NEVER);
    } else if (resourcesWithErrorsPrompt.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_ERRORS, MessageDialogWithToggle.PROMPT);
    }

    if (resourcesWithWarningsYes.getSelection()) {
      store.setValue(
          ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_WARNINGS, MessageDialogWithToggle.ALWAYS);
    } else if (resourcesWithWarningsNo.getSelection()) {
      store.setValue(
          ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_WARNINGS, MessageDialogWithToggle.NEVER);
    } else if (resourcesWithWarningsPrompt.getSelection()) {
      store.setValue(
          ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_WARNINGS, MessageDialogWithToggle.PROMPT);
    }

    store.setValue(ISVNUIConstants.PREF_LOG_ENTRIES_TO_FETCH, historyLimit());

    //		HistoryView historyView = HistoryView.getView();
    //		if (historyView != null) {
    //			IAction getNextAction = historyView.getGetNextAction();
    //			if (getNextAction != null) {
    //				if (entriesToFetch <= 0) getNextAction.setEnabled(false);
    //				else {
    //					getNextAction.setEnabled(true);
    //					getNextAction.setToolTipText(Policy.bind("HistoryView.getNext") + " " + entriesToFetch);
    //				}
    //			}
    //		}

    // save config location pref
    if (defaultConfigLocationRadio.getSelection()) {
      store.setValue(ISVNUIConstants.PREF_SVNCONFIGDIR, ""); // $NON-NLS-1$
    } else {
      store.setValue(ISVNUIConstants.PREF_SVNCONFIGDIR, directoryLocationText.getText());
    }

    SVNUIPlugin.getPlugin().savePluginPreferences();
    return true;
  }

  /** Defaults was clicked. Restore the SVN preferences to their default values */
  protected void performDefaults() {
    super.performDefaults();
    loadPreferences(true);

    verifyValidation();
  }

  /*
   *  (non-Javadoc)
   * @see org.eclipse.jface.preference.PreferencePage#doGetPreferenceStore()
   */
  protected IPreferenceStore doGetPreferenceStore() {
    return SVNUIPlugin.getPlugin().getPreferenceStore();
  }

  private int historyLimit() {
    try {
      return Integer.parseInt(logEntriesToFetchText.getText().trim());
    } catch (NumberFormatException invalid) {
      return -1;
    }
  }

  /** Validate both the history limit and the optional SVN configuration directory. */
  private void verifyValidation() {
    configError = null;

    if (useDirectoryLocationRadio.getSelection()) {
      File configDir = new File(directoryLocationText.getText());
      if (!configDir.exists()) {
        configError = Policy.bind("SVNPreferencePage.svnConfigDirDoesNotExist"); // $NON-NLS-1$
      } else {
        File serversFile = new File(configDir, "servers"); // $NON-NLS-1$
        File configFile = new File(configDir, "config"); // $NON-NLS-1$
        if (!serversFile.exists() && !configFile.exists()) {
          configError = Policy.bind("SVNPreferencePage.isNotSvnConfigDir"); // $NON-NLS-1$
        }
      }
    }

    updateValidationMessage();
  }

  private void updateValidationMessage() {
    // Do not stat a possibly remote configuration directory on every history-field keystroke.
    String message = configError;
    if (message == null && historyLimit() < 0) {
      message = Policy.bind("SVNPreferencePage.invalidHistoryLimit"); // $NON-NLS-1$
    }
    setErrorMessage(message);
    setValid(message == null);
  }
}
