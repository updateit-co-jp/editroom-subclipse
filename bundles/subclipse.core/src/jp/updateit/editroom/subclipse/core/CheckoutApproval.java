/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;

/** Binds the checkout confirmation to a particular workspace registration and disk contents. */
public final class CheckoutApproval {
  private record Parent(Path location, Path real, Object key, FileTime created,
      CheckoutFolderSnapshot.AttributeReader reader) {
    static Parent capture(Path target, CheckoutFolderSnapshot.AttributeReader reader)
        throws IOException {
      Path location = target.getParent();
      while (location != null && Files.notExists(location, LinkOption.NOFOLLOW_LINKS)) {
        location = location.getParent();
      }
      if (location == null) throw new IOException("No checkout parent: " + target);
      Path real = location.toRealPath();
      BasicFileAttributes attrs = reader.read(real);
      if (!attrs.isDirectory() || CheckoutFolderSnapshot.isLink(attrs))
        throw new IOException("Not a checkout parent: " + real);
      return new Parent(location, real, attrs.fileKey(), attrs.creationTime(), reader);
    }

    void verify(Path target) throws IOException {
      Path current = location.toRealPath();
      BasicFileAttributes attrs = reader.read(current);
      if (!real.equals(current) || !attrs.isDirectory() || CheckoutFolderSnapshot.isLink(attrs)
          || !CheckoutFolderSnapshot.sameObject(key, created, attrs.fileKey(), attrs.creationTime()))
        throw CheckoutFolderSnapshot.changed(location);
      // A parent component absent at confirmation must not turn into a redirect.
      if (location.equals(target.getParent())) return;
      Path candidate = location;
      for (Path name : location.relativize(target.getParent())) {
        candidate = candidate.resolve(name);
        if (Files.notExists(candidate, LinkOption.NOFOLLOW_LINKS)) break;
        BasicFileAttributes intermediate = reader.read(candidate);
        if (!intermediate.isDirectory() || CheckoutFolderSnapshot.isLink(intermediate))
          throw CheckoutFolderSnapshot.changed(candidate);
      }
    }
  }

  private final IProject project;
  private final boolean registered;
  private final Path registeredPath;
  private final Path target;
  private final Parent parent;
  private final CheckoutFolderSnapshot snapshot;
  private final boolean confirmed;

  private CheckoutApproval(IProject project, boolean registered, Path registeredPath, Path target,
      Parent parent, CheckoutFolderSnapshot snapshot, boolean confirmed) {
    this.project = project;
    this.registered = registered;
    this.registeredPath = registeredPath;
    this.target = target;
    this.parent = parent;
    this.snapshot = snapshot;
    this.confirmed = confirmed;
  }

  public static CheckoutApproval capture(IProject project, IPath root, BooleanSupplier canceled)
      throws IOException {
    return capture(project, root, canceled, CheckoutFolderSnapshot::attributes);
  }

  // A per-approval test seam for providers such as Linux/JDK21 where creationTime may be mtime.
  static CheckoutApproval capture(IProject project, IPath root, BooleanSupplier canceled,
      CheckoutFolderSnapshot.AttributeReader reader) throws IOException {
    boolean registered = project.exists();
    Path registeredPath = location(project);
    Path target = target(project, root);
    Parent parent = Parent.capture(target, reader);
    CheckoutFolderSnapshot snapshot = CheckoutFolderSnapshot.capture(target, canceled, reader);
    parent.verify(target);
    return new CheckoutApproval(project, registered, registeredPath, target, parent, snapshot, false);
  }

  /** Call only for a target accepted by the confirmation UI (or not requiring a prompt). */
  public CheckoutApproval confirmed() {
    return new CheckoutApproval(project, registered, registeredPath, target, parent, snapshot, true);
  }

  public boolean isEmptyNewProject() {
    return registered && target.equals(registeredPath) && snapshot.isEmptyNewProject();
  }

  public boolean requiresConfirmation() {
    return registered || snapshot.exists();
  }

  public Path path() {
    return target;
  }

  public boolean existed() {
    return snapshot.exists();
  }

  public boolean registered() {
    return registered;
  }

  public Path registeredPath() {
    return registeredPath;
  }

