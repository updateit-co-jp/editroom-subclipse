/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Mark as Merged must not lose the merged file, whatever happens after the revert. */
public final class MergedFileRecoveryTest {
  private static Path root;
  private static int files;

  public static void main(String[] args) throws Exception {
    root = Files.createTempDirectory("mark-merged-test-");
    try {
      Fake ok = new Fake();
      Path unrelated = Files.writeString(ok.file.resolveSibling("note.tmp"), "unrelated");
      check(ok.run(), "success was reported as canceled");
      ok.expect("merged", "k=mine", "new=mine", "remote=2");
      check(Files.readString(unrelated).equals("unrelated"), "neighboring .tmp file");

      Fake early = new Fake();
      early.canceled = true;
      check(!early.run() && !early.reverted, "cancellation before the revert");
      early.expect("merged", "gone=base", "k=mine", "new=mine");

      // Canceled by the revert, or during the update: back to the state before the operation.
      for (boolean update : new boolean[] {false, true}) {
        Fake late = new Fake();
        if (update) late.onUpdate = () -> { late.canceled = true; };
        else late.onRevert = () -> { late.canceled = true; };
        check(!late.run() && late.updated == update, "cancellation after the revert");
        late.expect("merged", update ? new String[] {"k=mine", "new=mine", "remote=2"}
            : new String[] {"k=mine", "new=mine"});
      }

      for (boolean update : new boolean[] {false, true}) {
        Fake failing = new Fake();
        Step fail = () -> { throw new IllegalStateException("SVN failed"); };
        if (update) failing.beforeUpdate = fail;
        else failing.beforeRevert = fail;
        try {
          failing.run();
          throw new AssertionError("expected the SVN failure");
        } catch (IllegalStateException e) {
          failing.expect("merged", update ? new String[] {"k=mine", "new=mine"}
              : new String[] {"gone=base", "k=mine", "new=mine"});
        }
      }

      // Another program writes the file after SVN did: keep both versions.
      Fake edited = new Fake();
      edited.onUpdate = () -> Files.writeString(edited.file, "somebody else");
      Path backup = edited.fail();
      check(Files.readString(edited.file).equals("somebody else"), "external edit overwritten");
      check(Files.readString(backup.resolve("note")).equals("merged"), "backup lost");
      check(Files.readString(backup.resolve("properties/k")).equals("mine"), "property backup");

      // The file cannot be replaced.
      Fake blocked = new Fake();
      blocked.onUpdate = () -> {
        Files.delete(blocked.file);
        Files.createDirectory(blocked.file);
        Files.writeString(blocked.file.resolve("child"), "keep");
        blocked.pristine = null;
      };
      backup = blocked.fail();
      check(Files.readString(backup.resolve("note")).equals("merged"), "backup lost");
      check(Files.readString(blocked.file.resolve("child")).equals("keep"), "obstruction removed");

      Fake readOnly = new Fake();
      readOnly.onUpdate = () -> {
        Files.setPosixFilePermissions(
            readOnly.file.getParent(), PosixFilePermissions.fromString("r-xr-xr-x"));
      };
      if (!System.getProperty("user.name").equals("root")) {
        backup = readOnly.fail();
        check(Files.readString(backup.resolve("note")).equals("merged"), "backup lost");
        check(Files.readString(readOnly.file).equals("update"), "partly written file");
      }
      Files.setPosixFilePermissions(
          readOnly.file.getParent(), PosixFilePermissions.fromString("rwxr-xr-x"));

      Fake property = new Fake();
      property.propertyFailure = true;
      backup = property.fail();
      check(Files.readString(property.file).equals("merged"), "content must be restored first");
      check(Files.readString(backup.resolve("properties/new")).equals("mine"), "property backup");
      check(Files.readString(backup.resolve("note")).equals("merged"),
          "original merged content must remain available if properties fail");

      // A failed property restore must also preserve a file which was removed by the update.
      Fake deletedWithProperties = new Fake();
      deletedWithProperties.onUpdate = () -> Files.delete(deletedWithProperties.file);
      deletedWithProperties.propertyFailure = true;
      backup = deletedWithProperties.fail();
      check(Files.readString(deletedWithProperties.file).equals("merged"), "removed file restored");
      check(Files.readString(backup.resolve("note")).equals("merged"), "removed file backup kept");

      // Deleted in the repository: the merged file stays, as before.
      Fake deleted = new Fake();
      deleted.properties = null;
      deleted.onUpdate = () -> Files.delete(deleted.file);
      check(deleted.run() && Files.readString(deleted.file).equals("merged"), "deleted remotely");

      // svn:needs-lock makes the file read-only, svn:executable makes it executable.
      Fake mode = new Fake();
      mode.onUpdate = () -> Files.setPosixFilePermissions(
          mode.file, PosixFilePermissions.fromString("r-xr-xr-x"));
      check(mode.run(), "read-only file");
      check(PosixFilePermissions.toString(Files.getPosixFilePermissions(mode.file))
          .equals("rwxr-xr-x"), "permissions");

      Fake raced = new Fake();
      raced.onStatus = () -> Files.writeString(raced.file, "saved meanwhile");
      try {
        raced.run();
        throw new AssertionError("a concurrent save was ignored");
      } catch (MergedFileRecovery.ChangedException e) {
        check(!raced.reverted, "reverted a concurrent save");
        raced.expect("saved meanwhile", "gone=base", "k=mine", "new=mine");
      }

      // A versioned link is replaced itself; its target is not written.
      Fake link = new Fake();
      Path target = Files.writeString(link.file.resolveSibling("target"), "target");
      Files.delete(link.file);
      Files.createSymbolicLink(link.file, Path.of("target"));
      check(link.run(), "link");
      check(Files.isSymbolicLink(link.file) && Files.readString(target).equals("target"), "link");
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private interface Step {
    void run() throws Exception;
  }

  /** Base properties gone and k; locally k was changed, new added and gone deleted. */
  private static final class Fake implements MergedFileRecovery.WorkingCopy {
    final Path file;
    String pristine = "base";
    Map<String, String> properties = new LinkedHashMap<>(Map.of("k", "mine", "new", "mine"));
    boolean canceled;
    boolean reverted;
    boolean updated;
    boolean propertyFailure;
    Step onStatus = () -> {};
    Step beforeRevert = () -> {};
    Step onRevert = () -> {};
    Step beforeUpdate = () -> {};
    Step onUpdate = () -> {};

    Fake() throws IOException {
      file = Files.createDirectory(root.resolve("wc" + ++files)).resolve("note");
      Files.writeString(file, "merged");
    }

    boolean run() throws Exception {
      return MergedFileRecovery.run(file, this, () -> canceled);
    }

    Path fail() throws Exception {
      try {
        run();
      } catch (MergedFileRecovery.RecoveryException e) {
        check(e.getMessage().contains(e.getBackup().toString()), "backup is not named");
        return e.getBackup();
      }
      throw new AssertionError("expected a recovery notice");
    }

    void expect(String content, String... expected) throws IOException {
      check(Files.readString(file).equals(content), "content " + Files.readString(file));
      // "gone" is absent once the local deletion is applied; before the revert it is not listed.
      Map<String, String> wanted = new LinkedHashMap<>();
      for (String p : expected) {
        String[] pair = p.split("=");
        if (!pair[0].equals("gone")) wanted.put(pair[0], pair[1]);
      }
      check(properties.equals(wanted), "properties " + properties);
      try (var list = Files.list(file.getParent())) {
        check(list.noneMatch(p -> p.getFileName().toString().startsWith(".subclipse-")),
            "backup was left behind");
      }
    }

    @Override
    public boolean hasPropertyChanges() throws Exception {
      onStatus.run();
      return properties != null;
    }

    @Override
    public Map<String, byte[]> properties() {
      Map<String, byte[]> bytes = new LinkedHashMap<>();
      properties.forEach((name, value) -> bytes.put(name, value.getBytes()));
      return bytes;
    }

    @Override
    public void setProperty(String name, Path value) throws Exception {
      if (propertyFailure) throw new IOException("property rejected");
      properties.put(name, Files.readString(value));
    }

    @Override
    public void deleteProperty(String name) {
      properties.remove(name);
    }

    @Override
    public void revert() throws Exception {
      beforeRevert.run();
      reverted = true;
      write("base");
      if (properties != null) properties = new LinkedHashMap<>(Map.of("k", "base", "gone", "base"));
      onRevert.run();
    }

    @Override
    public void update() throws Exception {
      beforeUpdate.run();
      updated = true;
      write("update");
      if (properties != null) properties.putAll(Map.of("k", "theirs", "remote", "2"));
      onUpdate.run();
    }

    @Override
    public boolean isUnmodified() throws Exception {
      return pristine == null || Files.readString(file).equals(pristine);
    }

    private void write(String content) throws IOException {
      if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) Files.delete(file);
      Files.writeString(file, pristine = content);
    }
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
