/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.graph.dialogs;

import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.Objects;

/** Never let a failed image encoder truncate the file shown in the overwrite prompt. */
final class GraphImageFile {
  interface Encoder {
    void write(OutputStream stream) throws IOException;
  }

  private record Stamp(Object key, long size, FileTime modified) {}

  private final Path path;
  private final Stamp original;

  GraphImageFile(Path path) throws IOException {
    this.path = path.toAbsolutePath();
    original = stamp();
  }

  boolean exists() {
    return original != null;
  }

  private Stamp stamp() throws IOException {
    try {
      BasicFileAttributes attrs =
          Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (!attrs.isRegularFile() || !Files.isWritable(path)) {
        throw new AccessDeniedException(path.toString());
      }
      return new Stamp(attrs.fileKey(), attrs.size(), attrs.lastModifiedTime());
    } catch (NoSuchFileException absent) {
      return null;
    }
  }

  void save(Encoder encoder) throws IOException {
    Path staged = Files.createTempFile(path.getParent(), ".subclipse-graph-", ".tmp");
    try {
      try (var out = new BufferedOutputStream(Files.newOutputStream(staged))) {
        encoder.write(out);
      }
      if (Files.size(staged) == 0) throw new EOFException();
      if (!exists()) {
        // No overwrite was confirmed, including for a file created during rendering.
        Files.move(staged, path);
      } else {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
          Files.setPosixFilePermissions(staged, Files.getPosixFilePermissions(path));
        }
        if (!Objects.equals(original, stamp())) throw new FileAlreadyExistsException(path.toString());
        // Fail rather than delete the old image where atomic replacement is unavailable.
        Files.move(staged, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException | RuntimeException | Error failure) {
      try {
        Files.deleteIfExists(staged);
      } catch (IOException cleanup) {
        failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }
}
