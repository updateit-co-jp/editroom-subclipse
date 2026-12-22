// SPDX-License-Identifier: EPL-1.0
package jp.updateit.subclipse.core.status;

import java.lang.reflect.Proxy;
import java.util.List;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Status;
import jp.updateit.subclipse.core.SVNException;
import org.tigris.subversion.svnclientadapter.ISVNStatus;

/**
 * Standalone after ./mvnw clean verify, with subclipse.core/target/classes, the Eclipse
 * Platform plug-ins and svnapi.core/lib/* on the class path. No native client is available:
 * attempting to request one for an unavailable local path must fail the test.
 */
public final class StaleRefreshTest {
  private static IResource resource(Class<?> type, IProject parent, boolean accessible) {
    return resource(type, parent, accessible, false);
  }

  private static IResource resource(
      Class<?> type, IProject parent, boolean accessible, boolean phantom) {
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
                case "isPhantom":
                  return phantom;
                case "exists":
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

  private static void verifyQueryFailure(
      IResource resource, SVNException failure, boolean shouldSkip) throws SVNException {
    StatusUpdateStrategy strategy =
        new StatusUpdateStrategy(null) {
          @Override
          ISVNStatus[] statusesToUpdate(IResource item) throws SVNException {
            throw failure;
          }
        };
    try {
      if (StatusCacheManager.queryStatuses(resource, strategy) != null || !shouldSkip) {
        throw new AssertionError("Only a stale project may skip an unsuccessful query");
      }
    } catch (SVNException actual) {
      if (shouldSkip || actual != failure) throw actual;
    }
  }

  private static IResource at(String path, boolean exists) {
    return (IResource)
        Proxy.newProxyInstance(
            IFolder.class.getClassLoader(),
            new Class<?>[] {IFolder.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "getFullPath":
                  return new Path(path);
                case "getParent":
                  return at(path.substring(0, path.lastIndexOf('/')), exists);
                case "exists":
                  return exists;
                case "hashCode":
                  return path.hashCode();
                case "equals":
                  return args[0] instanceof IResource other
                      && other.getFullPath().toString().equals(path);
                default:
                  throw new AssertionError("Unexpected resource access: " + method);
              }
            });
  }

  private static void verifyOutdated(
      boolean recursive, IResource pending, boolean outdated, IResource... reported) {
    if (StatusCacheManager.outdatedPending(
                at("/p/d", true), recursive, List.of(pending), List.of(reported))
            .isEmpty()
        == outdated) {
      throw new AssertionError("Wrong scope for " + pending.getFullPath() + ", " + recursive);
    }
  }

  private static void verifyPending() {
    IResource child = at("/p/d/f", false);
    IResource deep = at("/p/d/s/f", false);
    verifyOutdated(false, child, true);
    verifyOutdated(true, child, true);
    verifyOutdated(false, child, false, child);
    verifyOutdated(true, deep, true, at("/p/d/s", true));
    verifyOutdated(false, deep, false, at("/p/d/s", false));
    verifyOutdated(false, deep, true);
    verifyOutdated(false, at("/p/d/s/f", true), false);

    var accessor = new SynchronizerSyncInfoCache.SyncInfoSynchronizedAccessor();
    byte[] before = {1};
    accessor.writeToPendingCache(child, before);
    accessor.writeToPendingCache(at("/p/other", false), before);
    if (accessor.pendingCacheBelow(new Path("/p/d")).size() != 1) {
      throw new AssertionError("Only statuses below the root belong to the query");
    }
    accessor.writeToPendingCache(child, new byte[] {1});
    accessor.removeFromPendingCacheIfSame(child, before);
    if (!accessor.pendingCacheContains(child)) {
      throw new AssertionError("A status written during the query must stay");
    }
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
    if (SynchronizerSyncInfoCache.canFlush(stale)
        || SynchronizerSyncInfoCache.canFlush(missingChild)
        || !SynchronizerSyncInfoCache.canFlush(resource(IFile.class, open, true))
        || !SynchronizerSyncInfoCache.canFlush(resource(IFile.class, open, false, true))) {
      throw new AssertionError("Only live resources and phantoms can receive pending writes");
    }
    for (IResource item : new IResource[] {removed, open, stale, missingChild}) {
      if (new RecursiveStatusUpdateStrategy(null).statusesToUpdate(item) != null
          || new NonRecursiveStatusUpdateStrategy(null).statusesToUpdate(item) != null) {
        throw new AssertionError("Missing location is not an empty working copy");
      }
    }
    SVNException failure = new SVNException("busy");
    verifyQueryFailure(stale, failure, true);
    verifyQueryFailure(missingChild, failure, false);
    verifyQueryFailure(stale, new SVNException("interrupted", true), false);
    verifyQueryFailure(stale, new SVNException(new Status(IStatus.CANCEL, "test", "stop")), false);
    verifyPending();
    System.out.println(
        "Stale refresh: 4 project, 4 pending write, 8 no-location, 4 query and 9 outdated checks passed");
  }
}
