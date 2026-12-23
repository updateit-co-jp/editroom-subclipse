/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.resources.RemoteFile;
import jp.updateit.subclipse.ui.annotations.RemoteAnnotationStorage;
import org.tigris.subversion.clientadapter.WorkingCopyBlame;
import org.tigris.subversion.svnclientadapter.ISVNAnnotations;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Exercise the bundled JNI, historical MIME properties, editor display stream and line metadata. */
public final class AnnotationEncodingSmoke {
  static void run(Path root, ISVNClientAdapter client) throws Exception {
    Path repo = root.resolve("annotation encoding repo");
    client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    SVNUrl url = new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
    Path seed = Files.createDirectory(root.resolve("annotation seed"));
    Files.writeString(seed.resolve("fixture.txt"), "日本語 UTF-8\nfixed\n");
    client.doImport(seed.toFile(), url, "UTF-8", true);
    Path wc = root.resolve("annotation wc");
    client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);
    File file = wc.resolve("fixture.txt").toFile();
    var sjis = Charset.forName("windows-31j");
    Files.writeString(file.toPath(), "日本語 CP932\nfixed\n", sjis);
    client.propertySet(file, "svn:mime-type", "text/plain; charset=windows-31j", false);
    client.commit(new File[] {file}, "windows-31j", false);
    Files.writeString(file.toPath(), "café été\nfixed\n", StandardCharsets.ISO_8859_1);
    client.propertySet(file, "svn:mime-type", "text/plain; charset=ISO-8859-1", false);
    client.commit(new File[] {file}, "Latin-1", false);
    SVNUrl fixture = url.appendPath("fixture.txt");
    verify(client.annotate(fixture, rev(1), rev(1), rev(3), false, false), "日本語 UTF-8", 1);
    verify(client.annotate(fixture, rev(1), rev(2), rev(3), false, false), "日本語 CP932", 2);
    verify(client.annotate(fixture, rev(1), SVNRevision.HEAD, rev(3), false, false), "café été", 3);
    // Exercise the actual remote resource entry point used by GetAnnotationsCommand.
    ISVNRepositoryLocation location = (ISVNRepositoryLocation) Proxy.newProxyInstance(
        ISVNRepositoryLocation.class.getClassLoader(), new Class<?>[] {ISVNRepositoryLocation.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "getSVNClient" -> client;
          case "returnSVNClient" -> null;
          default -> throw new AssertionError(method);
        });
    var remote = new RemoteFile(location, fixture, rev(3));
    verify(remote.getAnnotations(rev(1), rev(2), false, false), "日本語 CP932", 2);

    // The current working-copy charset must not override the repository encoding at r2.
    var support = (WorkingCopyBlame) client;
    verify(support.annotateWithCharset(file, rev(1), rev(2), rev(3), false, false, "UTF-8"),
        "日本語 CP932", 2);
    client.propertyDel(file, "svn:mime-type", false);
    Files.writeString(file.toPath(), "表と文字 keep_ASCII\nfixed\n", sjis);
    client.commit(new File[] {file}, "unlabelled local fallback", false);
    verify(support.annotateWithCharset(file, rev(1), rev(4), rev(4), false, false, "windows-31j"),
        "表と文字 keep_ASCII", 4);
    // A URL can point to an old unlabelled revision with no editable encoding. Keep its metadata
    // and readable ASCII; do not reject the entire history because one byte is not UTF-8.
    String readable = new String("表と文字 keep_ASCII".getBytes(sjis), StandardCharsets.UTF_8);
    if (readable.indexOf('\ufffd') < 0 || !readable.endsWith("keep_ASCII")) throw new AssertionError();
    verify(new RemoteFile(location, fixture, rev(4)).getAnnotations(rev(1), rev(4), false, false),
        readable, 4);
    requireInvalidUtf8(() -> support.annotateWithCharset(
        file, rev(1), rev(4), rev(4), false, false, "UTF-8"));
    verify(client.annotate(fixture, rev(1), rev(2), rev(3), false, true), "日本語 CP932", 2);
    // Uncommitted lines have no revision and are omitted without shifting the committed lines.
    Files.writeString(file.toPath(), "未コミット\n表と文字 keep_ASCII\nfixed\n", sjis);
    verify(support.annotateWithCharset(file, rev(1), SVNRevision.WORKING, rev(4), false, false,
        "windows-31j"), "表と文字 keep_ASCII", 4);
    client.revert(file, false);
    File copied = wc.resolve("copied.txt").toFile();
    client.copy(file, copied);
    verify(support.annotateWithCharset(copied, rev(1), rev(4), rev(4), false, false, "windows-31j"),
        "表と文字 keep_ASCII", 4);

    File future = wc.resolve("future.txt").toFile();
    Files.writeString(future.toPath(), "created after selected r2\n");
    client.addFile(future);
    client.commit(new File[] {future}, "create new path", false);
    try {
      client.annotate(url.appendPath("future.txt"), rev(1), rev(2), rev(5), false, false);
      throw new AssertionError("showed a different revision in place of explicit r2");
    } catch (SVNClientException expected) {
      // The path did not exist in r2.
    }
    client.propertySet(file, "svn:mime-type", "text/plain; charset=UTF-8", false);
    client.commit(new File[] {file}, "explicit charset disagrees with bytes", false);
    requireInvalidUtf8(() -> client.annotate(fixture, rev(1), rev(6), rev(6), false, false));
    // Changing the property at r6 must not affect how the unlabelled historical r4 is displayed.
    verify(client.annotate(fixture, rev(1), rev(4), rev(6), false, false), readable, 4);
    System.out.println("PASS JavaHL historical UTF-8/CP932/Latin-1 annotations");
  }

  private static void requireInvalidUtf8(java.util.concurrent.Callable<ISVNAnnotations> action)
      throws Exception {
    try {
      action.call();
      throw new AssertionError("accepted malformed bytes with an explicit UTF-8 charset");
    } catch (SVNClientException expected) {
      if (!expected.getMessage().contains("not valid UTF-8")) throw expected;
    }
  }

  private static SVNRevision rev(long n) { return new SVNRevision.Number(n); }

  private static void verify(ISVNAnnotations lines, String first, int revision) throws Exception {
    if (lines.numberOfLines() != 2 || !first.equals(lines.getLine(0))
        || !"fixed".equals(lines.getLine(1)) || lines.getRevision(0) != revision
        || lines.getRevision(1) != 1 || lines.getChanged(0) == null || lines.getAuthor(0) == null) {
      throw new AssertionError("Unexpected blame at r" + revision + ": " + lines.getLine(0));
    }
    try (var input = RemoteAnnotationStorage.utf8Contents(lines)) {
      String actual = new String(input.readAllBytes(), StandardCharsets.UTF_8);
      if (!actual.equals(first + "\nfixed\n")) throw new AssertionError("editor bytes: " + actual);
    }
  }
}
