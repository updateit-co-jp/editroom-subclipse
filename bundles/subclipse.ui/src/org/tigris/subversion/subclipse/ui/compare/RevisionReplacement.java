/* SPDX-License-Identifier: EPL-1.0 */
package org.tigris.subversion.subclipse.ui.compare;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.SubMonitor;
import org.tigris.subversion.subclipse.core.ISVNRemoteResource;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.ui.Policy;

/** Fetch a revision without holding a workspace rule or exposing a partial read to the file. */
public final class RevisionReplacement {
  private RevisionReplacement() {}

  /** Load the chosen contents off the UI thread and write only to the original file version. */
  public static void apply(
      IFile file, long stamp, ISVNRemoteResource revision, IProgressMonitor monitor)
      throws CoreException {
    SubMonitor progress = SubMonitor.convert(monitor, 100);
    if (revision == null) throw missingContents();
    IStorage storage = revision.getStorage(progress.split(60));
    if (storage == null) throw missingContents();
    SubMonitor loading = progress.split(20);
    InputStream input = storage.getContents();
    if (input == null) throw missingContents();
    byte[] contents;
    try {
      contents = read(input, loading);
    } catch (IOException e) {
      throw SVNException.wrapException(e);
    }
    IWorkspace workspace = file.getWorkspace();
    IWorkspaceRunnable write =
        local -> {
          checkCanceled(local);
          if (file.getModificationStamp() != stamp) {
            throw new SVNException(Policy.bind("SVNCompareRevisionsInput.targetChanged"));
          }
          ByteArrayInputStream replacement = new ByteArrayInputStream(contents);
          if (file.exists()) {
            file.setContents(replacement, false, true, local);
          } else {
            file.create(replacement, false, local);
          }
        };
    workspace.run(write, file, IWorkspace.AVOID_UPDATE, progress.split(20));
  }

  static byte[] read(InputStream input, IProgressMonitor monitor) throws IOException {
    try (input) {
      checkCanceled(monitor);
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      byte[] buffer = new byte[16384];
      int count;
      while ((count = input.read(buffer)) != -1) {
        checkCanceled(monitor);
        output.write(buffer, 0, count);
      }
      checkCanceled(monitor);
      return output.toByteArray();
    }
  }

  private static SVNException missingContents() {
    return new SVNException(Policy.bind("SVNCompareRevisionsInput.errorReplacingMessage"));
  }

  private static void checkCanceled(IProgressMonitor monitor) {
    if (monitor.isCanceled()) throw new OperationCanceledException();
  }
}
