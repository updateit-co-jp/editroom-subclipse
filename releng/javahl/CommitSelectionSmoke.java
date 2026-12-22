/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.p2smoke;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.viewers.CheckboxTreeViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.core.synchronize.SyncInfoSet;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.sync.SVNWorkspaceSubscriber;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.actions.CommitAction;
import jp.updateit.subclipse.ui.operations.CommitOperation;
import jp.updateit.subclipse.ui.preferences.CommitSelectionPreferencePage;
import jp.updateit.subclipse.ui.preferences.CommitSelectionRules;
import jp.updateit.subclipse.ui.util.ResourceSelectionTree;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizard;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardCommitPage;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardDialog;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Fresh p2 fixture only. Shared Team/Sync commit wizard with real Eclipse resources and JavaHL status. */
final class CommitSelectionSmoke {
  private static final String KEY = ISVNUIConstants.PREF_COMMIT_UNCHECKED_FOLDERS;

  static void run(Shell parent) throws Exception {
    var workspace = ResourcesPlugin.getWorkspace().getRoot();
    IProject project = workspace.getProject("SelectionFixture");
    String config = project.getName() + "/out";
    var store = SVNUIPlugin.getPlugin().getPreferenceStore();
    check(store.getString(KEY).isEmpty(), "not optional by default");
    var preferenceShell = new Shell(parent);
    var prefs = new CommitSelectionPreferencePage();
    try {
      prefs.init(PlatformUI.getWorkbench());
      prefs.createControl(preferenceShell);
      Text text = find((Composite) prefs.getControl(), Text.class);
      for (String invalid : new String[]{"project", "/project/out", "project/../out", "project/",
          "project//out", "C:/out", "project\\out", "project/.", "project/.svn"}) {
        text.setText(invalid);
        check(!prefs.isValid() && !prefs.performOk() && store.getString(KEY).isEmpty(), "accepted " + invalid);
      }
      var literals = new CommitSelectionRules("p/nested/[gen]\np/static*");
      check(literals.matches("p", "nested/[gen]/a", false) && !literals.matches("q", "nested/[gen]/a", false)
          && !literals.matches("p", "nested/[gen]2/a", false) && !literals.matches("p", "nested/[gen]", false)
          && !literals.matches("p", "static1/a", false), "folder/project boundary or literal");
      text.setText(config);
      check(prefs.isValid() && prefs.performOk() && store.getString(KEY).equals(config), "save local rule");
    } finally { prefs.dispose(); preferenceShell.dispose(); }

    Path fixture = Files.createTempDirectory(workspace.getLocation().toFile().toPath().getParent(), "commit-selection-");
    Path seed = Files.createDirectory(fixture.resolve("seed"));
    Files.createDirectory(seed.resolve("out"));
    for (String path : new String[]{"out/modified", "out/deletion", "out/conflict", "outside"}) Files.writeString(seed.resolve(path), "r1\n");
    Path repo = fixture.resolve("repo");
    SVNUrl url = new SVNUrl(repo.toUri().toASCIIString());
    var core = SVNProviderPlugin.getPlugin();
    ISVNClientAdapter client = core.getSVNClient();
    try {
      client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
      client.doImport(seed.toFile(), url, "initial", true);
      Path wc = workspace.getLocation().append(project.getName()).toFile().toPath();
      client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);
      var monitor = new NullProgressMonitor();
      project.create(monitor);
      project.open(monitor);
      RepositoryProvider.map(project, SVNProviderPlugin.PROVIDER_ID);
      Files.writeString(wc.resolve("out/modified"), "intentionally not yet committed");
      Files.writeString(wc.resolve("outside"), "ordinary change");
      Files.writeString(wc.resolve("out/added"), "scheduled add");
      client.addFile(wc.resolve("out/added").toFile());
      client.propertySet(wc.resolve("out").toFile(), "fixture", "prop", false);
      Files.writeString(wc.resolve("out/untracked"), "not scheduled or committed");
      // This tracked ancestor is intentionally checked; commit must not sweep its subtree.
      client.propertySet(wc.toFile(), "fixture", "root", false);
      store.setValue(ISVNUIConstants.PREF_SELECT_UNADDED_RESOURCES_ON_COMMIT, true);
      // The client-adapter API has no keepLocal argument. Use the actual svn operation only
      // in this test fixture; product selection never invokes a process or changes the WC.
      var delete = new ProcessBuilder("svn", "delete", "--keep-local", "--", wc.resolve("out/deletion").toString())
          .redirectErrorStream(true).start();
      String deleteLog = new String(delete.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      check(delete.waitFor() == 0 && Files.exists(wc.resolve("out/deletion")), "keep-local fixture: " + deleteLog);
      Path observer = fixture.resolve("observer");
      client.checkout(url, observer.toFile(), SVNRevision.HEAD, true);
      Files.writeString(observer.resolve("out/conflict"), "remote edit\n");
      client.commit(new File[]{observer.resolve("out/conflict").toFile()}, "conflict fixture", false);
      Files.writeString(wc.resolve("out/conflict"), "local edit\n");
      // Also update the ancestor's BASE revision: its property is included in the test commit.
      client.update(wc.toFile(), SVNRevision.HEAD, true);
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      var roots = new IResource[]{project};
      var action = new CommitAction() {
        IResource[] scan() throws Exception {
          setSelectedResources(roots);
          return getModifiedResources(roots, monitor);
        }
      };
      var candidates = action.scan();
      var sync = new SyncInfoSet();
      for (IResource candidate : candidates) {
        SyncInfo info = SVNWorkspaceSubscriber.getInstance().getSyncInfo(candidate);
        if (info != null) sync.add(info);
      }
      IResource[] commitTargets = null;
      for (var set : new SyncInfoSet[]{null, sync}) {
        // Use the Team action's actual status scan or the Synchronize subscriber's actual outgoing set.
        var visible = set == null ? candidates : set.getResources();
        var page = new SvnWizardCommitPage(visible, url.toString(), null, new HashMap<>(), null, set != null);
        if (set != null) page.setSyncInfoSet(set);
        var wizard = new SvnWizard(page);
        var dialog = new SvnWizardDialog(parent, wizard);
        wizard.setParentDialog(dialog);
        page.setComment("selection fixture");
        dialog.setBlockOnOpen(false);
        try {
          dialog.open();
          var tree = find((Composite) page.getControl(), ResourceSelectionTree.class);
          var viewer = (CheckboxTreeViewer) tree.getTreeViewer();
          var modified = project.getFile("out/modified");
          var added = project.getFile("out/added");
          var deleted = project.getFile("out/deletion");
          var sibling = project.getFile("outside");
          var untracked = project.getFile("out/untracked");
          var conflict = project.getFile("out/conflict");
          check(Set.of(visible).containsAll(Set.of(modified, added, deleted, sibling, conflict)), "missing candidates " + Arrays.toString(visible));
          for (var row : new IResource[]{project.getFolder("out"), modified, added, deleted, sibling, conflict}) {
            check(viewer.testFindItem(row) != null, "row was hidden: " + row);
          }
          Set<IResource> selected = Arrays.stream(tree.getSelectedResources()).collect(Collectors.toSet());
          check(selected.contains(project) && !selected.contains(untracked) && selected.contains(deleted) && selected.contains(conflict) && selected.contains(sibling) && !selected.contains(added)
              && !selected.contains(modified) && !selected.contains(project.getFolder("out")), "bad initial checks " + selected);
          // Real SWT check event. Rebuilding the tree while toggling unversioned visibility
          // must not undo a deliberate re-selection or silently select its unchecked sibling.
          TreeItem item = (TreeItem) viewer.testFindItem(modified);
          item.setChecked(true);
          Event event = new Event();
          event.detail = SWT.CHECK; event.item = item;
          viewer.getTree().notifyListeners(SWT.Selection, event);
          check(viewer.testFindItem(untracked) != null && !viewer.getChecked(untracked), "untracked add candidate missing/selected");
          tree.removeUnversioned();
          tree.addUnversioned();
          ToolBar toolbar = find(tree, ToolBar.class);
          for (String key : new String[]{"tree", "flat", "compressedFolders"}) {
            var switchMode = Arrays.stream(toolbar.getItems()).map(i -> i.getData())
                .filter(ActionContributionItem.class::isInstance).map(ActionContributionItem.class::cast)
                .map(ActionContributionItem::getAction).filter(a -> Policy.bind("ResourceSelectionTree." + key).equals(a.getText()))
                .findFirst().orElseThrow();
            switchMode.run();
            check(viewer.getChecked(modified) && viewer.getChecked(deleted) && !viewer.getChecked(added)
                && !viewer.getChecked(untracked), "manual/default checks lost in " + key);
            verifyMultipleSpaceChecks(tree, viewer, modified, added, deleted);
          }
          check(page.performFinish(), "commit wizard could not finish");
          Set<IResource> result = Set.of(page.getSelectedResources());
          check(result.contains(modified) && result.contains(deleted) && result.contains(conflict) && result.contains(sibling)
              && !result.contains(added) && !result.contains(untracked), "final commit targets " + result);
          // Do not commit a conflict or the synthetic Eclipse project description. Retain the
          // checked root's property, so an unintended recursive commit would include out/added.
          viewer.setChecked(conflict, false);
          viewer.setChecked(project.getFile(".project"), false);
          check(page.performFinish(), "committable subset");
          commitTargets = page.getSelectedResources();
        } finally { dialog.close(); }
      }
      check(Files.readString(wc.resolve("out/modified")).equals("intentionally not yet committed")
          && client.getSingleStatus(wc.resolve("out/deletion").toFile()).getTextStatus()
              .equals(org.tigris.subversion.svnclientadapter.SVNStatusKind.DELETED), "fixture status changed");
      var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
      var op = new CommitOperation(window.getActivePage().getActivePart(), roots, new IResource[0],
          new IResource[0], commitTargets, "explicit selected targets only", false);
      op.setCanRunAsJob(false);
      op.run(monitor);
      client.update(observer.toFile(), SVNRevision.HEAD, true);
      check(Files.readString(observer.resolve("out/modified")).equals("intentionally not yet committed")
          && Files.readString(observer.resolve("outside")).equals("ordinary change")
          && !Files.exists(observer.resolve("out/added")) && !Files.exists(observer.resolve("out/untracked"))
          && !Files.exists(observer.resolve("out/deletion")) && Files.exists(wc.resolve("out/deletion")),
          "repository contents did not match the explicit final selection");
      System.out.println("PASS actual SWT commit widgets: Space toggles every selected file exactly once in all three layouts");
      System.out.println("PASS actual Team/Sync commit selection pages: saved preference, visible A/M off, keep-local D, text conflict and sibling on, manual recheck survives refresh");
    } finally {
      core.getSVNClientManager().returnSVNClient(client);
      store.setToDefault(KEY);
      store.setToDefault(ISVNUIConstants.PREF_SELECT_UNADDED_RESOURCES_ON_COMMIT);
    }
  }

