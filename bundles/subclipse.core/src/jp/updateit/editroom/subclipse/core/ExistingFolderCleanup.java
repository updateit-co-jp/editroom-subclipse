/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.LinkOption;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.Path;


import java.util.function.BooleanSupplier;

/** Deletes a confirmed checkout destination without ever entering a linked directory. */
public final class ExistingFolderCleanup {
  private ExistingFolderCleanup() {}

  /**
   * Move the confirmed folder out of its public location before removing its entries. A second
   * comparison after the move protects against a replacement between the first check and move.
   * If it has changed, restore it without overwriting anything, or retain it and report its path.
   */
  static void deleteConfirmed(Path folder, CheckoutFolderSnapshot approved, BooleanSupplier canceled)
      throws IOException {
    deleteConfirmed(folder, approved, canceled, false);
  }

  static void deleteConfirmed(Path folder, CheckoutFolderSnapshot approved, BooleanSupplier canceled,
      boolean parentNeedsBirthTimeProof) throws IOException {
    CheckoutFolderSnapshot.checkCanceled(canceled);
    approved.verify(folder, canceled);
    if (!approved.exists()) throw CheckoutFolderSnapshot.changed(folder);
    Path quarantine = Files.createTempDirectory(folder.getParent(), ".subclipse-checkout-");
    Path moved = quarantine.resolve("original");
    boolean isolated = false;
    try {
      if (parentNeedsBirthTimeProof || approved.needsBirthTimeProof())
        approved.verifyBirthTimeSupport(quarantine);
      CheckoutFolderSnapshot.checkCanceled(canceled);
      Files.move(folder, moved, StandardCopyOption.ATOMIC_MOVE);
      isolated = true;
      approved.verify(moved, canceled);
      approved.deleteConfirmedEntries(moved, canceled);
      isolated = false;
    } catch (IOException | RuntimeException e) {
      if (isolated) {
        try {
          Files.move(moved, folder); // No REPLACE_EXISTING: preserve any new destination.
          isolated = false;
        } catch (IOException restoreFailure) {
          IOException retained = new IOException("Checkout data retained at " + moved, e);
          retained.addSuppressed(restoreFailure);
          throw retained;
        }
      }
      throw e;
    } finally {
      if (!isolated) {
        try {
          Files.deleteIfExists(quarantine);
        } catch (IOException ignored) {
          // Never recursively remove a staging directory left behind by another process.
        }
      }
    }
  }

  static void unlink(Path path, boolean link) throws IOException {
    try {
      Files.delete(path);
    } catch (AccessDeniedException e) {
      // Windows may require clearing a file's read-only attribute. Never change a link target.
      if (File.separatorChar != '\\' || link
          || CheckoutFolderSnapshot.isLink(CheckoutFolderSnapshot.attributes(path))) throw e;
      DosFileAttributeView dos = Files.getFileAttributeView(path, DosFileAttributeView.class,
          LinkOption.NOFOLLOW_LINKS);
      if (dos == null) throw e;
      dos.setReadOnly(false);
      Files.delete(path);
    }
  }
}
