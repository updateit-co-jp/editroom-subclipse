/* SPDX-License-Identifier: EPL-1.0 */
package dots.commit.probe;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.application.IWorkbenchWindowConfigurer;
import org.eclipse.ui.application.WorkbenchAdvisor;
import org.eclipse.ui.application.WorkbenchWindowAdvisor;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.ui.actions.CommitAction;

public class MacCommitInputProbe implements IApplication {
    private Display display;
    private Shell workbench;
    private Shell wizard;
    private StyledText editor;
    private Path fixture;
    private long end;
    private boolean complete;
    private boolean typedInitially;
    private int events;

    @Override public Object start(IApplicationContext context) {
        var args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
        fixture = Path.of(args[0]);
        display = PlatformUI.createDisplay();
        try {
            PlatformUI.createAndRunWorkbench(display, new WorkbenchAdvisor() {
                @Override public String getInitialWindowPerspectiveId() {
                    return "org.eclipse.ui.resourcePerspective";
                }
                @Override public WorkbenchWindowAdvisor createWorkbenchWindowAdvisor(IWorkbenchWindowConfigurer conf) {
                    return new WorkbenchWindowAdvisor(conf) {
                        @Override public void postWindowOpen() {
                            display.asyncExec(MacCommitInputProbe.this::startAction);
                        }
                    };
                }
            });
        } finally {
            display.dispose();
        }
        return complete ? EXIT_OK : 1;
    }

    private void startAction() {
        try {
            System.out.printf("Platform %s SWT %d with mylyn=%s%n", SWT.getPlatform(), SWT.getVersion(),
                org.eclipse.core.runtime.Platform.getBundle("jp.updateit.subclipse.mylyn") != null);
            var res = ResourcesPlugin.getWorkspace();
            var project = res.getRoot().getProject("SyntheticCommit");
            var core = SVNProviderPlugin.getPlugin();
            Path seed = Files.createDirectory(fixture.resolve("seed"));
            Files.writeString(seed.resolve("demo.txt"), "initial\n");
            Path repo = fixture.resolve("repo");
            SVNUrl url = new SVNUrl(repo.toUri().toASCIIString());
            ISVNClientAdapter client = core.getSVNClient();
            try {
                client.setConfigDirectory(fixture.resolve("svn-config").toFile());
                client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
                client.doImport(seed.toFile(), url, "seed", true);
                client.checkout(url, res.getRoot().getLocation().append(project.getName()).toFile(), SVNRevision.HEAD, true);
            } finally {
                core.getSVNClientManager().returnSVNClient(client);
            }
            project.create(new NullProgressMonitor());
            project.open(new NullProgressMonitor());
            RepositoryProvider.map(project, SVNProviderPlugin.PROVIDER_ID);
            Path text = Path.of(project.getFile("demo.txt").getLocation().toOSString());
            Files.writeString(text, "changed\n");
            project.refreshLocal(IResource.DEPTH_INFINITE, new NullProgressMonitor());
            var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            workbench = window.getShell();
            var perform = new Action() {};
            var action = new CommitAction();
            action.init(perform);
            action.setActivePart(perform, window.getActivePage().getActivePart());
            action.selectionChanged(perform, new StructuredSelection(project.getFile("demo.txt")));
            System.out.println("Actual Team Commit enabled=" + perform.isEnabled());
            end = System.currentTimeMillis() + 25000;
            display.timerExec(120, this::detectDialog);
            action.run(perform);
        } catch (Throwable ex) {
            ex.printStackTrace();
        } finally {
            PlatformUI.getWorkbench().close();
        }
    }

