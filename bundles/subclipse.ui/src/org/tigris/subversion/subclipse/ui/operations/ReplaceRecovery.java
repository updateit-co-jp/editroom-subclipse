/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.tigris.subversion.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.ui.Policy;
import org.tigris.subversion.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Keep one file's bytes only between reverting its changes and completing the update. */
final class ReplaceRecovery implements AutoCloseable {
  private final IFile file;
  private final ISVNRepositoryLocation repository;
  private final ISVNStatus original;
  private final FileChannel backup;
  private final byte[] savedDigest;
  private byte[] revertedDigest;

  private ReplaceRecovery(
      IFile file,
      ISVNRepositoryLocation repository,
      ISVNStatus original,
      FileChannel backup,
      byte[] savedDigest) {
    this.file = file;
    this.repository = repository;
    this.original = original;
    this.backup = backup;
    this.savedDigest = savedDigest;
  }

  static ReplaceRecovery capture(
      IResource resource, ISVNRepositoryLocation repository, IProgressMonitor monitor)
      throws CoreException, IOException, InterruptedException {
    if (!(resource instanceof IFile file) || !regular(file)) return null;
    if (repository == null) throw new SVNException(Policy.bind("ReplaceOperation.unavailable"));
    ISVNStatus original = status(file, repository);
    if (!eligible(original, SVNStatusKind.MODIFIED)) return null;

    // Neither expose the contents in the working copy nor load a large file into the heap.
    Path state = SVNUIPlugin.getPlugin().getStateLocation().toFile().toPath();
    Path path = Files.createTempFile(state, "replace-", ".tmp");
    FileChannel backup;
    try {
      backup =
          FileChannel.open(
              path,
              StandardOpenOption.READ,
              StandardOpenOption.WRITE,
              StandardOpenOption.DELETE_ON_CLOSE);
    } catch (IOException e) {
      Files.deleteIfExists(path);
      throw e;
    }
    try {
      MessageDigest digest = digest();
      try (InputStream in = file.getContents()) {
        var out = Channels.newOutputStream(backup);
        byte[] buffer = new byte[64 * 1024];
        for (int count; (count = in.read(buffer)) != -1; ) {
          if (monitor.isCanceled()) throw new InterruptedException();
          out.write(buffer, 0, count);
          digest.update(buffer, 0, count);
        }
      }
      return new ReplaceRecovery(file, repository, original, backup, digest.digest());
    } catch (CoreException | IOException | InterruptedException | RuntimeException e) {
      try {
        backup.close();
      } catch (IOException closeError) {
        e.addSuppressed(closeError);
      }
      throw e;
    }
  }

  private static MessageDigest digest() throws IOException {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }

  // Timestamps (even with the length) are not a content identity. Eclipse and SVN may both
  // report a file as clean after a tool preserves its last-modified time when rewriting it.
  static byte[] fingerprint(Path path, IProgressMonitor monitor) throws IOException {
    MessageDigest digest = digest();
    try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
      byte[] buffer = new byte[64 * 1024];
      for (int count; (count = in.read(buffer)) != -1; ) {
        if (monitor != null && monitor.isCanceled()) return null;
        digest.update(buffer, 0, count);
      }
    }
    return digest.digest();
  }

  void verifySaved(IProgressMonitor monitor) throws SVNException, IOException, InterruptedException {
    if (!regular(file)) throw new SVNException(Policy.bind("ReplaceOperation.changed"));
    byte[] current = fingerprint(file.getLocation().toFile().toPath(), monitor);
    if (current == null || monitor.isCanceled()) throw new InterruptedException();
    if (!MessageDigest.isEqual(savedDigest, current))
      throw new SVNException(Policy.bind("ReplaceOperation.changed"));
  }

  void rememberRevertedContent() throws IOException {
    // The recovery guard must be captured even if the update was just canceled.
    if (regular(file)) revertedDigest = fingerprint(file.getLocation().toFile().toPath(), null);
  }

  boolean matchesSaved(byte[] approved) {
    return MessageDigest.isEqual(savedDigest, approved);
  }

  static boolean regular(IFile file) {
    return file.isAccessible()
        && !file.isLinked(IResource.CHECK_ANCESTORS)
        && file.getLocation() != null
        && Files.isRegularFile(file.getLocation().toFile().toPath(), LinkOption.NOFOLLOW_LINKS);
  }

  private static ISVNStatus status(IFile file, ISVNRepositoryLocation repository)
      throws SVNException {
    ISVNClientAdapter client = repository.getSVNClient();
    try {
      return client.getSingleStatus(file.getLocation().toFile());
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } finally {
      repository.returnSVNClient(client);
    }
  }

  private static boolean eligible(ISVNStatus status, SVNStatusKind expected) {
    return status != null
        && expected.equals(status.getTextStatus())
        && (SVNStatusKind.NONE.equals(status.getPropStatus())
            || SVNStatusKind.NORMAL.equals(status.getPropStatus()))
        && !status.hasTreeConflict()
        && !status.isCopied()
        && !status.isSwitched()
        && !status.isFileExternal()
        && status.getUrlString() != null
        && status.getRevision() != null
        && status.getRevision().getNumber() >= 0;
  }

  static boolean unchangedBase(ISVNStatus original, ISVNStatus current) {
    return eligible(original, SVNStatusKind.MODIFIED)
        && eligible(current, SVNStatusKind.NORMAL)
        && original.getUrlString().equals(current.getUrlString())
        && original.getRevision().getNumber() == current.getRevision().getNumber();
  }

  void restoreIfSafe(long stamp, Exception updateFailure) {
    try {
      if (revertedDigest == null
          || !regular(file)
          || !unchangedBase(original, status(file, repository))
          || stamp != file.getModificationStamp()
          || !file.isSynchronized(IResource.DEPTH_ZERO)
          || !MessageDigest.isEqual(
              revertedDigest, fingerprint(file.getLocation().toFile().toPath(), null))) return;
      backup.position(0);
      // Do not force a write on an out-of-sync file, or reuse an already canceled monitor.
      file.setContents(Channels.newInputStream(backup), IResource.KEEP_HISTORY, null);
    } catch (CoreException | IOException | RuntimeException e) {
      updateFailure.addSuppressed(e);
      SVNUIPlugin.log(IStatus.WARNING, Policy.bind("ReplaceOperation.restoreFailed"), e);
    }
  }

  @Override
  public void close() throws IOException {
    backup.close();
  }
}
