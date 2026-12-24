/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.wizards.dialogs;

import java.util.HashMap;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.jface.action.ControlContribution;
import org.eclipse.jface.action.ToolBarManager;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.viewers.CheckStateChangedEvent;
import org.eclipse.jface.viewers.CheckboxTreeViewer;
import org.eclipse.jface.viewers.DoubleClickEvent;
import org.eclipse.jface.viewers.ICheckStateListener;
import org.eclipse.jface.viewers.IDoubleClickListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.commands.RevertApproval;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.IHelpContextIds;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.compare.SVNLocalCompareInput;
import jp.updateit.subclipse.ui.dialogs.CompareDialog;
import jp.updateit.subclipse.ui.util.ResourceSelectionTree;
import org.tigris.subversion.svnclientadapter.SVNRevision;

public class SvnWizardRevertPage extends SvnWizardDialogPage {

  private static final String SHOW_UNVERSIONED = "pref_show_unadded_resources_on_revert";

  private IResource[] resourcesToRevert;
  //  private String url;
  private IResource[] selectedResources;
  private HashMap statusMap;

  private ResourceSelectionTree resourceSelectionTree;
  private boolean resourceRemoved;
  private RevertApproval approval;

  private Button includeUnversionedButton;
  private boolean includeUnversioned;
  private boolean fromSyncView;

  public SvnWizardRevertPage(
      IResource[] resourcesToRevert, String url, HashMap statusMap, boolean fromSyncView) {
    super("RevertDialog", Policy.bind("RevertDialog.title")); // $NON-NLS-1$
    this.fromSyncView = fromSyncView;
    if (fromSyncView) {
      includeUnversioned = true;
    } else {
      IPreferenceStore store = SVNUIPlugin.getPlugin().getPreferenceStore();
      if (store.contains(SHOW_UNVERSIONED)) {
        includeUnversioned = store.getBoolean(SHOW_UNVERSIONED);
      } else {
        // Preserve the old shared value on first use, including an explicit false.
        includeUnversioned = store.getBoolean(ISVNUIConstants.PREF_SELECT_UNADDED_RESOURCES_ON_COMMIT);
        store.setValue(SHOW_UNVERSIONED, Boolean.toString(includeUnversioned));
      }
    }

    this.resourcesToRevert = resourcesToRevert;
    //		this.url = url;
    this.statusMap = statusMap;
  }

  public void createControls(Composite outerContainer) {
    Composite composite = new Composite(outerContainer, SWT.NULL);
    GridLayout layout = new GridLayout(1, false);
    layout.marginHeight = 0;
    layout.marginWidth = 0;
    composite.setLayout(layout);
    composite.setLayoutData(new GridData(GridData.FILL_BOTH));

    ResourceSelectionTree.IToolbarControlCreator toolbarControlCreator =
        new ResourceSelectionTree.IToolbarControlCreator() {
          public void createToolbarControls(ToolBarManager toolbarManager) {
            toolbarManager.add(
                new ControlContribution("ignoreUnversioned") { // $NON-NLS-1$
                  protected Control createControl(Composite parent) {
                    includeUnversionedButton = new Button(parent, SWT.CHECK);
                    includeUnversionedButton.setText(
                        Policy.bind("CommitDialog.includeUnversioned")); // $NON-NLS-1$
                    includeUnversionedButton.setSelection(includeUnversioned);
                    includeUnversionedButton.addSelectionListener(
                        new SelectionListener() {
                          public void widgetSelected(SelectionEvent e) {
                            includeUnversioned = includeUnversionedButton.getSelection();
                            if (!includeUnversioned) {
                              resourceSelectionTree.removeUnversioned();
                            } else {
                              resourceSelectionTree.addUnversioned();
                            }
                            updateSelection();
                            if (!fromSyncView) updatePreference(includeUnversioned);
                          }

                          public void widgetDefaultSelected(SelectionEvent e) {}
                        });
                    return includeUnversionedButton;
                  }
                });
          }

          public int getControlCount() {
            return 1;
          }
        };

    IResource[] dedupedResourcesToRevert = ResourceSelectionTree.dedupeResources(resourcesToRevert);
    if (dedupedResourcesToRevert.length != resourcesToRevert.length) {
      resourceRemoved = true;
    }
    resourceSelectionTree =
        new ResourceSelectionTree(
            composite,
            SWT.NONE,
            Policy.bind("GenerateSVNDiff.Changes"),
            dedupedResourcesToRevert,
            statusMap,
            null,
            true,
            toolbarControlCreator,
            null); //$NON-NLS-1$
    if (!resourceSelectionTree.showIncludeUnversionedButton())
      ResourceSelectionTree.hideToolbarControl(includeUnversionedButton);

    resourceSelectionTree.setBulkCheckListener(this::updateSelection);
    ((CheckboxTreeViewer) resourceSelectionTree.getTreeViewer())
        .addCheckStateListener(
            new ICheckStateListener() {
              public void checkStateChanged(CheckStateChangedEvent event) {
                updateSelection();
              }
            });
    resourceSelectionTree
        .getTreeViewer()
        .addDoubleClickListener(
            new IDoubleClickListener() {
              public void doubleClick(DoubleClickEvent event) {
                IStructuredSelection sel = (IStructuredSelection) event.getSelection();
                Object sel0 = sel.getFirstElement();
                if (sel0 instanceof IFile) {
                  final ISVNLocalResource localResource =
                      SVNWorkspaceRoot.getSVNResourceFor((IFile) sel0);
                  try {
                    new CompareDialog(
                            getShell(),
                            new SVNLocalCompareInput(localResource, SVNRevision.BASE, true))
                        .open();
                  } catch (Exception e1) {
                  }
                }
              }
            });

    if (!includeUnversioned) {
      resourceSelectionTree.removeUnversioned();
    }

    resourceSelectionTree
        .getTreeViewer()
        .getTree()
        .setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

    //		Composite composite_1 = new Composite(composite, SWT.NONE);
    //		composite_1.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));
    //		composite_1.setLayout(new GridLayout());

    updateSelection();

    PlatformUI.getWorkbench().getHelpSystem().setHelp(composite, IHelpContextIds.REVERT_DIALOG);
  }

