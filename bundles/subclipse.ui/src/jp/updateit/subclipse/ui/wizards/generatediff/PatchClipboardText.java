/* SPDX-License-Identifier: EPL-1.0 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

/** JavaHL writes UTF-8 headers, but copies source bytes into the text hunks. */
final class PatchClipboardText {
  private static final Pattern HUNK = Pattern.compile("^@@ -[0-9]+(?:,([0-9]+))? \\+[0-9]+(?:,([0-9]+))? @@");
  private static final byte[] ASCII = " @@+-0123456789\r\n".getBytes(StandardCharsets.US_ASCII);

  private PatchClipboardText() {}

  static String decode(byte[] patch, Charset source) throws IOException {
    CharsetDecoder utf8 = StandardCharsets.UTF_8.newDecoder();
    if (StandardCharsets.UTF_8.equals(source)) return decode(utf8, patch, 0, patch.length);

    // A stateful or multibyte source may not be decodable one patch line at a time.
    if (source.newEncoder().maxBytesPerChar() > 1
        || !Arrays.equals(ASCII, new String(ASCII, StandardCharsets.US_ASCII).getBytes(source))) {
      throw new IOException("Unsupported clipboard patch charset: " + source.name());
    }
    CharsetDecoder content = source.newDecoder();
    StringBuilder text = new StringBuilder(patch.length);
    int before = 0;
    int after = 0;
    for (int start = 0; start < patch.length; ) {
      int end = start;
      while (end < patch.length && patch[end++] != '\n') {}
      int size = end - start;
      if (before > 0 || after > 0) {
        switch (patch[start]) {
          case ' ' -> { before--; after--; }
          case '-' -> before--;
          case '+' -> after--;
          case '\\' -> { // SVN's "no newline at end of file" marker is metadata.
            text.append(decode(utf8, patch, start, size));
            start = end;
            continue;
          }
          default -> throw new IOException("Invalid unified patch hunk");
        }
        if (before < 0 || after < 0) throw new IOException("Invalid unified patch hunk size");
        text.append(decode(content, patch, start, size));
      } else if (size >= 3 && patch[start] == '@' && patch[start + 1] == '@'
          && patch[start + 2] == ' ') {
        // The count prefix is ASCII. Optional function context is source text.
        var matcher = HUNK.matcher(new String(patch, start, size, StandardCharsets.ISO_8859_1));
        if (!matcher.find()) throw new IOException("Invalid unified patch hunk header");
        before = count(matcher.group(1));
        after = count(matcher.group(2));
        text.append(decode(content, patch, start, size));
      } else {
        text.append(decode(utf8, patch, start, size));
      }
      start = end;
    }
    if (before != 0 || after != 0) throw new IOException("Incomplete unified patch hunk");
    return text.toString();
  }

  private static int count(String value) throws IOException {
    try {
      return value == null ? 1 : Integer.parseInt(value);
    } catch (NumberFormatException invalid) {
      throw new IOException("Invalid unified patch hunk size", invalid);
    }
  }

  private static String decode(CharsetDecoder decoder, byte[] bytes, int offset, int length)
      throws IOException {
    return decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString();
  }
}
