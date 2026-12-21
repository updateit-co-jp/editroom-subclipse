/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.core.resources;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceStatus;
import org.eclipse.core.resources.team.IResourceTree;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.SVNProviderPlugin;

/** Only calls the preflight hook on a temporary project; never performs a project deletion. */
public final class ProjectDeleteTest {
  private final Path directory;
  private final Path database;
  private boolean open = true;
  private boolean synchronizedTree = true;
  private boolean cancelDuringCheck;
  private IStatus failure;

  private ProjectDeleteTest(Path directory) {
    this.directory = directory;
    this.database = directory.resolve(".svn/wc.db");
  }

  public static void main(String[] args) throws Exception {
    // Supply the singleton read by Policy when it initializes the message catalogue.
    new SVNProviderPlugin();
    Path directory = Files.createTempDirectory("subclipse-project-test");
    ProjectDeleteTest test = new ProjectDeleteTest(directory);
    try {
      test.run();
    } finally {
      Files.deleteIfExists(test.database);
      Files.deleteIfExists(test.database.getParent());
      Files.deleteIfExists(directory);
    }
  }

  private void run() throws Exception {
    Files.createDirectory(database.getParent());
    Files.writeString(database, "test contents");
    check(0, false, false);
    check(0, true, true);
    cancelDuringCheck = true;
    check(0, false, true);
    cancelDuringCheck = false;
    synchronizedTree = false;
    check(0, false, true);
    if (failure.getCode() != IResourceStatus.OUT_OF_SYNC_LOCAL) throw new AssertionError(failure);
    if (!failure.getMessage().contains("project")) throw new AssertionError(failure);
    check(IResource.NEVER_DELETE_PROJECT_CONTENT, false, false);
    check(IResource.ALWAYS_DELETE_PROJECT_CONTENT, false, false);
    check(IResource.FORCE, false, false);
    open = false;
    check(0, false, false);
    check(IResource.ALWAYS_DELETE_PROJECT_CONTENT, false, false);
    if (File.separator.equals("\\")) {
      open = true;
      synchronizedTree = true;
      try (var handle = Files.newInputStream(database)) {
        check(IResource.FORCE, false, true);
      }
      check(IResource.FORCE, false, false);
    }
    System.out.println("PASS: no project preflight modified the working copy database");
  }

  private void check(int flags, boolean cancelled, boolean blocked) throws Exception {
    failure = null;
    NullProgressMonitor monitor = new NullProgressMonitor();
    monitor.setCanceled(cancelled);
    IProject project = (IProject) Proxy.newProxyInstance(IProject.class.getClassLoader(),
        new Class<?>[] {IProject.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "getLocation" -> org.eclipse.core.runtime.Path.fromOSString(directory.toString());
          case "isOpen" -> open;
          case "getName" -> "project";
          default -> throw new AssertionError(method);
        });
    IResourceTree tree = (IResourceTree) Proxy.newProxyInstance(IResourceTree.class.getClassLoader(),
        new Class<?>[] {IResourceTree.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "isSynchronized" -> {
            if (args[0] != project || (int) args[1] != IResource.DEPTH_INFINITE) {
              throw new AssertionError("Expected a complete project check");
            }
            if (cancelDuringCheck) monitor.setCanceled(true);
            yield synchronizedTree;
          }
          case "failed" -> {
            failure = (IStatus) args[0];
            yield null;
          }
          default -> throw new AssertionError(method);
        });
    if (new SVNMoveDeleteHook().deleteProject(tree, project, flags, monitor) != blocked
        || (failure != null) != blocked || !"test contents".equals(Files.readString(database))) {
      throw new AssertionError("Unexpected delete decision, flags=" + flags + ", failure=" + failure);
    }
  }
}
