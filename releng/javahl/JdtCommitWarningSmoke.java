/* SPDX-License-Identifier: EPL-1.0 */
package dots.jdt.commit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.viewers.CheckboxTreeViewer;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.application.IWorkbenchWindowConfigurer;
import org.eclipse.ui.application.WorkbenchAdvisor;
import org.eclipse.ui.application.WorkbenchWindowAdvisor;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.actions.CommitAction;
import jp.updateit.subclipse.ui.util.ResourceSelectionTree;

public final class JdtCommitWarningSmoke implements IApplication {
  private static final String TRACKED = "nested/build-bytecode/Tracked.class";
  private static final String ADDED = "nested/test-bytecode/New.class";
  private static final String DELETED = "nested/build-bytecode/Removed.class";
  private static final String SOURCE = "bin/Ordinary.class";

  private IProject fixtureParent;
  private Display display;
  private Shell workbench;
  private Shell commit;
  private int phase;
  private long deadline;
  private Throwable failure;
  private boolean success;

  @Override
  public Object start(IApplicationContext context) {
    display = PlatformUI.createDisplay();
    try {
      PlatformUI.createAndRunWorkbench(display, new WorkbenchAdvisor() {
        @Override public String getInitialWindowPerspectiveId() {
          return "org.eclipse.ui.resourcePerspective";
        }
        @Override public WorkbenchWindowAdvisor createWorkbenchWindowAdvisor(
            IWorkbenchWindowConfigurer cfg) {
          return new WorkbenchWindowAdvisor(cfg) {
            @Override public void postWindowOpen() {
              display.asyncExec(JdtCommitWarningSmoke.this::run);
            }
          };
        }
      });
    } finally {
      display.dispose();
    }
    return success && failure == null ? EXIT_OK : Integer.valueOf(1);
  }

  private void run() {
    try {
      var workspace = ResourcesPlugin.getWorkspace();
      var config = workspace.getDescription();
      config.setAutoBuilding(false);
      workspace.setDescription(config);
      var monitor = new NullProgressMonitor();
      IProject parent = workspace.getRoot().getProject("FixtureParent");
      fixtureParent = parent;
      parent.create(monitor);
      parent.open(monitor);
      parent.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      RepositoryProvider.map(parent, SVNProviderPlugin.PROVIDER_ID);

      var nested = workspace.getRoot().getProject("NestedJavaFixture");
      var nestedDescription = workspace.newProjectDescription(nested.getName());
      nestedDescription.setLocationURI(
          Path.of(parent.getLocation().toOSString(), "nested").toUri());
      nestedDescription.setNatureIds(new String[] {JavaCore.NATURE_ID});
      nested.create(nestedDescription, monitor);
      nested.open(monitor);
      var java = JavaCore.create(nested);
      var full = nested.getFullPath();
      java.setRawClasspath(new IClasspathEntry[] {
          JavaCore.newSourceEntry(full.append("src")),
          JavaCore.newSourceEntry(full.append("tests"), null, null, full.append("test-bytecode"))
        }, full.append("build-bytecode"), monitor);
      parent.refreshLocal(IResource.DEPTH_INFINITE, monitor);

      var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
      workbench = window.getShell();
      SVNUIPlugin.getPlugin().getPreferenceStore().setValue("commit.initiallyUncheckedFolders",
          "FixtureParent/nested/build-bytecode\nFixtureParent/nested/test-bytecode\n"
          + "NestedJavaFixture/build-bytecode\nNestedJavaFixture/test-bytecode");
      startCommit(parent, TRACKED, ADDED, DELETED, SOURCE);
      require(phase == 3 && failure == null, "expected a detectable warning and review back to commit");
      System.out.println("PASS JDT nested default/per-source output warning; delete and unrelated bin omitted");

      // A commit whose actual selection is only the scheduled delete and unrelated bin file
      // must get through Finish, even though the same workspace still has excluded output edits.
      phase = 4;
      commit = null;
      startCommit(parent, DELETED, SOURCE);
      require(phase == 5 && failure == null, "non-output commit did not reach Finish");
      success = true;
      System.out.println("PASS no JDT warning for cleanup delete and unrelated same-name bin");
    } catch (Throwable e) {
      e.printStackTrace();
      failure = e;
    } finally {
      PlatformUI.getWorkbench().close();
    }
  }

