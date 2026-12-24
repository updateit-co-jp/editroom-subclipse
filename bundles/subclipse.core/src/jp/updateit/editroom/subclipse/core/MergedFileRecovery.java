/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Keeps a manually merged working file while SVN reverts and updates it, then puts it back. From
 * the revert on, the backup is only deleted once the merged content and properties are in place.
 */
public final class MergedFileRecovery {
  private MergedFileRecovery() {}

  /** SVN operations on the one file being marked as merged. */
  public interface WorkingCopy {
    boolean hasPropertyChanges() throws Exception;

    Map<String, byte[]> properties() throws Exception;

    void setProperty(String name, Path value) throws Exception;

    void deleteProperty(String name) throws Exception;

    void revert() throws Exception;

    void update() throws Exception;

    /** Whether the content is that of the working copy's base revision. */
    boolean isUnmodified() throws Exception;
  }

  /** The file changed while it was being backed up. Nothing has been reverted. */
  public static final class ChangedException extends IOException {
    private static final long serialVersionUID = 1L;

    private ChangedException(Path file) {
      super("The file changed while its content was being saved: " + file);
    }
  }

  /** The merged file could not be put back completely. The backup still exists. */
  public static final class RecoveryException extends IOException {
    private static final long serialVersionUID = 1L;
    private final transient Path backup;

    private RecoveryException(Path backup, Throwable cause) {
      super("Could not restore the merged file; recover it from " + backup, cause);
      this.backup = backup;
    }

    public Path getBackup() {
      return backup;
    }
  }

  /**
   * Revert and update the file, and restore its merged content and local property changes. They are
   * also restored if SVN fails or the user cancels.
   *
   * @return false if canceled
   */
  public static boolean run(Path path, WorkingCopy svn, BooleanSupplier canceled)
      throws Exception {
    Path file = path.toAbsolutePath();
    if (!Files.isSymbolicLink(file) && !Files.isRegularFile(file)) {
      throw new IOException("Not a file: " + file);
    }
    // In the same directory, so that the content can be put back by an atomic move.
    Path backup = Files.createTempDirectory(file.getParent(), ".subclipse-merged-");
    Path content = backup.resolve(file.getFileName());
    Path values = backup.resolve("properties");
    if (values.equals(content)) values = backup.resolve("svn-properties");
    Map<String, byte[]> local = null;
    try {
      Files.copy(file, content, LinkOption.NOFOLLOW_LINKS);
      if (svn.hasPropertyChanges()) {
        local = svn.properties();
        Files.createDirectory(values);
        for (Map.Entry<String, byte[]> property : local.entrySet()) {
          // Do not silently overwrite another property's backup on a case-insensitive filesystem.
          Files.write(
              value(values, property.getKey()), property.getValue(), StandardOpenOption.CREATE_NEW);
        }
      }
      if (canceled.getAsBoolean()) {
        delete(backup);
        return false;
      }
      if (!same(file, content)) throw new ChangedException(file);
    } catch (Throwable e) {
      delete(backup);
      throw e;
    }

    boolean writable = Files.isWritable(file);
    Map<String, byte[]> base = null;
    Throwable failure = null;
    try {
      svn.revert();
      if (local != null) base = svn.properties();
      if (!canceled.getAsBoolean()) svn.update();
    } catch (Throwable e) {
      failure = e;
    }
    try {
      restoreContent(file, content, writable, svn);
      // Without a known base, the revert failed: go back to the complete local set.
      if (local != null) restoreProperties(local, base, values, svn);
    } catch (Exception e) {
      RecoveryException recovery = new RecoveryException(backup, e);
      if (failure != null) recovery.addSuppressed(failure);
      throw recovery;
    }
    delete(backup);
    if (failure instanceof Error error) throw error;
    if (failure != null) throw (Exception) failure;
    return !canceled.getAsBoolean();
  }

  private static void restoreContent(Path file, Path content, boolean writable, WorkingCopy svn)
      throws Exception {
    boolean exists = Files.exists(file, LinkOption.NOFOLLOW_LINKS);
    if (exists && same(file, content)) return;
    // Keep the original backup until property restoration has also succeeded. Moving the only
    // copy out of the backup makes a subsequent property failure's recovery instructions wrong.
    Path stage = Files.createTempDirectory(content.getParent(), ".restore-");
    Path replacement = stage.resolve(content.getFileName());
    Files.copy(content, replacement, LinkOption.NOFOLLOW_LINKS);
    if (!exists) {
      Files.move(replacement, file); // Fails if something else creates the file meanwhile.
      return;
    }
    // Check after copying the content to narrow the interval in which another program
    // could edit the working file before it is restored.
    if (!svn.isUnmodified()) throw new IOException("The file was changed by another program");
    if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
      copyPermissions(file, replacement, writable);
      // SVN makes svn:needs-lock files read-only, and Windows refuses to replace those.
      if (writable) file.toFile().setWritable(true);
    }
    try {
      Files.move(
          replacement, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** Keep what the update set, such as the executable bit, but let the user go on editing. */
  private static void copyPermissions(Path from, Path to, boolean writable) throws IOException {
    if (Files.isSymbolicLink(to)
        || Files.getFileAttributeView(from, PosixFileAttributeView.class) == null) return;
    Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(from);
    if (writable) permissions.add(PosixFilePermission.OWNER_WRITE);
    Files.setPosixFilePermissions(to, permissions);
  }

  /** Apply the local changes only, so that properties changed in the repository are kept. */
  private static void restoreProperties(
      Map<String, byte[]> local, Map<String, byte[]> base, Path values, WorkingCopy svn)
      throws Exception {
    if (base == null) base = svn.properties();
    for (Map.Entry<String, byte[]> property : local.entrySet()) {
      String name = property.getKey();
      if (!Arrays.equals(property.getValue(), base.get(name))) {
        svn.setProperty(name, value(values, name));
      }
    }
    for (String name : base.keySet()) {
      if (!local.containsKey(name)) svn.deleteProperty(name);
    }
  }

  private static Path value(Path values, String property) {
    return values.resolve(URLEncoder.encode(property, StandardCharsets.UTF_8));
  }

  private static boolean same(Path a, Path b) throws IOException {
    if (Files.isSymbolicLink(a) || Files.isSymbolicLink(b)) {
      return Files.isSymbolicLink(a) && Files.isSymbolicLink(b)
          && Files.readSymbolicLink(a).equals(Files.readSymbolicLink(b));
    }
    return Files.isRegularFile(a) && Files.mismatch(a, b) == -1;
  }

  /** A leftover backup is harmless, and must not turn a finished operation into a failure. */
  private static void delete(Path backup) {
    try {
      List<Path> paths;
      try (var walk = Files.walk(backup)) {
        paths = walk.sorted(Comparator.reverseOrder()).toList();
      }
      for (Path path : paths) {
        if (!Files.isSymbolicLink(path)) path.toFile().setWritable(true);
        Files.delete(path);
      }
    } catch (IOException | UncheckedIOException e) {
      // Keep the rest.
    }
  }
}
