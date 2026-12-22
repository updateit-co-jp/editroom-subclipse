/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.core.resources;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import jp.updateit.subclipse.core.ISVNLocalFolder;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.client.OperationManager;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.team.core.TeamException;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/**
 * A package that JDT is renaming together with its subpackages.
 *
 * <p>JDT creates the new parent folder and then moves its contents one by one, so the Team hook
 * alone cannot tell this from moving only some children. Once JDT has announced the whole rename,
 * the first move copies the old parent in SVN, and takes the copied files off the disk again. Each
 * move then only puts the real file in place.
 *
 * <p>The old folder stays as it is in SVN until JDT reports success. A rename that fails or is
 * cancelled can therefore be taken back completely: the files return from a backup, because JDT
 * edits them after moving them, and only the copy has to be reverted.
 */
final class PackageRename {
  private static final AtomicReference<PackageRename> ACTIVE = new AtomicReference<>();

  /** One moved or deleted path. The target is null for a deletion. */
  private record Change(Path from, Path to, Path backup, boolean versioned) {}

  private interface Task {
    void run(ISVNClientAdapter client) throws SVNException, SVNClientException, IOException;
  }

  private final IFolder source;
  private final IFolder destination;
  private final List<Change> changes = new ArrayList<>();
  private Object operation;
  private boolean attempted;
  private boolean copied;
  private Path backups;
  // What the copy changed besides the destination itself.
  private Path addedRoot;
  private Path deletedRoot;

  private PackageRename(IFolder source, IFolder destination) {
    this.source = source;
    this.destination = destination;
  }

  static void begin(IFolder source, IFolder destination) {
    ACTIVE.set(null);
    if (source.getLocation() == null
        || destination.getLocation() == null
        || source.getFullPath().isPrefixOf(destination.getFullPath())
        || destination.getFullPath().isPrefixOf(source.getFullPath())
        // Merging into an existing package is not a rename of the folder. This also
        // leaves case-only renames on case-insensitive file systems to the normal path.
        || exists(path(destination))) {
      return;
    }
    ACTIVE.set(new PackageRename(source, destination));
  }

  /** The operation whose end decides about the rename that has just been announced. */
  static void bind(Object operation) {
    PackageRename rename = ACTIVE.get();
    if (rename != null && rename.operation == null) rename.operation = operation;
  }

  /** Unrelated operations may end meanwhile, and must not touch the rename. */
  static void end(Object operation, boolean successful) {
    PackageRename rename = ACTIVE.get();
    if (rename == null || rename.operation != operation) return;
    ACTIVE.set(null);
    if (!rename.copied) return;
    if (successful) rename.finish();
    else rename.rollBack();
  }

  /** @return false if this is not part of an announced rename; the caller then moves as usual */
  static boolean move(IResource from, IResource to) throws SVNException {
    PackageRename rename = ACTIVE.get();
    if (rename == null
        // Without subpackages JDT moves the folder itself, which SVN already handles.
        || rename.source.equals(from)
        || !rename.source.getFullPath().isPrefixOf(from.getFullPath())
        || !rename
            .destination
            .getFullPath()
            .append(from.getFullPath().makeRelativeTo(rename.source.getFullPath()))
            .equals(to.getFullPath())) {
      return false;
    }
    if (!rename.attempted) {
      rename.attempted = true;
      rename.run(rename::copyParent);
    }
    if (!rename.copied) return false;
    rename.run(
        client -> {
          Path target = path(to);
          // Unversioned files have no node in the copy, and need nothing from SVN later.
          boolean versioned = kind(client, target) == SVNStatusKind.MISSING;
          Change change = rename.backUp(path(from), target, versioned);
          Files.move(change.from, change.to);
          rename.changes.add(change);
        });
    return true;
  }

  /** @return false if the caller has to delete as usual */
  static boolean delete(IResource resource) throws SVNException {
    PackageRename rename = ACTIVE.get();
    if (rename == null
        || !rename.copied
        // JDT also deletes parents of the old package that have become empty.
        || !(rename.source.getFullPath().isPrefixOf(resource.getFullPath())
            || resource.getFullPath().isPrefixOf(rename.source.getFullPath()))) {
      return false;
    }
    rename.run(
        client -> {
          Change change = rename.backUp(path(resource), null, true);
          rename.changes.add(change);
          deleteTree(change.from);
        });
    return true;
  }

  static void refreshStatus(IResource resource) throws SVNException {
    var local = SVNWorkspaceRoot.getSVNResourceFor(resource);
    if (local instanceof ISVNLocalFolder folder) folder.refreshStatus(true);
    else local.refreshStatus();
  }