  public void verify(IProject project, IPath root, BooleanSupplier canceled) throws IOException {
    if (!this.project.equals(project) || registered != project.exists()
        || !Objects.equals(registeredPath, location(project)) || !target.equals(target(project, root))
        || (requiresConfirmation() && !confirmed)) throw CheckoutFolderSnapshot.changed(target);
    parent.verify(target);
    snapshot.verify(target, canceled);
  }

  public void verifyContents(BooleanSupplier canceled) throws IOException {
    parent.verify(target);
    snapshot.verify(target, canceled);
  }

  public void verifyChild(Path path, BooleanSupplier canceled) throws IOException {
    parent.verify(target);
    Path child = path.toAbsolutePath().normalize();
    if (!child.startsWith(target)) throw CheckoutFolderSnapshot.changed(child);
    snapshot.verifySubtree(target, child, canceled);
  }

  /** Linked contents must not be passed to Eclipse's general recursive resource deletion. */
  public static final class LinkedContentException extends IOException {
    private static final long serialVersionUID = 1L;
    private final String path;

    public LinkedContentException(String path) {
      super("Linked resource cannot be safely removed during checkout: " + path);
      this.path = path;
    }

    public String path() {
      return path;
    }
  }

  /** Preflight every candidate before any registered project child is removed. */
  public void verifyChildren(Iterable<IResource> children, BooleanSupplier canceled) throws IOException {
    for (IResource child : children) {
      CheckoutFolderSnapshot.checkCanceled(canceled);
      if (child.isLinked(IResource.CHECK_ANCESTORS))
        throw new LinkedContentException(child.getFullPath().toString());
      if (child.getLocation() == null)
        throw new IOException("Checkout cannot verify resource path: " + child.getFullPath());
      verifyChild(child.getLocation().toFile().toPath(), canceled);
    }
  }

  public void deleteConfirmedFolder(BooleanSupplier canceled) throws IOException {
    if (!confirmed || !snapshot.exists()) throw CheckoutFolderSnapshot.changed(target);
    parent.verify(target);
    ExistingFolderCleanup.deleteConfirmed(target, snapshot, canceled, parent.key == null);
  }

  /** Refuse registered-project removals if the filesystem cannot identify its directories. */
  public void verifyRegisteredIdentity(BooleanSupplier canceled) throws IOException {
    if (parent.key != null && !snapshot.needsBirthTimeProof()) return;
    parent.verify(target);
    CheckoutFolderSnapshot.checkCanceled(canceled);
    Path probe = Files.createTempDirectory(target.getParent(), ".subclipse-checkout-");
    try {
      snapshot.verifyBirthTimeSupport(probe);
    } finally {
      Files.delete(probe); // Only the test directory; never recursively remove unexpected data.
    }
    CheckoutFolderSnapshot.checkCanceled(canceled);
  }

  public void verifyRoot(BooleanSupplier canceled) throws IOException {
    parent.verify(target);
    snapshot.verifyRoot(target, canceled);
  }

  /** Reserve a newly created/private checkout folder without silently accepting an obstruction. */
  public Reservation reserveEmptyFolder(BooleanSupplier canceled) throws IOException {
    parent.verify(target);
    Files.createDirectories(target.getParent());
    Files.createDirectory(target); // CREATE_NEW semantics: refuse an unexpected new directory.
    CheckoutFolderSnapshot created = CheckoutFolderSnapshot.capture(target, canceled, parent.reader);
    if (!created.isEmptyDirectory()) throw CheckoutFolderSnapshot.changed(target);
    return new Reservation(created);
  }

  public final class Reservation {
    private final CheckoutFolderSnapshot created;

    private Reservation(CheckoutFolderSnapshot created) {
      this.created = created;
    }

    public void verify(BooleanSupplier canceled) throws IOException {
      parent.verify(target);
      created.verify(target, canceled);
    }
  }

  public static Path defaultPath(IProject project) {
    return project.getParent().getLocation().toFile().toPath()
        .resolve(project.getName()).toAbsolutePath().normalize();
  }

  public static Path target(IProject project, IPath root) {
    if (root != null) return root.toFile().toPath().resolve(project.getName()).toAbsolutePath().normalize();
    Path registered = location(project);
    return registered != null ? registered : defaultPath(project);
  }

  private static Path location(IProject project) {
    IPath location = project.getLocation();
    return location == null ? null : location.toFile().toPath().toAbsolutePath().normalize();
  }
}
