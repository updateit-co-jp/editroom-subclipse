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
import java.nio.file.attribute.FileTime;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Path;

/** Standalone checks for resources offered by the merge target picker. */
public final class MergeTargetSelectionTest {
  public static void main(String[] args) throws Exception {
    IResource file = resource(IResource.FILE, "/project/edited");
    IResource folder = resource(IResource.FOLDER, "/project/moved");
    check(false, file, null);
    check(false, file, folder);
    check(false, folder, file);
    check(false, file, file);
    check(false, file, resource(IResource.FILE, "/project/edited"));
    check(false, file, resource(IResource.FILE, null));
    check(false, folder, resource(IResource.FOLDER, "/project/moved/child"));
    check(false, folder, resource(IResource.FOLDER, "/project"));
    check(true, folder, resource(IResource.FOLDER, "/project/moved-again"));
    check(true, file, resource(IResource.FILE, "/project/選択 先"));
    var dir = Files.createTempDirectory("subclipse-target-");
    var original = dir.resolve("source");
    var selected = dir.resolve("choice");
    var archived = dir.resolve("previous");
    try {
      Files.writeString(original, "source");
      Files.writeString(selected, "first");
      IResource from = resource(IResource.FILE, original.toString());
      IResource to = resource(IResource.FILE, selected.toString());
      var before = ResolveTreeConflictWizardMainPage.TargetState.read(from, to);
      if (before == null || !before.equals(ResolveTreeConflictWizardMainPage.TargetState.read(from, to))) {
        throw new AssertionError("Unchanged target was rejected");
      }
      Files.move(selected, archived);
      Files.writeString(selected, "other");
      Files.setLastModifiedTime(selected, Files.getLastModifiedTime(archived));
      var after = ResolveTreeConflictWizardMainPage.TargetState.read(from, to);
      if (before.fileKey() != null && before.equals(after)) {
        throw new AssertionError("Different file with the same timestamp was accepted");
      }
      Files.setLastModifiedTime(selected, FileTime.fromMillis(1_700_000_000_000L));
      Files.writeString(selected, "a longer string");
      if (before.equals(ResolveTreeConflictWizardMainPage.TargetState.read(from, to))) {
        throw new AssertionError("Changed file was accepted");
      }
      Files.delete(selected);
      Files.createDirectory(selected);
      if (ResolveTreeConflictWizardMainPage.TargetState.read(from, to) != null) {
        throw new AssertionError("Directory selected for a file");
      }
    } finally {
      Files.deleteIfExists(original);
      Files.deleteIfExists(archived);
      Files.deleteIfExists(selected);
      Files.deleteIfExists(dir);
    }
    System.out.println("PASS: merge target validation and replacement checks");
  }

  private static IResource resource(int type, String location) {
    return (IResource)
        Proxy.newProxyInstance(
            IResource.class.getClassLoader(),
            new Class<?>[] {IResource.class},
            (proxy, method, args) ->
                switch (method.getName()) {
                  case "getLocation" -> location == null ? null : new Path(location);
                  case "isAccessible" -> location != null;
                  case "getType" -> type;
                  case "isSynchronized" -> true;
                  case "getModificationStamp" -> 1L;
                  default -> throw new AssertionError(method);
                });
  }

  private static void check(boolean expected, IResource from, IResource to) {
    if (ResolveTreeConflictWizardMainPage.isMergeCandidate(from, to) != expected) {
      throw new AssertionError("Invalid merge target selection");
    }
  }
}
