// SPDX-License-Identifier: EPL-1.0
package org.tigris.subversion.subclipse.core.status;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;

/**
 * Standalone after ./mvnw clean verify, with subclipse.core/target/classes, the Eclipse
 * Platform plug-ins and svnapi.core/lib/* on the class path. No native client is available:
 * attempting to request one for an unavailable local path must fail the test.
 */
public final class StaleRefreshTest {
  private static IResource resource(Class<?> type, IProject parent, boolean accessible) {
    return (IResource)
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getProject":
                  return type == IProject.class ? proxy : parent;
                case "getParent":
                  return parent;
                case "isAccessible":
                  return accessible;
                case "getLocation":
                  return null;
                case "getType":
                  return type == IProject.class ? IResource.PROJECT : IResource.FILE;
                default:
                  throw new AssertionError("Unexpected resource access: " + method);
              }
            });
  }

  public static void main(String[] args) throws Exception {
    IProject removed = (IProject) resource(IProject.class, null, false);
    IProject open = (IProject) resource(IProject.class, null, true);
    IResource stale = resource(IFile.class, removed, false);
    IResource missingChild = resource(IFile.class, open, false);
    if (StatusCacheManager.hasAccessibleProject(removed)
        || StatusCacheManager.hasAccessibleProject(stale)
        || !StatusCacheManager.hasAccessibleProject(missingChild)
        || !StatusCacheManager.hasAccessibleProject(resource(IWorkspaceRoot.class, null, true))) {
      throw new AssertionError("Project availability is independent of child existence");
    }
    for (IResource item : new IResource[] {removed, open, stale, missingChild}) {
      if (new RecursiveStatusUpdateStrategy(null).statusesToUpdate(item) != null
          || new NonRecursiveStatusUpdateStrategy(null).statusesToUpdate(item) != null) {
        throw new AssertionError("Missing location is not an empty working copy");
      }
    }
    System.out.println("Stale refresh: 4 project checks and 8 no-location checks passed");
  }
}
