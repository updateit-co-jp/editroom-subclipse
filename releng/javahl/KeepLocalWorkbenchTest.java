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
      testPasteRevertScope(display, root, client);
    } finally { core.getSVNClientManager().returnSVNClient(client); }
  }

  // Drive the automatic job from the same resource delta as an IDE paste,
  // without depending on operating-system clipboard content.
  private static void testPasteRevertScope(Display display, Path root, ISVNClientAdapter client)
      throws Exception {
    Path repo = root.resolve("paste-alias-repo"), wc = root.resolve("paste-alias-wc");
    Path seed = Files.createDirectories(root.resolve("paste-alias-seed/nested"));
    Files.writeString(seed.resolve("tracked"), "repository bytes");
    Files.writeString(seed.resolve("neighbor"), "unrelated bytes");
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
    var logical = nested.getFile("tracked");
    var physical = wc.resolve("nested/tracked");
    var osPath = org.eclipse.core.runtime.Path.fromOSString(physical.toString());
    var handles = jp.updateit.subclipse.core.resources.SVNWorkspaceRoot.getResourcesFor(osPath, false);
    if (Arrays.stream(handles).map(IResource::getProject).distinct().count() != 2)
      throw new AssertionError("Fixture did not expose two logical project handles");
    client.remove(new java.io.File[]{physical.toFile()}, true);
    logical.refreshLocal(IResource.DEPTH_ZERO, null);
    var svnFile = jp.updateit.subclipse.core.resources.SVNWorkspaceRoot.getSVNResourceFor(logical);
    svnFile.refreshStatus();
    if (!svnFile.getStatusFromCache().isDeleted())
      throw new AssertionError("Fixture must expose scheduled deletion");

    String pasted = "pasted bytes";
    logical.create(new java.io.ByteArrayInputStream(pasted.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
        false, null);
    nested.build(org.eclipse.core.resources.IncrementalProjectBuilder.INCREMENTAL_BUILD, null);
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
    System.out.println("PASS automatic Revert Resources restores pasted bytes under logical project rule");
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
