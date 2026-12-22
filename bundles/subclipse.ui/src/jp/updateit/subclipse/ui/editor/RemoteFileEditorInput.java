/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.editor;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import org.eclipse.core.resources.IEncodedStorage;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IStorage;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.team.core.TeamException;
import org.eclipse.team.core.variants.IResourceVariant;
import org.eclipse.ui.IPathEditorInput;
import org.eclipse.ui.IPersistableElement;
import org.eclipse.ui.IStorageEditorInput;
import org.eclipse.ui.model.IWorkbenchAdapter;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** An editor input for a file in a repository. */
public class RemoteFileEditorInput
    implements IWorkbenchAdapter, IStorageEditorInput, IPathEditorInput {
  private static final String JAVA_EDITOR_ID = "org.eclipse.jdt.ui.CompilationUnitEditor"; //$NON-NLS-1$
  private final ISVNRemoteFile file;
  private final boolean localStoragePath;
  protected IStorage storage;
  private File tempFile;

  /** Creates an editor input on the given file. */
  public RemoteFileEditorInput(ISVNRemoteFile file, IProgressMonitor monitor) {
    this(file, monitor, null);
  }

  /** The Java editor passes the storage path (not the editor input path) to its file buffer. */
  public static RemoteFileEditorInput forEditor(
      ISVNRemoteFile file, IProgressMonitor monitor, String editorId) {
    return new RemoteFileEditorInput(file, monitor, editorId);
  }

  protected RemoteFileEditorInput(ISVNRemoteFile file, IProgressMonitor monitor, String editorId) {
    this.file = file;
    this.localStoragePath = JAVA_EDITOR_ID.equals(editorId);
    try {
      initializeStorage(file, monitor);
    } catch (TeamException e) {
      // Log and continue
      SVNUIPlugin.log(e);
    }
  }

  /**
   * Initialize the strogae of this instance from the given file.
   *
   * @param file the file being displayed
   * @param monitor a progress monitor
   */
  protected void initializeStorage(ISVNRemoteFile file, IProgressMonitor monitor)
      throws TeamException {
    // Keep the remote cache identifier on the original storage. Only JDT needs a local path.
    storage = forEditor(((IResourceVariant) file).getStorage(monitor));
  }

  /** Give the storage a local path if the editor of this input needs one. */
  protected final IStorage forEditor(IStorage source) {
    if (!localStoragePath || source == null) return source;
    if (source instanceof IEncodedStorage encoded) return new LocalEncodedStorage(encoded);
    return new LocalPathStorage(source);
  }

  private class LocalPathStorage implements IStorage {
    private final IStorage source;

    LocalPathStorage(IStorage source) {
      this.source = source;
    }

    @Override
    public IPath getFullPath() {
      // Materialize on demand; getContents() below reads the source, not this path.
      // A failed materialization returns null, never the URL/revision cache identifier.
      return RemoteFileEditorInput.this.getPath();
    }

    @Override
    public InputStream getContents() throws CoreException {
      return source.getContents();
    }

    @Override
    public String getName() {
      return source.getName();
    }

    @Override
    public boolean isReadOnly() {
      return source.isReadOnly();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
      return adapter.isInstance(this) ? adapter.cast(this) : source.getAdapter(adapter);
    }
  }

  private final class LocalEncodedStorage extends LocalPathStorage implements IEncodedStorage {
    private final IEncodedStorage source;

    LocalEncodedStorage(IEncodedStorage source) {
      super(source);
      this.source = source;
    }

    @Override
    public String getCharset() throws CoreException {
      return source.getCharset();
    }
  }

  /**
   * Returns whether the editor input exists.
   *
   * <p>This method is primarily used to determine if an editor input should appear in the "File
   * Most Recently Used" menu. An editor input will appear in the list until the return value of
   * <code>exists</code> becomes <code>false</code> or it drops off the bottom of the list.
   *
   * @return <code>true</code> if the editor input exists; <code>false</code> otherwise
   */
  public boolean exists() {
    return true;
  }

  public boolean equals(Object o) {
    if (!(o instanceof RemoteFileEditorInput)) return false;
    RemoteFileEditorInput input = (RemoteFileEditorInput) o;
    return file.equals(input.file);
  }
  /**
   * Returns an object which is an instance of the given class associated with this object. Returns
   * <code>null</code> if no such object can be found.
   *
   * @param adapter the adapter class to look up
   * @return a object castable to the given class, or <code>null</code> if this object does not have
   *     an adapter for the given class
   */
  public Object getAdapter(Class adapter) {
    if (adapter == IWorkbenchAdapter.class) {
      return this;
    }
    return Platform.getAdapterManager().getAdapter(this, adapter);
  }
  /**
   * Returns the children of this object. When this object is displayed in a tree, the returned
   * objects will be this element's children. Returns an empty array if this object has no children.
   *
   * @param object The object to get the children for.
   */
  public Object[] getChildren(Object o) {
    return new Object[0];
  }
  /**
   * Returns the content type of the input. For instance, if the input wraps an <code>IFile</code>
   * the content type would be derived from the extension or mime type. If the input wraps another
   * object it may just be the object type. The content type is used for editor mapping.
   */
  public String getContentType() {
    String name = file.getName();
    return name.substring(name.lastIndexOf('.') + 1);
  }

  /**
   * Returns the image descriptor for this input.
   *
   * @return the image descriptor for this input
   */
  public ImageDescriptor getImageDescriptor() {
    IWorkbenchAdapter fileAdapter = (IWorkbenchAdapter) file.getAdapter(IWorkbenchAdapter.class);
    return fileAdapter == null ? null : fileAdapter.getImageDescriptor(file);
  }
  /** @see IWorkbenchAdapter#getImageDescriptor */
  public ImageDescriptor getImageDescriptor(Object object) {
    IWorkbenchAdapter fileAdapter = (IWorkbenchAdapter) file.getAdapter(IWorkbenchAdapter.class);
    return fileAdapter == null ? null : fileAdapter.getImageDescriptor(file);
  }
  /** @see IWorkbenchAdapter#getLabel */
  public String getLabel(Object o) {
    return file.getName();
  }

  /**
   * Returns the input name for display purposes. For instance, if the fully qualified input name is
   * "a\b\MyFile.gif" the return value for <code>getName</code> is "MyFile.gif".
   */
  public String getName() {
    String name = file.getName();
    SVNRevision.Number revision = file.getLastChangedRevision();
    return Policy.bind(
        "nameAndRevision",
        name,
        (revision != null) ? revision.toString() : ""); // $NON-NLS-1$ //$NON-NLS-2$
  }
  /**
   * Returns the logical parent of the given object in its tree. Returns <code>null</code> if there
   * is no parent, or if this object doesn't belong to a tree.
   *
   * @param object The object to get the parent for.
   */
  public Object getParent(Object o) {
    return null;
  }
  /*
   * Returns an interface used to persist the object.  If the editor input
   * cannot be persisted this method returns <code>null</code>.
   */
  public IPersistableElement getPersistable() {
    // not persistable
    return null;
  }
  /**
   * Returns the underlying IStorage object.
   *
   * @return an IStorage object.
   * @exception CoreException if this method fails
   */
  public IStorage getStorage() throws CoreException {
    if (storage == null) {
      initializeStorage(file, new NullProgressMonitor());
    }
    return storage;
  }
  /**
   * Returns the tool tip text for this editor input. This text is used to differentiate between two
   * input with the same name. For instance, MyClass.java in folder X and MyClass.java in folder Y.
   *
   * <p>The format of the path will vary with each input type. For instance, if the editor input is
   * of type <code>IFileEditorInput</code> this method should return the fully qualified resource
   * path. For editor input of other types it may be different.
   *
   * @return the tool tip text
   */
  public String getToolTipText() {
    SVNUrl url = file.getUrl();
    return url.toString();
  }

  /**
   * Returns the remote SVN file shown in this editor input.
   *
   * @return the remote file handle.
   */
  public ISVNRemoteFile getSVNRemoteFile() {
    return file;
  }

  public IPath getPath() {
    try {
      return new Path(writeToTempFile().getAbsolutePath());
    } catch (Exception e) {
      SVNUIPlugin.log(0, e.getMessage(), e);
    }
    return null;
  }

  /**
   * JDT also finds the Java project (and its class path) by looking for a workspace project name in
   * the segments of the storage path. Keep the matching URL segments as folders; since they name
   * existing projects they are valid local names, unlike the rest of the URL.
   */
  private File createCandidate(String suffix) throws IOException {
    java.nio.file.Path folder = null;
    if (localStoragePath) {
      Set<String> projects = new HashSet<>();
      for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
        if (project.isOpen()) projects.add(project.getName());
      }
      for (String segment : file.getUrl().getPathSegments()) {
        if (!projects.contains(segment)) continue;
        if (folder == null) {
          folder = Files.createTempDirectory("svn");
          folder.toFile().deleteOnExit();
        }
        folder = Files.createDirectory(folder.resolve(segment));
        folder.toFile().deleteOnExit();
      }
    }
    return (folder == null
            ? Files.createTempFile("svn", suffix)
            : Files.createTempFile(folder, "svn", suffix))
        .toFile();
  }

  public File writeToTempFile() throws IOException, CoreException {
    synchronized (this) {
      if (tempFile != null && tempFile.isFile()) return tempFile;
    }

    // Opening or reading the storage can require SVN access. Do not hold the cache lock.
    IStorage source = getStorage();
    if (source == null) throw new IOException(Policy.bind("RemoteFileEditorInput.noContents"));
    File candidate;
    try {
      candidate = createCandidate("." + getContentType());
    } catch (IOException e) {
      throw new IOException(Policy.bind("RemoteFileEditorInput.3") + e, e);
    }

    boolean published = false;
    try {
      try (InputStream input = source.getContents();
          OutputStream output = new BufferedOutputStream(Files.newOutputStream(candidate.toPath()))) {
        if (input == null) throw new IOException(Policy.bind("RemoteFileEditorInput.noContents"));
        input.transferTo(output);
      } catch (IOException e) {
        throw new IOException(Policy.bind("RemoteFileEditorInput.4") + e, e);
      }
      // Publish only after both streams have closed successfully.
      synchronized (this) {
        if (tempFile == null || !tempFile.isFile()) {
          candidate.deleteOnExit();
          tempFile = candidate;
          published = true;
        }
        return tempFile;
      }
    } finally {
      if (!published && !candidate.delete()) candidate.deleteOnExit();
    }
  }
}
