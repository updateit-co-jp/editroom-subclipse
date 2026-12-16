/* SPDX-License-Identifier: EPL-1.0 */
package org.tigris.subversion.subclipse.ui.wizards.generatediff;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Plain-Java regression coverage for the temporary patch additions. */
public final class PatchAdditionsTest {
  public static void main(String[] args) {
    Path root = Path.of("p", "new");
    Path sub = root.resolve("inner");
    Path first = sub.resolve("a.txt");
    Path second = sub.resolve("b.txt");
    Path tracked = Path.of("p", "newer", "tracked.txt");
    Path plain = Path.of("p2", "file.txt");
    Path[] roots = {root, plain};
    check(new Path[] {first}, roots, root, sub, first);
    check(new Path[] {second, first, first, plain, tracked}, roots,
        root, sub, second, first, plain);
    check(new Path[] {tracked}, roots);
    check(new Path[] {first}, new Path[0]);
    check(new Path[0], roots);

    status(null, false, false);
    status(item(SVNStatusKind.UNVERSIONED, false), true, false);
    status(item(SVNStatusKind.ADDED, false), false, true);
    status(item(SVNStatusKind.ADDED, true), false, false);
    status(item(SVNStatusKind.MODIFIED, false), false, false);
    status(item(SVNStatusKind.NORMAL, false), false, false);
    status(item(SVNStatusKind.IGNORED, false), false, false);
    System.out.println("PASS: selected patch paths and working-copy states");
  }

  private static void check(Path[] selected, Path[] roots, Path... expected) {
    var actual = PatchAdditions.plan(selected, roots, Path::getParent);
    if (!List.copyOf(actual).equals(List.of(expected))) throw new AssertionError(actual);
  }

  private static ISVNStatus item(SVNStatusKind kind, boolean copied) {
    return (ISVNStatus)
        Proxy.newProxyInstance(
            ISVNStatus.class.getClassLoader(),
            new Class<?>[] {ISVNStatus.class},
            (proxy, method, args) ->
                switch (method.getName()) {
                  case "getTextStatus" -> kind;
                  case "isCopied" -> copied;
                  default -> throw new AssertionError(method);
                });
  }

  private static void status(ISVNStatus current, boolean add, boolean undo) {
    if (PatchAdditions.canAdd(current) != add || PatchAdditions.canUndo(current) != undo) {
      throw new AssertionError("Unexpected temporary add/revert");
    }
  }
}
