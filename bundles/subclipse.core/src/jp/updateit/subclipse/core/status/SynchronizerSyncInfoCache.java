/**
 * ***************************************************************************** Copyright (c) 2005,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.core.status;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceStatus;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;

/** Local sync info cache using ResourceInfo.syncInfo for storage. */
public class SynchronizerSyncInfoCache implements IStatusCache {

  protected static final byte[] BYTES_REMOVED = new byte[0];
  protected SyncInfoSynchronizedAccessor accessor = new SyncInfoSynchronizedAccessor();

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#hasCachedStatus(org.eclipse.core.resources.IResource)
   */
  public boolean hasCachedStatus(IResource resource) {
    try {
      return getCachedSyncBytes(resource) != null;
    } catch (SVNException e) {
      SVNProviderPlugin.log(e);
      return false;
    }
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#getStatus(org.eclipse.core.resources.IResource)
   */
  public LocalResourceStatus getStatus(IResource resource) {
    try {
      return LocalResourceStatus.fromBytes(getCachedSyncBytes(resource));
    } catch (SVNException e) {
      SVNProviderPlugin.log(e);
      return null;
    }
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#addStatus(jp.updateit.subclipse.core.resources.LocalResourceStatus)
   */
  public IResource addStatus(IResource resource, LocalResourceStatus status) {
    try {
      if (resource == null) return null;
      if (status.isUnversioned() && !(resource.exists() || resource.isPhantom())) {
        // Nothing to save, but an older pending status is no longer true either.
        return removeStatus(resource);
      }
      setCachedSyncBytes(resource, status.getBytes());
      return resource;
    } catch (SVNException e) {
      if (!"".equals(e.getMessage())) // We send these exceptions so that the log does not go nuts
      SVNProviderPlugin.log(e);
      return null;
    }
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#removeStatus(org.eclipse.core.resources.IResource)
   */
  public IResource removeStatus(IResource resource) {
    try {
      setCachedSyncBytes(resource, null);
      return resource;
    } catch (SVNException e) {
      SVNProviderPlugin.log(e);
      return null;
    }
  }

  private byte[] getCachedSyncBytes(IResource resource) throws SVNException {
    try {
      byte[] bytes;
      if (accessor.pendingCacheContains(resource)) {
        bytes = accessor.readFromPendingCache(resource);
        if (bytes == BYTES_REMOVED) {
          bytes = null;
        }
      } else {
        bytes = accessor.internalGetCachedSyncBytes(resource);
      }
      return bytes;
    } catch (CoreException e) {
      throw SVNException.wrapException(e);
    }
  }

  private void setCachedSyncBytes(IResource resource, byte[] syncBytes) throws SVNException {
    byte[] oldBytes = getCachedSyncBytes(resource);
    try {
      if (syncBytes == null) {
        if (oldBytes != null) {
          boolean canModifyWorkspace = !ResourcesPlugin.getWorkspace().isTreeLocked();
          if (canModifyWorkspace) {
            try {
              accessor.removeFromPendingCache(resource);
              if (resource.exists() || resource.isPhantom()) {
                accessor.internalSetCachedSyncBytes(resource, null);
              }
            } catch (Exception e) {
              if (resource.exists() || resource.isPhantom()) {
                accessor.writeToPendingCache(resource, BYTES_REMOVED);
              }
            }
          } else {
            if (resource.exists() || resource.isPhantom()) {
              accessor.writeToPendingCache(resource, BYTES_REMOVED);
            } else {
              accessor.removeFromPendingCache(resource);
            }
          }
        }
      } else {
        // ensure that the sync info is not already set to the same thing.
        // We do this to avoid causing a resource delta when the sync info is
        // initially loaded (i.e. the synchronizer has it and so does the Entries file
        // A value that is only pending is not there yet: without sync info, a deleted file
        // is not even a phantom, and its status cannot be read.
        if (oldBytes == null
            || !SyncInfoSynchronizedAccessor.equals(syncBytes, oldBytes)
            || accessor.pendingCacheContains(resource)) {
          boolean canModifyWorkspace = !ResourcesPlugin.getWorkspace().isTreeLocked();
          if (canModifyWorkspace) {
            try {
              accessor.removeFromPendingCache(resource);
              accessor.internalSetCachedSyncBytes(resource, syncBytes);
            } catch (Exception e) {
              LocalResourceStatus.fromBytes(oldBytes);
              accessor.writeToPendingCache(resource, syncBytes);
            }
          } else {
            LocalResourceStatus.fromBytes(oldBytes);
            accessor.writeToPendingCache(resource, syncBytes);
          }
        }
      }
    } catch (CoreException e) {
      throw SVNException.wrapException(e);
    }
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#purgeCache(org.eclipse.core.resources.IContainer, boolean)
   */
  public void purgeCache(IContainer root, boolean deep) throws SVNException {
    int depth = deep ? IResource.DEPTH_INFINITE : IResource.DEPTH_ZERO;
    try {
      if (root.exists() || root.isPhantom()) {
        ResourcesPlugin.getWorkspace()
            .getSynchronizer()
            .flushSyncInfo(StatusCacheManager.SVN_BC_SYNC_KEY, root, depth);
      }
      if (deep) {
        accessor.removeRecursiveFromPendingCache(root);
      } else {
        accessor.removeFromPendingCache(root);
      }
    } catch (CoreException e) {
      if (e.getStatus().getCode() == IResourceStatus.RESOURCE_NOT_FOUND) {
        // Must have been deleted since we checked
        return;
      }
      throw SVNException.wrapException(e);
    }
  }

  public Map<IResource, byte[]> getPendingStatuses(IResource root) {
    return accessor.pendingCacheBelow(root.getFullPath());
  }

  public void discardPendingStatus(IResource resource, byte[] value) {
    accessor.removeFromPendingCacheIfSame(resource, value);
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.status.IStatusCache#flushPendingStatuses()
   */
  public void flushPendingStatuses() {
    if (accessor.isFlushFeasible()) {
      try {
        ResourcesPlugin.getWorkspace()
            .run(
                new IWorkspaceRunnable() {
                  public void run(IProgressMonitor monitor) {
                    accessor.flushPendingCacheWrites();
                  }
                },
                null);
      } catch (CoreException e) {
        SVNProviderPlugin.log(SVNException.wrapException(e));
      }
    }
  }

  // A deleted file can still be a phantom with sync information. A transient resource
  // that has vanished altogether cannot receive pending sync bytes.
  static boolean canFlush(IResource resource) {
    return StatusCacheManager.hasAccessibleProject(resource)
        && (resource.exists() || resource.isPhantom());
  }

  // A file deleted before it had any sync information becomes a phantom only by this write.
  // Do not do that for any other status, or for vanished parents: those are just outdated.
  static boolean isDeletion(IResource resource, byte[] value) throws SVNException {
    IResource parent = resource.getParent();
    LocalResourceStatus status = LocalResourceStatus.fromBytes(value);
    return StatusCacheManager.hasAccessibleProject(resource)
        && parent != null
        && (parent.exists() || parent.isPhantom())
        && status != null
        && status.isDeleted();
  }

  protected static final class SyncInfoSynchronizedAccessor {
    // Map of sync bytes that were set without a scheduling rule
    private Map<IResource, byte[]> pendingCacheWrites = new HashMap<IResource, byte[]>();

    /*
     * Retieve the cached sync bytes from the synchronizer. A null
     * is returned if there are no cached sync bytes.
     */
    protected byte[] internalGetCachedSyncBytes(IResource resource) throws SVNException {
      try {
        return ResourcesPlugin.getWorkspace()
            .getSynchronizer()
            .getSyncInfo(StatusCacheManager.SVN_BC_SYNC_KEY, resource);
      } catch (CoreException e) {
        throw SVNException.wrapException(e);
      }
    }

    /*
     * Set the sync bytes to the synchronizer.
     */
    protected void internalSetCachedSyncBytes(IResource resource, byte[] syncInfo)
        throws SVNException {
      try {
        ResourcesPlugin.getWorkspace()
            .getSynchronizer()
            .setSyncInfo(StatusCacheManager.SVN_BC_SYNC_KEY, resource, syncInfo);
      } catch (CoreException e) {
        throw SVNException.wrapException(e);
      }
    }

    /** Flushes statuses from pending cache. The method is not synchronized intentionally. */
    protected void flushPendingCacheWrites() {
      if (!isFlushFeasible()) return;
      // Take a stable snapshot without holding the cache monitor across workspace calls.
      Map<IResource, byte[]> pending;
      synchronized (this) {
        pending = new HashMap<>(pendingCacheWrites);
      }
      for (Map.Entry<IResource, byte[]> entry : pending.entrySet()) {
        IResource resource = entry.getKey();
        byte[] value = entry.getValue();
        if (readFromPendingCache(resource) != value) continue;
        try {
          if (canFlush(resource) || isDeletion(resource, value)) {
            ResourcesPlugin.getWorkspace()
                .getSynchronizer()
                .setSyncInfo(
                    StatusCacheManager.SVN_BC_SYNC_KEY, resource, value == BYTES_REMOVED ? null : value);
          }
        } catch (CoreException e) {
          SVNProviderPlugin.log(SVNException.wrapException(e));
        }
        removeFromPendingCacheIfEqual(resource, value);
      }
    }

    protected boolean isFlushFeasible() {
      synchronized (this) {
        if (pendingCacheWrites.isEmpty()) return false;
      }
      return !ResourcesPlugin.getWorkspace().isTreeLocked();
    }

    protected synchronized boolean pendingCacheContains(IResource resource) {
      return ((pendingCacheWrites.size() > 0) && (pendingCacheWrites.containsKey(resource)));
    }

    protected synchronized byte[] readFromPendingCache(IResource resource) {
      return (byte[]) pendingCacheWrites.get(resource);
    }

    protected synchronized void writeToPendingCache(IResource resource, byte[] syncBytes) {
      pendingCacheWrites.put(resource, syncBytes);
    }

    protected synchronized void removeFromPendingCache(IResource resource) {
      pendingCacheWrites.remove(resource);
    }

    /**
     * Remove the resource from cache if the cached bytes are equal to <code>syncBytes<code>
     * This is because the caller of this method is not synchronized, so if the cache
     * was modified, do not remove the resource ...
     * @param resource
     * @param syncBytes
     * @return true when the status was equal and removed from pendingCache
     */
    protected synchronized boolean removeFromPendingCacheIfEqual(
        IResource resource, byte[] syncBytes) {
      byte[] old = (byte[]) pendingCacheWrites.get(resource);
      if (equals(old, syncBytes)) {
        pendingCacheWrites.remove(resource);
        return true;
      }
      return false;
    }

    /** Unlike the comparison by content, this keeps an equal value that was written later. */
    protected synchronized void removeFromPendingCacheIfSame(IResource resource, byte[] value) {
      if (pendingCacheWrites.get(resource) == value) pendingCacheWrites.remove(resource);
    }

    protected synchronized Map<IResource, byte[]> pendingCacheBelow(IPath root) {
      Map<IResource, byte[]> result = new HashMap<>();
      for (Map.Entry<IResource, byte[]> entry : pendingCacheWrites.entrySet()) {
        if (root.isPrefixOf(entry.getKey().getFullPath())) {
          result.put(entry.getKey(), entry.getValue());
        }
      }
      return result;
    }

    protected synchronized void removeRecursiveFromPendingCache(IResource resource) {
      IPath fullPath = resource.getFullPath();
      for (Iterator iter = pendingCacheWrites.keySet().iterator(); iter.hasNext(); ) {
        if (fullPath.isPrefixOf(((IResource) iter.next()).getFullPath())) {
          iter.remove();
        }
      }
    }

    /**
     * Method equals.
     *
     * @param syncBytes
     * @param oldBytes
     * @return boolean
     */
    protected static boolean equals(byte[] syncBytes, byte[] oldBytes) {
      if (syncBytes == null || oldBytes == null) return syncBytes == oldBytes;
      if (syncBytes.length != oldBytes.length) return false;
      for (int i = 0; i < oldBytes.length; i++) {
        if (oldBytes[i] != syncBytes[i]) {
          return false;
        }
      }
      return true;
    }
  }
}
