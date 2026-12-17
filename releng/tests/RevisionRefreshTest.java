/* SPDX-License-Identifier: EPL-1.0 */
package org.tigris.subversion.subclipse.ui.actions;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

/** Run against the compiled UI bundle and Eclipse platform; no workspace is required. */
public final class RevisionRefreshTest {
  public static void main(String[] args) {
    check(IFile.class, false, true);
    check(IFile.class, true, false);
    check(IFolder.class, false, false);
    check(IProject.class, false, false);
    System.out.println("Revision refresh checks passed (4).");
  }

  private static void check(Class<? extends IResource> type, boolean synced, boolean expected) {
    IResource resource =
        (IResource)
            Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> {
                  if (type == IFile.class
                      && "isSynchronized".equals(method.getName())
                      && Integer.valueOf(IResource.DEPTH_ZERO).equals(args[0])) {
                    return synced;
                  }
                  throw new AssertionError("unexpected call on " + type + ": " + method);
                });
    if (CompareWithRevisionAction.needsRefresh(resource) != expected) {
      throw new AssertionError(type + " synced=" + synced);
    }
  }
}
