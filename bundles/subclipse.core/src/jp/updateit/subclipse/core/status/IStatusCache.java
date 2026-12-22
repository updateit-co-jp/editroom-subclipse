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

import java.util.Map;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;

/** Cache for storing and retrieving local status info */
public interface IStatusCache {

  /**
   * @param resource
   * @return true when the resource's status is present in cache
   */
  boolean hasCachedStatus(IResource resource);

  /**
   * Get the status of the given resource (which does not need to exist)
   *
   * @param resource
   * @return LocalResourceStatus
   */
  LocalResourceStatus getStatus(IResource resource);

  /**
   * Add a status for its resource (which does not need to exist)
   *
   * @param status - can be null
   * @return resource for which the status was cached
   */
  IResource addStatus(IResource resource, LocalResourceStatus status);

  /**
   * Remove status of the given resource from the cache
   *
   * @param resource
   * @return
   */
  IResource removeStatus(IResource resource);

  /**
   * Purge (remove) the status information from the cache.
   *
   * @param root
   * @param deep
   * @throws SVNException
   */
  void purgeCache(IContainer root, boolean deep) throws SVNException;

  /**
   * Statuses at or below the root which were not saved yet. Take them before querying SVN, to tell
   * them from those that are written meanwhile.
   *
   * @param root
   * @return a copy
   */
  Map<IResource, byte[]> getPendingStatuses(IResource root);

  /**
   * Forget a status which was not saved yet, unless it has been written again.
   *
   * @param resource
   * @param value as returned by getPendingStatuses
   */
  void discardPendingStatus(IResource resource, byte[] value);

  /** Flush (pending) statuses which were not saved yet due to e.g. locked workspace */
  void flushPendingStatuses();
}
