/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and are available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.core.commands;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.tigris.subversion.subclipse.core.Policy;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.resources.LocalResourceStatus;
import org.tigris.subversion.subclipse.core.resources.SVNWorkspaceRoot;

/** Only items checked when finishing the Revert wizard may authorize physical deletion. */
public final class RevertApproval {
  private record State(long stamp, String digest) {}

  private final Map<IResource, Map<IResource, State>> approved = new HashMap<>();

  /** Call on a worker before queueing the operation, not when its job eventually starts. */
  public void capture(IResource[] displayed, IResource[] checked, IProgressMonitor monitor)
      throws CoreException {
    approved.clear();
    Set<IResource> chosen = new HashSet<>(Arrays.asList(checked));
    Set<IResource> partial = new HashSet<>();
    for (IResource resource : displayed) {
      checkCanceled(monitor);
      if (!chosen.contains(resource)) {
        for (IContainer parent = resource.getParent(); parent instanceof IFolder;
            parent = parent.getParent()) partial.add(parent);
      }
    }
    for (IResource resource : chosen) {
      checkCanceled(monitor);
      if (!(resource instanceof IFile || resource instanceof IFolder) || !resource.isAccessible())
        continue;
      LocalResourceStatus cached = SVNWorkspaceRoot.peekResourceStatusFor(resource);
      if (cached == null || cached.isManaged()) continue;
      if (partial.contains(resource)) throw changed(resource);
      approved.put(resource, snapshot(resource, monitor));
    }
    checkCanceled(monitor);
  }

  void verify(IResource resource, IProgressMonitor monitor) throws CoreException {
    Map<IResource, State> expected = approved.get(resource);
    if (expected == null || !expected.equals(snapshot(resource, monitor))) throw changed(resource);
  }

  static Map<IResource, State> snapshot(IResource root, IProgressMonitor monitor)
      throws CoreException {
    checkCanceled(monitor);
    if (!root.isSynchronized(IResource.DEPTH_INFINITE)) throw changed(root);
    Map<IResource, State> states = new HashMap<>();
    root.accept(
        (IResource item) -> {
          checkCanceled(monitor);
          if (!item.isAccessible()
              || item.isLinked(IResource.CHECK_ANCESTORS)
              || item.getLocation() == null) throw changed(item);
          long stamp = item.getModificationStamp();
          Path path = item.getLocation().toFile().toPath();
          String digest = null;
          if (item instanceof IFile && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            digest = fingerprint(path, monitor);
          } else if (!(item instanceof IFolder)
              || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw changed(item);
          if (item.getModificationStamp() != stamp) throw changed(item);
          states.put(item, new State(stamp, digest));
          return true;
        },
        IResource.DEPTH_INFINITE,
        IContainer.INCLUDE_HIDDEN | IContainer.INCLUDE_TEAM_PRIVATE_MEMBERS);
    if (!states.containsKey(root) || !root.isSynchronized(IResource.DEPTH_INFINITE))
      throw changed(root);
    return states;
  }

  // The file may have been replaced without changing its length or modification time.
  static String fingerprint(Path path, IProgressMonitor monitor) throws SVNException {
    checkCanceled(monitor);
    try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
      MessageDigest digest = MessageDigest.getInstance("SHA-256"); //$NON-NLS-1$
      byte[] buffer = new byte[64 * 1024];
      for (int count; (count = input.read(buffer)) != -1; ) {
        checkCanceled(monitor);
        digest.update(buffer, 0, count);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (IOException | NoSuchAlgorithmException ex) {
      throw SVNException.wrapException(ex);
    }
  }

  private static void checkCanceled(IProgressMonitor monitor) {
    if (monitor.isCanceled()) throw new OperationCanceledException();
  }

  private static SVNException changed(IResource resource) {
    return new SVNException(
        Policy.bind("RevertApproval.changed", resource.getFullPath().toString())); //$NON-NLS-1$
  }
}