  private void run(Task task) throws SVNException {
    var repository = SVNWorkspaceRoot.getSVNFolderFor(source.getProject()).getRepository();
    ISVNClientAdapter client = repository.getSVNClient();
    try {
      OperationManager.getInstance().beginOperation(client);
      try {
        task.run(client);
      } finally {
        OperationManager.getInstance().endOperation(false, null, false);
      }
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } catch (IOException e) {
      throw new SVNException(
          IStatus.ERROR,
          TeamException.UNABLE,
          source.getFullPath() + ": " + e + (backups == null ? "" : " (" + backups + ")"),
          e);
    } finally {
      repository.returnSVNClient(client);
    }
  }

  private void copyParent(ISVNClientAdapter client)
      throws SVNException, SVNClientException, IOException {
    Path oldPath = path(source);
    Path newPath = path(destination);
    ISVNStatus status = client.getSingleStatus(oldPath.toFile());
    SVNStatusKind kind = status.getTextStatus();
    // A folder that was never committed has no history to keep, unless it is itself a copy.
    if (kind != SVNStatusKind.NORMAL && kind != SVNStatusKind.MODIFIED && !status.isCopied()) {
      return;
    }
    // JDT has created folders for the first move. SVN would copy into an existing folder instead
    // of to it, so they have to go meanwhile. Never touch anything other than empty folders.
    if (!exists(newPath)) return;
    List<Path> folders;
    try (var files = Files.walk(newPath)) {
      folders = files.toList();
    }
    if (!folders.stream().allMatch(f -> Files.isDirectory(f, LinkOption.NOFOLLOW_LINKS))) return;

    backups =
        Files.createTempDirectory(
            SVNProviderPlugin.getPlugin().getStateLocation().toFile().toPath(),
            "package-rename"); // $NON-NLS-1$
    try {
      deleteTree(newPath);
      prepareParents(client, newPath);
      client.copy(oldPath.toFile(), newPath.toFile());
      deleteTree(newPath);
      for (Path folder : folders) Files.createDirectories(folder);
    } catch (SVNClientException | IOException e) {
      try {
        revertCopy(client);
        deleteTree(newPath);
        for (Path folder : folders) Files.createDirectories(folder);
      } catch (SVNClientException | IOException e2) {
        e.addSuppressed(e2);
        throw e;
      }
      deleteTree(backups);
      // Nothing has been moved yet: go on as before, without the history of the parent.
      SVNProviderPlugin.log(IStatus.WARNING, e.getMessage(), e);
      return;
    }
    copied = true;
    for (IContainer parent = destination.getParent();
        parent instanceof IFolder;
        parent = parent.getParent()) {
      SVNWorkspaceRoot.getSVNFolderFor(parent).refreshStatus();
    }
    refreshStatus(destination);
  }

  /** SVN adds missing parents itself, but cannot copy below one that is to be deleted. */
  private void prepareParents(ISVNClientAdapter client, Path newPath) throws SVNClientException {
    addedRoot = newPath;
    if (kind(client, newPath) == SVNStatusKind.DELETED) deletedRoot = newPath;
    List<Path> deleted = new ArrayList<>();
    Path project = source.getProject().getLocation().toFile().toPath();
    for (Path parent = newPath.getParent();
        !parent.equals(project);
        parent = parent.getParent()) {
      SVNStatusKind kind = kind(client, parent);
      if (kind == SVNStatusKind.DELETED) {
        deletedRoot = parent;
        deleted.add(0, parent);
      } else if (kind == SVNStatusKind.UNVERSIONED || kind == SVNStatusKind.NONE) {
        addedRoot = parent;
      }
    }
    // Undoing a rename gets here: take back the deletion of the parents, not of their contents.
    for (Path parent : deleted) client.revert(parent.toFile(), false);
  }

  private void revertCopy(ISVNClientAdapter client) throws SVNClientException {
    if (addedRoot == null) return;
    SVNStatusKind kind = kind(client, addedRoot);
    if (kind != SVNStatusKind.UNVERSIONED && kind != SVNStatusKind.NONE) {
      client.revert(addedRoot.toFile(), true);
    }
    if (deletedRoot != null) client.remove(new File[] {deletedRoot.toFile()}, true);
  }

  /**
   * SVN keeps unversioned files below a copy that it reverts, but deletes the copied folder itself
   * with everything in it. Such files are not ours, so take them out of its way.
   */
  private void revertCopyAround(ISVNClientAdapter client) throws SVNClientException, IOException {
    // Outside of everything that is reverted or deleted.
    Path top = deletedRoot != null && addedRoot.startsWith(deletedRoot) ? deletedRoot : addedRoot;
    Path aside = Files.createTempDirectory(top.getParent(), ".subclipse-rename"); // $NON-NLS-1$
    Path kept = aside.resolve(addedRoot.getFileName());
    Exception failed = null;
    try {
      Files.move(addedRoot, kept);
      revertCopy(client);
    } catch (SVNClientException | IOException e) {
      failed = e;
    }
    try {
      if (exists(kept)) {
        Files.createDirectories(addedRoot.getParent());
        Files.move(kept, addedRoot);
      }
      Files.delete(aside);
    } catch (IOException e) {
      if (failed != null) e.addSuppressed(failed);
      throw new IOException("Files kept in " + kept + ": " + e, e); // $NON-NLS-1$
    }
    if (failed instanceof SVNClientException e) throw e;
    if (failed instanceof IOException e) throw e;
  }

