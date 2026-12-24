/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.tests;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;
import jp.updateit.subclipse.ui.actions.CheckoutAsProjectAction;
import jp.updateit.subclipse.ui.util.IPromptCondition;

/** The overwrite decision for custom checkout must inspect the selected parent, not the workspace. */
public final class CheckoutTargetPromptTest extends CheckoutAsProjectAction {
  public static void main(String[] args) throws Exception {
    Path parent = Files.createTempDirectory("checkout-prompt-");
    Path existing = parent.resolve("chosen");
    try {
      IResource unregistered =
          (IResource) Proxy.newProxyInstance(
              IResource.class.getClassLoader(), new Class<?>[] {IResource.class},
              (self, method, values) -> switch (method.getName()) {
                case "getName" -> "chosen";
                case "exists" -> false;
                default -> throw new AssertionError("unexpected workspace lookup: " + method);
              });
      IPromptCondition condition = getOverwriteLocalAndFileSystemPrompt(parent.toFile());
      if (condition.needsPrompt(unregistered)) throw new AssertionError("absent destination");
      Files.createDirectory(existing);
      if (!condition.needsPrompt(unregistered)) throw new AssertionError("existing destination");

      // Only a target that CheckoutCommand empties may, and must, announce the deletion.
      Path elsewhere = parent.resolve("elsewhere");
      expect(project(false, parent, null), parent, true);
      expect(project(false, elsewhere, null), parent, false);
      expect(project(true, elsewhere, existing), parent, true);
      expect(project(true, parent, elsewhere), parent, false);
      expect(project(true, parent, null), parent, false);
    } finally {
      Files.deleteIfExists(existing);
      Files.delete(parent);
    }
  }

  private static void expect(IResource project, Path selectedRoot, boolean deletes) {
    if (deletesExistingFolder(project, selectedRoot.toFile()) != deletes)
      throw new AssertionError("deletion must be " + (deletes ? "announced" : "ruled out"));
  }

  private static IResource project(boolean exists, Path workspace, Path location) {
    IContainer root = proxy(IContainer.class, exists, workspace, null);
    return proxy(IResource.class, exists, location, root);
  }

  private static <T> T proxy(Class<T> type, boolean exists, Path location, IContainer parent) {
    return type.cast(
        Proxy.newProxyInstance(
            type.getClassLoader(), new Class<?>[] {type},
            (self, method, values) -> switch (method.getName()) {
              case "getName" -> "chosen";
              case "exists" -> exists;
              case "getLocation" -> location == null ? null : IPath.fromPath(location);
              case "getParent" -> parent;
              default -> throw new AssertionError("unexpected call: " + method);
            }));
  }
}
