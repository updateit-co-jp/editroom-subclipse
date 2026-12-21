/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.editor;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Arrays;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.ui.SVNUIPlugin;

/** Run with the compiled UI/Core bundles, Eclipse platform and a writable java.io.tmpdir. */
public final class RemoteEditorFileTest {
  public static void main(String[] args) throws Exception {
    new SVNUIPlugin();
    byte[] data = new byte[105_123];
    for (int i = 0; i < data.length; i++) data[i] = (byte) (7 * i);
    for (String failure : new String[] {"read", "close", "missing"}) {
      int[] calls = {0};
      IStorage source =
          (IStorage)
              Proxy.newProxyInstance(
                  IStorage.class.getClassLoader(),
                  new Class<?>[] {IStorage.class},
                  (proxy, method, params) -> {
                    if (!method.getName().equals("getContents")) throw new AssertionError(method);
                    if (++calls[0] > 1) return new ByteArrayInputStream(data);
                    if ("missing".equals(failure)) return null;
                    return new InputStream() {
                      int cursor;

                      public int read() throws IOException {
                        if ("read".equals(failure) && cursor == 40_000) throw new IOException("read");
                        return cursor < data.length ? data[cursor++] & 255 : -1;
                      }

                      public void close() throws IOException {
                        if ("close".equals(failure)) throw new IOException("close");
                      }
                    };
                  });
      ISVNRemoteFile file =
          (ISVNRemoteFile)
              Proxy.newProxyInstance(
                  ISVNRemoteFile.class.getClassLoader(),
                  new Class<?>[] {ISVNRemoteFile.class},
                  (proxy, method, params) ->
                      switch (method.getName()) {
                        case "getName" -> "revision.bin";
                        case "getStorage" -> source;
                        default -> throw new AssertionError(method);
                      });
      RemoteFileEditorInput input = new RemoteFileEditorInput(file, new NullProgressMonitor());
      try {
        input.writeToTempFile();
        throw new AssertionError("failure was not propagated: " + failure);
      } catch (IOException expected) {
        // The failed attempt must not count as a successful cache fill.
      }
      File complete = input.writeToTempFile();
      if (!complete.getName().endsWith(".bin")
          || !Arrays.equals(data, Files.readAllBytes(complete.toPath()))
          || !complete.equals(input.writeToTempFile())
          || calls[0] != 2) throw new AssertionError("bad retry or cache hit: " + failure);
      Files.delete(complete.toPath());
      File regenerated = input.writeToTempFile();
      if (calls[0] != 3 || !Arrays.equals(data, Files.readAllBytes(regenerated.toPath()))) {
        throw new AssertionError("missing temporary file was reused: " + failure);
      }
      Files.delete(regenerated.toPath());
    }
    System.out.println("Remote editor file retry/cache checks passed.");
  }
}
