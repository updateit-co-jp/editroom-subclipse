/* SPDX-License-Identifier: EPL-1.0 */
package org.tigris.subversion.subclipse.ui.compare;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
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
    System.out.println("Revision content checks passed (8).");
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
