/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.tests;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.core.resources.IResource;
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
    } finally {
      Files.deleteIfExists(existing);
      Files.delete(parent);
    }
  }
}
