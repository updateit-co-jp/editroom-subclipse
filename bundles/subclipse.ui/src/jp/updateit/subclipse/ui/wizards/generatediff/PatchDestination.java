/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import org.eclipse.core.runtime.IProgressMonitor;

/** Keep the confirmed destination untouched until a complete, non-empty patch is ready. */
final class PatchDestination {
  private record Stamp(Object key, long size, FileTime modified) {}

  private final Path path;
  private final Stamp confirmed;
  private byte[] initial;

  PatchDestination(Path path) throws IOException {
    this.path = path.toAbsolutePath();
    this.confirmed = stamp();
  }

  boolean exists() {
    return confirmed != null;
  }

  private Stamp stamp() throws IOException {
    try {
      BasicFileAttributes attrs =
          Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (!attrs.isRegularFile() || !Files.isWritable(path)) {
        throw new FileSystemException(path.toString());
      }
      return new Stamp(attrs.fileKey(), attrs.size(), attrs.lastModifiedTime());
    } catch (NoSuchFileException absent) {
      return null;
    }
  }

  /** Keep the pre-confirmation digest even when the worker starts again after the prompt. */
  void prepare(IProgressMonitor monitor) throws IOException, InterruptedException {
    checkCanceled(monitor);
    if (initial == null) {
      initial = snapshot(monitor);
    } else {
      requireUnchanged();
    }
  }

  private byte[] snapshot(IProgressMonitor monitor) throws IOException, InterruptedException {
    checkCanceled(monitor);
    requireUnchanged();
    if (!exists()) return null;
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException impossible) {
      throw new AssertionError(impossible);
    }
    try (InputStream in = Files.newInputStream(path)) {
      byte[] buffer = new byte[65536];
      int count;
      while ((count = in.read(buffer)) != -1) {
        checkCanceled(monitor);
        digest.update(buffer, 0, count);
      }
    }
    requireUnchanged();
    return digest.digest();
  }

  void publish(Path patch, IProgressMonitor monitor) throws IOException, InterruptedException {
    checkCanceled(monitor);
    if (Files.size(patch) == 0) return;
    // An interrupted copy must never expose a partial file at the final path.
    Path pending = Files.createTempFile(path.getParent(), ".subclipse-patch-", ".tmp");
    try {
      try (InputStream in = Files.newInputStream(patch);
          OutputStream out = Files.newOutputStream(pending)) {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = in.read(buffer)) != -1) {
          checkCanceled(monitor);
          out.write(buffer, 0, count);
        }
      }
      if (!Arrays.equals(initial, snapshot(monitor))) throw new Changed();
      if (exists()) {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
          Files.setPosixFilePermissions(pending, Files.getPosixFilePermissions(path));
        }
        requireUnchanged();
        checkCanceled(monitor);
        // Do not fall back to deleting or truncating the old file on unsupported file systems.
        Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } else {
        checkCanceled(monitor);
        Files.move(pending, path); // Never replace an unconfirmed file.
      }
    } finally {
      Files.deleteIfExists(pending);
    }
  }

  private void requireUnchanged() throws IOException {
    if (!Objects.equals(confirmed, stamp())) throw new Changed();
  }

  static final class Changed extends IOException {
    private static final long serialVersionUID = 1L;
  }

  static void checkCanceled(IProgressMonitor monitor) throws InterruptedException {
    if (monitor.isCanceled()) throw new InterruptedException();
  }
}
