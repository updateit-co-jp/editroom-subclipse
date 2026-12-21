/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui;

import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.clientadapter.ILoadErrorHandler;
import org.tigris.subversion.clientadapter.ISVNClientWrapper;
import jp.updateit.subclipse.ui.dialogs.LoadErrorDialog;

public class LoadErrorHandler implements ILoadErrorHandler {
  private static boolean loadErrorHandled = false;
  private static final AtomicBoolean windowsRuntimeNotice = new AtomicBoolean();
  private static final String WINDOWS_RUNTIME_HELP =
      "https://learn.microsoft.com/cpp/windows/latest-supported-vc-redist";

  @Override
  public void missingWindowsRuntime() {
    if (SVNUIPlugin.TEST_MODE || !PlatformUI.isWorkbenchRunning()) return;
    Display display = PlatformUI.getWorkbench().getDisplay();
    if (display.isDisposed()) return;
    display.asyncExec(() -> {
      if (display.isDisposed() || !PlatformUI.isWorkbenchRunning()) return;
      Shell shell = display.getActiveShell();
      if (shell == null || shell.isDisposed()) {
        var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        if (window != null) shell = window.getShell();
      }
      if (shell == null || shell.isDisposed() || !windowsRuntimeNotice.compareAndSet(false, true)) return;
      String title = Policy.bind("LoadErrorHandler.windowsRuntime.title");
      var dialog = new MessageDialog(shell, title, null,
          Policy.bind("LoadErrorHandler.windowsRuntime.message"), MessageDialog.WARNING,
          new String[] {Policy.bind("LoadErrorHandler.windowsRuntime.instructions"),
              Policy.bind("LoadErrorHandler.windowsRuntime.close")}, 1);
      if (dialog.open() == 0 && !Program.launch(WINDOWS_RUNTIME_HELP)) {
        MessageDialog.openInformation(shell, title, WINDOWS_RUNTIME_HELP);
      }
    });
  }

  public void handleLoadError(ISVNClientWrapper clientWrapper) {
    if (clientWrapper == null || !Activator.JAVAHL_CLIENT.equals(clientWrapper.getAdapterID())) {
      return;
    }
    final String loadErrors = clientWrapper.getLoadErrors();
    loadErrorHandled = true;
    if (!SVNUIPlugin.TEST_MODE) {
      Display.getDefault()
          .syncExec(
              new Runnable() {
                public void run() {
                  LoadErrorDialog dialog =
                      new LoadErrorDialog(Display.getDefault().getActiveShell(), loadErrors);
                  dialog.open();
                }
              });
    }
  }

  public static boolean loadErrorHandled() {
    return loadErrorHandled;
  }
}
