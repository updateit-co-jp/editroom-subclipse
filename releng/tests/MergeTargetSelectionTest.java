/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package org.tigris.subversion.subclipse.ui.conflicts;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Path;

/** Standalone checks for resources offered by the merge target picker. */
public final class MergeTargetSelectionTest {
  public static void main(String[] args) {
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
    System.out.println("PASS: merge target validation (10 cases)");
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
                  default -> throw new AssertionError(method);
                });
  }

  private static void check(boolean expected, IResource from, IResource to) {
    if (ResolveTreeConflictWizardMainPage.isMergeCandidate(from, to) != expected) {
      throw new AssertionError("Invalid merge target selection");
    }
  }
}
