/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.HexFormat;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** The entries seen before overwrite confirmation, without following links or junctions. */
final class CheckoutFolderSnapshot {
  private record Entry(Object key, FileTime created, FileTime modified, long size,
      boolean directory, boolean link, String content) {}

  private static final Path ROOT = Path.of("");
  private final Map<Path, Entry> entries;

  private CheckoutFolderSnapshot(Map<Path, Entry> entries) {
    this.entries = Map.copyOf(entries);
  }

  static CheckoutFolderSnapshot capture(Path root, BooleanSupplier canceled) throws IOException {
    Map<Path, Entry> entries = new HashMap<>();
    BasicFileAttributes attrs;
    try {
      attrs = attributes(root);
    } catch (NoSuchFileException e) {
      return new CheckoutFolderSnapshot(entries);
    }
    if (!attrs.isDirectory() || isLink(attrs)) throw new NotDirectoryException(root.toString());
    capture(root, ROOT, attrs, entries, canceled);
    return new CheckoutFolderSnapshot(entries);
  }

  private static void capture(Path root, Path relative, BasicFileAttributes attrs,
      Map<Path, Entry> entries, BooleanSupplier canceled) throws IOException {
    checkCanceled(canceled);
    Path path = root.resolve(relative);
    Entry before = entry(path, attrs, canceled);
    entries.put(relative, before);
    if (before.directory && !before.link) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
        for (Path child : children) {
          Path name = relative.resolve(child.getFileName());
          capture(root, name, attributes(child), entries, canceled);
        }
      }
      // An addition/removal during enumeration invalidates the confirmation snapshot.
      if (!before.equals(entry(path, attributes(path), canceled))) throw changed(path);
    }
  }

  boolean exists() {
    return !entries.isEmpty();
  }

  boolean isEmptyNewProject() {
    if (isEmptyDirectory()) return true;
    Entry descriptor = entries.get(Path.of(".project"));
    return entries.size() == 2 && descriptor != null && !descriptor.link && !descriptor.directory;
  }

  boolean isEmptyDirectory() {
    return entries.size() == 1 && entries.containsKey(ROOT);
  }

  void verifyRoot(Path root, BooleanSupplier canceled) throws IOException {
    Entry expected = entries.get(ROOT);
    if (expected == null || !sameIdentity(expected, entry(root, attributes(root), canceled)))
      throw changed(root);
  }

  void verify(Path root, BooleanSupplier canceled) throws IOException {
    if (!entries.equals(capture(root, canceled).entries)) throw changed(root);
  }

  void verifySubtree(Path root, Path child, BooleanSupplier canceled) throws IOException {
    Path relative = root.relativize(child);
    if (relative.equals(ROOT) || relative.startsWith("..") || !entries.containsKey(relative))
      throw changed(child);
    Map<Path, Entry> actual = new HashMap<>();
    capture(root, relative, attributes(child), actual, canceled);
    Map<Path, Entry> expected = new HashMap<>();
    entries.forEach((p, e) -> {
      if (p.startsWith(relative)) expected.put(p, e);
    });
    if (!expected.equals(actual)) throw changed(child);
    // Registered Eclipse-resource deletion is not our no-follow filesystem walk. A linked
    // subtree is therefore not a safe candidate for that deletion path.
    if (expected.values().stream().anyMatch(Entry::link)) throw changed(child);
  }

  /** Only delete paths named in the confirmed snapshot, even during cleanup. */
  void deleteConfirmedEntries(Path root, BooleanSupplier canceled) throws IOException {
    delete(root, ROOT, canceled);
  }

  private void delete(Path root, Path relative, BooleanSupplier canceled) throws IOException {
    checkCanceled(canceled);
    Path path = root.resolve(relative);
    Entry expected = entries.get(relative);
    if (expected == null) throw changed(path);
    Entry current = entry(path, attributes(path), canceled);
    if (!expected.equals(current)) throw changed(path);
    if (expected.directory && !expected.link) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
        for (Path child : children) delete(root, relative.resolve(child.getFileName()), canceled);
      }
      // Our own child deletions change mtime/size. Check identity and type, and let
      // Files.delete refuse a nonempty directory should another entry have appeared.
      current = entry(path, attributes(path), canceled);
      if (!sameIdentity(expected, current)) throw changed(path);
    }
    ExistingFolderCleanup.unlink(path, expected.link);
  }

  // Equality of directories after our own child removals, not equality of their contents.
  // A provider without file keys is checked using creation time and type, with content and
  // attributes independently verified before we start removing any approved entries.
  private static boolean sameIdentity(Entry a, Entry b) {
    return java.util.Objects.equals(a.key, b.key) && a.created.equals(b.created)
        && a.directory == b.directory && a.link == b.link;
  }

  private static Entry entry(Path path, BasicFileAttributes attrs, BooleanSupplier canceled)
      throws IOException {
    boolean link = isLink(attrs);
    if (!attrs.isDirectory() && !attrs.isSymbolicLink() && !attrs.isRegularFile())
      throw new IOException("Cannot verify special file: " + path);
    String content = null;
    if (attrs.isSymbolicLink()) content = Files.readSymbolicLink(path).toString();
    else if (attrs.isRegularFile()) {
      // Compare bytes as well as times, identity and type. Windows Java providers may not
      // expose fileKey, and a same-size edit can preserve mtime on any platform.
      try {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(
            Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS), sha)) {
          byte[] buf = new byte[65536];
          while (in.read(buf) != -1) checkCanceled(canceled);
        }
        content = HexFormat.of().formatHex(sha.digest());
      } catch (NoSuchAlgorithmException e) {
        throw new IOException(e);
      }
      BasicFileAttributes after = attributes(path);
      if (!after.isRegularFile() || !java.util.Objects.equals(attrs.fileKey(), after.fileKey())
          || !attrs.creationTime().equals(after.creationTime())
          || !attrs.lastModifiedTime().equals(after.lastModifiedTime())
          || attrs.size() != after.size()) throw changed(path);
    }
    return new Entry(attrs.fileKey(), attrs.creationTime(), attrs.lastModifiedTime(),
        attrs.size(), attrs.isDirectory(), link, content);
  }

  static BasicFileAttributes attributes(Path path) throws IOException {
    return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
  }

  static boolean isLink(BasicFileAttributes attrs) {
    return attrs.isSymbolicLink() || attrs.isDirectory() && attrs.isOther();
  }

  static IOException changed(Path path) {
    return new IOException("Checkout destination changed since confirmation: " + path);
  }

  static void checkCanceled(BooleanSupplier canceled) {
    if (canceled.getAsBoolean()) throw new CancellationException();
  }
}
