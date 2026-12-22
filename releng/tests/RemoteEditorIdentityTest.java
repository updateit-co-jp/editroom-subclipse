/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */

package jp.updateit.subclipse.ui.editor;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.ui.annotations.RemoteAnnotationEditorInput;

/** Run with the compiled UI/Core bundles and Eclipse platform. */
public final class RemoteEditorIdentityTest {
  public static void main(String[] args) {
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
    System.out.println("Remote editor identity checks passed.");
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
