/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.graph.dialogs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;

/** Compile with GraphImageFile.java; no SWT display required. */
public class GraphImageFileTest {
  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("subclipse-graph-test-");
    Path target = dir.resolve("graph.png");
    try {
      GraphImageFile first = new GraphImageFile(target);
      if (first.exists()) throw new AssertionError("Unexpected existing target");
      expectFailure(first, out -> {});
      if (Files.exists(target)) throw new AssertionError("Empty image published");
      first.save(out -> out.write(42));

      GraphImageFile replacement = new GraphImageFile(target);
      if (!replacement.exists()) throw new AssertionError("Missing overwrite prompt");
      expectFailure(
          replacement,
          out -> {
            out.write(new byte[] {1, 2, 3});
            throw new IOException("Failed after partial output");
          });
      expectFailure(replacement, out -> {});
      try {
        replacement.save(
            out -> {
              out.write(99);
              throw new IllegalArgumentException("Encoder stopped");
            });
        throw new AssertionError("Encoder failure lost");
      } catch (IllegalArgumentException expected) {
        // The dialog receives the encoder error.
      }
      if (Files.size(target) != 1 || Files.readAllBytes(target)[0] != 42) {
        throw new AssertionError("Failed export changed the original");
      }
      Files.writeString(target, "changed while confirming");
      expectFailure(replacement, out -> out.write(3));
      if (!Files.readString(target).equals("changed while confirming")) {
        throw new AssertionError("Changed output replaced");
      }
      Files.delete(target);
      GraphImageFile unconfirmed = new GraphImageFile(target);
      Files.writeString(target, "new file");
      expectFailure(unconfirmed, out -> out.write(4));
      if (!Files.readString(target).equals("new file")) throw new AssertionError("New file replaced");

      boolean posix = Files.getFileAttributeView(target, PosixFileAttributeView.class) != null;
      var permissions = posix ? Files.getPosixFilePermissions(target) : null;
      new GraphImageFile(target).save(out -> out.write(84));
      if (Files.size(target) != 1 || Files.readAllBytes(target)[0] != 84) {
        throw new AssertionError("Retry did not publish the image");
      }
      if (posix && !permissions.equals(Files.getPosixFilePermissions(target))) {
        throw new AssertionError("Changed permissions");
      }
    } finally {
      Files.deleteIfExists(target);
      Files.delete(dir); // Fails if any temporary file was left behind.
    }
  }

  private static void expectFailure(GraphImageFile file, GraphImageFile.Encoder encoder) {
    try {
      file.save(encoder);
      throw new AssertionError("Unexpected success");
    } catch (IOException expected) {
      // The user must be able to retry without losing the original file.
    }
  }
}
