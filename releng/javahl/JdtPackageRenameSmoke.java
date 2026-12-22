/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package dots.jdt.commit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IPackageFragmentRoot;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.refactoring.IJavaRefactorings;
import org.eclipse.jdt.core.refactoring.descriptors.RenameJavaElementDescriptor;
import org.eclipse.ltk.core.refactoring.CheckConditionsOperation;
import org.eclipse.ltk.core.refactoring.PerformRefactoringOperation;
import org.eclipse.ltk.core.refactoring.RefactoringCore;
import org.eclipse.ltk.core.refactoring.RefactoringStatus;
import org.eclipse.swt.widgets.Display;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.application.IWorkbenchWindowConfigurer;
import org.eclipse.ui.application.WorkbenchAdvisor;
import org.eclipse.ui.application.WorkbenchWindowAdvisor;

/** Runs the real JDT refactoring on a synthetic working copy, and reads the result with svn. */
public final class JdtPackageRenameSmoke implements IApplication {
  private final NullProgressMonitor monitor = new NullProgressMonitor();
  private boolean success;
  private IProject project;
  private IPackageFragmentRoot sources;
  private Path wc;

  @Override
  public Object start(IApplicationContext context) {
    Display display = PlatformUI.createDisplay();
    try {
      PlatformUI.createAndRunWorkbench(display, new WorkbenchAdvisor() {
        @Override public String getInitialWindowPerspectiveId() {
          return "org.eclipse.ui.resourcePerspective";
        }
        @Override public WorkbenchWindowAdvisor createWorkbenchWindowAdvisor(
            IWorkbenchWindowConfigurer cfg) {
          return new WorkbenchWindowAdvisor(cfg) {
            @Override public void postWindowOpen() {
              display.asyncExec(JdtPackageRenameSmoke.this::run);
            }
          };
        }
      });
    } finally {
      display.dispose();
    }
    return success ? EXIT_OK : Integer.valueOf(1);
  }

