/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.comments;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.xml.parsers.SAXParserFactory;

/** Uses a newly created test directory only. Does not start the workbench. */
public class CommentTemplateFileTest {
  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("template-test-");
    Path path = dir.resolve("templates.xml");
    String[] initial = {"old"};
    String[] updated = {"A & B <C>", "複数行\nテンプレート", "'quotation' \"mark\""};
    try {
      CommentTemplateFile.save(path, initial);
      read(path, initial);
      CommentTemplateFile.save(path, updated);
      read(path, updated);
      CommentTemplateFile.save(path, new String[0]);
      read(path, new String[0]);
      Files.delete(path);

      // A non-empty directory cannot be replaced with an XML file.
      Files.createDirectory(path);
      Path existing = Files.writeString(path.resolve("marker"), "keep");
      try {
        CommentTemplateFile.save(path, updated);
        throw new AssertionError("Destination was not a regular file");
      } catch (IOException expected) {
        if (!Files.readString(existing).equals("keep")) throw new AssertionError();
        try (var entries = Files.list(dir)) {
          if (entries.count() != 1) throw new AssertionError("Temporary file not removed");
        }
      } finally {
        Files.delete(existing);
      }

      for (boolean failOnClose : new boolean[] {false, true}) {
        OutputStream failure =
            new OutputStream() {
              public void write(int value) throws IOException {
                if (!failOnClose) throw new IOException("write");
              }

              public void close() throws IOException {
                if (failOnClose) throw new IOException("close");
              }
            };
        try {
          CommentTemplateFile.write(failure, updated);
          throw new AssertionError("Failed stream was accepted");
        } catch (IOException expected) {
          // XMLWriter normally does not propagate these failures.
        }
      }
    } finally {
      Files.deleteIfExists(path);
      Files.deleteIfExists(dir);
    }
  }

  private static void read(Path path, String[] expected) throws Exception {
    CommentsManager.commentTemplates = null;
    SAXParserFactory.newInstance()
        .newSAXParser()
        .parse(path.toFile(), new CommentTemplatesContentHandler());
    if (!Arrays.equals(CommentsManager.commentTemplates, expected))
      throw new AssertionError(Arrays.toString(CommentsManager.commentTemplates));
  }
}
