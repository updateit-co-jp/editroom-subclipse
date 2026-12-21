/* SPDX-License-Identifier: EPL-1.0 */
package dots.commit.input;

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
import org.eclipse.swt.custom.ST;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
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

public class MacCommitInputSmoke implements IApplication {
    private Display display;
    private Shell workbench;
    private Shell wizard;
    private StyledText editor;
    private Path fixture;
    private long end;
    private boolean complete;
    private int keyEvents;
    private int leftClicks;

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
                            display.asyncExec(MacCommitInputSmoke.this::startAction);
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
                // The shell can become observable during JFace's open call, before queued
                // layout and activation have run. Do not click until these first UI events settle.
                display.asyncExec(() -> display.timerExec(250, this::checkInitialEditor));
                return;
            }
            if (System.currentTimeMillis() < end) display.timerExec(120, this::detectDialog);
            else throw new IllegalStateException("real commit editor did not open");
        } catch (Throwable ex) {
            stop(ex);
        }
    }

    private void checkInitialEditor() {
        try {
            editor.addListener(SWT.KeyDown, ev -> keyEvents++);
            editor.addListener(SWT.MouseDown, ev -> {
                if (ev.button == 1) leftClicks++;
            });
            var caret = editor.getLocationAtOffset(0);
            System.out.printf("Initial comment bounds=%s, caret=%s, client=%s%n",
                editor.getBounds(), caret, editor.getClientArea());
            check(editor.getBounds().y >= 0 && caret.y >= 0
                && caret.y + editor.getLineHeight() <= editor.getClientArea().height,
                "first comment line is clipped before any resize");
            click();
            display.timerExec(450, this::typeAscii);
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

    private void typeAscii() {
        try {
            check(leftClicks == 1 && editor.isFocusControl(),
                "the first click was not delivered to the visible comment editor");
            for (char c : "abc".toCharArray()) {
                for (int kind : new int[]{SWT.KeyDown, SWT.KeyUp}) {
                    Event ev = new Event(); ev.type = kind; ev.character = c; ev.keyCode = c;
                    check(display.post(ev), "native key post not accepted");
                }
            }
            display.timerExec(700, this::checkText);
        } catch (Throwable ex) {
            stop(ex);
        }
    }

    private void checkText() {
        try {
            check(keyEvents >= 3 && editor.getText().equals("abc"),
                "native keyboard input did not reach the initial comment");
            var clipboard = new Clipboard(display);
            try {
                clipboard.setContents(new Object[]{"日本語"}, new Transfer[]{TextTransfer.getInstance()});
                editor.invokeAction(ST.PASTE);
                check(editor.getText().equals("abc日本語"), "Unicode paste did not reach the comment");
            } finally {
                clipboard.dispose();
            }
            System.out.println("PASS real macOS Team Commit: first click, ASCII typing and Unicode paste without resize");
            complete = true;
            wizard.close();
        } catch (Throwable ex) {
            stop(ex);
        }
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
