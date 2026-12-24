/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.concurrent.CancellationException;

/** Clearing a checkout destination must not reach data behind links. */
public final class ExistingFolderCleanupTest {
  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("checkout-cleanup-test-");
    try {
      Path outside = Files.createDirectories(root.resolve("outside/deep"));
      Path precious = Files.writeString(outside.resolve("precious"), "not in SVN");
      Path outsideFile = Files.writeString(root.resolve("outside.txt"), "linked file");

      check(!CheckoutFolderSnapshot.capture(root.resolve("missing"), () -> false).exists(), "absent destination");
      check(CheckoutFolderSnapshot.capture(outside, () -> false).exists(), "ordinary destination");
      try {
        delete(outsideFile, () -> false);
        throw new AssertionError("a regular file was accepted as a folder");
      } catch (NotDirectoryException expected) {
        expect(outsideFile, "linked file");
      }

      // Ordinary content, plus links to a directory, a file, a parent (cycle) and nothing.
      Path project = Files.createDirectories(root.resolve("ws/project"));
      Path pristine = Files.createDirectories(project.resolve(".svn/pristine")).resolve("base");
      Files.writeString(pristine, "read-only");
      check(pristine.toFile().setReadOnly(), "read-only fixture");
      Files.createSymbolicLink(project.resolve("dir-link"), root.resolve("outside"));
      Files.createSymbolicLink(project.resolve("file-link"), outsideFile);
      Files.createSymbolicLink(project.resolve(".svn/cycle"), project);
      Files.createSymbolicLink(project.resolve("dangling"), root.resolve("missing"));
      delete(project, () -> false);
      check(!exists(project), "destination was not cleared");
      expect(precious, "not in SVN");
      expect(outsideFile, "linked file");

      // The destination itself is a link: refuse, and leave both ends alone.
      Files.createSymbolicLink(project, root.resolve("outside"));
      try {
        delete(project, () -> false);
        throw new AssertionError("a linked destination was accepted");
      } catch (NotDirectoryException e) {
        check(Files.isSymbolicLink(project), "destination link was removed");
        expect(precious, "not in SVN");
      }
      Files.delete(project);

      Files.createDirectory(project);
      Path kept = Files.writeString(project.resolve("kept"), "local");
      try {
        delete(project, () -> true);
        throw new AssertionError("cancellation was ignored");
      } catch (CancellationException e) {
        expect(kept, "local");
      }

      // An unreadable directory must stop the checkout instead of being skipped.
      Path locked = Files.createDirectory(project.resolve("locked"));
      Files.writeString(locked.resolve("child"), "unreadable");
      Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
      try {
        if (!Files.isReadable(locked)) { // root can read it anyway
          try {
            delete(project, () -> false);
            throw new AssertionError("an unreadable directory was ignored");
          } catch (IOException e) {
            check(exists(locked), "unreadable directory was removed");
          }
        }
      } finally {
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
      }
      expect(locked.resolve("child"), "unreadable");
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private static void delete(Path path, java.util.function.BooleanSupplier canceled) throws IOException {
    CheckoutFolderSnapshot snapshot = CheckoutFolderSnapshot.capture(path, canceled);
    ExistingFolderCleanup.deleteConfirmed(path, snapshot, canceled);
  }

  private static boolean exists(Path path) {
    return Files.exists(path, LinkOption.NOFOLLOW_LINKS);
  }

  private static void expect(Path file, String text) throws IOException {
    check(Files.readString(file).equals(text), file.toString());
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