  private static void verifyMultipleSpaceChecks(
      ResourceSelectionTree selector, CheckboxTreeViewer viewer, IResource... targets) {
    var tree = viewer.getTree();
    TreeItem[] selected = Arrays.stream(targets)
        .map(r -> (TreeItem) viewer.testFindItem(r)).toArray(TreeItem[]::new);
    tree.setSelection(selected);
    Set<IResource> before = Set.of(selector.getSelectedResources());
    Set<IResource> inverted = new HashSet<>(before);
    for (var target : targets) {
      if (!inverted.remove(target)) inverted.add(target);
    }
    for (var expected : java.util.List.of(inverted, before)) {
      Event key = new Event();
      key.keyCode = key.character = ' ';
      key.doit = true;
      tree.notifyListeners(SWT.KeyDown, key);
      check(!key.doit, "multi-selection Space also proceeds to native default handling");
      var actual = Set.of(selector.getSelectedResources());
      check(actual.equals(expected), "Space affected the wrong commit targets: " + actual);
    }
  }

  private static <T> T find(Composite parent, Class<T> type) {
    if (type.isInstance(parent)) return type.cast(parent);
    for (Control control : parent.getChildren()) {
      if (type.isInstance(control)) return type.cast(control);
      if (control instanceof Composite nested) {
        T found = find(nested, type);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static void check(boolean condition, String reason) {
    if (!condition) throw new AssertionError(reason);
  }
}
