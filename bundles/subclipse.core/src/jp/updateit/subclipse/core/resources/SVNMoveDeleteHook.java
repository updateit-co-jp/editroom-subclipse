/**
 * ***************************************************************************** Copyright (c) 2003,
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

import java.io.File;
import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceStatus;
import org.eclipse.core.resources.team.IMoveDeleteHook;
import org.eclipse.core.resources.team.IResourceTree;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.team.core.TeamException;
import jp.updateit.subclipse.core.ISVNLocalFile;
import jp.updateit.subclipse.core.ISVNLocalFolder;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.Policy;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.client.OperationManager;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.SVNClientException;

public class SVNMoveDeleteHook implements IMoveDeleteHook {
  private static Set<IFile> deletedFiles = new HashSet<IFile>();

  private static final List<String> deferFileDeleteFilterList = new ArrayList<String>();

  static {
    deferFileDeleteFilterList.add("DeferFileDelete");
  }

  private void deleteResource(ISVNLocalResource resource) throws SVNException {
    ISVNClientAdapter svnClient = resource.getRepository().getSVNClient();
    try {
      svnClient.remove(new File[] {resource.getResource().getLocation().toFile()}, true);
    } catch (SVNClientException e) {
      throw new SVNException(IStatus.ERROR, TeamException.UNABLE, e.getMessage(), e);
    } finally {
      resource.getRepository().returnSVNClient(svnClient);
    }
  }

  private static boolean moveInPackageRename(
      IResourceTree tree, IResource source, IResource destination, IProgressMonitor monitor) {
    try {
      if (!PackageRename.move(source, destination)) return false;
      if (source instanceof IFile file) {
        tree.movedFile(file, (IFile) destination);
      } else {
        tree.movedFolderSubtree((IFolder) source, (IFolder) destination);
      }
      destination.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      PackageRename.refreshStatus(destination);
    } catch (CoreException e) {
      tree.failed(e.getStatus());
    }
    return true;
  }

  private static boolean deleteInPackageRename(IResourceTree tree, IResource resource) {
    try {
      if (!PackageRename.delete(resource)) return false;
      if (resource instanceof IFile file) tree.deletedFile(file);
      else tree.deletedFolder((IFolder) resource);
    } catch (SVNException e) {
      tree.failed(e.getStatus());
    }
    return true;
  }

  public boolean deleteFile(
      IResourceTree tree, IFile file, int updateFlags, IProgressMonitor monitor) {

    if (SVNWorkspaceRoot.isLinkedResource(file)) return false;
    if (deleteInPackageRename(tree, file)) return true;

    ISVNLocalFile resource = new LocalFile(file);
    try {
      if (!resource.isManaged()) {
        return false;
      }

      if (getDeferFileDelete(file)) return false;

      monitor.beginTask(null, 1000);
      deletedFiles.add(file);

      deleteResource(resource);

      tree.deletedFile(file);

    } catch (SVNException e) {
      tree.failed(e.getStatus());
    } finally {
      monitor.done();
    }
    return true;
  }

  public static boolean isDeleted(IFile file) {
    return deletedFiles.contains(file);
  }

  public static void removeFromDeletedFileList(IFile file) {
    deletedFiles.remove(file);
  }

  public boolean deleteFolder(
      IResourceTree tree, IFolder folder, int updateFlags, IProgressMonitor monitor) {

    if (SVNWorkspaceRoot.isLinkedResource(folder)) return false;
    if (deleteInPackageRename(tree, folder)) return true;

    ISVNLocalFolder resource = new LocalFolder(folder);
    try {

      if (!resource.isManaged()) {
        return false;
      }
      monitor.beginTask(null, 1000);
      deleteResource(resource);

      tree.deletedFolder(folder);

    } catch (SVNException e) {
      tree.failed(e.getStatus());
    } finally {
      monitor.done();
    }
    return true;
  }

  /*
   * (non-Javadoc)
   *
   * @see org.eclipse.core.resources.team.IMoveDeleteHook#moveFile(org.eclipse.core.resources.team.IResourceTree,
   *      org.eclipse.core.resources.IFile, org.eclipse.core.resources.IFile,
   *      int, org.eclipse.core.runtime.IProgressMonitor)
   */
  public boolean moveFile(
      IResourceTree tree,
      IFile source,
      IFile destination,
      int updateFlags,
      IProgressMonitor monitor) {

    if (SVNWorkspaceRoot.isLinkedResource(source)) return false;
    if (moveInPackageRename(tree, source, destination, monitor)) return true;

    try {

      RepositoryProvider repositoryProvider =
          RepositoryProvider.getProvider(destination.getProject());

      if (repositoryProvider == null
          || !(repositoryProvider instanceof SVNTeamProvider)) // target is not SVN project
      return false;

      ISVNLocalFile resource = new LocalFile(source);

      if (!resource.isManaged()) return false; // pass

      ISVNRepositoryLocation sourceRepository = resource.getRepository();
      ISVNClientAdapter svnClient = sourceRepository.getSVNClient();

      ISVNLocalResource parent = SVNWorkspaceRoot.getSVNResourceFor(destination.getParent());
      ISVNRepositoryLocation targetRepository = parent.getRepository();

      if (!sourceRepository.equals(targetRepository)) {
        return false;
      }

      monitor.beginTask(null, 1000);

      try {
        OperationManager.getInstance().beginOperation(svnClient);

        // add destination directory to version control if necessary
        // see bug #15
        if (!SVNWorkspaceRoot.getSVNFolderFor(destination.getParent()).isManaged()) {
          SVNTeamProvider provider = (SVNTeamProvider) repositoryProvider;
          provider.add(
              new IResource[] {destination.getParent()},
              IResource.DEPTH_ZERO,
              new NullProgressMonitor());
          if (parent != null) parent.refreshStatus();
        }

        // force is set to true because when we rename (refactor) a
        // java class, the file is modified before being moved
        // A modified file cannot be moved without force

        svnClient.move(source.getLocation().toFile(), destination.getLocation().toFile(), true);

        // movedFile must be done before endOperation because
        // destination file must not already exist in the workspace
        // resource tree.
        tree.movedFile(source, destination);
        destination.refreshLocal(IResource.DEPTH_ZERO, monitor);
      } catch (SVNClientException e) {
        throw SVNException.wrapException(e);
      } catch (TeamException e) {
        throw SVNException.wrapException(e);
      } catch (CoreException e) {
        throw SVNException.wrapException(e);
      } finally {
        resource.getRepository().returnSVNClient(svnClient);
        OperationManager.getInstance().endOperation(false, null, false);
      }

    } catch (SVNException e) {
      tree.failed(e.getStatus());
    } finally {
      monitor.done();
    }
    return true;
  }

  public boolean moveFolder(
      IResourceTree tree,
      IFolder source,
      IFolder destination,
      int updateFlags,
      IProgressMonitor monitor) {

    if (SVNWorkspaceRoot.isLinkedResource(source)) return false;
    if (moveInPackageRename(tree, source, destination, monitor)) return true;

    try {
      ISVNLocalFolder resource = new LocalFolder(source);
      if (!resource.isManaged()) return false;

      RepositoryProvider repositoryProvider =
          RepositoryProvider.getProvider(destination.getProject());

      if (repositoryProvider == null
          || !(repositoryProvider instanceof SVNTeamProvider)) // target is not SVN project
      return false;

      ISVNRepositoryLocation sourceRepository = resource.getRepository();
      ISVNLocalResource parent = SVNWorkspaceRoot.getSVNResourceFor(destination.getParent());

      ISVNRepositoryLocation targetRepository = parent.getRepository();

      if (!sourceRepository.equals(targetRepository)) {
        return false;
      }

      monitor.beginTask(null, 1000);

      ISVNClientAdapter svnClient = sourceRepository.getSVNClient();

      try {
        OperationManager.getInstance().beginOperation(svnClient);
        // add destination directory to version control if necessary
        // see bug #15
        if (!SVNWorkspaceRoot.getSVNFolderFor(destination.getParent()).isManaged()) {
          SVNTeamProvider provider = (SVNTeamProvider) repositoryProvider;
          provider.add(
              new IResource[] {destination.getParent()},
              IResource.DEPTH_ZERO,
              new NullProgressMonitor());
          if (parent != null) parent.refreshStatus();
        }

        svnClient.move(source.getLocation().toFile(), destination.getLocation().toFile(), true);

        tree.movedFolderSubtree(source, destination);
        destination.refreshLocal(IResource.DEPTH_INFINITE, monitor);

      } catch (SVNClientException e) {
        throw SVNException.wrapException(e);

      } catch (CoreException e) {
        throw SVNException.wrapException(e);
      } finally {
        resource.getRepository().returnSVNClient(svnClient);
        OperationManager.getInstance().endOperation(false);
      }

    } catch (SVNException e) {
      tree.failed(e.getStatus());
    } finally {
      monitor.done();
    }
    return true;
  }

  /* (non-Javadoc)
   * @see org.eclipse.core.resources.team.IMoveDeleteHook#deleteProject(org.eclipse.core.resources.team.IResourceTree, org.eclipse.core.resources.IProject, int, org.eclipse.core.runtime.IProgressMonitor)
   */
  public boolean deleteProject(
      IResourceTree tree, IProject project, int updateFlags, IProgressMonitor monitor) {
    boolean always = (updateFlags & IResource.ALWAYS_DELETE_PROJECT_CONTENT) != 0;
    if ((updateFlags & IResource.NEVER_DELETE_PROJECT_CONTENT) != 0
        || (!always && !project.isOpen())) {
      return false;
    }
    if (monitor != null && monitor.isCanceled()) {
      tree.failed(Status.CANCEL_STATUS);
      return true;
    }

    IPath location = project.getLocation();
    if (location == null) return false;
    Path database = location.toFile().toPath().resolve(".svn").resolve("wc.db"); //$NON-NLS-1$ //$NON-NLS-2$
    // The Team hook may run before the SVN status cache is populated.
    if (Files.notExists(database, LinkOption.NOFOLLOW_LINKS)) return false;

    // Standard deletion can remove .svn before reporting an unsynchronized sibling.
    // ALWAYS implies FORCE, as specified by IResource.delete().
    if (!always && (updateFlags & IResource.FORCE) == 0
        && !tree.isSynchronized(project, IResource.DEPTH_INFINITE)) {
      tree.failed(
          new Status(
              IStatus.ERROR,
              SVNProviderPlugin.ID,
              IResourceStatus.OUT_OF_SYNC_LOCAL,
              Policy.bind("SVNMoveDeleteHook.outOfSync", project.getName()), //$NON-NLS-1$
              null));
      return true;
    }

    if (File.separatorChar == '\\') {
      try {
        checkWindowsDatabase(database);
      } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError e) {
        tree.failed(
            new Status(
                IStatus.ERROR,
                SVNProviderPlugin.ID,
                Policy.bind("SVNMoveDeleteHook.cannotCheck", project.getName()), //$NON-NLS-1$
                e));
        return true;
      }
    }
    if (monitor != null && monitor.isCanceled()) {
      tree.failed(Status.CANCEL_STATUS);
      return true;
    }
    // Do not remove metadata as a probe. Eclipse owns the actual project deletion.
    return false;
  }

  static void checkWindowsDatabase(Path database) throws ReflectiveOperationException, IOException {
    // Access the optional JDK sharing flags only on Windows. A runtime without them must
    // not silently bypass the check, or prevent Core from loading on other platforms.
    Class<?> flags =
        Class.forName(
            "com.sun.nio.file.ExtendedOpenOption", true, ClassLoader.getPlatformClassLoader()); //$NON-NLS-1$
    try (SeekableByteChannel ignored =
        Files.newByteChannel(
            database,
            StandardOpenOption.READ,
            LinkOption.NOFOLLOW_LINKS,
            (OpenOption) flags.getField("NOSHARE_READ").get(null), //$NON-NLS-1$
            (OpenOption) flags.getField("NOSHARE_WRITE").get(null), //$NON-NLS-1$
            (OpenOption) flags.getField("NOSHARE_DELETE").get(null))) { //$NON-NLS-1$
      // Opening the existing file exclusively is sufficient. Never write or rename it.
    }
  }

  /* (non-Javadoc)
   * @see org.eclipse.core.resources.team.IMoveDeleteHook#moveProject(org.eclipse.core.resources.team.IResourceTree, org.eclipse.core.resources.IProject, org.eclipse.core.resources.IProjectDescription, int, org.eclipse.core.runtime.IProgressMonitor)
   */
  public boolean moveProject(
      IResourceTree tree,
      IProject source,
      IProjectDescription description,
      int updateFlags,
      IProgressMonitor monitor) {
    return false;
  }

  // Get the DeferFileDelete Property for selected resource.
  private boolean getDeferFileDelete(IResource resource) {
    ISVNProperty property = null;
    ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
    ISVNLocalResource parent = svnResource;
    try {
      while (parent != null) {
        if (parent.isManaged()) {
          break;
        }
        parent = parent.getParent();
      }
      if (parent == null || !parent.isManaged()) {
        return false;
      }
      ISVNProperty[] deferFileDeleteProperties =
          parent.getPropertiesIncludingInherited(false, true, deferFileDeleteFilterList);
      if (deferFileDeleteProperties != null && deferFileDeleteProperties.length > 0) {
        return deferFileDeleteProperties[0].getValue().equalsIgnoreCase("true");
      }
    } catch (SVNException e) {
      return false;
    }
    return false;
  }
}
