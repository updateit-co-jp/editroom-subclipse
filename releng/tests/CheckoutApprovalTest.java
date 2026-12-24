/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.concurrent.CancellationException;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IPath;

/** A later disk object or differing contents must never inherit an earlier checkout approval. */
public final class CheckoutApprovalTest {
  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("checkout-approval-test-");
    try {
      IProject p = project(root, "project", false, null);
      Path folder = root.resolve("project");
      CheckoutApproval initiallyAbsent = CheckoutApproval.capture(p, null, () -> false).confirmed();
      check(!initiallyAbsent.requiresConfirmation(), "absent prompt");
      Files.createDirectory(folder);
      Path file = Files.writeString(folder.resolve("keep"), "new");
      reject(() -> initiallyAbsent.verify(p, null, () -> false));
      reject(() -> initiallyAbsent.reserveEmptyFolder(() -> false));
      check(Files.readString(file).equals("new"), "later destination retained");
      CheckoutApproval notConfirmed = CheckoutApproval.capture(p, null, () -> false);
      check(notConfirmed.requiresConfirmation(), "existing prompt");
      reject(() -> notConfirmed.verify(p, null, () -> false));
      reject(() -> notConfirmed.deleteConfirmedFolder(() -> false));

      // A different directory with the same path cannot inherit the old approval.
      CheckoutApproval replaced = notConfirmed.confirmed();
      Files.move(folder, root.resolve("original"));
      Files.createDirectory(folder);
      Files.writeString(folder.resolve("keep"), "new");
      reject(() -> replaced.verify(p, null, () -> false));
      reject(() -> replaced.deleteConfirmedFolder(() -> false));
      check(Files.readString(file).equals("new"), "replacement retained");

      // Even a same-size edit preserving the timestamp invalidates the approval.
      CheckoutApproval approved = CheckoutApproval.capture(p, null, () -> false).confirmed();
      CheckoutApproval stale = approved;
      FileTime previous = Files.getLastModifiedTime(file);
      Files.writeString(file, "NEW");
      Files.setLastModifiedTime(file, previous);
      reject(() -> stale.deleteConfirmedFolder(() -> false));
      check(Files.readString(file).equals("NEW"), "changed bytes retained");

      // First checkout may legitimately create another directory in the workspace.
      IProject next = project(root, "next", false, null);
      CheckoutApproval nextApproval = CheckoutApproval.capture(next, null, () -> false).confirmed();
      approved = CheckoutApproval.capture(p, null, () -> false).confirmed();
      approved.verify(p, null, () -> false);
      approved.deleteConfirmedFolder(() -> false);
      check(!Files.exists(folder), "confirmed folder cleared");
      var reservation = approved.reserveEmptyFolder(() -> false);
      reservation.verify(() -> false);
      nextApproval.verify(next, null, () -> false);
      nextApproval.reserveEmptyFolder(() -> false).verify(() -> false);
      Files.writeString(folder.resolve("unexpected"), "later");
      reject(() -> reservation.verify(() -> false));

      // A registered project at another location is not the selected checkout destination.
      Path other = Files.createDirectory(root.resolve("other"));
      IProject registered = project(root, "project", true, other);
      CheckoutApproval custom = CheckoutApproval.capture(registered, IPath.fromPath(root), () -> false).confirmed();
      check(custom.path().equals(folder), "actual custom path");
      reject(() -> custom.verify(registered, IPath.fromPath(other), () -> false));

      // If the target changes after the quarantine move, never delete those new bytes.
      Path racing = Files.createDirectory(root.resolve("racing"));
      Files.writeString(racing.resolve("keep"), "approved");
      IProject raceProject = project(root, "racing", false, null);
      CheckoutApproval race = CheckoutApproval.capture(raceProject, null, () -> false).confirmed();
      Path[] retained = {null};
      reject(() -> race.deleteConfirmedFolder(() -> {
        if (retained[0] == null && Files.notExists(racing)) {
          try (var dirs = Files.list(root)) {
            retained[0] = dirs.filter(d -> d.getFileName().toString().startsWith(".subclipse-checkout-"))
                .map(d -> d.resolve("original")).filter(Files::isDirectory).findFirst().orElseThrow();
            Files.writeString(retained[0].resolve("new"), "unapproved");
            Files.createDirectory(racing);
            Files.writeString(racing.resolve("keep"), "new destination");
          } catch (IOException e) {
            throw new AssertionError(e);
          }
        }
        return false;
      }));
      check(retained[0] != null
          && Files.readString(retained[0].resolve("keep")).equals("approved")
          && Files.readString(retained[0].resolve("new")).equals("unapproved")
          && Files.readString(racing.resolve("keep")).equals("new destination"),
          "failed restore retained both directories");

      CheckoutApproval canceled = CheckoutApproval.capture(p, null, () -> false).confirmed();
      try {
        canceled.deleteConfirmedFolder(() -> true);
        throw new AssertionError("cancellation ignored");
      } catch (CancellationException expected) {
        check(Files.readString(folder.resolve("unexpected")).equals("later"), "cancel preserves folder");
      }
    } finally {
      try (var walk = Files.walk(root)) {
        for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

  private static IProject project(Path workspace, String name, boolean exists, Path location) {
    IContainer root = (IContainer) Proxy.newProxyInstance(
        IContainer.class.getClassLoader(), new Class<?>[] {IContainer.class},
        (proxy, method, args) -> method.getName().equals("getLocation")
            ? IPath.fromPath(workspace) : throwUnexpected(method.getName()));
    return (IProject) Proxy.newProxyInstance(
        IProject.class.getClassLoader(), new Class<?>[] {IProject.class}, (proxy, method, args) ->
            switch (method.getName()) {
              case "getName" -> name;
              case "exists" -> exists;
              case "getLocation" -> location == null ? null : IPath.fromPath(location);
              case "getParent" -> root;
              case "equals" -> proxy == args[0];
              case "hashCode" -> System.identityHashCode(proxy);
              default -> throw new AssertionError(method.getName());
            });
  }

  private static Object throwUnexpected(String name) {
    throw new AssertionError(name);
  }

  @FunctionalInterface private interface Action { void run() throws IOException; }

  private static void reject(Action action) throws IOException {
    try {
      action.run();
      throw new AssertionError("unapproved operation accepted");
    } catch (IOException expected) {
      // The caller has been told to stop before checkout or deletion.
    }
  }

  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }
}
