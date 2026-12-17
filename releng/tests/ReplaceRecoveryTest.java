/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.List;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Never restore over an unrelated, updated, or concurrently edited working copy. */
public final class ReplaceRecoveryTest {
  public static void main(String[] args) throws Exception {
    checkContentIdentity();
    ISVNStatus modified = status(SVNStatusKind.MODIFIED, "");
    ISVNStatus clean = status(SVNStatusKind.NORMAL, "");
    if (!ReplaceRecovery.unchangedBase(modified, clean)) throw new AssertionError("same base");
    if (ReplaceRecovery.unchangedBase(clean, clean)
        || ReplaceRecovery.unchangedBase(modified, modified)
        || ReplaceRecovery.unchangedBase(null, clean)
        || ReplaceRecovery.unchangedBase(modified, null)) throw new AssertionError("status");

    for (String change :
        List.of(
            "tree", "copied", "switched", "external", "prop", "unknown-url", "unknown-revision",
            "other-url", "other-revision")) {
      if (ReplaceRecovery.unchangedBase(modified, status(SVNStatusKind.NORMAL, change))
          || ReplaceRecovery.unchangedBase(status(SVNStatusKind.MODIFIED, change), clean))
        throw new AssertionError(change);
    }
    System.out.println("Replacement recovery checks passed.");
  }

  private static void checkContentIdentity() throws Exception {
    var path = Files.createTempFile("replacement-", ".bin");
    try {
      byte[] bytes = new byte[64 * 1024 + 1];
      Files.write(path, bytes);
      var time = Files.getLastModifiedTime(path);
      byte[] saved = ReplaceRecovery.fingerprint(path, null);
      if (!MessageDigest.isEqual(saved, ReplaceRecovery.fingerprint(path, new NullProgressMonitor())))
        throw new AssertionError("unchanged content");
      bytes[bytes.length - 1] = 1;
      Files.write(path, bytes);
      Files.setLastModifiedTime(path, time);
      if (MessageDigest.isEqual(saved, ReplaceRecovery.fingerprint(path, null)))
        throw new AssertionError("same length and timestamp, different last byte");
      var canceled = new NullProgressMonitor();
      canceled.setCanceled(true);
      if (ReplaceRecovery.fingerprint(path, canceled) != null)
        throw new AssertionError("incomplete comparison accepted");
    } finally {
      Files.deleteIfExists(path);
    }
  }

  private static ISVNStatus status(SVNStatusKind text, String change) {
    return (ISVNStatus)
        Proxy.newProxyInstance(
            ISVNStatus.class.getClassLoader(),
            new Class<?>[] {ISVNStatus.class},
            (self, method, args) ->
                switch (method.getName()) {
                  case "getTextStatus" -> text;
                  case "getPropStatus" ->
                      change.equals("prop") ? SVNStatusKind.MODIFIED : SVNStatusKind.NONE;
                  case "hasTreeConflict" -> change.equals("tree");
                  case "isCopied" -> change.equals("copied");
                  case "isSwitched" -> change.equals("switched");
                  case "isFileExternal" -> change.equals("external");
                  case "getUrlString" ->
                      switch (change) {
                        case "unknown-url" -> null;
                        case "other-url" -> "https://example.invalid/other";
                        default -> "https://example.invalid/project";
                      };
                  case "getRevision" ->
                      change.equals("unknown-revision")
                          ? null
                          : new SVNRevision.Number(change.equals("other-revision") ? 12 : 11);
                  default -> throw new AssertionError(method);
                });
  }
}