    private void detectDialog() {
        try {
            for (Shell shell : display.getShells()) {
                if (shell == workbench || !shell.isVisible() || shell.isDisposed()) continue;
                var matches = new ArrayList<StyledText>();
                find(shell, matches);
                if (matches.size() != 1) continue;
                wizard = shell;
                editor = matches.get(0);
                System.out.println("Actual Team Commit shell: " + shell.getText());
                editor.addListener(SWT.KeyDown, ev -> {
                    ++events;
                    System.out.printf("editor KeyDown=%d key=%d state=%d%n",
                        (int) ev.character, ev.keyCode, ev.stateMask);
                });
                editor.addListener(SWT.Modify, ev ->
                    System.out.println("editor Modify ("+ editor.getCharCount()+" chars)"));
                editor.addListener(SWT.Verify, ev ->
                    System.out.println("editor Verify text length=" + (ev.text == null ? -1 : ev.text.length())));
                inspect("before-click");
                click();
                display.timerExec(400, () -> typeThenCheck(false));
                return;
            }
            if (System.currentTimeMillis() < end) display.timerExec(120, this::detectDialog);
            else throw new IllegalStateException("real commit editor did not open");
        } catch (Throwable ex) {
            stop(ex);
        }
    }

    private static void find(Composite p, List<StyledText> editors) {
        for (var c : p.getChildren()) {
            if (c instanceof StyledText t && t.isVisible() && t.getEditable()) editors.add(t);
            if (c instanceof Composite nested) find(nested, editors);
        }
    }

    private void inspect(String stage) {
        var caret = editor.getLocationAtOffset(editor.getCaretOffset());
        System.out.printf("%s active=%s focus=%s editable=%s enabled=%s bounds=%s client=%s caret=%s count=%d keys=%d%n",
            stage, display.getActiveShell() == wizard, editor.isFocusControl(), editor.getEditable(),
            editor.isEnabled(), editor.getBounds(), editor.getClientArea(), caret, editor.getCharCount(), events);
    }

    private void click() {
        check(editor.getClientArea().height > 10, "comment field has no usable client height");
        Point pt = editor.toDisplay(12, Math.max(6, editor.getLineHeight()/2));
        System.out.printf("native click at %s%n", pt);
        Event move = new Event(); move.type = SWT.MouseMove; move.x = pt.x; move.y = pt.y;
        check(display.post(move), "native mouse move not accepted by this test runner");
        for (int type : new int[]{SWT.MouseDown,SWT.MouseUp}) {
            Event mouse = new Event(); mouse.type=type; mouse.button=1; mouse.x=pt.x; mouse.y=pt.y;
            check(display.post(mouse), "native click not accepted by this test runner");
        }
    }

    private void typeThenCheck(boolean afterResize) {
        try {
            inspect(afterResize ? "after-resize-click" : "after-click");
            if (!editor.isFocusControl()) {
                System.out.println("Native click did not focus editor; focus fallback for diagnostic");
                editor.setFocus();
            }
            for (char c : (afterResize ? "def" : "abc").toCharArray()) {
                for (int kind : new int[]{SWT.KeyDown,SWT.KeyUp}) {
                    Event ev = new Event(); ev.type=kind; ev.character=c; ev.keyCode=c;
                    check(display.post(ev), "native key post not accepted by this test runner");
                }
            }
            display.timerExec(700, () -> {
                try {
                    inspect(afterResize ? "after-resize-typing" : "after-typing");
                    if (!afterResize) {
                        typedInitially=editor.getText().contains("abc");
                        var size=wizard.getSize();
                        wizard.setSize(size.x+19,size.y+22);
                        display.timerExec(350, () -> {
                            try {
                                click();
                                display.timerExec(350, () -> typeThenCheck(true));
                            } catch (Throwable ex) { stop(ex); }
                        });
                    } else {
                        boolean typedAfter=editor.getText().contains("def");
                        System.out.printf("RESULT native input before resize=%s after resize=%s events=%d%n",
                            typedInitially, typedAfter, events);
                        if (!typedInitially && !typedAfter) {
                            // Contrast the Java-side event path if hosted native event delivery is restricted.
                            Event e=new Event(); e.character='z'; e.keyCode='z'; e.doit=true;
                            editor.notifyListeners(SWT.KeyDown,e);
                            System.out.println("Synthetic SWT KeyDown reached model=" + editor.getText().contains("z"));
                        }
                        complete=true;
                        wizard.close();
                    }
                } catch (Throwable ex) { stop(ex); }
            });
        } catch (Throwable ex) { stop(ex); }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
    private void stop(Throwable cause) {
        cause.printStackTrace();
        if (wizard!=null && !wizard.isDisposed()) wizard.close();
        else PlatformUI.getWorkbench().close();
    }
    @Override public void stop() {}
}
