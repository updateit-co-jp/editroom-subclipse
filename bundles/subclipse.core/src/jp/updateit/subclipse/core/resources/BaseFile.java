/**
 * ***************************************************************************** Copyright (c) 2004,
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

package jp.updateit.subclipse.core.resources;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.team.core.TeamException;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.core.ISVNRemoteResource;
import org.tigris.subversion.clientadapter.WorkingCopyBlame;
import org.tigris.subversion.svnclientadapter.ISVNAnnotations;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;

/** Represents the base revision of a file. */
public class BaseFile extends BaseResource implements ISVNRemoteFile {

  /**
   * Constructor
   *
   * @param localResourceStatus
   */
  public BaseFile(IResource resource, LocalResourceStatus localResourceStatus) {
    super(resource, localResourceStatus);
  }

  /**
   * Constructor
   *
   * @param localResourceStatus
   * @param charset
   */
  public BaseFile(IResource resource, LocalResourceStatus localResourceStatus, String charset) {
    super(resource, localResourceStatus, charset);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.core.variants.IResourceVariant#isContainer()
   */
  public boolean isContainer() {
    return false;
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.ISVNResource#isFolder()
   */
  public boolean isFolder() {
    return false;
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.core.variants.IResourceVariant#getStorage(org.eclipse.core.runtime.IProgressMonitor)
   */
  public IStorage getStorage(IProgressMonitor monitor) throws TeamException {
    return BaseResourceStorageFactory.current().createResourceStorage(this);
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.ISVNRemoteResource#members(org.eclipse.core.runtime.IProgressMonitor)
   */
  public ISVNRemoteResource[] members(IProgressMonitor progress) {
    return new ISVNRemoteResource[0];
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.ISVNRemoteFile#getAnnotations(org.tigris.subversion.svnclientadapter.SVNRevision, org.tigris.subversion.svnclientadapter.SVNRevision)
   */
  public ISVNAnnotations getAnnotations(
      SVNRevision fromRevision,
      SVNRevision toRevision,
      boolean includeMergedRevisions,
      boolean ignoreMimeType)
      throws TeamException {
    ISVNClientAdapter svnClient = getRepository().getSVNClient();
    try {
      SVNRevision pegRevision = null;
      ISVNLocalResource localResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
      if (localResource != null) {
        pegRevision = localResource.getRevision();
      }
      if (svnClient instanceof WorkingCopyBlame raw) {
        String encoding = getCharset();
        if (encoding == null && resource instanceof IFile file && file.isAccessible()) {
          try {
            encoding = file.getCharset(true);
          } catch (CoreException ignored) {
            // Missing Eclipse metadata does not prevent repository-declared or UTF-8 annotations.
          }
        }
        return raw.annotateWithCharset(localResourceStatus.getFile(), fromRevision, toRevision,
            pegRevision, ignoreMimeType, includeMergedRevisions, encoding);
      }
      return svnClient.annotate(
          localResourceStatus.getFile(),
          fromRevision,
          toRevision,
          pegRevision,
          ignoreMimeType,
          includeMergedRevisions);
    } catch (SVNClientException e) {
      throw new TeamException("Failed in BaseFile.getAnnotations()", e);
    } finally {
      getRepository().returnSVNClient(svnClient);
    }
  }
}
