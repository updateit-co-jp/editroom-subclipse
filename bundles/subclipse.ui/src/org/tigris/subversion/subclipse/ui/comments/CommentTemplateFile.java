/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.comments;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.tigris.subversion.subclipse.ui.internal.XMLWriter;

final class CommentTemplateFile {
  private CommentTemplateFile() {}

  static void save(Path file, String[] templates) throws IOException {
    Path staged = Files.createTempFile(file.getParent(), "commentTemplates", ".tmp");
    try {
      write(Files.newOutputStream(staged), templates);
      // A failed replacement must not remove the user's last good templates.
      Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException | RuntimeException failure) {
      try {
        Files.deleteIfExists(staged);
      } catch (IOException cleanup) {
        failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }

  static void write(OutputStream stream, String[] templates) throws IOException {
    XMLWriter writer = new XMLWriter(new BufferedOutputStream(stream));
    try (writer) {
      writer.startTag(CommentsManager.ELEMENT_COMMENT_TEMPLATES, null, false);
      for (String template : templates)
        writer.printSimpleTag(CommentsManager.ELEMENT_COMMIT_COMMENT, template);
      writer.endTag(CommentsManager.ELEMENT_COMMENT_TEMPLATES);
    }
    // XMLWriter extends PrintWriter, which records write and close failures instead of throwing.
    if (writer.checkError()) throw new IOException("Could not write comment templates");
  }
}
