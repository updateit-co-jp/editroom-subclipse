/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import org.eclipse.core.runtime.NullProgressMonitor;

/** Run with the compiled UI bundle and the Eclipse runtime. No workspace or SVN server required. */
public final class PatchDestinationTest {
  private static final NullProgressMonitor MONITOR = new NullProgressMonitor();

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("subclipse-output-test-");
    Path result = dir.resolve("out.patch");
    Path patch = dir.resolve("in.patch");
    try {
      Files.createFile(patch);
      PatchDestination destination = new PatchDestination(result);
      require(!destination.exists(), "unnecessary overwrite prompt");
      destination.prepare(MONITOR);
      destination.publish(patch, MONITOR);
      require(!Files.exists(result), "created an empty file");

      byte[] bytes = new byte[196609];
      for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;
      Files.write(patch, bytes);
      destination.publish(patch, MONITOR);
      require(Arrays.equals(Files.readAllBytes(result), bytes), "new output");

      Files.writeString(result, "original");
      destination = new PatchDestination(result);
      destination.prepare(MONITOR);
      require(destination.exists(), "missing overwrite prompt");
      FileTime time = Files.getLastModifiedTime(result);
      Files.writeString(result, "a change");
      Files.setLastModifiedTime(result, time);
      // An edit during the overwrite prompt must not become the worker's new baseline.
      destination.prepare(MONITOR);
      reject(destination, patch);
      require(Files.readString(result).equals("a change"), "same-size edit replaced");

      destination = new PatchDestination(result);
      destination.prepare(MONITOR);
      Files.delete(result);
      reject(destination, patch);
      require(!Files.exists(result), "deleted output was recreated");

      destination = new PatchDestination(result);
      Files.writeString(result, "created later");
      reject(destination, patch);
      require(Files.readString(result).equals("created later"), "new output overwritten");

      destination = new PatchDestination(result);
      destination.prepare(MONITOR);
      NullProgressMonitor canceled =
          new NullProgressMonitor() {
            int checks;

            public boolean isCanceled() {
              return ++checks >= 3;
            }
          };
      try {
        destination.publish(patch, canceled);
        throw new AssertionError("published a partial patch after cancellation");
      } catch (InterruptedException expected) {
        require(Files.readString(result).equals("created later"), "canceled output changed");
      }

      Files.write(patch, new byte[0]);
      destination.publish(patch, MONITOR);
      require(Files.readString(result).equals("created later"), "lost output on an empty diff");
      Files.write(patch, bytes);
      destination.publish(patch, MONITOR);
      require(Arrays.equals(Files.readAllBytes(result), bytes), "replacement truncated");
      try (var files = Files.list(dir)) {
        require(files.count() == 2, "staging file left behind");
      }
      System.out.println("PASS: patch destination");
    } finally {
      Files.deleteIfExists(patch);
      Files.deleteIfExists(result);
      Files.deleteIfExists(dir);
    }
  }

  private static void reject(PatchDestination destination, Path patch)
      throws Exception {
    try {
      destination.publish(patch, MONITOR);
    } catch (IOException expected) {
      return;
    }
    throw new AssertionError("output changed while generating the patch");
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
