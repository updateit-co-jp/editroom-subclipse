/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;

/** A later disk object or differing contents must never inherit an earlier checkout approval. */
public final class CheckoutApprovalTest {
  public static void main(String[] args) throws Exception {
    if (args.length == 1 && args[0].equals("reservation")) {
      verifyFallbackReservation();
      return;
    }
    run(CheckoutFolderSnapshot::attributes);
    // Java documents that creationTime can be lastModifiedTime when birth time is missing.
    // Exercise the actual checkout reservation and cleanup on real files with this attribute
    // provider, avoiding privileged mounts or writes to a shared RAM filesystem.
    run(CheckoutApprovalTest::mtimeAsCreationTime);
    verifyFallbackReservation();
    verifyStableCreationWithoutKey();
    verifyNoIdentityRefusesDeletion();
    FileTime first = FileTime.fromMillis(1000);
    FileTime second = FileTime.fromMillis(2000);
    check(CheckoutFolderSnapshot.sameObject("key", first, "key", second), "key takes precedence");
    check(!CheckoutFolderSnapshot.sameObject("key", first, "other", first), "replacement key");
    check(!CheckoutFolderSnapshot.sameObject("key", first, null, first), "no key downgrade");
    check(!CheckoutFolderSnapshot.sameObject(null, first, null, second), "timestamp fallback is conservative");
    check(CheckoutFolderSnapshot.sameObject(null, first, null, first), "same fallback");
  }

