/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.wizards.generatediff;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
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
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Scope the temporary working-copy changes needed to diff unversioned files. */
final class PatchAdditions implements AutoCloseable {
  private record Staged(IResource item, File file, Map<String, ByteBuffer> properties) {}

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
            // An add may set auto-properties (for example svn:mime-type for a binary file).
            // Only revert a path if those properties still match our own addition.
            staged.addFirst(new Staged(add, file, readProperties(client, add, file)));
          }
        }
      } finally {
        repository.returnSVNClient(client);
      }
    }
  }

  static Map<String, ByteBuffer> snapshot(ISVNProperty[] properties) throws IOException {
    if (properties == null) throw new IOException();
    if (properties.length == 0) return Map.of();
    Map<String, ByteBuffer> values = new LinkedHashMap<>();
    for (ISVNProperty property : properties) {
      if (property == null || property.getName() == null) throw new IOException();
      byte[] data = property.getData();
      if (data == null || values.containsKey(property.getName())) throw new IOException();
      values.put(property.getName(), ByteBuffer.wrap(data.clone()).asReadOnlyBuffer());
    }
    return Map.copyOf(values);
  }

  private static Map<String, ByteBuffer> readProperties(
      ISVNClientAdapter client, IResource item, File file) throws IOException {
    try {
      return snapshot(client.getProperties(file));
    } catch (IOException | SVNClientException error) {
      throw propertiesChanged(item, error);
    }
  }

  private static IOException propertiesChanged(IResource item, Exception cause) {
    IOException error =
        new IOException(
            Policy.bind("GenerateSVNDiff.propertiesChanged", item.getFullPath().toString()), cause);
    try {
      // The temporary addition was retained. Do not keep showing the old unversioned status.
      SVNWorkspaceRoot.getSVNResourceFor(item).refreshStatus();
    } catch (Exception refresh) {
      error.addSuppressed(refresh);
    }
    return error;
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
            if (!staged.properties().equals(readProperties(client, staged.item(), staged.file()))) {
              throw propertiesChanged(staged.item(), null);
            }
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