  public boolean performCancel() {
    return true;
  }

  private void updateSelection() {
    selectedResources = resourceSelectionTree.getSelectedResources();
    setPageComplete(canFinish());
  }

  public boolean performFinish() {
    // Re-read the actual checks, even if a programmatic change raised no viewer event.
    updateSelection();
    if (!canFinish()) return false;
    if (!resourceRemoved) {
      resourceRemoved = resourceSelectionTree.isResourceRemoved();
    }
    // Capture only checked items. Reading the contents of unselected directories at
    // dialog creation would delay the prompt and defeat the include-unversioned option.
    IResource[] checked = resourceSelectionTree.getSelectedResources();
    if (checked.length == 0) return false;
    RevertApproval snapshot = new RevertApproval();
    setErrorMessage(null);
    try {
      getContainer()
          .run(
              true,
              true,
              monitor -> {
                try {
                  snapshot.capture(resourcesToRevert, checked, monitor);
                } catch (OperationCanceledException e) {
                  throw new InterruptedException();
                } catch (CoreException e) {
                  throw new java.lang.reflect.InvocationTargetException(e);
                }
              });
      selectedResources = checked;
      approval = snapshot;
      return true;
    } catch (InterruptedException e) {
      return false;
    } catch (java.lang.reflect.InvocationTargetException e) {
      setErrorMessage(e.getCause().getMessage());
      return false;
    }
  }

  public RevertApproval takeApproval() {
    RevertApproval snapshot = approval;
    approval = null;
    return snapshot;
  }

  public void setMessage() {
    setMessage(Policy.bind("RevertDialog.resources")); // $NON-NLS-1$
  }

  public void saveSettings() {}

  public IResource[] getSelectedResources() {
    return selectedResources == null ? resourcesToRevert : selectedResources.clone();
  }

  public String getWindowTitle() {
    return Policy.bind("RevertDialog.title"); // $NON-NLS-1$
  }

  public void createButtonsForButtonBar(Composite parent, SvnWizardDialog wizardDialog) {}

  public void setResourceRemoved(boolean resourceRemoved) {
    this.resourceRemoved = resourceRemoved;
  }

  public boolean isResourceRemoved() {
    return resourceRemoved;
  }

  public void updatePreference(boolean includeUnversioned) {
    SVNUIPlugin.getPlugin()
        .getPreferenceStore()
        .setValue(SHOW_UNVERSIONED, Boolean.toString(includeUnversioned));
  }

  private boolean canFinish() {
    return selectedResources.length > 0;
  }
}
