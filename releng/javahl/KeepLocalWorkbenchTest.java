/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.p2smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.ui.IObjectActionDelegate;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.ui.subscriber.RevertSynchronizeOperation;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Opens the registered Team action in the fresh p2 workbench against a disposable working copy. */
final class KeepLocalWorkbenchTest {
  static void run(Display display, Path root) throws Exception {
    Path repo = root.resolve("ignore-ui-repo"), wc = root.resolve("ignore-ui-wc");
    Path seed = Files.createDirectories(root.resolve("ignore-ui-seed/output"));
    Files.writeString(seed.resolve("built"), "retain");
    var core = SVNProviderPlugin.getPlugin();
    var client = core.getSVNClient();
    try {
      client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
      var url = new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
      client.doImport(seed.getParent().toFile(), url, "seed", true);
      client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);
      var workspace = ResourcesPlugin.getWorkspace();
      var project = workspace.getRoot().getProject("keep-local-fixture");
      var description = workspace.newProjectDescription(project.getName());
      description.setLocationURI(wc.toUri());
      project.create(description, null);
      project.open(null);
      project.refreshLocal(IResource.DEPTH_INFINITE, null);
      if (RepositoryProvider.getProvider(project) == null)
        RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
      var folder = project.getFolder("output");
      jp.updateit.subclipse.core.resources.SVNWorkspaceRoot.getSVNResourceFor(folder).refreshStatus();
      var contribution = Arrays.stream(Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.popupMenus"))
          .filter(e -> "jp.updateit.subclipse.ui.keepLocalFolderContribution".equals(e.getAttribute("id")))
          .findFirst().orElseThrow().getChildren("action")[0];
      var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
      var action = (IObjectActionDelegate) contribution.createExecutableExtension("class");
      var command = new Action() {};
      var part = window.getActivePage().showView("org.eclipse.ui.navigator.ProjectExplorer");
      action.setActivePart(command, part);
      action.selectionChanged(command, new StructuredSelection(folder));
      if (!command.isEnabled()) throw new AssertionError("Team action disabled for tracked fixture");
      for (boolean accept : new boolean[] {false, true}) {
        Dialogs dialogs = new Dialogs(display, accept);
        display.timerExec(30, dialogs);
        try { action.run(command); }
        finally { dialogs.active = false; }
        if (dialogs.error.get() != null) throw new AssertionError("Unexpected Team dialog", dialogs.error.get());
        if (dialogs.count != (accept ? 2 : 1)) throw new AssertionError("Missing Team confirmation/result dialog");
        var state = client.getSingleStatus(wc.resolve("output").toFile()).getTextStatus();
        var prop = client.propertyGet(wc.toFile(), "svn:ignore");
        if (!accept) {
          if (!state.toString().equals("normal") || prop != null && prop.getValue() != null)
            throw new AssertionError("Cancel mutated SVN state: " + state);
        } else if (!state.toString().equals("deleted") || prop == null || !"output\n".equals(prop.getValue()))
          throw new AssertionError("Expected scoped delete/ignore staging: " + state);
        if (!"retain".equals(Files.readString(wc.resolve("output/built")))) throw new AssertionError("lost bytes");
      }
      if (client.getLogMessages(url, SVNRevision.HEAD, SVNRevision.HEAD, SVNRevision.HEAD, false, false, 1, false)[0]
              .getRevision().getNumber() != 1) throw new AssertionError("Unexpected automatic commit");
      System.out.println("PASS Team > Stop Tracking: Cancel/no-op, explicit staging, local bytes, HEAD unchanged");
      testSyncRevert(display, root, client);
      testPasteRevertScope(display, root, client);
    } finally { core.getSVNClientManager().returnSVNClient(client); }
  }