  private static void run(CheckoutFolderSnapshot.AttributeReader reader) throws Exception {
    Path root = Files.createTempDirectory("checkout-approval-test-");
    try {
      IProject p = project(root, "project", false, null);
      Path folder = root.resolve("project");
      CheckoutApproval initiallyAbsent = CheckoutApproval.capture(p, null, () -> false, reader).confirmed();
      check(!initiallyAbsent.requiresConfirmation(), "absent prompt");
      Files.createDirectory(folder);
      Path file = Files.writeString(folder.resolve("keep"), "new");
      reject(() -> initiallyAbsent.verify(p, null, () -> false));
      reject(() -> initiallyAbsent.reserveEmptyFolder(() -> false));
      check(Files.readString(file).equals("new"), "later destination retained");
      CheckoutApproval notConfirmed = CheckoutApproval.capture(p, null, () -> false, reader);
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
      CheckoutApproval approved = CheckoutApproval.capture(p, null, () -> false, reader).confirmed();
      CheckoutApproval stale = approved;
      FileTime previous = Files.getLastModifiedTime(file);
      Files.writeString(file, "NEW");
      Files.setLastModifiedTime(file, previous);
      reject(() -> stale.deleteConfirmedFolder(() -> false));
      check(Files.readString(file).equals("NEW"), "changed bytes retained");

      // First checkout may legitimately create another directory in the workspace.
      Files.setLastModifiedTime(folder, FileTime.fromMillis(12_000));
      Files.setLastModifiedTime(root, FileTime.fromMillis(13_000));
      IProject next = project(root, "next", false, null);
      CheckoutApproval nextApproval = CheckoutApproval.capture(next, null, () -> false, reader).confirmed();
      approved = CheckoutApproval.capture(p, null, () -> false, reader).confirmed();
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
      CheckoutApproval custom = CheckoutApproval.capture(registered, IPath.fromPath(root), () -> false, reader).confirmed();
      check(custom.path().equals(folder), "actual custom path");
      reject(() -> custom.verify(registered, IPath.fromPath(other), () -> false));

      // If the target changes after the quarantine move, never delete those new bytes.
      Path racing = Files.createDirectory(root.resolve("racing"));
      Files.writeString(racing.resolve("keep"), "approved");
      IProject raceProject = project(root, "racing", false, null);
      CheckoutApproval race = CheckoutApproval.capture(raceProject, null, () -> false, reader).confirmed();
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

      Path registeredFolder = Files.createDirectory(root.resolve("registered"));
      Path ordinary = Files.createDirectory(registeredFolder.resolve("ordinary"));
      Path linked = Files.createDirectory(registeredFolder.resolve("linked"));
      Path outside = Files.writeString(root.resolve("outside"), "outside");
      Files.writeString(ordinary.resolve("keep"), "local");
      Path link = Files.createSymbolicLink(linked.resolve("link"), outside);
      IProject registeredProject = project(root, "registered", true, registeredFolder);
      CheckoutApproval children = CheckoutApproval.capture(registeredProject, null, () -> false, reader).confirmed();
      try {
        children.verifyChildren(List.of(resource(ordinary, false), resource(linked, false)), () -> false);
        throw new AssertionError("preflight accepted a child containing a link");
      } catch (CheckoutApproval.LinkedContentException expected) {
        check(expected.path().equals(link.toString()), "diagnostic identifies nested link");
        check(Files.readString(ordinary.resolve("keep")).equals("local")
            && Files.isSymbolicLink(link) && Files.readString(outside).equals("outside"),
            "preflight leaves every sibling and link target intact");
      }
      try {
        children.verifyChildren(List.of(resource(ordinary, false), resource(linked, true)), () -> false);
        throw new AssertionError("preflight accepted linked Eclipse resource");
      } catch (CheckoutApproval.LinkedContentException expected) {
        check(expected.path().equals(linked.toString()), "diagnostic identifies linked resource");
      }
      children.verifyChildren(List.of(resource(ordinary, false)), () -> false);
      // Registered-project cleanup itself changes the root mtime; the identity is still the same.
      Files.setLastModifiedTime(registeredFolder, FileTime.fromMillis(14_000));
      children.verifyRoot(() -> false);

      CheckoutApproval canceled = CheckoutApproval.capture(p, null, () -> false, reader).confirmed();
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

  private static void verifyFallbackReservation() throws Exception {
    Path root = Files.createTempDirectory("checkout-mtime-reservation-");
    try {
      Files.setLastModifiedTime(root, FileTime.fromMillis(12_345));
      IProject p = project(root, "new", false, null);
      CheckoutApproval approval = CheckoutApproval.capture(p, null, () -> false,
          CheckoutApprovalTest::mtimeAsCreationTime).confirmed();
      approval.reserveEmptyFolder(() -> false).verify(() -> false);
    } finally {
      Files.deleteIfExists(root.resolve("new"));
      Files.delete(root);
    }
  }

  private static void verifyStableCreationWithoutKey() throws Exception {
    Path root = Files.createTempDirectory("checkout-stable-creation-");
    // Model the Windows-style provider: hidden file keys, stable creation times.
    var birthTimes = new java.util.HashMap<Object, FileTime>();
    CheckoutFolderSnapshot.AttributeReader reader = path -> {
      BasicFileAttributes real = CheckoutFolderSnapshot.attributes(path);
      check(real.fileKey() != null, "synthetic stable-creation fixture requires underlying keys");
      FileTime created = birthTimes.computeIfAbsent(real.fileKey(),
          ignored -> FileTime.fromMillis(birthTimes.size() + 1));
      return (BasicFileAttributes) Proxy.newProxyInstance(
          BasicFileAttributes.class.getClassLoader(), new Class<?>[] {BasicFileAttributes.class},
          (proxy, method, args) -> switch (method.getName()) {
            case "fileKey" -> null;
            case "creationTime" -> created;
            default -> method.invoke(real, args);
          });
    };
    try {
      Path folder = Files.createDirectory(root.resolve("project"));
      Files.writeString(folder.resolve("old"), "approved");
      IProject p = project(root, "project", false, null);
      CheckoutApproval approval = CheckoutApproval.capture(p, null, () -> false, reader).confirmed();
      approval.deleteConfirmedFolder(() -> false);
      check(!Files.exists(folder), "stable creation fallback permits confirmed cleanup");
      approval.reserveEmptyFolder(() -> false).verify(() -> false);
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

  private static void verifyNoIdentityRefusesDeletion() throws Exception {
    Path root = Files.createTempDirectory("checkout-identity-unavailable-");
    try {
      Path folder = Files.createDirectory(root.resolve("project"));
      Path local = Files.writeString(folder.resolve("keep"), "not recoverable");
      IProject p = project(root, "project", false, null);
      CheckoutApproval approval = CheckoutApproval.capture(p, null, () -> false,
          CheckoutApprovalTest::noBirthTimeOrKey).confirmed();
      reject(() -> approval.deleteConfirmedFolder(() -> false));
      check(Files.readString(local).equals("not recoverable"), "no-key mtime fallback aborted before cleanup");
      IProject registered = project(root, "project", true, folder);
      CheckoutApproval registeredApproval = CheckoutApproval.capture(registered, null, () -> false,
          CheckoutApprovalTest::noBirthTimeOrKey).confirmed();
      reject(() -> registeredApproval.verifyRegisteredIdentity(() -> false));
      check(Files.readString(local).equals("not recoverable"), "no-key mtime fallback aborted before registered cleanup");
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

  private static BasicFileAttributes noBirthTimeOrKey(Path path) throws IOException {
    BasicFileAttributes real = CheckoutFolderSnapshot.attributes(path);
    return (BasicFileAttributes) Proxy.newProxyInstance(
        BasicFileAttributes.class.getClassLoader(), new Class<?>[] {BasicFileAttributes.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "fileKey" -> null;
          case "creationTime" -> real.lastModifiedTime();
          default -> method.invoke(real, args);
        });
  }

  private static BasicFileAttributes mtimeAsCreationTime(Path path) throws IOException {
    BasicFileAttributes real = CheckoutFolderSnapshot.attributes(path);
    check(real.fileKey() != null, "mtime fallback fixture requires a real file key");
    return (BasicFileAttributes) Proxy.newProxyInstance(
        BasicFileAttributes.class.getClassLoader(), new Class<?>[] {BasicFileAttributes.class},
        (proxy, method, args) -> method.getName().equals("creationTime")
            ? real.lastModifiedTime() : method.invoke(real, args));
  }

  private static IResource resource(Path path, boolean eclipseLinked) {
    return (IResource) Proxy.newProxyInstance(
        IResource.class.getClassLoader(), new Class<?>[] {IResource.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "getLocation", "getFullPath" -> IPath.fromPath(path);
          case "isLinked" -> eclipseLinked;
          default -> throw new AssertionError(method.getName());
        });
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
