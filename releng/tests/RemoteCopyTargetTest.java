/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package org.tigris.subversion.subclipse.ui.conflicts;

import java.lang.reflect.Proxy;
import java.util.Objects;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNLogMessageChangePath;
import org.tigris.subversion.svnclientadapter.SVNLogMessageChangePath;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Standalone test for the remote comparison target in the tree-conflict wizard. */
public final class RemoteCopyTargetTest {
  private static final String OLD = "/trunk/変更 前.txt";

  public static void main(String[] args) throws Exception {
    SVNUrl root = new SVNUrl("file:///fixture/repository");
    SVNUrl source = new SVNUrl(root.appendPath(OLD).toString());
    String expected = root.appendPath("/trunk/変更 後.txt").toString();
    var remove = new SVNLogMessageChangePath(OLD, null, null, 'D');
    var add = copy(OLD, "/trunk/変更 後.txt");
    var older = copy(OLD, "/trunk/unrelated.txt");
    var moved = log(remove, add);
    check(expected, root, source, true, moved);
    check(expected, root, source, true, log(older), moved);
    check(expected, root, source, true, log(add, remove));
    check(null, root, source, true, log(older), log(remove));
    check(null, root, source, true, log(remove, add, older));
    check(null, root, source, true, log(remove, copy("/変更 前.txt", "/other")));
    check(null, root, source, true, log(remove, copy("/branch" + OLD, "/other")));
    check(null, root, source, true, log((ISVNLogMessageChangePath[]) null));
    check(null, root, source, true);
    check(null, root, null, true, moved);
    check(null, root, source, true, log(add));
    check(expected, root, source, false, log(add));
    System.out.println("PASS: remote copy candidates (12 cases)");
  }

  private static ISVNLogMessageChangePath copy(String from, String to) {
    return new SVNLogMessageChangePath(to, new SVNRevision.Number(1), from, 'A');
  }

  private static ISVNLogMessage log(ISVNLogMessageChangePath... changes) {
    return (ISVNLogMessage)
        Proxy.newProxyInstance(
            ISVNLogMessage.class.getClassLoader(),
            new Class<?>[] {ISVNLogMessage.class},
            (proxy, method, args) -> {
              if (!method.getName().equals("getChangedPaths")) throw new AssertionError(method);
              return changes;
            });
  }

  private static void check(
      String expected, SVNUrl root, SVNUrl source, boolean deleted, ISVNLogMessage... history) {
    String actual = ResolveTreeConflictWizard.remoteCopyUrl(root, source, history, deleted);
    if (!Objects.equals(expected, actual)) {
      throw new AssertionError("Expected " + expected + ", got " + actual);
    }
  }
}