  private void startCommit(IProject parent, String... paths) {
    var selection = new ArrayList<IResource>();
    for (String path : paths) selection.add(parent.getFile(path));
    var button = new Action() {};
    var action = new CommitAction();
    action.setCanRunAsJob(false);
    action.init(button);
    var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
    action.setActivePart(button, window.getActivePage().getActivePart());
    action.selectionChanged(button, new StructuredSelection(selection));
    require(button.isEnabled(), "Team Commit is not enabled");
    deadline = System.currentTimeMillis() + 35000;
    display.timerExec(100, this::poll);
    action.run(button);
  }

  private void poll() {
    if (failure != null || workbench.isDisposed()) return;
    try {
      require(System.currentTimeMillis() < deadline, "commit dialog timeout at phase " + phase);
      for (Shell shell : display.getShells()) {
        if (shell == workbench || shell.isDisposed() || !shell.isVisible()) continue;
        if ("Java build output selected".equals(shell.getText())) {
          require(phase == 1, "unexpected warning for delete-only output");
          List<Control> controls = controls(shell);
          String text = controls.stream().filter(c -> c instanceof Label)
              .map(c -> ((Label) c).getText()).reduce("", (a, b) -> a + "\n" + b);
          require(text.contains("build-bytecode/Tracked.class"), text);
          require(text.contains("test-bytecode/New.class"), text);
          require(!text.contains("Removed.class") && !text.contains("Ordinary.class"), text);
          phase = 2;
          display.timerExec(100, this::poll);
          click(findButton(controls, "Review Selection"));
          return;
        }
        if (!"Commit".equals(shell.getText())) continue;
        commit = shell;
        List<Control> controls = controls(shell);
        if (phase == 0 || phase == 4) {
          StyledText field = controls.stream().filter(c -> c instanceof StyledText t && t.getEditable())
              .map(c -> (StyledText) c).findFirst().orElseThrow();
          if (phase == 0) reselectInitiallyExcluded(controls);
          field.setText("synthetic regression test");
          phase = phase == 0 ? 1 : 5;
          display.timerExec(100, this::poll);
          click(findButton(controls, "OK"));
          return;
        }
        if (phase == 2 && display.getActiveShell() == commit) {
          phase = 3;
          click(findButton(controls, "Cancel"));
          return;
        }
      }
      if (phase != 3 && phase != 5) display.timerExec(100, this::poll);
    } catch (Throwable e) {
      failure = e;
      e.printStackTrace();
      for (Shell shell : display.getShells()) {
        if (shell != workbench && !shell.isDisposed()) shell.close();
      }
    }
  }

  private void reselectInitiallyExcluded(List<Control> controls) {
    var tree = controls.stream().filter(ResourceSelectionTree.class::isInstance)
        .map(ResourceSelectionTree.class::cast).findFirst().orElseThrow();
    var viewer = (CheckboxTreeViewer) tree.getTreeViewer();
    viewer.expandAll();
    for (String path : List.of(TRACKED, ADDED)) {
      var resource = fixtureParent.getFile(path);
      require(viewer.testFindItem(resource) instanceof TreeItem, "missing visible " + path);
      require(!viewer.getChecked(resource), "configured output initially checked: " + path);
      var item = (TreeItem) viewer.testFindItem(resource);
      item.setChecked(true);
      Event change = new Event();
      change.item = item;
      change.detail = SWT.CHECK;
      viewer.getTree().notifyListeners(SWT.Selection, change);
      require(viewer.getChecked(resource), "manual check not retained: " + path);
    }
    for (String path : List.of(DELETED, SOURCE)) {
      require(viewer.getChecked(fixtureParent.getFile(path)), "ordinary/cleanup path unchecked: " + path);
    }
    System.out.println("PASS preference A/M initially unchecked; SWT recheck and keep-local D retained");
  }

  private static void click(Button button) {
    require(button.isEnabled(), "button disabled: " + button.getText());
    Event e = new Event();
    e.widget = button;
    e.display = button.getDisplay();
    e.type = SWT.Selection;
    button.notifyListeners(SWT.Selection, e);
  }

  private static Button findButton(List<Control> controls, String label) {
    return controls.stream().filter(c -> c instanceof Button b
        && b.isVisible() && b.getText().replace("&", "").equals(label))
        .map(c -> (Button) c).findFirst().orElseThrow(() -> new AssertionError("missing button " + label));
  }

  private static List<Control> controls(Composite c) {
    List<Control> controls = new ArrayList<>();
    for (Control child : c.getChildren()) {
      controls.add(child);
      if (child instanceof Composite nested) controls.addAll(controls(nested));
    }
    return controls;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  @Override public void stop() {}
}
