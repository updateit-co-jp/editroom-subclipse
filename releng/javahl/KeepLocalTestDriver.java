/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package org.tigris.subversion.clientadapter.javahl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Isolated command line for the synthetic-WC regression; never shipped in an Eclipse bundle. */
public final class KeepLocalTestDriver {
  public static void main(String[] args) throws Exception {
    Path dir = Path.of(args[1]);
    switch (args[0]) {
      case "stage" -> KeepLocalFolder.prepare(dir).stage();
      case "reject" -> {
        try {
          KeepLocalFolder.prepare(dir);
        } catch (IOException expected) {
          System.out.println("Rejected: " + expected.getMessage());
          return;
        }
        throw new AssertionError("Allowed unsafe folder: " + dir);
      }
      case "changed-after-confirm" -> {
        var plan = KeepLocalFolder.prepare(dir);
        Files.writeString(dir.resolve("generated.txt"), "changed after preflight\n");
        try {
          plan.stage();
        } catch (IOException expected) {
          System.out.println("Revalidated: " + expected.getMessage());
          return;
        }
        throw new AssertionError("Did not revalidate after consent");
      }
      default -> throw new AssertionError("Unknown fixture operation");
    }
  }
}
