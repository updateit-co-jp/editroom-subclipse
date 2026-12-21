/**
 * ***************************************************************************** Copyright (c) 2004,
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

package jp.updateit.subclipse.ui.subscriber;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Preferences.IPropertyChangeListener;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.viewers.AbstractTreeViewer;
import org.eclipse.jface.viewers.ILabelDecorator;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.swt.graphics.Image;
import org.eclipse.team.core.TeamException;
import org.eclipse.team.core.synchronize.FastSyncInfoFilter;
import org.eclipse.team.core.synchronize.FastSyncInfoFilter.SyncInfoDirectionFilter;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.internal.ui.synchronize.ChangeSetCapability;
import org.eclipse.team.internal.ui.synchronize.IChangeSetProvider;
import org.eclipse.team.ui.TeamUI;
import org.eclipse.team.ui.synchronize.ISynchronizeModelElement;
import org.eclipse.team.ui.synchronize.ISynchronizePageConfiguration;
import org.eclipse.team.ui.synchronize.ISynchronizeParticipantDescriptor;
import org.eclipse.team.ui.synchronize.ISynchronizeScope;
import org.eclipse.team.ui.synchronize.SynchronizePageActionGroup;
import org.eclipse.ui.IActionBars;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.model.WorkbenchLabelProvider;
import jp.updateit.subclipse.core.ISVNCoreConstants;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.core.sync.SVNStatusSyncInfo;
import jp.updateit.subclipse.core.sync.SVNWorkspaceSubscriber;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.actions.ShowOutOfDateFoldersAction;
import jp.updateit.subclipse.ui.internal.ScopableSubscriberParticipant;
import jp.updateit.subclipse.ui.util.ResourceSelectionTreeDecorator;

/**
 * This is an example synchronize participant for the file system provider. It will allow showing
 * synchronization state for local resources mapped to a remote file system location.
 *
 * @since 3.0
 */
