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
      case "partial" -> {
        // A second client can change svn:ignore after the first local SVN operation.
        // Inject at that exact boundary, not using timing or a broad recursive rollback.
        var plan = KeepLocalFolder.prepare(dir, () -> new org.apache.subversion.javahl.SVNClient() {
          @Override public void propertySetLocal(java.util.Set<String> paths, String name, byte[] value,
              org.apache.subversion.javahl.types.Depth depth, java.util.Collection<String> changelists, boolean force)
              throws org.apache.subversion.javahl.ClientException {
            super.propertySetLocal(paths, name, value, depth, changelists, force);
            super.propertySetLocal(java.util.Set.of(dir.getParent().toString()), "svn:ignore",
                "another editor\n".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                org.apache.subversion.javahl.types.Depth.empty, null, false);
          }
        });
        try {
          plan.stage();
        } catch (IOException expected) {
          if (!expected.getMessage().contains("Staging did not finish")) throw expected;
          return;
        }
        throw new AssertionError("Partial operation reported success");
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
