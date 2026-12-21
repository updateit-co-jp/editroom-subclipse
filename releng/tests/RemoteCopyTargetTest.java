/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.conflicts;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNLogMessageChangePath;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNLogMessageChangePath;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Standalone test for the remote comparison target in the tree-conflict wizard. */
public final class RemoteCopyTargetTest {
  private static final String OLD = "/trunk/変更 前.txt";

  public static void main(String[] args) throws Exception {
    SVNUrl root = new SVNUrl("file:///fixture/repository");
    SVNUrl source = new SVNUrl(root.appendPath(OLD).toString());
    String expected = "/trunk/変更 後.txt";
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
    SVNUrl literal = new SVNUrl(root + "/trunk/a%2520b.txt");
    var removeLiteral = new SVNLogMessageChangePath("/trunk/a%20b.txt", null, null, 'D');
    check("/trunk/c%20d.txt", root, literal, true,
        log(removeLiteral, copy("/trunk/a%20b.txt", "/trunk/c%20d.txt")));
    check(null, root, literal, true,
        log(removeLiteral, copy("/trunk/a b.txt", "/trunk/c d.txt")));
    check(null, root, new SVNUrl(root + "-other/trunk/a%2520b.txt"), true,
        log(removeLiteral, copy("/trunk/a%20b.txt", "/trunk/c%20d.txt")));
    check("/n+1", root, new SVNUrl(root + "/e%CC%81"), false, log(copy("/e\u0301", "/n+1")));
    check(null, root, new SVNUrl(root + "/e%CC%81"), false, log(copy("/\u00e9", "/n+1")));
    var replace = log(3, new SVNLogMessageChangePath(expected, null, null, 'R'));
    check(null, root, source, true, moved, replace);
    check(null, root, source, true, replace, moved);
    check(null, root, source, true, moved,
        log(3, new SVNLogMessageChangePath("/trunk", null, null, 'D')));
    check(expected, root, source, true, moved,
        log(3, new SVNLogMessageChangePath(expected, null, null, 'M')));
    check(expected, root, source, true, moved,
        log(3, new SVNLogMessageChangePath("/trun", null, null, 'D')));
    Path dir = Files.createTempDirectory("subclipse-moved-");
    Path file = dir.resolve("file");
    try {
      Files.writeString(file, "content");
      destination(true, file, true, SVNStatusKind.NORMAL, false);
      destination(true, file, true, SVNStatusKind.MODIFIED, false);
      destination(true, dir, false, SVNStatusKind.NORMAL, false);
      destination(false, dir, true, SVNStatusKind.NORMAL, false);
      destination(false, file, false, SVNStatusKind.NORMAL, false);
      destination(false, file, true, SVNStatusKind.NORMAL, true);
      destination(false, file, true, SVNStatusKind.DELETED, false);
      destination(false, file, true, SVNStatusKind.REPLACED, false);
      destination(false, file, true, SVNStatusKind.OBSTRUCTED, false);
      destination(false, file, true, SVNStatusKind.UNVERSIONED, false);
      Files.delete(file);
      destination(false, file, true, SVNStatusKind.NORMAL, false);
    } finally {
      Files.deleteIfExists(file);
      Files.deleteIfExists(dir);
    }
    System.out.println("PASS: 22 remote copy candidates and 11 destination checks");
  }

  private static void destination(
      boolean expected, Path path, boolean file, SVNStatusKind kind, boolean conflict) {
    ISVNStatus status =
        (ISVNStatus)
            Proxy.newProxyInstance(
                ISVNStatus.class.getClassLoader(), new Class<?>[] {ISVNStatus.class},
                (proxy, method, args) -> switch (method.getName()) {
                  case "getTextStatus" -> kind;
                  case "getFile" -> path.toFile();
                  case "hasTreeConflict" -> conflict;
                  default -> throw new AssertionError(method);
                });
    if (ResolveTreeConflictWizard.usableDestination(status, file) != expected) {
      throw new AssertionError("Wrong destination for " + path + " " + kind);
    }
  }

  private static ISVNLogMessageChangePath copy(String from, String to) {
    return new SVNLogMessageChangePath(to, new SVNRevision.Number(1), from, 'A');
  }

  private static ISVNLogMessage log(ISVNLogMessageChangePath... changes) {
    return log(2, changes);
  }

  private static ISVNLogMessage log(long revision, ISVNLogMessageChangePath... changes) {
    return (ISVNLogMessage)
        Proxy.newProxyInstance(
            ISVNLogMessage.class.getClassLoader(),
            new Class<?>[] {ISVNLogMessage.class},
            (proxy, method, args) -> {
              if (method.getName().equals("getRevision")) return new SVNRevision.Number(revision);
              if (!method.getName().equals("getChangedPaths")) throw new AssertionError(method);
              return changes;
            });
  }

  private static void check(
      String expected, SVNUrl root, SVNUrl source, boolean deleted, ISVNLogMessage... history) {
    String actual = ResolveTreeConflictWizard.remoteCopyPath(root, source, history, deleted);
    if (!Objects.equals(expected, actual)) {
      throw new AssertionError("Expected " + expected + ", got " + actual);
    }
  }
}
