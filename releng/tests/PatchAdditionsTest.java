/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Plain-Java regression coverage for the temporary patch additions. */
public final class PatchAdditionsTest {
  public static void main(String[] args) throws IOException {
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

    byte[] binary = {0, (byte) 0xfe};
    ISVNProperty mime = property("svn:mime-type", new byte[] {1});
    var original = PatchAdditions.snapshot(new ISVNProperty[] {property("test", binary), mime});
    if (!original.equals(PatchAdditions.snapshot(new ISVNProperty[] {mime, property("test", binary)}))) {
      throw new AssertionError("Property order matters");
    }
    binary[1] = (byte) 0xff;
    if (original.equals(PatchAdditions.snapshot(new ISVNProperty[] {property("test", binary), mime}))
        || original.equals(PatchAdditions.snapshot(new ISVNProperty[] {mime}))) {
      throw new AssertionError("Changed or missing property was not detected");
    }
    try {
      PatchAdditions.snapshot(new ISVNProperty[] {property("test", null)});
      throw new AssertionError("Missing property bytes should not authorize a revert");
    } catch (IOException expected) {
      // With no reliable snapshot, leave the temporary addition for the user to inspect.
    }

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

  private static ISVNProperty property(String name, byte[] data) {
    return (ISVNProperty)
        Proxy.newProxyInstance(
            ISVNProperty.class.getClassLoader(),
            new Class<?>[] {ISVNProperty.class},
            (proxy, method, args) ->
                switch (method.getName()) {
                  case "getName" -> name;
                  case "getData" -> data;
                  default -> throw new AssertionError(method);
                });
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