  private void run() {
    try {
      var workspace = ResourcesPlugin.getWorkspace();
      var config = workspace.getDescription();
      config.setAutoBuilding(false);
      workspace.setDescription(config);
      project = workspace.getRoot().getProject("RenameFixture");
      project.create(monitor);
      project.open(monitor);
      var description = project.getDescription();
      description.setNatureIds(new String[] {JavaCore.NATURE_ID});
      project.setDescription(description, monitor);
      var java = JavaCore.create(project);
      java.setRawClasspath(new IClasspathEntry[] {
          JavaCore.newSourceEntry(project.getFullPath().append("src"))
        }, project.getFullPath().append("bin"), monitor);
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      RepositoryProvider.map(project, SVNProviderPlugin.PROVIDER_ID);
      sources = java.getPackageFragmentRoot(project.getFolder("src"));
      wc = project.getLocation().toFile().toPath();
      svn("add", "-q", ".project", ".classpath");
      // Leave the working copy at mixed revisions, as after any ordinary commit.
      Files.writeString(wc.resolve("src/demo/before/sub/Child.java"), "// second\n",
          StandardCharsets.UTF_8, StandardOpenOption.APPEND);
      svn("commit", "-qm", "second", ".");
      // Local changes of each kind must travel with the rename.
      svn("propset", "-q", "fixture", "kept", "src/demo/before/Parent.java");
      Files.writeString(wc.resolve("src/demo/before/notes.txt"), "edited\n");
      Files.writeString(wc.resolve("src/demo/before/added.txt"), "added\n");
      svn("add", "-q", "src/demo/before/added.txt");
      Files.writeString(wc.resolve("src/demo/before/aa-unversioned.txt"), "unversioned\n");
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);

      interrupted(true);
      interrupted(false);
      System.out.println("PASS JDT package rename is taken back after cancellation and failure");

      rename("demo.before", "demo.after", true);
      String status = svn("status", ".");
      require(!status.contains("!"), "missing nodes:\n" + status);
      require(!Files.exists(wc.resolve("src/demo/before")), "old folder is still there");
      require("kept".equals(svn("propget", "--strict", "fixture", "src/demo/after/Parent.java")),
          "local property was lost");
      require(Files.readString(wc.resolve("src/demo/after/notes.txt")).equals("edited\n"),
          "local edit was lost");
      require(status.contains("?       src/demo/after/aa-unversioned.txt"),
          "unversioned file is not unversioned any more:\n" + status);
      Files.delete(wc.resolve("src/demo/after/aa-unversioned.txt"));
      // SVN never deletes a folder that is older than a commit inside it.
      svn("update", "-q", ".");
      String log = commit("whole rename");
      copied(log, "/src/demo/after", "/src/demo/before");
      require(log.contains("D /src/demo/before\n"), log);
      for (String file : List.of("Parent.java", "sub/Child.java", "sub/deep/Deep.java")) {
        String history = svn("log", "-q", "src/demo/after/" + file);
        require(Pattern.compile("^r1 ", Pattern.MULTILINE).matcher(history).find(),
            file + " lost its history:\n" + history);
      }
      require(svn("cat", "src/demo/after/added.txt").equals("added\n"), "added file");
      System.out.println("PASS JDT package rename keeps parent and child history");

      // Another parent, and undone before the commit.
      svn("update", "-q", ".");
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      rename("demo.after", "other.place", true);
      require(svn("info", "src/other/place").contains("Copied From URL:"),
          svn("info", "src/other/place"));
      RefactoringCore.getUndoManager().performUndo(null, monitor);
      status = svn("status", ".");
      require(!status.contains("!"), "missing nodes after undo:\n" + status);
      require(!Files.exists(wc.resolve("src/other/place")), "undo left the new folder");
      require(Files.readString(wc.resolve("src/demo/after/sub/deep/Deep.java"))
              .startsWith("package demo.after.sub.deep;"), "undo did not restore the text");
      commit("undone rename");
      require(Pattern.compile("^r1 ", Pattern.MULTILINE)
              .matcher(svn("log", "-q", "src/demo/after/Parent.java")).find(),
          "undo lost the history");
      System.out.println("PASS JDT package rename undo");

      // Only the package itself, then only a child: the new parent is not a copy.
      svn("update", "-q", ".");
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      rename("demo.after", "demo.single", false);
      require(Files.exists(wc.resolve("src/demo/after/sub/Child.java")), "subpackage was moved");
      log = commit("only the parent package");
      require(log.contains("A /src/demo/single\n"), "partial rename copied the folder:\n" + log);
      copied(log, "/src/demo/single/Parent.java", "/src/demo/after/Parent.java");
      require(!log.contains("D /src/demo/after\n"), log);
      svn("update", "-q", ".");
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      rename("demo.after.sub.deep", "demo.moved.deep", true);
      log = commit("only a child package");
      require(log.contains("A /src/demo/moved\n"), "child move copied its parent:\n" + log);
      copied(log, "/src/demo/moved/deep", "/src/demo/after/sub/deep");
      require(Files.exists(wc.resolve("src/demo/after/sub/Child.java")), "sibling was moved");
      System.out.println("PASS JDT partial package rename leaves the parent alone");
      success = true;
    } catch (Throwable e) {
      e.printStackTrace();
    } finally {
      PlatformUI.getWorkbench().close();
    }
  }

  /** Stop when the parent and a child have already been moved and edited. */
  private void interrupted(boolean cancel) throws Exception {
    Path child = wc.resolve("src/demo/after/sub/Child.java");
    Path obstacle = wc.resolve("src/demo/after/sub/deep/foreign.txt");
    String status = svn("status", ".");
    var files = snapshot();
    var trigger = new NullProgressMonitor() {
      boolean reached;
      @Override public boolean isCanceled() {
        if (!reached && Files.exists(child)) {
          reached = true;
          if (!cancel) {
            try {
              Files.createDirectories(obstacle.getParent());
              Files.writeString(obstacle, "not part of the rename\n");
            } catch (java.io.IOException e) {
              throw new java.io.UncheckedIOException(e);
            }
          }
        }
        return reached && cancel;
      }
    };
    boolean stopped = false;
    try {
      perform("demo.before", "demo.after", true, false, trigger);
    } catch (OperationCanceledException | CoreException e) {
      stopped = true;
      System.out.println("Interrupted: " + e);
    }
    require(trigger.reached, "the child was never moved");
    require(stopped, "the rename was not interrupted");
    if (!cancel) {
      require(Files.readString(obstacle).equals("not part of the rename\n"), "foreign file");
      for (Path path = obstacle; !path.endsWith("demo"); path = path.getParent()) {
        Files.delete(path);
      }
    }
    project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
    require(files.equals(snapshot()), "files differ:\n" + files + "\n" + snapshot());
    require(status.equals(svn("status", ".")),
        "status differs:\n" + status + "\n" + svn("status", "."));
    require("kept".equals(svn("propget", "--strict", "fixture", "src/demo/before/Parent.java")),
        "local property was not restored");
  }

  private Map<String, String> snapshot() throws Exception {
    var files = new TreeMap<String, String>();
    try (var walk = Files.walk(wc.resolve("src"))) {
      for (Path path : walk.toList()) {
        files.put(wc.relativize(path).toString(),
            Files.isDirectory(path) ? "" : Files.readString(path));
      }
    }
    return files;
  }

  private void rename(String from, String to, boolean subpackages) throws Exception {
    perform(from, to, subpackages, true, monitor);
  }

  private void perform(String from, String to, boolean subpackages, boolean references,
      IProgressMonitor progress) throws Exception {
    var descriptor = (RenameJavaElementDescriptor)
        RefactoringCore.getRefactoringContribution(IJavaRefactorings.RENAME_PACKAGE)
            .createDescriptor();
    descriptor.setProject(project.getName());
    descriptor.setJavaElement(sources.getPackageFragment(from));
    descriptor.setNewName(to);
    descriptor.setUpdateReferences(references);
    descriptor.setUpdateHierarchy(subpackages);
    var status = new RefactoringStatus();
    var refactoring = descriptor.createRefactoring(status);
    require(refactoring != null && !status.hasFatalError(), status.toString());
    var operation =
        new PerformRefactoringOperation(refactoring, CheckConditionsOperation.ALL_CONDITIONS);
    ResourcesPlugin.getWorkspace().run(operation, progress);
    require(!operation.getConditionStatus().hasFatalError(),
        operation.getConditionStatus().toString());
    require(operation.getValidationStatus() != null
            && !operation.getValidationStatus().hasFatalError(),
        String.valueOf(operation.getValidationStatus()));
  }

  private String commit(String message) throws Exception {
    svn("commit", "-qm", message, ".");
    String log = svn("log", "-v", "-r", "HEAD", "^/").replaceAll("(?m)^ +", "");
    System.out.println(log);
    return log;
  }

  private static void copied(String log, String to, String from) {
    Matcher line = Pattern.compile(
        "^[AR] " + Pattern.quote(to) + " \\(from " + Pattern.quote(from) + ":\\d+\\)$",
        Pattern.MULTILINE).matcher(log);
    require(line.find(), to + " was not copied from " + from + ":\n" + log);
  }

  private String svn(String... arguments) throws Exception {
    var command = new ArrayList<>(List.of("svn", "--non-interactive"));
    command.addAll(List.of(arguments));
    Process process =
        new ProcessBuilder(command).directory(wc.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    require(process.waitFor() == 0, command + ":\n" + output);
    return output;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  @Override
  public void stop() {}
}
