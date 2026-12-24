/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Deletes a confirmed checkout destination without ever entering a linked directory. */
public final class ExistingFolderCleanup {
  private ExistingFolderCleanup() {}

  /**
   * Delete the folder. Links below it are removed themselves; their targets are not touched.
   *
   * @throws NotDirectoryException if the folder itself is a link. Nothing is deleted.
   * @throws CancellationException if canceled. Entries deleted so far are not restored.
   * @throws IOException at the first entry that cannot be read or deleted
   */
  public static void delete(Path folder, BooleanSupplier canceled) throws IOException {
    if (isLink(attributes(folder))) throw new NotDirectoryException(folder.toString());
    deleteTree(folder, canceled);
  }

  private static void deleteTree(Path path, BooleanSupplier canceled) throws IOException {
    if (canceled.getAsBoolean()) throw new CancellationException();
    BasicFileAttributes attributes = attributes(path);
    boolean link = isLink(attributes);
    if (attributes.isDirectory() && !link) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
        for (Path child : children) deleteTree(child, canceled);
      } catch (DirectoryIteratorException e) {
        throw e.getCause();
      }
    }
    try {
      Files.delete(path);
    } catch (AccessDeniedException e) {
      // Unlike File.delete, Files.delete refuses read-only files on Windows, such as the
      // pristine copies in .svn. Never change the attributes of a link's target.
      if (File.separatorChar != '\\' || link || !path.toFile().setWritable(true)) throw e;
      Files.delete(path);
    }
  }

  private static BasicFileAttributes attributes(Path path) throws IOException {
    return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
  }

  /** Java reports a Windows junction as a directory that is also "other", not as a symbolic link. */
  private static boolean isLink(BasicFileAttributes attributes) {
    return attributes.isSymbolicLink() || attributes.isDirectory() && attributes.isOther();
  }
}
