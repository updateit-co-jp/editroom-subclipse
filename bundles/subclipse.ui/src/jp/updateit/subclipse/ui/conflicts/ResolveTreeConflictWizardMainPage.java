/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.conflicts;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.dialogs.ContainerSelectionDialog;
import org.eclipse.ui.dialogs.ResourceSelectionDialog;
import org.eclipse.ui.dialogs.SelectionDialog;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.ISVNRemoteResource;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.commands.GetRemoteResourceCommand;
import jp.updateit.subclipse.core.resources.SVNTreeConflict;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.core.util.File2Resource;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Messages;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNConflictDescriptor;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public class ResolveTreeConflictWizardMainPage extends WizardPage {
  private Button mergeFromRepositoryButton;
  private Button compareButton;

  private Button replaceButton;

  private Button revertButton;
  private Button deleteButton1;
  private Button deleteButton2;
  private Button markResolvedButton;

  private Button option1Button;
  private Button option2Button;
  private Button option3Button;
  private Group option1Group;
  private Group option2Group;

  private Text mergeTargetText;
  private Combo mergeTargetCombo;
  private final List<IResource> mergeChoices = new ArrayList<>();
  private Label compareLabel;

  private Combo revertCombo;

  private boolean markResolvedEnabled = true;

  private ISVNStatus copiedTo;
  private ISVNStatus remoteCopiedTo;
  private ISVNStatus[] adds;
  private IResource mergeTarget;
  private TargetState chosenState;
  private IResource theirs;
  private IResource mine;

  private IResource revertResource;
  private IResource deleteResource1;
  private IResource deleteResource2;
  private ISVNLocalResource svnCompareResource;

  private IResource compareResource1;
  private IResource compareResource2;
  private ISVNRemoteResource remoteResource;
  private String mergeFromUrl;

  private SVNTreeConflict treeConflict;

  public ResolveTreeConflictWizardMainPage() {
    super(
        "main",
        Messages.ResolveTreeConflictWizardMainPage_specifySteps,
        SVNUIPlugin.getPlugin()
            .getImageDescriptor(ISVNUIConstants.IMG_WIZBAN_RESOLVE_TREE_CONFLICT)); // $NON-NLS-1$
  }

  public void createControl(Composite parent) {
    ResolveTreeConflictWizard wizard = (ResolveTreeConflictWizard) getWizard();
    treeConflict = wizard.getTreeConflict();

    Composite outerContainer = new Composite(parent, SWT.NONE);
    outerContainer.setLayout(new GridLayout());
    outerContainer.setLayoutData(
        new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));

    Group detailsGroup = new Group(outerContainer, SWT.NONE);
    detailsGroup.setText(Messages.ResolveTreeConflictWizardMainPage_conflictDescription);
    GridLayout detailsLayout = new GridLayout();
    detailsLayout.numColumns = 2;
    detailsGroup.setLayout(detailsLayout);
    detailsGroup.setLayoutData(
        new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));

    Label label = new Label(detailsGroup, SWT.NONE);
    label.setText(treeConflict.getDescription());
    GridData gd = new GridData();
    gd.horizontalSpan = 2;
    label.setLayoutData(gd);

    label = new Label(detailsGroup, SWT.NONE);
    gd = new GridData();
    gd.horizontalSpan = 2;
    label.setLayoutData(gd);

    label = new Label(detailsGroup, SWT.NONE);
    label.setText(Messages.ResolveTreeConflictWizardMainPage_sourceLeft);
    label = new Label(detailsGroup, SWT.WRAP);
    if (treeConflict.getConflictDescriptor().getSrcLeftVersion() != null) {
      label.setText(treeConflict.getConflictDescriptor().getSrcLeftVersion().toString());
    }
    gd = new GridData();
    gd.widthHint = 500;
    label.setLayoutData(gd);

    label = new Label(detailsGroup, SWT.NONE);
    gd = new GridData();
    gd.horizontalSpan = 2;
    label.setLayoutData(gd);

    label = new Label(detailsGroup, SWT.NONE);
    label.setText(Messages.ResolveTreeConflictWizardMainPage_sourceRight);
    label = new Label(detailsGroup, SWT.WRAP);
    if (treeConflict.getConflictDescriptor().getSrcRightVersion() != null) {
      label.setText(treeConflict.getConflictDescriptor().getSrcRightVersion().toString());
    }
    gd = new GridData();
    gd.widthHint = 500;
    label.setLayoutData(gd);

    Group resolutionGroup = new Group(outerContainer, SWT.NONE);
    resolutionGroup.setText(Messages.ResolveTreeConflictWizardMainPage_resolutionSteps);
    GridLayout resolutionLayout = new GridLayout();
    resolutionLayout.numColumns = 1;
    resolutionGroup.setLayout(resolutionLayout);
    resolutionGroup.setLayoutData(
        new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));

    SVNConflictDescriptor conflictDescriptor = treeConflict.getConflictDescriptor();
    int reason = conflictDescriptor.getReason();
    int action = conflictDescriptor.getAction();
    int operation = conflictDescriptor.getOperation();
    if ((reason == SVNConflictDescriptor.Reason.deleted
            || reason == SVNConflictDescriptor.Reason.missing)
        && action == SVNConflictDescriptor.Action.edit) {
      if (operation == SVNConflictDescriptor.Operation._merge)
        remoteCopiedTo = lookupTarget(w -> w.getRemoteCopiedTo(true));
      else copiedTo = lookupTarget(w -> w.getLocalCopiedTo(false));
      getRemoteResource(wizard, treeConflict);
      compareButton = new Button(resolutionGroup, SWT.CHECK);
      compareButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_compare
              + conflictDescriptor.getSrcRightVersion().getPathInRepos()
              + Messages.ResolveTreeConflictWizardMainPage_compareTo);
      compareLabel = new Label(resolutionGroup, SWT.NONE);
      compareLabel.setText(Messages.ResolveTreeConflictWizardMainPage_compareEditorInformation);
      compareLabel.setVisible(false);
      mergeFromRepositoryButton = new Button(resolutionGroup, SWT.CHECK);
      mergeFromRepositoryButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_merge
              + conflictDescriptor.getSrcRightVersion().getPathInRepos()
              + Messages.ResolveTreeConflictWizardMainPage_intoTarget);
      Group mergeTargetGroup = new Group(resolutionGroup, SWT.NONE);
      mergeTargetGroup.setText(Messages.ResolveTreeConflictWizardMainPage_compareMergeTarget);
      GridLayout mergeTargetLayout = new GridLayout();
      mergeTargetLayout.numColumns = 2;
      mergeTargetGroup.setLayout(mergeTargetLayout);
      mergeTargetGroup.setLayoutData(
          new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
      mergeTargetText = new Text(mergeTargetGroup, SWT.BORDER | SWT.READ_ONLY);
      gd = new GridData(GridData.FILL_HORIZONTAL | GridData.GRAB_HORIZONTAL);
      mergeTargetText.setLayoutData(gd);
      if (copiedTo != null) {
        mergeTarget = File2Resource.getResource(copiedTo.getFile());
        svnCompareResource = SVNWorkspaceRoot.getSVNResourceFor(mergeTarget);
        mergeTargetText.setText(mergeTarget.getFullPath().toString());
      } else if (remoteCopiedTo != null) {
        mergeTarget = File2Resource.getResource(remoteCopiedTo.getFile());
        svnCompareResource = SVNWorkspaceRoot.getSVNResourceFor(mergeTarget);
        mergeTargetText.setText(mergeTarget.getFullPath().toString());
      } else {
        setPageComplete(false);
      }
      Button selectMergeTargetButton = new Button(mergeTargetGroup, SWT.PUSH);
      selectMergeTargetButton.setText(Messages.ResolveTreeConflictWizardMainPage_browse);
      selectMergeTargetButton.addSelectionListener(
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent evt) {
              String title;
              if (mergeFromRepositoryButton == null && compareButton != null)
                title = Messages.ResolveTreeConflictWizardMainPage_selectCompareTarget;
              else if (compareButton == null && mergeFromRepositoryButton != null)
                title = Messages.ResolveTreeConflictWizardMainPage_selectMergeTarget;
              else title = Messages.ResolveTreeConflictWizardMainPage_selectCompareMergeTarget;
              SelectionDialog dialog;
              boolean container = isContainer();
              if (container)
                dialog =
                    new ContainerSelectionDialog(
                        getShell(), treeConflict.getResource().getProject(), false, title);
              else
                dialog =
                    new ResourceSelectionDialog(
                        getShell(), treeConflict.getResource().getProject(), title);
              if (dialog.open() == SelectionDialog.OK) {
                Object[] selectedResources = dialog.getResult();
                IResource selectedResource = null;
                if (selectedResources != null && selectedResources.length > 0) {
                  if (selectedResources[0] instanceof IResource)
                    selectedResource = (IResource) selectedResources[0];
                  if (selectedResources[0] instanceof Path) {
                    Path path = (Path) selectedResources[0];
                    selectedResource = ResourcesPlugin.getWorkspace().getRoot().getFolder(path);
                  }
                }
                if (selectedResource != null) {
                  mergeTarget = selectedResource;
                  svnCompareResource = SVNWorkspaceRoot.getSVNResourceFor(mergeTarget);
                  mergeTargetText.setText(mergeTarget.getFullPath().toString());
                  setPageComplete(true);
                }
              }
            }
          });
      mergeFromRepositoryButton.setSelection(true);
      SelectionListener choiceListener =
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent evt) {
              if (compareButton.getSelection()
                  || (mergeFromRepositoryButton != null
                      && mergeFromRepositoryButton.getSelection()))
                setPageComplete(
                    (mergeTargetText != null && mergeTargetText.getText().length() > 0)
                        || (mergeTargetCombo != null && mergeTargetCombo.getText().length() > 0));
              else setPageComplete(true);
              if (compareButton.getSelection()) {
                compareLabel.setVisible(true);
                mergeFromRepositoryButton.setEnabled(false);
                markResolvedButton.setEnabled(false);
              } else {
                compareLabel.setVisible(false);
                mergeFromRepositoryButton.setEnabled(true);
                markResolvedButton.setEnabled(true);
              }
            }
          };
      compareButton.addSelectionListener(choiceListener);
      if (mergeFromRepositoryButton != null)
        mergeFromRepositoryButton.addSelectionListener(choiceListener);
    }
    if (reason == SVNConflictDescriptor.Reason.edited
        && action == SVNConflictDescriptor.Action.delete) {
      compareButton = new Button(resolutionGroup, SWT.CHECK);
      String name;
      boolean container = isContainer();
      if (container) name = treeConflict.getResource().getFullPath().toString();
      else name = treeConflict.getResource().getName();
      compareButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_compare
              + name
              + Messages.ResolveTreeConflictWizardMainPage_to);
      compareButton.setSelection(false);
      if (operation != SVNConflictDescriptor.Operation._switch) {
        compareLabel = new Label(resolutionGroup, SWT.NONE);
        compareLabel.setText(Messages.ResolveTreeConflictWizardMainPage_compareEditorInformation);
        compareLabel.setVisible(false);
      }
      compareResource2 = treeConflict.getResource();
      if (operation == SVNConflictDescriptor.Operation._merge) {
        ISVNStatus[] additions = lookupTarget(ResolveTreeConflictWizard::getAdds);
        if (additions != null) {
          for (ISVNStatus addition : additions) {
            IResource candidate = File2Resource.getResource(addition.getFile());
            if (isMergeCandidate(compareResource2, candidate)) mergeChoices.add(candidate);
          }
        }
        mergeFromRepositoryButton = new Button(resolutionGroup, SWT.CHECK);
        if (container) name = treeConflict.getResource().getFullPath().toString();
        else name = treeConflict.getResource().getName();
        mergeFromRepositoryButton.setText(
            Messages.ResolveTreeConflictWizardMainPage_merge
                + name
                + Messages.ResolveTreeConflictWizardMainPage_into);
        mergeFromRepositoryButton.setSelection(true);
        mergeFromUrl = wizard.getSvnResource().getUrl().toString();
      } else {
        remoteCopiedTo = lookupTarget(w -> w.getRemoteCopiedTo(true));
      }

      Composite mergeTargetGroup = new Composite(resolutionGroup, SWT.NONE);
      GridLayout mergeTargetLayout = new GridLayout();
      mergeTargetLayout.numColumns = 2;
      mergeTargetGroup.setLayout(mergeTargetLayout);
      mergeTargetGroup.setLayoutData(
          new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
      if (mergeChoices.isEmpty()) {
        mergeTargetText = new Text(mergeTargetGroup, SWT.BORDER | SWT.READ_ONLY);
        gd = new GridData(GridData.FILL_HORIZONTAL | GridData.GRAB_HORIZONTAL);
        mergeTargetText.setLayoutData(gd);
      } else {
        mergeTargetCombo = new Combo(mergeTargetGroup, SWT.BORDER | SWT.READ_ONLY);
        mergeTargetCombo.setLayoutData(gd);
        for (IResource candidate : mergeChoices) {
          mergeTargetCombo.add(candidate.getFullPath().toString());
        }
        mergeTargetCombo.addSelectionListener(
            new SelectionAdapter() {
              public void widgetSelected(SelectionEvent evt) {
                int index = mergeTargetCombo.getSelectionIndex();
                if (index >= 0) chooseTarget(mergeChoices.get(index));
              }
            });
      }
      // A scheduled addition elsewhere in the project need not be a move.
      if (operation == SVNConflictDescriptor.Operation._merge) {
        setPageComplete(false);
      } else if (remoteCopiedTo != null) {
        chooseTarget(File2Resource.getResource(remoteCopiedTo.getFile()));
      }
      Button selectMergeTargetButton = new Button(mergeTargetGroup, SWT.PUSH);
      selectMergeTargetButton.setText(Messages.ResolveTreeConflictWizardMainPage_browse);
      selectMergeTargetButton.addSelectionListener(
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent evt) {
              String title;
              if (mergeFromRepositoryButton == null && compareButton != null)
                title = Messages.ResolveTreeConflictWizardMainPage_selectCompareTarget;
              else if (compareButton == null && mergeFromRepositoryButton != null)
                title = Messages.ResolveTreeConflictWizardMainPage_selectMergeTarget;
              else title = Messages.ResolveTreeConflictWizardMainPage_selectCompareMergeTarget;
              SelectionDialog dialog;
              boolean container = isContainer();
              if (container)
                dialog =
                    new ContainerSelectionDialog(
                        getShell(), treeConflict.getResource().getProject(), false, title);
              else
                dialog =
                    new ResourceSelectionDialog(
                        getShell(), treeConflict.getResource().getProject(), title);
              if (dialog.open() == SelectionDialog.OK) {
                Object[] selectedResources = dialog.getResult();
                IResource selectedResource = null;
                if (selectedResources != null && selectedResources.length > 0) {
                  if (selectedResources[0] instanceof IResource)
                    selectedResource = (IResource) selectedResources[0];
                  if (selectedResources[0] instanceof Path) {
                    Path path = (Path) selectedResources[0];
                    selectedResource = ResourcesPlugin.getWorkspace().getRoot().getFolder(path);
                  }
                }
                if (selectedResource != null) chooseTarget(selectedResource);
              }
            }
          });
      if (operation == SVNConflictDescriptor.Operation._switch) {
        compareLabel = new Label(resolutionGroup, SWT.NONE);
        compareLabel.setText(Messages.ResolveTreeConflictWizardMainPage_compareEditorInformation);
        compareLabel.setVisible(false);
      }
      if (operation != SVNConflictDescriptor.Operation._merge) {
        revertResource = treeConflict.getResource();
        if (wizard.isAdded()) {
          revertButton = new Button(resolutionGroup, SWT.CHECK);
          if (revertResource instanceof IContainer) name = revertResource.getFullPath().toString();
          else name = revertResource.getName();
          revertButton.setText(
              Messages.ResolveTreeConflictWizardMainPage_revert
                  + name
                  + Messages.ResolveTreeConflictWizardMainPage_conflictWillBeResolved);
          revertButton.setSelection(true);
        }
        deleteResource1 = treeConflict.getResource();
        deleteButton1 = new Button(resolutionGroup, SWT.CHECK);
        if (deleteResource1 instanceof IContainer) name = deleteResource1.getFullPath().toString();
        else name = deleteResource1.getName();
        if (wizard.isAdded())
          deleteButton1.setText(
              Messages.ResolveTreeConflictWizardMainPage_remove
                  + name
                  + Messages.ResolveTreeConflictWizardMainPage_fromWorkingCopy);
        else deleteButton1.setText(Messages.ResolveTreeConflictWizardMainPage_delete + name);
        deleteButton1.setSelection(true);
        if (wizard.isAdded()) markResolvedEnabled = false;
        SelectionListener choiceListener =
            new SelectionAdapter() {
              public void widgetSelected(SelectionEvent evt) {
                if (compareButton.getSelection()
                    || (mergeFromRepositoryButton != null
                        && mergeFromRepositoryButton.getSelection()))
                  setPageComplete(
                      (mergeTargetText != null && mergeTargetText.getText().length() > 0)
                          || (mergeTargetCombo != null && mergeTargetCombo.getText().length() > 0));
                else setPageComplete(true);
                if (compareButton.getSelection()) {
                  compareLabel.setVisible(true);
                  if (revertButton != null) revertButton.setEnabled(false);
                  deleteButton1.setEnabled(false);
                  markResolvedButton.setEnabled(false);
                } else {
                  compareLabel.setVisible(false);
                  if (revertButton != null) {
                    revertButton.setEnabled(true);
                    deleteButton1.setEnabled(true);
                    markResolvedButton.setEnabled(true);
                    if (revertButton.getSelection()) {
                      deleteButton1.setEnabled(true);
                      markResolvedButton.setSelection(false);
                      markResolvedButton.setEnabled(false);
                    } else {
                      deleteButton1.setSelection(false);
                      deleteButton1.setEnabled(false);
                      markResolvedButton.setEnabled(true);
                    }
                  }
                }
              }
            };
        compareButton.addSelectionListener(choiceListener);
        if (mergeFromRepositoryButton != null)
          mergeFromRepositoryButton.addSelectionListener(choiceListener);
        if (revertButton != null) revertButton.addSelectionListener(choiceListener);
        deleteButton1.addSelectionListener(choiceListener);
      }
      if (operation == SVNConflictDescriptor.Operation._merge) {
        if (treeConflict.getResource().exists()) {
          deleteResource1 = treeConflict.getResource();
          deleteButton1 = new Button(resolutionGroup, SWT.CHECK);
          if (deleteResource1 instanceof IContainer)
            name = deleteResource1.getFullPath().toString();
          else name = deleteResource1.getName();
          deleteButton1.setText(Messages.ResolveTreeConflictWizardMainPage_delete + name);
          // Removing the locally edited source always requires an explicit selection.
          deleteButton1.setSelection(false);
        }
        SelectionListener choiceListener =
            new SelectionAdapter() {
              public void widgetSelected(SelectionEvent evt) {
                boolean needsTarget =
                    compareButton.getSelection() || mergeFromRepositoryButton.getSelection();
                if (!needsTarget) setErrorMessage(null);
                setPageComplete(!needsTarget || mergeTarget != null);
                if (compareButton.getSelection()) {
                  compareLabel.setVisible(true);
                  if (mergeFromRepositoryButton != null)
                    mergeFromRepositoryButton.setEnabled(false);
                  if (deleteButton1 != null) deleteButton1.setEnabled(false);
                  if (markResolvedButton != null) markResolvedButton.setEnabled(false);
                } else {
                  compareLabel.setVisible(false);
                  if (mergeFromRepositoryButton != null) mergeFromRepositoryButton.setEnabled(true);
                  if (deleteButton1 != null) {
                    deleteButton1.setEnabled(true);
                    if (deleteButton1.getSelection() && markResolvedButton != null) {
                      markResolvedButton.setSelection(true);
                      markResolvedButton.setEnabled(false);
                    }
                  }
                  if (markResolvedButton != null) {
                    if (deleteButton1 == null || !deleteButton1.getSelection()) {
                      markResolvedButton.setEnabled(true);
                    }
                  }
                }
              }
            };
        compareButton.addSelectionListener(choiceListener);
        mergeFromRepositoryButton.addSelectionListener(choiceListener);
        if (deleteButton1 != null) {
          deleteButton1.addSelectionListener(choiceListener);
        }
      }
    }
    if (reason == SVNConflictDescriptor.Reason.deleted
        && action == SVNConflictDescriptor.Action.delete
        && operation != SVNConflictDescriptor.Operation._merge) {
      copiedTo = lookupTarget(w -> w.getLocalCopiedTo(true));
      remoteCopiedTo = lookupTarget(w -> w.getRemoteCopiedTo(true));

      theirs = null;
      mine = null;
      if (remoteCopiedTo != null) theirs = File2Resource.getResource(remoteCopiedTo.getFile());
      if (copiedTo != null) mine = File2Resource.getResource(copiedTo.getFile());

      if (mine != null && mine.exists() && theirs != null && theirs.exists()) {
        compareButton = new Button(resolutionGroup, SWT.CHECK);
        String name;
        if (mine instanceof IContainer) name = mine.getFullPath().toString();
        else name = mine.getName();
        compareButton.setText(
            Messages.ResolveTreeConflictWizardMainPage_compare
                + name
                + Messages.ResolveTreeConflictWizardMainPage_to2
                + theirs.getName());
        compareButton.setSelection(false);
        compareResource1 = mine;
        compareResource2 = theirs;
        compareLabel = new Label(resolutionGroup, SWT.NONE);
        compareLabel.setText(Messages.ResolveTreeConflictWizardMainPage_compareEditorInformation);
        compareLabel.setVisible(false);
        compareButton.addSelectionListener(
            new SelectionAdapter() {
              public void widgetSelected(SelectionEvent evt) {
                compareLabel.setVisible(compareButton.getSelection());
                if (option1Button != null) option1Button.setEnabled(!compareButton.getSelection());
                if (option1Group != null) option1Group.setEnabled(!compareButton.getSelection());
                if (option2Button != null) option2Button.setEnabled(!compareButton.getSelection());
                if (option2Group != null) option2Group.setEnabled(!compareButton.getSelection());
                if (option3Button != null) option3Button.setEnabled(!compareButton.getSelection());
                markResolvedButton.setEnabled(!compareButton.getSelection());
              }
            });
      }

      if (mine != null && mine.exists()) {
        option1Button = new Button(resolutionGroup, SWT.RADIO);
        option1Button.setText(
            Messages.ResolveTreeConflictWizardMainPage_choose + mine.getFullPath());
        option1Button.setSelection(true);
        option1Group = new Group(resolutionGroup, SWT.NONE);
        String name;
        if (mine instanceof IContainer) name = mine.getFullPath().toString();
        else name = mine.getName();
        option1Group.setText(name);
        GridLayout option1Layout = new GridLayout();
        option1Layout.numColumns = 1;
        option1Group.setLayout(option1Layout);
        option1Group.setLayoutData(
            new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
        if (theirs != null && theirs.exists()) {
          deleteResource1 = theirs;
          deleteButton1 = new Button(option1Group, SWT.CHECK);
          if (deleteResource1 instanceof IContainer)
            name = deleteResource1.getFullPath().toString();
          else name = deleteResource1.getName();
          deleteButton1.setText(Messages.ResolveTreeConflictWizardMainPage_delete + name);
          deleteButton1.setSelection(true);
        } else option1Group.setVisible(false);
      }

      if (theirs != null && theirs.exists()) {
        option2Button = new Button(resolutionGroup, SWT.RADIO);
        option2Button.setText(
            Messages.ResolveTreeConflictWizardMainPage_choose + theirs.getFullPath());
        if (option1Button == null) option2Button.setSelection(true);
        option2Group = new Group(resolutionGroup, SWT.NONE);
        String name;
        if (theirs instanceof IContainer) name = theirs.getFullPath().toString();
        else name = theirs.getName();
        option2Group.setText(name);
        GridLayout option2Layout = new GridLayout();
        option2Layout.numColumns = 1;
        option2Group.setLayout(option2Layout);
        option2Group.setLayoutData(
            new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
        if (mine != null && mine.exists()) {
          ISVNLocalResource myResource = SVNWorkspaceRoot.getSVNResourceFor(mine);
          try {
            if (myResource.getStatus().isAdded()) {
              revertResource = mine;
              revertButton = new Button(option2Group, SWT.CHECK);
              if (mine instanceof IContainer) name = mine.getFullPath().toString();
              else name = mine.getName();
              revertButton.setText(Messages.ResolveTreeConflictWizardMainPage_revert + name);
              revertButton.setSelection(true);
            }
          } catch (SVNException e) {
            SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
          }
          deleteResource2 = mine;
          deleteButton2 = new Button(option2Group, SWT.CHECK);
          if (deleteResource2 instanceof IContainer)
            name = deleteResource2.getFullPath().toString();
          else name = deleteResource2.getName();
          deleteButton2.setText(
              Messages.ResolveTreeConflictWizardMainPage_remove
                  + name
                  + Messages.ResolveTreeConflictWizardMainPage_fromWorkingCopy);
          deleteButton2.setSelection(true);
          option2Group.setEnabled(option1Button == null);
        } else option2Group.setVisible(false);
      }

      if (mine != null && mine.exists() && theirs != null && theirs.exists()) {
        option3Button = new Button(resolutionGroup, SWT.RADIO);
        option3Button.setText(Messages.ResolveTreeConflictWizardMainPage_chooseBoth);
      }

      SelectionListener optionListener =
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent evt) {
              if (option1Button != null && option1Button.getSelection()) {
                option1Group.setEnabled(true);
                if (option2Group != null) option2Group.setEnabled(false);
              }
              if (option2Button != null && option2Button.getSelection()) {
                option2Group.setEnabled(true);
                if (option1Group != null) option1Group.setEnabled(false);
              }
              if (option3Button.getSelection()) {
                option1Group.setEnabled(false);
                option2Group.setEnabled(false);
              }
              if (revertButton != null) {
                if (revertButton.getSelection()) {
                  deleteButton2.setEnabled(true);
                } else {
                  deleteButton2.setEnabled(false);
                  deleteButton2.setSelection(false);
                }
              }
            }
          };
      if (option1Button != null) option1Button.addSelectionListener(optionListener);
      if (option2Button != null) option2Button.addSelectionListener(optionListener);
      if (option3Button != null) option3Button.addSelectionListener(optionListener);
      if (revertButton != null) revertButton.addSelectionListener(optionListener);
    }
    if (reason == SVNConflictDescriptor.Reason.deleted
        && action == SVNConflictDescriptor.Action.delete
        && operation == SVNConflictDescriptor.Operation._merge) {
      remoteCopiedTo = lookupTarget(w -> w.getRemoteCopiedTo(true));
      if (remoteCopiedTo != null) mine = File2Resource.getResource(remoteCopiedTo.getFile());
      if (mine != null && mine.exists()) {
        try {
          adds = wizard.getAdds();
        } catch (SVNException e) {
          SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        }
        option1Button = new Button(resolutionGroup, SWT.RADIO);
        option1Button.setText(
            Messages.ResolveTreeConflictWizardMainPage_choose + mine.getFullPath());
        option1Button.setSelection(true);

        if (adds != null && adds.length > 0) {
          option1Group = new Group(resolutionGroup, SWT.NONE);
          String name;
          if (mine instanceof IContainer) name = mine.getFullPath().toString();
          else name = mine.getName();
          option1Group.setText(name);
          GridLayout option1Layout = new GridLayout();
          option1Layout.numColumns = 1;
          option1Group.setLayout(option1Layout);
          option1Group.setLayoutData(
              new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
          if (adds.length == 1) {
            revertResource = File2Resource.getResource(adds[0].getFile());
            revertButton = new Button(option1Group, SWT.CHECK);
            if (revertResource instanceof IContainer)
              name = revertResource.getFullPath().toString();
            else name = revertResource.getName();
            revertButton.setText(Messages.ResolveTreeConflictWizardMainPage_revert + name);
            revertButton.setSelection(true);
            deleteResource1 = File2Resource.getResource(adds[0].getFile());
            deleteButton1 = new Button(option1Group, SWT.CHECK);
            if (deleteResource1 instanceof IContainer)
              name = deleteResource1.getFullPath().toString();
            else name = deleteResource1.getName();
            deleteButton1.setText(
                Messages.ResolveTreeConflictWizardMainPage_remove
                    + name
                    + Messages.ResolveTreeConflictWizardMainPage_fromWorkingCopy);
            deleteButton1.setSelection(true);
          } else {
            revertButton = new Button(option1Group, SWT.CHECK);
            revertButton.setText(Messages.ResolveTreeConflictWizardMainPage_revertSelected);
            revertCombo = new Combo(option1Group, SWT.BORDER | SWT.READ_ONLY);
            gd = new GridData(GridData.FILL_HORIZONTAL | GridData.GRAB_HORIZONTAL);
            revertCombo.setLayoutData(gd);
            revertCombo.addSelectionListener(
                new SelectionAdapter() {
                  public void widgetSelected(SelectionEvent evt) {
                    ISVNStatus selectedRevert = adds[revertCombo.getSelectionIndex()];
                    revertResource = File2Resource.getResource(selectedRevert.getFile());
                    deleteResource1 = revertResource;
                  }
                });
            for (int i = 0; i < adds.length; i++) {
              IResource revertResource = File2Resource.getResource(adds[i].getFile());
              revertCombo.add(revertResource.getFullPath().toString());
            }
            revertCombo.select(0);
            revertResource = File2Resource.getResource(adds[0].getFile());
            deleteResource1 = revertResource;
            deleteButton1 = new Button(option1Group, SWT.CHECK);
            deleteButton1.setText(Messages.ResolveTreeConflictWizardMainPage_removeSelected);
            deleteButton1.setEnabled(false);
            setPageComplete(false);
          }
        }

        option2Button = new Button(resolutionGroup, SWT.RADIO);
        option2Group = new Group(resolutionGroup, SWT.NONE);
        GridLayout option2Layout = new GridLayout();
        option2Layout.numColumns = 1;
        option2Group.setLayout(option2Layout);
        option2Group.setLayoutData(
            new GridData(GridData.GRAB_HORIZONTAL | GridData.HORIZONTAL_ALIGN_FILL));
        if (adds == null || adds.length != 1) {
          option2Button.setText(Messages.ResolveTreeConflictWizardMainPage_chooseIncoming);
          option2Group.setText(Messages.ResolveTreeConflictWizardMainPage_incoming);
        } else {
          IResource addResource = File2Resource.getResource(adds[0].getFile());
          option2Button.setText(
              Messages.ResolveTreeConflictWizardMainPage_choose + addResource.getFullPath());
          String name;
          if (addResource instanceof IContainer) name = addResource.getFullPath().toString();
          else name = addResource.getName();
          option2Group.setText(name);
        }
        deleteResource2 = mine;
        deleteButton2 = new Button(option2Group, SWT.CHECK);
        String name;
        if (deleteResource2 instanceof IContainer) name = deleteResource2.getFullPath().toString();
        else name = deleteResource2.getName();
        deleteButton2.setText(Messages.ResolveTreeConflictWizardMainPage_delete + name);
        deleteButton2.setSelection(true);
        option2Group.setEnabled(false);
        option3Button = new Button(resolutionGroup, SWT.RADIO);
        option3Button.setText(Messages.ResolveTreeConflictWizardMainPage_chooseBoth);
        SelectionListener choiceListener =
            new SelectionAdapter() {
              public void widgetSelected(SelectionEvent evt) {
                if (option1Group != null) option1Group.setEnabled(option1Button.getSelection());
                if (option2Group != null) option2Group.setEnabled(option2Button.getSelection());
                if (revertButton != null && deleteButton1 != null) {
                  if (revertButton.getSelection()) {
                    deleteButton1.setEnabled(true);
                  } else {
                    deleteButton1.setEnabled(false);
                    deleteButton1.setSelection(false);
                  }
                }
                if (option1Button.getSelection()) {
                  setPageComplete(revertButton == null || revertButton.getSelection());
                }
                if (option2Button.getSelection()) {
                  setPageComplete(deleteButton2 == null || deleteButton2.getSelection());
                }
                if (option3Button.getSelection()) setPageComplete(true);
              }
            };
        option1Button.addSelectionListener(choiceListener);
        option2Button.addSelectionListener(choiceListener);
        option3Button.addSelectionListener(choiceListener);
        if (revertButton != null) revertButton.addSelectionListener(choiceListener);
        if (deleteButton2 != null) deleteButton2.addSelectionListener(choiceListener);
        if (revertButton != null) revertButton.addSelectionListener(choiceListener);
      }
    }
    if ((reason == SVNConflictDescriptor.Reason.added
            && action == SVNConflictDescriptor.Action.add
            && (operation == SVNConflictDescriptor.Operation._update
                || operation == SVNConflictDescriptor.Operation._merge))
        || (reason == SVNConflictDescriptor.Reason.obstructed
            && action == SVNConflictDescriptor.Action.add
            && operation == SVNConflictDescriptor.Operation._merge)) {
      String name;
      boolean container = isContainer();
      if (container) name = treeConflict.getResource().getFullPath().toString();
      else name = treeConflict.getResource().getName();
      replaceButton = new Button(resolutionGroup, SWT.CHECK);
      replaceButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_0
              + name
              + Messages.ResolveTreeConflictWizardMainPage_1
              + treeConflict.getConflictDescriptor().getSrcRightVersion().getPathInRepos()
              + Messages.ResolveTreeConflictWizardMainPage_inRepository);

      compareButton = new Button(resolutionGroup, SWT.CHECK);
      compareButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_compare
              + name
              + Messages.ResolveTreeConflictWizardMainPage_to2
              + treeConflict.getConflictDescriptor().getSrcRightVersion().getPathInRepos()
              + Messages.ResolveTreeConflictWizardMainPage_inRepository);
      compareButton.setSelection(false);
      compareResource1 = treeConflict.getResource();

      getRemoteResource(wizard, treeConflict);

      compareLabel = new Label(resolutionGroup, SWT.NONE);
      compareLabel.setText(Messages.ResolveTreeConflictWizardMainPage_compareEditorInformation);
      compareLabel.setVisible(false);
      SelectionListener choiceListener =
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent evt) {
              if (evt.getSource() == replaceButton) {
                if (replaceButton.getSelection()) {
                  markResolvedButton.setEnabled(false);
                  markResolvedButton.setSelection(true);
                  compareButton.setVisible(false);
                  compareButton.setSelection(false);
                  compareLabel.setVisible(false);
                } else {
                  compareButton.setVisible(true);
                  compareLabel.setVisible(compareButton.getSelection());
                  markResolvedButton.setEnabled(!compareButton.getSelection());
                }
              } else if (evt.getSource() == compareButton) {
                if (compareButton.getSelection()) {
                  compareLabel.setVisible(true);
                  markResolvedButton.setEnabled(false);
                } else {
                  compareLabel.setVisible(false);
                  markResolvedButton.setEnabled(true);
                }
              }
            }
          };
      replaceButton.addSelectionListener(choiceListener);
      compareButton.addSelectionListener(choiceListener);
    }

    if (conflictDescriptor.getSrcLeftVersion() == null) {
      revertButton = new Button(resolutionGroup, SWT.CHECK);
      revertResource = treeConflict.getResource();
      String name;
      if (revertResource instanceof IContainer) name = revertResource.getFullPath().toString();
      else name = revertResource.getName();
      revertButton.setText(
          Messages.ResolveTreeConflictWizardMainPage_revert
              + name
              + Messages.ResolveTreeConflictWizardMainPage_conflictWillBeResolved);
      revertButton.addSelectionListener(
          new SelectionAdapter() {
            public void widgetSelected(SelectionEvent e) {
              if (revertButton.getSelection()) {
                markResolvedButton.setSelection(false);
              }
              markResolvedButton.setEnabled(!revertButton.getSelection());
            }
          });
    }

    markResolvedButton = new Button(resolutionGroup, SWT.CHECK);
    markResolvedButton.setText(Messages.ResolveTreeConflictWizardMainPage_markResolved);
    markResolvedButton.setSelection(true);
    if (markResolvedEnabled) {
      markResolvedButton.setSelection(true);
    } else {
      markResolvedButton.setEnabled(false);
    }

    setMessage(Messages.ResolveTreeConflictWizardMainPage_message);

    setControl(outerContainer);
  }

  static boolean isMergeCandidate(IResource source, IResource candidate) {
    if (candidate == null || !candidate.isAccessible() || candidate.getType() != source.getType()) {
      return false;
    }
    var from = source.getLocation();
    var to = candidate.getLocation();
    return from != null && to != null && !from.isPrefixOf(to) && !to.isPrefixOf(from);
  }

  // A resource handle can point to a different file at the same path even
  // when the workspace is synchronized. Record both Eclipse and filesystem
  // metadata. Do not read the file contents or do this I/O on the UI thread.
  record TargetState(
      java.nio.file.Path path,
      long stamp,
      Object fileKey,
      FileTime created,
      FileTime modified,
      long size) {
    static TargetState read(IResource source, IResource target) throws IOException {
      if (!isMergeCandidate(source, target)
          || !target.isSynchronized(IResource.DEPTH_ZERO)) return null;
      long stamp = target.getModificationStamp();
      if (stamp == IResource.NULL_STAMP) return null;
      var from = source.getLocation().toFile().toPath().toRealPath();
      var to = target.getLocation().toFile().toPath().toRealPath();
      if (from.startsWith(to) || to.startsWith(from) || Files.isSameFile(from, to)) return null;
      var info = Files.readAttributes(to, BasicFileAttributes.class);
      if (target.getType() == IResource.FILE ? !info.isRegularFile() : !info.isDirectory()) {
        return null;
      }
      if (stamp != target.getModificationStamp()) return null;
      return new TargetState(
          to, stamp, info.fileKey(), info.creationTime(), info.lastModifiedTime(), info.size());
    }
  }

  private TargetState targetState(IResource target) {
    IResource source = compareResource2;
    if (target == null || !isMergeCandidate(source, target)) return null;
    return lookupTarget(w -> TargetState.read(source, target));
  }

  boolean validateMergeTarget() {
    if (mergeFromRepositoryButton == null || compareResource2 == null) return true;
    if (!getCompare() && !getMergeFromRepository()) return true;
    if (chosenState != null && chosenState.equals(targetState(mergeTarget))) return true;
    chooseTarget(null);
    return false;
  }

  private void chooseTarget(IResource target) {
    if (mergeFromRepositoryButton != null) chosenState = targetState(target);
    if (mergeFromRepositoryButton != null && chosenState == null) {
      mergeTarget = compareResource1 = null;
      if (mergeTargetCombo != null) mergeTargetCombo.deselectAll();
      else mergeTargetText.setText(""); //$NON-NLS-1$
      setErrorMessage(Messages.ResolveTreeConflictWizardMainPage_invalidMergeTarget);
      setPageComplete(false);
      return;
    }
    if (target == null) return;
    mergeTarget = compareResource1 = target;
    String path = target.getFullPath().toString();
    if (mergeTargetCombo == null) {
      mergeTargetText.setText(path);
    } else {
      int index = mergeChoices.indexOf(target);
      if (index < 0) {
        // SWT.READ_ONLY ignores setText for entries not already in the list.
        index = mergeChoices.size();
        mergeChoices.add(target);
        mergeTargetCombo.add(path);
      }
      mergeTargetCombo.select(index);
    }
    setErrorMessage(null);
    setPageComplete(true);
  }

  private void getRemoteResource(
      ResolveTreeConflictWizard wizard, final SVNTreeConflict treeConflict) {
    ISVNRepositoryLocation repository = wizard.getSvnResource().getRepository();
    SVNRevision revision =
        new SVNRevision.Number(
            treeConflict.getConflictDescriptor().getSrcRightVersion().getPegRevision());
    try {
      SVNUrl url =
          new SVNUrl(
              treeConflict.getConflictDescriptor().getSrcRightVersion().getReposURL()
                  + "/"
                  + treeConflict
                      .getConflictDescriptor()
                      .getSrcRightVersion()
                      .getPathInRepos()); //$NON-NLS-1$
      GetRemoteResourceCommand command = new GetRemoteResourceCommand(repository, url, revision);
      command.run(new NullProgressMonitor());
      remoteResource = command.getRemoteResource();
    } catch (Exception e) {
      SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
    }
  }

  public boolean getMergeFromRepository() {
    if (compareButton != null && compareButton.getSelection()) return false;
    return mergeFromRepositoryButton != null && mergeFromRepositoryButton.getSelection();
  }

  public boolean getReplace() {
    return replaceButton != null && replaceButton.getSelection();
  }

  public boolean getCompare() {
    return compareButton != null && compareButton.getSelection();
  }

  public boolean refreshConflicts() {
    return !getCompare() && markResolvedButton.getSelection();
  }

  public boolean getMarkResolved() {
    return !getCompare() && markResolvedButton.getSelection() && markResolvedButton.isEnabled();
  }

  public IResource getMergeTarget() {
    return mergeTarget;
  }

  public IResource getRevertResource() {
    if (getCompare()) return null;
    if (revertButton != null && revertButton.isEnabled() && revertButton.getSelection())
      return revertResource;
    else return null;
  }

  public IResource getDeleteResource() {
    if (getCompare()) return null;
    if (deleteButton1 != null && deleteButton1.isEnabled() && deleteButton1.getSelection())
      return deleteResource1;
    if (deleteButton2 != null && deleteButton2.isEnabled() && deleteButton2.getSelection())
      return deleteResource2;
    return null;
  }

  public IResource getCompareResource1() {
    return compareResource1;
  }

  public IResource getCompareResource2() {
    return compareResource2;
  }

  public ISVNRemoteResource getRemoteResource() {
    return remoteResource;
  }

  public ISVNLocalResource getSvnCompareResource() {
    return svnCompareResource;
  }

  public String getMergeFromUrl() {
    if (mergeFromUrl == null)
      return treeConflict.getConflictDescriptor().getSrcRightVersion().getReposURL()
          + "/"
          + treeConflict
              .getConflictDescriptor()
              .getSrcRightVersion()
              .getPathInRepos(); //$NON-NLS-1$
    else return mergeFromUrl;
  }

  @FunctionalInterface
  private interface TargetLookup<T> {
    T find(ResolveTreeConflictWizard wizard) throws Exception;
  }

  private <T> T lookupTarget(TargetLookup<T> lookup) {
    ResolveTreeConflictWizard wizard = (ResolveTreeConflictWizard) getWizard();
    AtomicReference<T> result = new AtomicReference<>();
    try {
      // Both the remote log and working-copy status queries may take time.
      getContainer()
          .run(
              true,
              false,
              monitor -> {
                monitor.beginTask(
                    Messages.ResolveTreeConflictWizardMainPage_lookingForCopiedToUrl,
                    IProgressMonitor.UNKNOWN);
                try {
                  result.set(lookup.find(wizard));
                } catch (Exception e) {
                  throw new InvocationTargetException(e);
                } finally {
                  monitor.done();
                }
              });
    } catch (InvocationTargetException e) {
      Throwable cause = e.getCause();
      SVNUIPlugin.log(IStatus.ERROR, cause.getMessage(), cause);
    } catch (InterruptedException e) {
      return null;
    }
    return result.get();
  }

  private boolean isContainer() {
    boolean container;
    if (treeConflict.getResource().exists()) {
      container = treeConflict.getResource() instanceof IContainer;
    } else {
      if (svnCompareResource == null || !svnCompareResource.exists()) {
        container = treeConflict.getResource().getName().indexOf(".") == -1; // $NON-NLS-1$
      } else {
        container = svnCompareResource.isFolder();
      }
    }
    return container;
  }
}
