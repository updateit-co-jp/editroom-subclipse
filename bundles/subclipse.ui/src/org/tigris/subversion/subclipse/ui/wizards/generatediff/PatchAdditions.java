/* SPDX-License-Identifier: EPL-1.0 */
package org.tigris.subversion.subclipse.ui.wizards.generatediff;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.tigris.subversion.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.subclipse.core.resources.SVNWorkspaceRoot;
import org.tigris.subversion.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Scope the temporary working-copy changes needed to diff unversioned files. */
final class PatchAdditions implements AutoCloseable {
  private record Staged(IResource item, File file) {}

  private final Map<ISVNRepositoryLocation, Deque<Staged>> added = new LinkedHashMap<>();

  // Add only the checked leaves and their missing ancestors, in parent-first order.
  static <T> Set<T> plan(T[] selected, T[] unversioned, UnaryOperator<T> parent) {
    Set<T> roots = new HashSet<>(Arrays.asList(unversioned));
    Set<T> result = new LinkedHashSet<>();
    if (roots.isEmpty()) return result;
    for (T resource : selected) {
      Deque<T> path = new ArrayDeque<>();
      for (T item = resource; item != null; item = parent.apply(item)) {
        path.addFirst(item);
        if (roots.contains(item)) {
          result.addAll(path);
          break;
        }
      }
    }
    return result;
  }

  void prepare(IResource[] selected, IResource[] unversioned, IProgressMonitor monitor)
      throws Exception {
    Map<ISVNRepositoryLocation, Set<IResource>> groups = new LinkedHashMap<>();
    for (IResource item : plan(selected, unversioned, IResource::getParent)) {
      PatchDestination.checkCanceled(monitor);
      ISVNRepositoryLocation repository =
          SVNWorkspaceRoot.getSVNResourceFor(item.getProject()).getRepository();
      groups.computeIfAbsent(repository, key -> new LinkedHashSet<>()).add(item);
    }
    for (var entry : groups.entrySet()) {
      ISVNRepositoryLocation repository = entry.getKey();
      Deque<Staged> staged = new ArrayDeque<>();
      added.put(repository, staged);
      ISVNClientAdapter client = repository.getSVNClient();
      try {
        // Direct file selection and Synchronize can omit unversioned parent folders.
        // JavaHL may add those implicitly, so stage them explicitly and track them too.
        Set<IResource> targets = entry.getValue();
        Set<IResource> checkedParents = new HashSet<>();
        for (IResource item : targets) {
          Deque<IResource> pending = new ArrayDeque<>();
          pending.add(item);
          IResource parent = item.getParent();
          while (parent != null && parent.getType() == IResource.FOLDER
              && !targets.contains(parent) && checkedParents.add(parent)) {
            PatchDestination.checkCanceled(monitor);
            if (parent.getLocation() == null) throw changed(parent);
            if (!canAdd(client.getSingleStatus(parent.getLocation().toFile()))) break;
            pending.addFirst(parent);
            parent = parent.getParent();
          }
          for (IResource add : pending) {
            PatchDestination.checkCanceled(monitor);
            if (add.getLocation() == null) throw changed(add);
            File file = add.getLocation().toFile();
            if (!canAdd(client.getSingleStatus(file))) throw changed(add);
            if (add.getType() == IResource.FILE) client.addFile(file);
            else client.addDirectory(file, false);
            staged.addFirst(new Staged(add, file));
          }
        }
      } finally {
        repository.returnSVNClient(client);
      }
    }
  }

  static boolean canAdd(ISVNStatus current) {
    return current != null && SVNStatusKind.UNVERSIONED.equals(current.getTextStatus());
  }

  static boolean canUndo(ISVNStatus current) {
    return current != null && SVNStatusKind.ADDED.equals(current.getTextStatus()) && !current.isCopied();
  }

  private static IOException changed(IResource item) {
    return new IOException(
        Policy.bind("GenerateSVNDiff.sourceChanged", item.getFullPath().toString()));
  }

  @Override
  public void close() throws Exception {
    Exception failure = null;
    for (var entry : added.entrySet()) {
      ISVNRepositoryLocation repository = entry.getKey();
      ISVNClientAdapter client = null;
      try {
        client = repository.getSVNClient();
        // Never recursively revert a folder: it might now contain someone else's work.
        for (Staged staged : entry.getValue()) {
          try {
            if (!canUndo(client.getSingleStatus(staged.file()))) throw changed(staged.item());
            client.revert(staged.file(), false);
            SVNWorkspaceRoot.getSVNResourceFor(staged.item()).refreshStatus();
          } catch (Exception error) {
            if (failure == null) failure = error;
            else failure.addSuppressed(error);
          }
        }
      } catch (Exception error) {
        if (failure == null) failure = error;
        else failure.addSuppressed(error);
      } finally {
        if (client != null) repository.returnSVNClient(client);
      }
    }
    if (failure != null) throw failure;
  }
}
