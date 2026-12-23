/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */

package jp.updateit.subclipse.ui.editor;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.runtime.IProgressMonitor;
import jp.updateit.subclipse.core.resources.RemoteFile;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.ui.annotations.RemoteAnnotationEditorInput;

/** Run with the compiled UI/Core bundles and Eclipse platform. */
public final class RemoteEditorIdentityTest {
  public static void main(String[] args) throws Exception {
    ISVNRemoteFile file = file("a");
    var history = new RemoteFileEditorInput(file, new NullProgressMonitor());
    var same = new RemoteFileEditorInput(file, new NullProgressMonitor());
    var other = new RemoteFileEditorInput(file("b"), new NullProgressMonitor());
    var annotation = new RemoteAnnotationEditorInput(file, new ByteArrayInputStream(new byte[0]));
    var again = new RemoteAnnotationEditorInput(file, new ByteArrayInputStream(new byte[0]));

    require(history.equals(same) && history.hashCode() == same.hashCode(),
        "opening the same revision again must reuse its editor");
    require(!history.equals(other) && !history.equals(null), "different files must not be equal");
    require(!history.equals(annotation) && !annotation.equals(history),
        "history and annotation editors must not be mixed up");
    require(annotation.equals(annotation) && !annotation.equals(again),
        "annotations of one file can have different end revisions");
    var original = history("file.txt", 42, 41L);
    var reloaded = history("file.txt", 42, 41L);
    require(original.equals(reloaded) && reloaded.equals(original)
        && original.hashCode() == reloaded.hashCode(), "reloaded history must reuse its editor");
    require(!original.equals(history("file.txt", 43, 41L)), "different requested revision");
    require(!original.equals(history("file.txt", 42, 40L)), "different last change");
    require(!original.equals(history("other.txt", 42, 41L)), "different URL");
    var unknown = history("file.txt", 42, null);
    require(unknown.equals(history("file.txt", 42, null)) && !original.equals(unknown),
        "unknown last change must be null-safe");
    System.out.println("Remote editor identity checks passed.");
  }

  private static RemoteFileEditorInput history(String name, long revision, Long changed)
      throws Exception {
    // Only the download is stubbed; both resource and editor equality use the real implementation.
    var f = new RemoteFile(null, null, new SVNUrl("https://example.invalid/repo/" + name),
        new SVNRevision.Number(revision), changed == null ? null : new SVNRevision.Number(changed),
        null, null) {
      @Override public IStorage getStorage(IProgressMonitor monitor) { return null; }
    };
    return new RemoteFileEditorInput(f, new NullProgressMonitor());
  }

  private static ISVNRemoteFile file(String name) {
    return (ISVNRemoteFile)
        Proxy.newProxyInstance(
            ISVNRemoteFile.class.getClassLoader(),
            new Class<?>[] {ISVNRemoteFile.class},
            (proxy, method, params) ->
                switch (method.getName()) {
                  case "equals" -> proxy == params[0];
                  case "hashCode" -> name.hashCode();
                  case "getStorage" -> null;
                  default -> throw new AssertionError(method);
                });
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }
}
