/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Protects a pasted working file while SVN restores the scheduled-for-deletion path. */
public final class PastedFileRecovery {
  private PastedFileRecovery() {}

  @FunctionalInterface
  public interface Operation<E extends Exception> {
    void run() throws E;
  }

  public static <E extends Exception> void run(Path path, Operation<E> revert)
      throws IOException, E {
    Path file = path.toAbsolutePath();
    // Exclusive ownership of the directory avoids deleting another user's .svntmp file.
    Path directory = Files.createTempDirectory(file.getParent(), ".subclipse-restore-");
    Path saved = directory.resolve("pasted");
    try {
      Files.move(file, saved);
    } catch (IOException e) {
      try {
        Files.delete(directory);
      } catch (IOException cleanup) {
        e.addSuppressed(cleanup);
      }
      throw e;
    }

    try {
      revert.run();
    } catch (Throwable e) {
      // Also restore after an Error, such as a failed class initialization.
      // A failed revert might have created a file. Do not overwrite that file either.
      try {
        Files.move(saved, file);
      } catch (IOException restore) {
        IOException recovery = recoverable(saved, restore);
        recovery.addSuppressed(e);
        throw recovery;
      }
      try {
        Files.delete(directory);
      } catch (IOException cleanup) {
        e.addSuppressed(cleanup);
      }
      throw e;
    }

    try {
      // SVN restores svn:needs-lock files as read-only, and Windows refuses to replace those.
      if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) file.toFile().setWritable(true);
      try {
        Files.move(saved, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(saved, file, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException restore) {
      throw recoverable(saved, restore);
    }
    Files.delete(directory);
  }

  private static IOException recoverable(Path saved, IOException cause) {
    return new IOException("Could not restore the pasted file; recover its contents from " + saved,
        cause);
  }
}
