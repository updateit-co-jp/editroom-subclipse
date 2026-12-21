/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.operations;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.ui.IWorkbenchPart;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.commands.CleanupResourcesCommand;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public class ReplaceWithRemoteOperation extends RepositoryProviderOperation {
  private IResource resource;
  private SVNUrl url;
  private SVNRevision revision;
  private boolean replaced;

  public ReplaceWithRemoteOperation(
      IWorkbenchPart part, IResource resource, SVNUrl url, SVNRevision revision) {
    super(part, new IResource[] {resource});
    this.resource = resource;
    this.url = url;
    this.revision = revision;
  }

  @Override
  protected String getTaskName() {
    return Policy.bind("ReplaceWithRemoteOperation.0"); // $NON-NLS-1$
  }

  @Override
  protected String getTaskName(SVNTeamProvider provider) {
    return Policy.bind("ReplaceWithRemoteOperation.0"); // $NON-NLS-1$
  }

  @Override
  protected void execute(SVNTeamProvider provider, IResource[] resources, IProgressMonitor monitor)
      throws SVNException, InterruptedException {
    replaced = false;
    Policy.checkCanceled(monitor);
    IPath location = resource.getLocation();
    if (location == null) {
      throw new SVNException(Policy.bind("ReplaceWithRemoteOperation.noLocation")); //$NON-NLS-1$
    }
    ISVNRepositoryLocation repository = provider.getSVNWorkspaceRoot().getRepository();
    ISVNClientAdapter client = repository.getSVNClient();
    try {
      replace(client, location.toFile(), url, revision, monitor);
      replaced = true;
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } finally {
      repository.returnSVNClient(client);
      try {
        resource.refreshLocal(IResource.DEPTH_INFINITE, null);
        // An add/add tree conflict may replace a folder with a file (or vice versa).
        IResource current = resource.getParent().findMember(resource.getName());
        if (replaced && current instanceof IContainer) {
          CleanupResourcesCommand command =
              new CleanupResourcesCommand(provider.getSVNWorkspaceRoot(), new IResource[] {current});
          command.run(Policy.subMonitorFor(monitor, 100));
        }
      } catch (CoreException e) {
        SVNUIPlugin.log(e);
      } finally {
        monitor.done();
      }
    }
  }

  /** An interrupted SVN operation can return normally without installing the replacement. */
  public boolean wasReplaced() {
    return replaced;
  }

  // Keep the incoming copy and the original under SVN control in the same working copy.
  // A plain filesystem rename would lose copy history and pending property changes.
  static void replace(
      ISVNClientAdapter client, File target, SVNUrl url, SVNRevision revision, IProgressMonitor monitor)
      throws SVNClientException {
    Policy.checkCanceled(monitor);
    File incoming = new File(target.getParentFile(), ".subclipse-incoming-" + UUID.randomUUID());
    File saved = new File(target.getParentFile(), ".subclipse-saved-" + UUID.randomUUID());
    requireAbsent(incoming);
    requireAbsent(saved);
    byte[] original = LocalReplacementState.capture(client, target, monitor);
    boolean staged = false;
    boolean savedLocal = false;
    boolean installed = false;
    try {
      client.copy(url, incoming, revision);
      staged = true;
      Policy.checkCanceled(monitor);
      LocalReplacementState.requireUnchanged(client, target, original, monitor);
      Policy.checkCanceled(monitor);
      client.move(target, saved, false);
      savedLocal = true;
      Policy.checkCanceled(monitor);
      requireAbsent(target);
      client.move(incoming, target, false);
      installed = true;
      // An editor can keep writing to an open file even after SVN has moved it.
      // If it changed, do not force-delete the only remaining copy of those edits.
      LocalReplacementState.requireUnchanged(client, saved, original, monitor);
      client.remove(new File[] {saved}, true);
    } catch (SVNClientException | RuntimeException failure) {
      if (savedLocal && !installed) {
        try {
          requireAbsent(target);
          client.move(saved, target, false);
        } catch (SVNClientException | RuntimeException rollback) {
          failure.addSuppressed(rollback);
        }
      }
      if (staged && !installed && Files.exists(incoming.toPath(), LinkOption.NOFOLLOW_LINKS)) {
        try {
          client.remove(new File[] {incoming}, true);
        } catch (SVNClientException | RuntimeException cleanup) {
          failure.addSuppressed(cleanup);
        }
      }
      if (installed && !Files.notExists(saved.toPath(), LinkOption.NOFOLLOW_LINKS)) {
        throw new SVNClientException(
            Policy.bind(
                "ReplaceWithRemoteOperation.installedBackup", target.getPath(), saved.getPath()),
            failure);
      }
      if (!Files.notExists(saved.toPath(), LinkOption.NOFOLLOW_LINKS)
          || !Files.notExists(incoming.toPath(), LinkOption.NOFOLLOW_LINKS)) {
        throw new SVNClientException(
            Policy.bind("ReplaceWithRemoteOperation.recovery", saved.getPath(), incoming.getPath()),
            failure);
      }
      throw failure;
    }
  }

  private static void requireAbsent(File path) throws SVNClientException {
    if (!Files.notExists(path.toPath(), LinkOption.NOFOLLOW_LINKS)) {
      throw new SVNClientException(Policy.bind("ReplaceWithRemoteOperation.occupied", path.getPath()));
    }
  }
}
