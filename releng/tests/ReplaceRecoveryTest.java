/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.lang.reflect.Proxy;
import java.util.List;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Never restore over an unrelated, updated, or concurrently edited working copy. */
public final class ReplaceRecoveryTest {
  public static void main(String[] args) {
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
