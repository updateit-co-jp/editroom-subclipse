/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.compare;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceRuleFactory;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.ISchedulingRule;
import jp.updateit.subclipse.core.ISVNRemoteResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.ui.Policy;

/** Fetch a revision without holding a workspace rule or exposing a partial read to the file. */
public final class RevisionReplacement {
  private RevisionReplacement() {}

  /** Load the chosen contents off the UI thread and write only to the original file version. */
  public static void apply(
      IFile file, long stamp, ISVNRemoteResource revision, IProgressMonitor monitor)
      throws CoreException {
    SubMonitor progress = SubMonitor.convert(monitor, 100);
    if (revision == null) throw missingContents();
    // The workspace can consider an external write synchronized if its modification
    // time is unchanged. Also compare the local bytes across the remote fetch.
    byte[] original = fingerprint(file, progress.split(10));
    IStorage storage = revision.getStorage(progress.split(50));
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
          if (file.getModificationStamp() != stamp
              || !Arrays.equals(original, fingerprint(file, local))) {
            throw new SVNException(Policy.bind("SVNCompareRevisionsInput.targetChanged"));
          }
          ByteArrayInputStream replacement = new ByteArrayInputStream(contents);
          if (file.exists()) {
            file.setContents(replacement, false, true, local);
          } else {
            file.create(replacement, false, local);
          }
        };
    workspace.run(
        write,
        writeRule(workspace.getRuleFactory(), file, stamp),
        IWorkspace.AVOID_UPDATE,
        progress.split(20));
  }

  // IFile.create may require the parent rule. A file that appears or disappears
  // during the fetch is rejected by the stamp check inside the rule.
  static ISchedulingRule writeRule(IResourceRuleFactory rules, IFile file, long stamp) {
    return stamp == IResource.NULL_STAMP ? rules.createRule(file) : rules.modifyRule(file);
  }

  static byte[] fingerprint(IFile file, IProgressMonitor monitor) throws CoreException {
    checkCanceled(monitor);
    if (!file.exists()) return null;
    try (InputStream input = file.getContents()) {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] buffer = new byte[16_384];
      int count;
      while ((count = input.read(buffer)) != -1) {
        checkCanceled(monitor);
        digest.update(buffer, 0, count);
      }
      checkCanceled(monitor);
      return digest.digest();
    } catch (IOException | NoSuchAlgorithmException e) {
      throw SVNException.wrapException(e);
    }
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
