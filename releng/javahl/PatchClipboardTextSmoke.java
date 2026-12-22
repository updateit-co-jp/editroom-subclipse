/* SPDX-License-Identifier: EPL-1.0 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

public final class PatchClipboardTextSmoke {
  private static final Charset CP1252 = Charset.forName("windows-1252");

  public static void main(String[] args) throws Exception {
    var patch = new ByteArrayOutputStream();
    String header = "Index: café.txt\r\n--- café.txt\r\n+++ café.txt\r\n@@ -1,2 +1,2 @@\r\n";
    String body = " déjà\r\n-alt ö\r\n+neu ü\r\n\\ No newline at end of file\r\n";
    String property = "Property changes on: café.txt\r\nAdded: key\r\n## -0,0 +1 ##\r\n+日本語\r\n";
    patch.write(header.getBytes(StandardCharsets.UTF_8));
    patch.write(body.getBytes(CP1252));
    patch.write(property.getBytes(StandardCharsets.UTF_8));
    check(PatchClipboardText.decode(patch.toByteArray(), CP1252).equals(header + body + property));
    check(PatchClipboardText.decode("普通の差分\n".getBytes(StandardCharsets.UTF_8),
        StandardCharsets.UTF_8).equals("普通の差分\n"));
    reject(() -> PatchClipboardText.decode("@@ -1 +1 @@\n-a\n".getBytes(StandardCharsets.UTF_8), CP1252));
    reject(() -> PatchClipboardText.decode(new byte[] {(byte) 0xff}, StandardCharsets.UTF_8));
    reject(() -> PatchClipboardText.decode(patch.toByteArray(), StandardCharsets.UTF_16));
    // Plain ASCII survives any mix of ASCII-compatible encodings; anything else must be refused.
    byte[] ascii = "@@ -1 +1 @@\n-a=1\n+a=2\n".getBytes(StandardCharsets.US_ASCII);
    var mixed = Set.of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1);
    check(PatchClipboardText.decode(ascii, mixed).equals(new String(ascii, StandardCharsets.US_ASCII)));
    check(PatchClipboardText.decode(ascii, Set.of(Charset.forName("windows-31j")))
        .equals(new String(ascii, StandardCharsets.US_ASCII)));
    check(PatchClipboardText.decode(patch.toByteArray(), Set.of(CP1252)).equals(header + body + property));
    check(PatchClipboardText.decode("普通の差分\n".getBytes(StandardCharsets.UTF_8), Set.of())
        .equals("普通の差分\n"));
    reject(() -> PatchClipboardText.decode(patch.toByteArray(), mixed));
    reject(() -> PatchClipboardText.decode(ascii, Set.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16)));
    var jis = Charset.forName("ISO-2022-JP");
    reject(() -> PatchClipboardText.decode("@@ -1 +1 @@\n-a\n+日本\n".getBytes(jis), Set.of(jis)));
    if (args.length > 0) {
      byte[] nativePatch = Files.readAllBytes(Path.of(args[0]));
      String actual = PatchClipboardText.decode(nativePatch, CP1252);
      check(actual.contains("Index: café.txt") && actual.contains("-alt ö\n+neu ü"));
      check(!new String(nativePatch, StandardCharsets.UTF_8).contains("neu ü"));
      System.out.println("PASS real JavaHL patch: baseline loses CP1252; fixed decoder retains Unicode path and content");
    }
    System.out.println("PASS clipboard text: CP1252, Unicode metadata, CRLF, and error boundaries");
  }

  private static void check(boolean condition) {
    if (!condition) throw new AssertionError("patch clipboard result");
  }

  private static void reject(Test operation) throws Exception {
    try {
      operation.run();
      throw new AssertionError("uncertain data was accepted");
    } catch (IOException expected) {
      // A rejected conversion must leave the clipboard untouched.
    }
  }

  @FunctionalInterface private interface Test { void run() throws Exception; }
}