  // Exercise the operation at the boundary after Eclipse's synchronize model has
  // already removed the hidden row from the visible diff elements.
  private static void testSyncRevert(Display display, Path root, ISVNClientAdapter client)
      throws Exception {
    Path seed = Files.createDirectories(root.resolve("sync-revert-seed"));
    Path repo = root.resolve("sync-revert-repo"), wc = root.resolve("sync-revert-wc");
    Files.writeString(seed.resolve("shown"), "baseline shown");
    Files.writeString(seed.resolve("hidden"), "baseline hidden");
    client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    var url = new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
    client.doImport(seed.toFile(), url, "initial", true);
    client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);
    var workspace = ResourcesPlugin.getWorkspace();
    var project = workspace.getRoot().getProject("sync-revert-fixture");
    var description = workspace.newProjectDescription(project.getName());
    description.setLocationURI(wc.toUri());
    project.create(description, null);
    project.open(null);
    RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
    var provider = (SVNTeamProvider) RepositoryProvider.getProvider(project);
    Files.writeString(wc.resolve("shown"), "edit shown");
    Files.writeString(wc.resolve("hidden"), "edit hidden");
    project.refreshLocal(IResource.DEPTH_INFINITE, null);
    var shell = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
    for (boolean accept : new boolean[] {false, true}) {
      class Operation extends RevertSynchronizeOperation {
        Operation() { super(null, null, url.toString(), new IResource[]{project.getFile("shown")}, null); }
        @Override protected Shell getShell() { return shell; }
        void execute() throws Exception { run(provider, null, new NullProgressMonitor()); }
      }
      var operation = new Operation();
      // On the old build this injects the actual selected model parent. The corrected
      // operation has no setter and cannot widen the targets to that parent.
      try {
        RevertSynchronizeOperation.class.getMethod("setSelectedResources", IResource[].class)
            .invoke(operation, (Object)new IResource[]{project});
      } catch (NoSuchMethodException expected) {
      }
      var clicked = new java.util.concurrent.atomic.AtomicBoolean();
      var failure = new AtomicReference<Throwable>();
      Runnable poller = new Runnable() {
        private final long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        @Override public void run() {
          if (clicked.get()) return;
          Shell active = display.getActiveShell();
          try {
            if (active != null && active != shell && !active.isDisposed()
                && active.getText().equals(Policy.bind("RevertDialog.title"))) {
              Button button = button(active, accept ? IDialogConstants.OK_LABEL : IDialogConstants.CANCEL_LABEL);
              if (button == null || !button.isEnabled()) throw new AssertionError("Revert choice unavailable");
              clicked.set(true);
              button.notifyListeners(org.eclipse.swt.SWT.Selection, new org.eclipse.swt.widgets.Event());
              return;
            }
            if (System.nanoTime() > deadline) throw new AssertionError("Revert dialog did not appear");
            display.timerExec(50, this);
          } catch (Throwable e) {
            failure.set(e);
            if (active != null && active != shell && !active.isDisposed()) active.close();
          }
        }
      };
      display.timerExec(50, poller);
      try { operation.execute(); }
      finally { display.timerExec(-1, poller); }
      if (failure.get() != null) throw new AssertionError(failure.get());
      if (!clicked.get()) throw new AssertionError("Revert dialog never activated");
      if (accept) {
        var deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        while (Files.readString(wc.resolve("shown")).equals("edit shown") && System.nanoTime() < deadline) {
          if (!display.readAndDispatch()) Thread.sleep(25);
        }
        // Join asynchronous refresh/reversion for the working-copy project's rule.
        var lock = org.eclipse.core.runtime.jobs.Job.getJobManager();
        lock.beginRule(project, new NullProgressMonitor());
        lock.endRule(project);
      }
      if (!Files.readString(wc.resolve("shown")).equals(accept ? "baseline shown" : "edit shown")
          || !Files.readString(wc.resolve("hidden")).equals("edit hidden"))
        throw new AssertionError("Synchronize Revert changed an unconfirmed item or missed a confirmed item");
    }
    System.out.println("PASS Synchronize Revert: confirmed shown file only; hidden tracked edit unchanged; Cancel no-op");
  }

  // Drive the automatic job from the same resource delta as an IDE paste,
  // without depending on operating-system clipboard content.
  private static void testPasteRevertScope(Display display, Path root, ISVNClientAdapter client)
      throws Exception {
    Path repo = root.resolve("paste-alias-repo"), wc = root.resolve("paste-alias-wc");
    Path seed = Files.createDirectories(root.resolve("paste-alias-seed/nested"));
    Files.writeString(seed.resolve("tracked"), "repository bytes");
    Files.writeString(seed.resolve("neighbor"), "unrelated bytes");
    for (String name : new String[] {"gone0.txt", "gone1.txt", "deep/kept.txt"}) {
      Files.createDirectories(seed.resolve(name).getParent());
      Files.writeString(seed.resolve(name), name);
    }
    client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    var url = new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
    client.doImport(seed.getParent().toFile(), url, "seed", true);
    client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);

    var workspace = ResourcesPlugin.getWorkspace();
    org.eclipse.core.resources.IProject nested = null;
    for (var name : new String[]{"paste-alias", "paste-logical"}) {
      var project = workspace.getRoot().getProject(name);
      var description = workspace.newProjectDescription(name);
      description.setLocationURI((name.equals("paste-alias") ? wc : wc.resolve("nested")).toUri());
      project.create(description, null);
      project.open(null);
      project.refreshLocal(IResource.DEPTH_INFINITE, null);
      if (RepositoryProvider.getProvider(project) == null)
        RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
      if (name.equals("paste-logical")) nested = project;
    }
    // The automatic revert listens to PRE_BUILD, whose delta spans everything since the last
    // build. Finish opening the projects and the deletion first, so the paste is its own delta.
    var incremental = org.eclipse.core.resources.IncrementalProjectBuilder.INCREMENTAL_BUILD;
    workspace.build(incremental, null);
    var logical = nested.getFile("tracked");
    var physical = wc.resolve("nested/tracked");
    var osPath = org.eclipse.core.runtime.Path.fromOSString(physical.toString());
    var handles = jp.updateit.subclipse.core.resources.SVNWorkspaceRoot.getResourcesFor(osPath, false);
    if (Arrays.stream(handles).map(IResource::getProject).distinct().count() != 2)
      throw new AssertionError("Fixture did not expose two logical project handles");
    testPendingDeletionCommittedElsewhere(display, nested, client);
    client.remove(new java.io.File[]{physical.toFile()}, true);
    logical.refreshLocal(IResource.DEPTH_ZERO, null);
    workspace.build(incremental, null);
    var svnFile = jp.updateit.subclipse.core.resources.SVNWorkspaceRoot.getSVNResourceFor(logical);
    // The status job of a project that has just been opened cannot write sync info under its own
    // rule, so the deletion of a file without any is pending. Both ways out must keep it.
    for (boolean refresh : new boolean[] {true, false}) {
      var cache = SVNProviderPlugin.getPlugin().getStatusCacheManager();
      cache.purgeCache(logical.getParent(), true);
      refreshPending(logical.getParent());
      if (refresh) svnFile.refreshStatus();
      else {
        // Pending values are written before a build that has changes in an SVN project.
        nested.getFile("neighbor").touch(null);
        workspace.build(incremental, null);
      }
      if (!svnFile.getStatusFromCache().isDeleted())
        throw new AssertionError("Pending deletion was lost by " + (refresh ? "refresh" : "flush"));
    }
    System.out.println("PASS pending deletion of a file without sync info survives refresh and flush");
    svnFile.refreshStatus();
    if (!svnFile.getStatusFromCache().isDeleted())
      throw new AssertionError("Fixture must expose scheduled deletion");

    String pasted = "pasted bytes";
    logical.create(new java.io.ByteArrayInputStream(pasted.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        false, null);
    workspace.build(incremental, null);
    var deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
    boolean done = false;
    while (System.nanoTime() < deadline) {
      if (Files.isRegularFile(physical) && Files.readString(physical).equals(pasted)
          && client.getSingleStatus(physical.toFile()).getTextStatus()
              .equals(org.tigris.subversion.svnclientadapter.SVNStatusKind.MODIFIED)) {
        done = true;
        break;
      }
      if (!display.readAndDispatch()) Thread.sleep(25);
    }
    if (!done || Files.exists(physical.resolveSibling("tracked.svntmp"))
        || !Files.readString(physical.resolveSibling("neighbor")).equals("unrelated bytes"))
      throw new AssertionError("Automatic Revert Resources failed or lost the pasted content");
    // The decorator and commit dialogs read this cache, not the native status checked above.
    while (svnFile.getStatusFromCache().isDeleted() && System.nanoTime() < deadline) {
      if (!display.readAndDispatch()) Thread.sleep(25);
    }
    if (svnFile.getStatusFromCache().isDeleted())
      throw new AssertionError("Automatic Revert Resources left a stale deleted status");
    System.out.println("PASS automatic Revert Resources restores pasted bytes under logical project rule");
  }

  // Like the status job: its own rule does not allow writing sync info, so statuses stay pending.
  private static void refreshPending(org.eclipse.core.resources.IContainer folder) throws Exception {
    var jobRule = new org.eclipse.core.runtime.jobs.ISchedulingRule() {
      public boolean contains(org.eclipse.core.runtime.jobs.ISchedulingRule rule) { return rule == this; }
      public boolean isConflicting(org.eclipse.core.runtime.jobs.ISchedulingRule rule) { return rule == this; }
    };
    org.eclipse.core.runtime.jobs.Job.getJobManager().beginRule(jobRule, null);
    try {
      SVNProviderPlugin.getPlugin().getStatusCacheManager().refreshStatus(folder, false);
    } finally {
      org.eclipse.core.runtime.jobs.Job.getJobManager().endRule(jobRule);
    }
  }

  private static void waitForStatusJobs(Display display) throws Exception {
    var deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
    while (Arrays.stream(org.eclipse.core.runtime.jobs.Job.getJobManager().find(null))
        .anyMatch(job -> job.getName().equals("Refresh SVN status cache"))) {
      if (System.nanoTime() > deadline) throw new AssertionError("Status jobs did not finish");
      if (!display.readAndDispatch()) Thread.sleep(25);
    }
  }

  // The deletion is pending in Eclipse when another client commits it. SVN then reports nothing
  // for the file, and the workspace does not know it either.
  private static void testPendingDeletionCommittedElsewhere(
      Display display, org.eclipse.core.resources.IProject project, ISVNClientAdapter client)
      throws Exception {
    var workspace = ResourcesPlugin.getWorkspace();
    var cache = SVNProviderPlugin.getPlugin().getStatusCacheManager();
    var kept = project.getFile("deep/kept.txt");
    client.remove(new java.io.File[] {kept.getLocation().toFile()}, true);
    for (boolean recursive : new boolean[] {false, true}) {
      var gone = project.getFile(recursive ? "gone1.txt" : "gone0.txt");
      var file = gone.getLocation().toFile();
      client.remove(new java.io.File[] {file}, true);
      project.refreshLocal(IResource.DEPTH_INFINITE, null);
      workspace.build(org.eclipse.core.resources.IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
      waitForStatusJobs(display);
      cache.purgeCache(project, true);
      refreshPending(project);
      refreshPending(kept.getParent());
      for (var item : new org.eclipse.core.resources.IFile[] {gone, kept}) {
        if (item.exists() || item.isPhantom() || !cache.hasCachedStatus(item))
          throw new AssertionError("Fixture must have only a pending deletion: " + item);
      }
      client.commit(new java.io.File[] {file}, "delete elsewhere", false);
      cache.refreshStatus(project, recursive);
      if (cache.hasCachedStatus(gone))
        throw new AssertionError("Committed deletion is still pending, recursive=" + recursive);
      if (!cache.hasCachedStatus(kept))
        throw new AssertionError("Refresh lost a deletion that it did not query");
      project.getFile("neighbor").touch(null);
      workspace.build(org.eclipse.core.resources.IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
      if (gone.isPhantom() || cache.getStatusFromCache(gone) != null)
        throw new AssertionError("Committed deletion came back, recursive=" + recursive);
      var status = cache.getStatusFromCache(kept);
      if (status == null || !status.isDeleted())
        throw new AssertionError("Scheduled deletion was lost, recursive=" + recursive);
    }
    waitForStatusJobs(display);
    System.out.println("PASS pending deletion committed by another client does not come back");
  }

  private static final class Dialogs implements Runnable {
    final Display display;
    final boolean accept;
    final AtomicReference<Throwable> error = new AtomicReference<>();
    boolean active = true;
    int count;
    final long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    Dialogs(Display display, boolean accept) { this.display = display; this.accept = accept; }
    public void run() {
      if (!active) return;
      Shell s = display.getActiveShell();
      try {
        if (s != null && !s.isDisposed() && s.getText().equals(Policy.bind("KeepLocal.title"))) {
          Button stage = button(s, Policy.bind("KeepLocal.stage"));
          Button cancel = button(s, Policy.bind("KeepLocal.cancel"));
          Button ok = button(s, IDialogConstants.OK_LABEL);
          Button choose;
          if (count == 0 && stage != null && cancel != null && s.getDefaultButton() == cancel) {
            choose = accept ? stage : cancel;
          } else if (accept && count == 1 && ok != null) {
            choose = ok;
          } else throw new AssertionError("unexpected confirmation or unsafe default: " + s.getText());
          count++;
          choose.notifyListeners(org.eclipse.swt.SWT.Selection, new org.eclipse.swt.widgets.Event());
        } else if (System.nanoTime() > until) throw new AssertionError("Timeout waiting for Team dialog");
      } catch (Throwable e) {
        error.compareAndSet(null, e);
        if (s != null && s.getParent() != null && !s.isDisposed()) s.close();
      }
      if (active) display.timerExec(30, this);
    }
  }
  private static Button button(Composite c, String label) {
    for (Control control : c.getChildren()) {
      if (control instanceof Button b && b.getText().replace("&", "").equals(label.replace("&", ""))) return b;
      if (control instanceof Composite nested) {
        Button found = button(nested, label);
        if (found != null) return found;
      }
    }
    return null;
  }
}
