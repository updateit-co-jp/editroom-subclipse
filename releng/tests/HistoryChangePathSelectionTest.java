/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.history;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.tigris.subversion.subclipse.core.history.LogEntry;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;

/**
 * Compile into a test-only copy of the UI bundle. Open one History page with affected paths
 * visible and on-demand fetching enabled. On the UI thread, pass two distinct rows with
 * changes after the initial fetch has settled. Repeat in table, tree and flat modes.
 */
public final class HistoryChangePathSelectionTest {
  private HistoryChangePathSelectionTest() {}

  public static void verify(SVNHistoryPage page, LogEntry first, LogEntry last)
      throws ReflectiveOperationException {
    Display display = page.tableHistoryViewer.getControl().getDisplay();
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch started = new CountDownLatch(1);
    AtomicBoolean timedOut = new AtomicBoolean();
    // Delay only the first row's background revision lookup, not Eclipse job notifications.
    Field message = LogEntry.class.getDeclaredField("logMessage");
    message.setAccessible(true);
    Object original = message.get(first);
    ISVNLogMessage delayed =
        (ISVNLogMessage)
            Proxy.newProxyInstance(
                ISVNLogMessage.class.getClassLoader(),
                new Class<?>[] {ISVNLogMessage.class},
                (proxy, method, args) -> {
                  if (method.getName().equals("getRevision")
                      && Display.getCurrent() == null) {
                    started.countDown();
                    if (!release.await(3, TimeUnit.SECONDS)) timedOut.set(true);
                  }
                  try {
                    return method.invoke(original, args);
                  } catch (InvocationTargetException e) {
                    throw e.getCause();
                  }
                });

    page.tableHistoryViewer.setSelection(StructuredSelection.EMPTY, true);
    message.set(first, delayed);
    try {
      page.tableHistoryViewer.setSelection(new StructuredSelection(first), true);
      pumpUntil(display, () -> started.getCount() == 0);
      // A join on the UI thread prevents this event from releasing the first request.
      display.asyncExec(release::countDown);
      page.tableHistoryViewer.setSelection(new StructuredSelection(last), true);
      pumpUntil(
          display,
          () -> {
            var paths = page.currentLogEntryChangePath;
            if (paths == null) return false;
            for (var path : paths) {
              if (path.getLogEntry() != last) throw new AssertionError("Stale affected paths");
            }
            return paths.length > 0;
          });
      if (timedOut.get()) throw new AssertionError("UI waited for the previous request");
    } finally {
      release.countDown();
      message.set(first, original);
    }
  }

  private static void pumpUntil(Display display, BooleanSupplier ready) {
    long start = System.nanoTime();
    while (!ready.getAsBoolean()) {
      if (System.nanoTime() - start > TimeUnit.SECONDS.toNanos(10)) {
        throw new AssertionError("No change path result");
      }
      if (!display.readAndDispatch()) {
        display.timerExec(20, () -> {});
        display.sleep();
      }
    }
  }
}
