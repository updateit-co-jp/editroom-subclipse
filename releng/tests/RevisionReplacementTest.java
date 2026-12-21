/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.compare;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceRuleFactory;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;

/** Run with the compiled UI/Core bundles and Eclipse platform. No network or workspace needed. */
public final class RevisionReplacementTest {
  public static void main(String[] args) throws Exception {
    for (int length : new int[] {0, 1, 16_384, 16_385, 65_537}) {
      byte[] expected = new byte[length];
      for (int i = 0; i < length; i++) expected[i] = (byte) i;
      byte[] actual =
          RevisionReplacement.read(new ByteArrayInputStream(expected), new NullProgressMonitor());
      if (!Arrays.equals(expected, actual)) throw new AssertionError("length " + length);
    }
    expectFailure(
        new InputStream() {
          private int count;

          public int read() throws IOException {
            if (count++ == 0) return 42;
            throw new IOException("read interrupted");
          }
        });
    expectFailure(
        new ByteArrayInputStream(new byte[] {42}) {
          public void close() throws IOException {
            throw new IOException("could not finish reading");
          }
        });
    NullProgressMonitor monitor = new NullProgressMonitor();
    ByteArrayInputStream canceled =
        new ByteArrayInputStream(new byte[] {42}) {
          public int read(byte[] bytes, int offset, int length) {
            monitor.setCanceled(true);
            return super.read(bytes, offset, length);
          }
        };
    try {
      RevisionReplacement.read(canceled, monitor);
      throw new AssertionError("canceled read succeeded");
    } catch (OperationCanceledException expected) {
      // No partial bytes may be returned to the caller.
    }
    expectRule(IResource.NULL_STAMP, "createRule");
    expectRule(123L, "modifyRule");
    expectLocalChange();
    System.out.println("Revision content, write rule and local edit checks passed (13).");
  }

  private static void expectLocalChange() throws Exception {
    byte[] local = new byte[16_385];
    IFile file =
        (IFile)
            Proxy.newProxyInstance(
                IFile.class.getClassLoader(),
                new Class<?>[] {IFile.class},
                (p, method, args) ->
                    switch (method.getName()) {
                      case "exists" -> true;
                      case "getContents" -> new ByteArrayInputStream(local);
                      default -> throw new AssertionError(method);
                    });
    NullProgressMonitor monitor = new NullProgressMonitor();
    byte[] original = RevisionReplacement.fingerprint(file, monitor);
    if (!Arrays.equals(original, RevisionReplacement.fingerprint(file, monitor))) {
      throw new AssertionError("unchanged file rejected");
    }
    local[16_384] = 1;
    if (Arrays.equals(original, RevisionReplacement.fingerprint(file, monitor))) {
      throw new AssertionError("same-length edit missed");
    }
    monitor.setCanceled(true);
    try {
      RevisionReplacement.fingerprint(file, monitor);
      throw new AssertionError("canceled local read succeeded");
    } catch (OperationCanceledException expected) {
      // The caller must not overwrite a file after cancellation.
    }
  }

  private static void expectRule(long stamp, String expected) {
    IFile file =
        (IFile)
            Proxy.newProxyInstance(
                IFile.class.getClassLoader(),
                new Class<?>[] {IFile.class},
                (p, method, args) -> {
                  throw new AssertionError(method);
                });
    IResourceRuleFactory rules =
        (IResourceRuleFactory)
            Proxy.newProxyInstance(
                IResourceRuleFactory.class.getClassLoader(),
                new Class<?>[] {IResourceRuleFactory.class},
                (p, method, args) -> {
                  if (!expected.equals(method.getName()) || args[0] != file) {
                    throw new AssertionError(method);
                  }
                  return file;
                });
    if (RevisionReplacement.writeRule(rules, file, stamp) != file) {
      throw new AssertionError("Wrong scheduling rule");
    }
  }

  private static void expectFailure(InputStream input) {
    try {
      RevisionReplacement.read(input, new NullProgressMonitor());
      throw new AssertionError("failed read was accepted");
    } catch (IOException expected) {
      // Expected: a failed read must not be mistaken for a valid empty file.
    }
  }
}