public class SVNSynchronizeParticipant extends ScopableSubscriberParticipant
    implements IChangeSetProvider, IPropertyChangeListener {

  /** The particpant ID as defined in the plugin manifest */
  public static final String ID = "jp.updateit.subclipse.participant"; // $NON-NLS-1$

  public static final String TOOLBAR_CONTRIBUTION_GROUP = "toolbar_group_1"; // $NON-NLS-1$

  /** Contxt menu action group for synchronize view actions */
  public static final String CONTEXT_MENU_CONTRIBUTION_GROUP_1 = "context_group_1";

  public IResource[] resources;

  private ChangeSetCapability capability;

  /** A custom label decorator that will show the remote mapped path for each file. */
  private class SVNParticipantLabelDecorator extends LabelProvider implements ILabelDecorator {
    ResourceSelectionTreeDecorator resourceDecorator = new ResourceSelectionTreeDecorator();
    WorkbenchLabelProvider labelProvider = new WorkbenchLabelProvider();

    /* (non-Javadoc)
     * @see org.eclipse.jface.viewers.ILabelDecorator#decorateImage(org.eclipse.swt.graphics.Image, java.lang.Object)
     */
    public Image decorateImage(Image image, Object element) {
      if (element instanceof ISynchronizeModelElement model) {
        IResource resource = model.getResource();
        if (resource == null) return null;
        try {
          var status = SVNWorkspaceRoot.getSVNResourceFor(resource).getStatus();
          int direction = SyncInfo.getDirection(model.getKind());
          // Incoming repository additions may have no local node. Keep the Team image
          // instead of replacing its direction decorator with the local unversioned icon.
          if (!status.isManaged()
              && direction != SyncInfo.INCOMING
              && direction != SyncInfo.CONFLICTING) {
            image = labelProvider.getImage(resource);
            image = resourceDecorator.getImage(image, ResourceSelectionTreeDecorator.UNVERSIONED);
          }
          if (status.hasTreeConflict()) {
            image = resourceDecorator.getImage(image, ResourceSelectionTreeDecorator.TREE_CONFLICT);
          } else if (status.isTextConflicted()) {
            image =
                resourceDecorator.getImage(image, ResourceSelectionTreeDecorator.TEXT_CONFLICTED);
          }
        } catch (SVNException e) {
        }
      }
      return image;
    }

    /* (non-Javadoc)
     * @see org.eclipse.jface.viewers.ILabelDecorator#decorateText(java.lang.String, java.lang.Object)
     */
    public String decorateText(String text, Object element) {
      try {
        if (element instanceof ISynchronizeModelElement) {
          IResource resource = ((ISynchronizeModelElement) element).getResource();
          if (resource != null) {
            SVNStatusSyncInfo info =
                (SVNStatusSyncInfo) SVNWorkspaceSubscriber.getInstance().getSyncInfo(resource);
            if (info != null) {
              return text + info.getLabel(); // $NON-NLS-1$ //$NON-NLS-2$
            }
          }
        }
      } catch (TeamException e) {
      }
      return null;
    }
  }

  /**
   * Action group that contributes the get an put menus to the context menu in the synchronize view
   */
  private class SVNParticipantActionGroup extends SynchronizePageActionGroup {
    Action expandAllAction;
    private UpdateSynchronizeAction updateToolbar;
    private CommitSynchronizeAction commitToolbar;

    /* (non-Javadoc)
     * @see org.eclipse.team.ui.synchronize.SynchronizePageActionGroup#initialize(org.eclipse.team.ui.synchronize.ISynchronizePageConfiguration)
     */
    public void initialize(ISynchronizePageConfiguration configuration) {
      super.initialize(configuration);

      updateToolbar =
          new UpdateSynchronizeAction(
              null, configuration, getVisibleRootsSelectionProvider()) { // $NON-NLS-1$
            protected FastSyncInfoFilter getSyncInfoFilter() {
              return new SyncInfoDirectionFilter(
                  new int[] {SyncInfo.INCOMING, SyncInfo.CONFLICTING});
            }
          };
      updateToolbar.setToolTipText(Policy.bind("SyncAction.updateAll")); // $NON-NLS-1$
      updateToolbar.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_UPDATE_ALL));
      updateToolbar.setConfirm(true);

      commitToolbar =
          new CommitSynchronizeAction(
              null, configuration, getVisibleRootsSelectionProvider()); // $NON-NLS-1$
      commitToolbar.setToolTipText(Policy.bind("SyncAction.commitAll")); // $NON-NLS-1$
      commitToolbar.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_COMMIT_ALL));

      ShowOutOfDateFoldersAction showOutOfDateFoldersAction =
          SVNUIPlugin.getPlugin().getShowOutOfDateFoldersAction();
      showOutOfDateFoldersAction.setSvnSynchronizeParticipant(SVNSynchronizeParticipant.this);
      appendToGroup(
          ISynchronizePageConfiguration.P_VIEW_MENU,
          ISynchronizePageConfiguration.MODE_GROUP,
          showOutOfDateFoldersAction);

      UpdateSynchronizeAction updateAction =
          new UpdateSynchronizeAction(
              Policy.bind("SyncAction.update"), configuration); // $NON-NLS-1$
      updateAction.setId("jp.updateit.subclipse.ui.syncViewUpdate");
      updateAction.setActionDefinitionId("jp.updateit.subclipse.ui.update");
      updateAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_UPDATE));
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          updateAction);

      CommitSynchronizeAction commitAction =
          new CommitSynchronizeAction(
              Policy.bind("SyncAction.commit"), configuration); // $NON-NLS-1$
      commitAction.setId("jp.updateit.subclipse.ui.syncViewCommit");
      commitAction.setActionDefinitionId("jp.updateit.subclipse.ui.commit");
      commitAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_COMMIT));
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          commitAction);

      GenerateDiffFileSynchronizeAction generateDiffFileAction =
          new GenerateDiffFileSynchronizeAction(
              Policy.bind("SyncAction.createPatch"), configuration); // $NON-NLS-1$
      generateDiffFileAction.setId("jp.updateit.subclipse.ui.syncViewCreatePatch");
      generateDiffFileAction.setActionDefinitionId(
          "jp.updateit.subclipse.ui.GenerateDiff");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          generateDiffFileAction);

      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          new Separator());

      OverrideAndUpdateSynchronizeAction overrideAction =
          new OverrideAndUpdateSynchronizeAction(
              Policy.bind("SyncAction.override"), configuration); // $NON-NLS-1$
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          overrideAction);
      MarkMergedSynchronizeAction markMergedAction =
          new MarkMergedSynchronizeAction(
              Policy.bind("SyncAction.markMerged"), configuration); // $NON-NLS-1$
      markMergedAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_MARKMERGED));
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          markMergedAction);

      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          new Separator());

      AddSynchronizeAction addAction =
          new AddSynchronizeAction(Policy.bind("SyncAction.add"), configuration); // $NON-NLS-1$
      addAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_ADD));
      addAction.setId("jp.updateit.subclipse.ui.syncViewAdd");
      addAction.setActionDefinitionId("jp.updateit.subclipse.ui.add");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          addAction);
      IgnoreSynchronizeAction ignoreAction =
          new IgnoreSynchronizeAction(
              Policy.bind("SyncAction.ignore"), configuration); // $NON-NLS-1$
      ignoreAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_IGNORE));
      ignoreAction.setId("jp.updateit.subclipse.ui.syncViewIgnore");
      ignoreAction.setActionDefinitionId("jp.updateit.subclipse.ui.ignore");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          ignoreAction);
      RevertSynchronizeAction revertAction =
          new RevertSynchronizeAction(
              Policy.bind("SyncAction.revert"), configuration); // $NON-NLS-1$
      revertAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_REVERT));
      revertAction.setId("jp.updateit.subclipse.ui.syncViewRevert");
      revertAction.setActionDefinitionId("jp.updateit.subclipse.ui.revert");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          revertAction);

      ShowHistorySynchronizeAction historyAction =
          new ShowHistorySynchronizeAction(
              Policy.bind("SyncAction.history"), configuration); // $NON-NLS-1$
      historyAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_SHOWHISTORY));
      historyAction.setId("jp.updateit.subclipse.ui.syncViewShowResourceInHistoryAction");
      historyAction.setActionDefinitionId(
          "jp.updateit.subclipse.ui.showresourceinhistoryaction");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          historyAction);
      ShowPropertiesSynchronizeAction propertiesAction =
          new ShowPropertiesSynchronizeAction(
              Policy.bind("SyncAction.properties"), configuration); // $NON-NLS-1$
      propertiesAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_SHOWPROPERTY));
      propertiesAction.setId("jp.updateit.subclipse.ui.syncViewShowSvnProperties");
      propertiesAction.setActionDefinitionId(
          "jp.updateit.subclipse.ui.showsvnproperties");
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          propertiesAction);
      EditConflictsSynchronizeAction conflictsAction =
          new EditConflictsSynchronizeAction(
              Policy.bind("SyncAction.conflicts"), configuration); // $NON-NLS-1$			
      conflictsAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_EDITCONFLICT));
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          conflictsAction);
      ResolveSynchronizeAction resolveAction =
          new ResolveSynchronizeAction(
              Policy.bind("SyncAction.resolve"), configuration); // $NON-NLS-1$
      resolveAction.setImageDescriptor(
          SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_MENU_RESOLVE));
      appendToGroup(
          ISynchronizePageConfiguration.P_CONTEXT_MENU,
          CONTEXT_MENU_CONTRIBUTION_GROUP_1,
          resolveAction);

      final Viewer viewer = configuration.getPage().getViewer();

      if (viewer instanceof AbstractTreeViewer) {
        expandAllAction =
            new Action(
                null,
                SVNUIPlugin.getPlugin()
                    .getImageDescriptor(ISVNUIConstants.IMG_EXPAND_ALL)) { // $NON-NLS-1$
              public void run() {
                viewer.getControl().setRedraw(false);
                ((AbstractTreeViewer) viewer)
                    .expandToLevel(viewer.getInput(), AbstractTreeViewer.ALL_LEVELS);
                viewer.getControl().setRedraw(true);
              }
            };

        expandAllAction.setToolTipText(Policy.bind("SyncAction.expandAllTooltip")); // $NON-NLS-1$
        expandAllAction.setHoverImageDescriptor(
            SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_EXPAND_ALL));
      }
    }

    /*
     * (non-Javadoc)
     * @see org.eclipse.team.ui.synchronize.SynchronizePageActionGroup#fillActionBars(org.eclipse.ui.IActionBars)
     */
    public void fillActionBars(IActionBars actionBars) {
      IToolBarManager manager = actionBars.getToolBarManager();

      appendToGroup(manager, ISynchronizePageConfiguration.NAVIGATE_GROUP, expandAllAction);
      appendToGroup(manager, TOOLBAR_CONTRIBUTION_GROUP, updateToolbar);
      appendToGroup(manager, TOOLBAR_CONTRIBUTION_GROUP, commitToolbar);
    }
  }

  /** No arg contructor used for creation of persisted participant after startup */
  public SVNSynchronizeParticipant() {
    super();
  }

  public SVNSynchronizeParticipant(ISynchronizeScope scope) {
    super(scope);
    setSubscriber(SVNWorkspaceSubscriber.getInstance());
  }

  /** @see org.eclipse.team.ui.synchronize.ISynchronizeParticipant#init(org.eclipse.ui.IMemento) */
  public void init(String secondaryId, IMemento memento) throws PartInitException {
    super.init(secondaryId, memento);
    setSubscriber(SVNWorkspaceSubscriber.getInstance());
    SVNProviderPlugin.getPlugin().getPluginPreferences().addPropertyChangeListener(this);
  }

  protected ISynchronizeParticipantDescriptor getDescriptor() {
    return TeamUI.getSynchronizeManager().getParticipantDescriptor(ID);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.ui.synchronize.subscribers.SubscriberParticipant#initializeConfiguration(org.eclipse.team.ui.synchronize.ISynchronizePageConfiguration)
   */
  protected void initializeConfiguration(ISynchronizePageConfiguration configuration) {
    super.initializeConfiguration(configuration);

    ILabelDecorator labelDecorator = new SVNParticipantLabelDecorator();
    configuration.addLabelDecorator(labelDecorator);

    configuration.addMenuGroup(
        ISynchronizePageConfiguration.P_TOOLBAR_MENU, TOOLBAR_CONTRIBUTION_GROUP);

    // Add support for showing mode buttons
    configuration.setSupportedModes(ISynchronizePageConfiguration.ALL_MODES);
    configuration.setMode(ISynchronizePageConfiguration.BOTH_MODE);

    // Create the action group that contributes the get and put actions
    configuration.addActionContribution(new SVNParticipantActionGroup());
    // Add the get and put group to the context menu
    configuration.addMenuGroup(
        ISynchronizePageConfiguration.P_CONTEXT_MENU, CONTEXT_MENU_CONTRIBUTION_GROUP_1);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.ui.synchronize.AbstractSynchronizeParticipant#isViewerContributionsSupported()
   */
  protected boolean isViewerContributionsSupported() {
    return true;
  }

  public ChangeSetCapability getChangeSetCapability() {
    if (capability == null) {
      capability = new SVNChangeSetCapability();
    }
    return capability;
  }

  public IStatus refresh(IResource[] resources, IProgressMonitor monitor) {
    this.resources = resources;
    return refreshNow(resources, getLongTaskName(resources), monitor);
  }

  public void propertyChange(org.eclipse.core.runtime.Preferences.PropertyChangeEvent event) {
    if (event.getProperty().equals(ISVNCoreConstants.PREF_IGNORE_HIDDEN_CHANGES)) {
      if (getResources() != null) {
        refresh(getResources(), new NullProgressMonitor());
        reset();
      }
    }
  }
}
