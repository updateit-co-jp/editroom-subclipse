/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

public final class PastedFileRecoveryTest {
  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("paste-revert-test-");
    try {
      Path file = root.resolve("note");
      Path other = root.resolve("note.svntmp");
      Files.writeString(file, "pasted working content");
      Files.writeString(other, "independent local change");

      PastedFileRecovery.run(file, () -> Files.writeString(file, "SVN base"));
      expect(file, "pasted working content");
      expect(other, "independent local change");
      try {
        PastedFileRecovery.run(file, () -> { throw new IOException("SVN failed"); });
        throw new AssertionError("expected SVN failure");
      } catch (IOException e) {
        if (!"SVN failed".equals(e.getMessage())) throw e;
      }
      expect(file, "pasted working content");
      expect(other, "independent local change");

      try {
        PastedFileRecovery.run(file, () -> { throw new ExceptionInInitializerError("no UI"); });
        throw new AssertionError("expected initialization error");
      } catch (ExceptionInInitializerError e) {
        expect(file, "pasted working content");
      }
      PastedFileRecovery.run(file, () -> {
        Files.writeString(file, "needs-lock base");
        if (!file.toFile().setReadOnly()) throw new AssertionError("read-only fixture");
      });
      expect(file, "pasted working content");

      try {
        PastedFileRecovery.run(file, () -> {
          Files.writeString(file, "partially restored");
          throw new IOException("SVN failed after writing");
        });
        throw new AssertionError("expected recovery notice");
      } catch (IOException e) {
        Path saved;
        try (var paths = Files.walk(root)) {
          saved = paths.filter(p -> p.getFileName().toString().equals("pasted"))
              .findFirst().orElseThrow();
        }
        if (!e.getMessage().contains(saved.toString())) throw e;
        expect(saved, "pasted working content");
      }
      expect(file, "partially restored");
      expect(other, "independent local change");
      // A successful revert can still leave an obstruction that makes replacement fail.
      Path obstructed = root.resolve("blocked");
      Files.writeString(obstructed, "valuable");
      try {
        PastedFileRecovery.run(obstructed, () -> {
          Files.createDirectory(obstructed);
          Files.writeString(obstructed.resolve("child"), "do not delete");
        });
        throw new AssertionError("expected replacement failure");
      } catch (IOException e) {
        try (var paths = Files.walk(root)) {
          Path saved = paths.filter(p -> p.getFileName().toString().equals("pasted"))
              .filter(p -> e.getMessage().contains(p.toString())).findFirst().orElseThrow();
          expect(saved, "valuable");
        }
      }
      expect(obstructed.resolve("child"), "do not delete");
      expect(other, "independent local change");
      if (args.length == 1 && "--with-svn".equals(args[0])) {
        Path repo = root.resolve("repo");
        command("svnadmin", "create", repo.toString());
        for (boolean trackNeighbor : new boolean[] {false, true}) {
          Path wc = root.resolve(trackNeighbor ? "tracked-wc" : "untracked-wc");
          command("svn", "checkout", repo.toUri().toASCIIString(), wc.toString());
          // Use different names because these two working copies share a repository.
          Path target = wc.resolve(trackNeighbor ? "tracked-note" : "untracked-note");
          Path neighbor = target.resolveSibling(target.getFileName() + ".svntmp");
          Files.writeString(target, "base");
          Files.writeString(neighbor, "neighbor base");
          command("svn", "add", target.toString());
          if (trackNeighbor) command("svn", "add", neighbor.toString());
          command("svn", "commit", wc.toString(), "-m", "base");
          Files.writeString(neighbor, "independent edit");
          command("svn", "delete", target.toString());
          Files.writeString(target, "pasted again");
          PastedFileRecovery.run(target, () -> command("svn", "revert", target.toString()));
          expect(target, "pasted again");
          expect(neighbor, "independent edit");
        }
      }
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private static void command(String... args) throws Exception {
    Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
    byte[] output = p.getInputStream().readAllBytes();
    if (p.waitFor() != 0) {
      throw new AssertionError(String.join(" ", args) + ": " + new String(output));
    }
  }

  private static void expect(Path file, String text) throws IOException {
    if (!Files.readString(file).equals(text)) throw new AssertionError(file);
  }
}