  private void finish() {
    try {
      run(
          client -> {
            List<Path> paths = new ArrayList<>();
            for (Change change : changes) if (change.versioned) paths.add(change.from);
            // Whatever JDT did not move must not stay in the copy as "missing".
            for (ISVNStatus status : client.getStatus(path(destination).toFile(), true, false)) {
              if (status.getTextStatus() == SVNStatusKind.MISSING) {
                paths.add(status.getFile().toPath());
              }
            }
            // Parents come before their children, and take them along.
            paths.sort(Comparator.naturalOrder());
            List<Path> done = new ArrayList<>();
            for (Path path : paths) {
              if (done.stream().anyMatch(path::startsWith)) continue;
              // Also leaves alone what has been put back at the old place meanwhile.
              if (kind(client, path) != SVNStatusKind.MISSING) continue;
              client.remove(new File[] {path.toFile()}, true);
              done.add(path);
            }
            deleteTree(backups);
          });
      refresh();
    } catch (CoreException e) {
      SVNProviderPlugin.log(IStatus.ERROR, e.getMessage(), e);
    }
  }

  private void rollBack() {
    try {
      run(
          client -> {
            IOException failed = null;
            for (int i = changes.size() - 1; i >= 0; i--) {
              Change change = changes.get(i);
              try {
                // Restore before deleting anything, and go on with the others if one fails.
                copyTree(change.backup, change.from);
                if (change.to != null) deleteTree(change.to);
              } catch (IOException e) {
                if (failed == null) failed = e;
                else failed.addSuppressed(e);
              }
            }
            // The message names the backups, which stay. So does the copy, with the files in it.
            if (failed != null) throw failed;
            // The new folder did not exist before; keep it only if something else is in there.
            deleteEmptyFolders(addedRoot);
            if (exists(addedRoot)) revertCopyAround(client);
            else revertCopy(client);
            deleteTree(backups);
          });
      source.getProject().refreshLocal(IResource.DEPTH_INFINITE, null);
      refresh();
    } catch (CoreException e) {
      SVNProviderPlugin.log(IStatus.ERROR, e.getMessage(), e);
    }
  }

  private void refresh() throws SVNException {
    SVNProviderPlugin.getPlugin()
        .getStatusCacheManager()
        .refreshStatus(source.getProject(), true);
    SVNProviderPlugin.broadcastModificationStateChanges(new IResource[] {source.getProject()});
  }

  private Change backUp(Path from, Path to, boolean versioned) throws IOException {
    Path backup = backups.resolve(Integer.toString(changes.size()));
    // An earlier attempt may have failed after this point, without being recorded.
    deleteTree(backup);
    copyTree(from, backup);
    return new Change(from, to, backup, versioned);
  }

  private static SVNStatusKind kind(ISVNClientAdapter client, Path path)
      throws SVNClientException {
    return client.getSingleStatus(path.toFile()).getTextStatus();
  }

  private static void copyTree(Path from, Path to) throws IOException {
    Files.walkFileTree(
        from,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes)
              throws IOException {
            Files.createDirectories(to.resolve(from.relativize(folder).toString()));
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
              throws IOException {
            Path target = file.equals(from) ? to : to.resolve(from.relativize(file).toString());
            // Fails rather than replaces: anything already there is not ours.
            Files.copy(
                file,
                target,
                StandardCopyOption.COPY_ATTRIBUTES,
                LinkOption.NOFOLLOW_LINKS);
            return FileVisitResult.CONTINUE;
          }
        });
  }

  private static void deleteEmptyFolders(Path root) throws IOException {
    if (!exists(root)) return;
    List<Path> files;
    try (var walk = Files.walk(root)) {
      files = walk.sorted(Comparator.reverseOrder()).toList();
    }
    for (Path file : files) {
      if (!Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) continue;
      try (var children = Files.list(file)) {
        if (children.findAny().isPresent()) continue;
      }
      Files.delete(file);
    }
  }

  private static void deleteTree(Path root) throws IOException {
    if (!exists(root)) return;
    Files.walkFileTree(
        root,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
              throws IOException {
            // Windows refuses to delete read-only files, such as those with svn:needs-lock.
            if (File.separatorChar == '\\') file.toFile().setWritable(true);
            Files.delete(file);
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult postVisitDirectory(Path directory, IOException e)
              throws IOException {
            if (e != null) throw e;
            Files.delete(directory);
            return FileVisitResult.CONTINUE;
          }
        });
  }

  private static boolean exists(Path path) {
    return Files.exists(path, LinkOption.NOFOLLOW_LINKS);
  }

  private static Path path(IResource resource) {
    return resource.getLocation().toFile().toPath();
  }
}
