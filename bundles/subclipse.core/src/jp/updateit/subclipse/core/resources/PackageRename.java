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
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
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
 * the first move copies the old parent in SVN. The copied files are taken off the disk again, and
 * each following move puts the real one in place and deletes the old one from SVN.
 */
final class PackageRename {
  private static final AtomicReference<PackageRename> ACTIVE = new AtomicReference<>();

  private final IFolder source;
  private final IFolder destination;
  private boolean attempted;
  private boolean copied;

  private PackageRename(IFolder source, IFolder destination) {
    this.source = source;
    this.destination = destination;
  }

  static void begin(IFolder source, IFolder destination) {
    end();
    if (source.getLocation() == null
        || destination.getLocation() == null
        || source.getFullPath().isPrefixOf(destination.getFullPath())
        || destination.getFullPath().isPrefixOf(source.getFullPath())
        // Merging into an existing package is not a rename of the folder. This also
        // leaves case-only renames on case-insensitive file systems to the normal path.
        || Files.exists(path(destination), LinkOption.NOFOLLOW_LINKS)) {
      return;
    }
    ACTIVE.set(new PackageRename(source, destination));
  }

  /** Also called when the refactoring failed: whatever was not moved must not stay "missing". */
  static void end() {
    PackageRename rename = ACTIVE.getAndSet(null);
    if (rename != null && rename.copied) rename.deleteUnmoved();
  }

  /**
   * @return false if this is not part of an announced rename, or SVN has no copied node waiting for
   *     it; the caller then moves it as usual
   */
  static boolean move(
      ISVNClientAdapter client, IResource from, IResource to) throws SVNException {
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
      rename.copied = rename.copyParent(client);
    }
    if (!rename.copied) return false;

    Path oldPath = path(from);
    Path newPath = path(to);
    try {
      if (client.getSingleStatus(newPath.toFile()).getTextStatus() != SVNStatusKind.MISSING) {
        return false;
      }
      Files.move(oldPath, newPath);
      try {
        client.remove(new File[] {oldPath.toFile()}, true);
      } catch (SVNClientException e) {
        Files.move(newPath, oldPath);
        throw e;
      }
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } catch (IOException e) {
      throw failure(from, e);
    }
    return true;
  }

  static void refreshStatus(IResource resource) throws SVNException {
    var local = SVNWorkspaceRoot.getSVNResourceFor(resource);
    if (local instanceof ISVNLocalFolder folder) folder.refreshStatus(true);
    else local.refreshStatus();
  }

  private boolean copyParent(ISVNClientAdapter client) throws SVNException {
    Path oldPath = path(source);
    Path newPath = path(destination);
    try {
      ISVNStatus status = client.getSingleStatus(oldPath.toFile());
      SVNStatusKind kind = status.getTextStatus();
      // A folder that was never committed has no history to keep, unless it is itself a copy.
      if (kind != SVNStatusKind.NORMAL && kind != SVNStatusKind.MODIFIED && !status.isCopied()) {
        return false;
      }
      // JDT has already created the new folder, and may have put unversioned files in it. SVN
      // would copy into an existing folder instead of to it, so set that aside meanwhile.
      Path aside = Files.createTempDirectory(newPath.getParent(), ".subclipse-rename"); // $NON-NLS-1$
      Path created = aside.resolve(newPath.getFileName());
      boolean success = false;
      Files.move(newPath, created);
      try {
        client.copy(oldPath.toFile(), newPath.toFile());
        success = true;
      } catch (SVNClientException e) {
        // The rename itself can still go on, as it did before, without the parent's history.
        SVNProviderPlugin.log(IStatus.WARNING, e.getMessage(), e);
      } finally {
        deleteTree(newPath);
        Files.move(created, newPath);
        Files.delete(aside);
      }
      if (!success) return false;
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } catch (IOException e) {
      throw failure(source, e);
    }
    // SVN also adds missing parents of the new folder.
    for (IContainer parent = destination.getParent();
        parent instanceof IFolder;
        parent = parent.getParent()) {
      SVNWorkspaceRoot.getSVNFolderFor(parent).refreshStatus();
    }
    refreshStatus(destination);
    return true;
  }

  private void deleteUnmoved() {
    try {
      var repository = SVNWorkspaceRoot.getSVNFolderFor(source.getProject()).getRepository();
      ISVNClientAdapter client = repository.getSVNClient();
      try {
        OperationManager.getInstance().beginOperation(client);
        try {
          // Parents come before their children, and take them along.
          List<Path> deleted = new ArrayList<>();
          var statuses = client.getStatus(path(destination).toFile(), true, false);
          Arrays.sort(statuses, Comparator.comparing(s -> s.getFile().toPath()));
          for (ISVNStatus status : statuses) {
            Path file = status.getFile().toPath();
            if (status.getTextStatus() != SVNStatusKind.MISSING
                || deleted.stream().anyMatch(file::startsWith)) {
              continue;
            }
            client.remove(new File[] {file.toFile()}, true);
            deleted.add(file);
          }
          if (!deleted.isEmpty() && destination.exists()) refreshStatus(destination);
        } finally {
          OperationManager.getInstance().endOperation(false, null, false);
        }
      } finally {
        repository.returnSVNClient(client);
      }
    } catch (SVNException | SVNClientException e) {
      SVNProviderPlugin.log(IStatus.ERROR, e.getMessage(), e);
    }
  }

  private static void deleteTree(Path root) throws IOException {
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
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

  private static Path path(IResource resource) {
    return resource.getLocation().toFile().toPath();
  }

  private static SVNException failure(IResource resource, IOException e) {
    return new SVNException(
        IStatus.ERROR,
        TeamException.UNABLE,
        resource.getFullPath() + ": " + e, // $NON-NLS-1$
        e);
  }
}
