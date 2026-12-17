/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.mylyn.tests;

import java.util.Objects;
import org.eclipse.core.runtime.Platform;
import org.eclipse.mylyn.team.ui.AbstractTaskReference;
import org.tigris.subversion.subclipse.core.history.LogEntry;

/**
 * Workbench check for an SVN history row. Compile this class into a test-only copy of the
 * Subclipse Mylyn plug-in. Use a workspace without a Mylyn tracker.
 * Set bugtraq:message to "Issue: %BUGID%" and bugtraq:url to "https://example.invalid/issue/%BUGID%".
 * Select a local History row with the log message "Issue: 123", then call:
 *
 * <pre>
 * verify(selection.getFirstElement(), "Issue: 123", null, "https://example.invalid/issue/123");
 * </pre>
 *
 * Repeat without bugtraq:url (expect null for the task) and with a URL in the message (expect
 * that URL). On a directory with both properties set directly, compare the same local and
 * repository History rows with verifyPair(local, remote, expectedTask). Also try a second
 * line with a documentation URL: the issue link should remain first in both views.
 */
public final class MylynTaskReferenceTest {
  private MylynTaskReferenceTest() {}

  public static void verifyPair(LogEntry local, LogEntry remote, String expectedTask) {
    if (local.getResource().getResource() == null || remote.getResource().getResource() != null) {
      throw new AssertionError("Expected a local row and a repository row");
    }
    verify(local, local.getComment(), null, expectedTask);
    verify(remote, local.getComment(), null, expectedTask);
  }

  public static void verify(Object row, String message, String repository, String task) {
    AbstractTaskReference first = adapt(row);
    equal("repository", repository, first.getRepositoryUrl());
    equal("task", task, first.getTaskUrl());
    equal("text", message, first.getText());
    AbstractTaskReference second = adapt(row);
    equal("task first", task, second.getTaskUrl());
    equal("repository second", repository, second.getRepositoryUrl());
    equal("text", message, second.getText());
  }

  /** Obtain a lazy reference before the last resource leaves the incoming change set. */
  public static void verifyLastRemoval(
      Object row, Runnable removeLast, String savedMessage, String explicitUrl) {
    AbstractTaskReference pending = adapt(row);
    removeLast.run();
    equal("saved text", savedMessage, pending.getText());
    equal("saved link", explicitUrl, pending.getTaskUrl());
    equal("removed repository", null, pending.getRepositoryUrl());
    if (Platform.getAdapterManager().loadAdapter(row, AbstractTaskReference.class.getName())
        != null) {
      throw new AssertionError("Empty change set was still adapted");
    }
  }

  private static AbstractTaskReference adapt(Object row) {
    Object adapter =
        Platform.getAdapterManager().loadAdapter(row, AbstractTaskReference.class.getName());
    if (!(adapter instanceof AbstractTaskReference reference)) {
      throw new AssertionError("Mylyn task adapter unavailable");
    }
    return reference;
  }

  private static void equal(String field, String expected, String actual) {
    if (!Objects.equals(expected, actual)) throw new AssertionError("Unexpected " + field);
  }
}
