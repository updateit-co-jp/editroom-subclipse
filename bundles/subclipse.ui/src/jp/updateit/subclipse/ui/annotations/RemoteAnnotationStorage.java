/**
 * ***************************************************************************** Copyright (c) 2004,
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

package jp.updateit.subclipse.ui.annotations;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.eclipse.core.resources.IEncodedStorage;
import org.eclipse.core.resources.IResourceStatus;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.PlatformObject;
import org.eclipse.core.runtime.Status;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNAnnotations;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public class RemoteAnnotationStorage extends PlatformObject implements IEncodedStorage {

  private final InputStream contents;
  private final ISVNRemoteFile file;

  public RemoteAnnotationStorage(ISVNRemoteFile file, InputStream contents) {
    this.file = file;
    this.contents = contents;
  }

  /**
   * The adapter's line API supplies decoded text. Its legacy byte stream narrows each UTF-16
   * code unit to a single byte. Encode the annotation display as UTF-8, preserving the adapter's
   * one LF per reported line (including blank lines), without copying the whole file on the UI
   * thread. This is a display stream, not the original repository file's byte representation.
   */
  public static InputStream utf8Contents(ISVNAnnotations annotations) {
    return new Utf8Lines(annotations);
  }

  private static final class Utf8Lines extends InputStream {
    private final ISVNAnnotations annotations;
    private int nextLine;
    private byte[] bytes = {};
    private int offset;

    Utf8Lines(ISVNAnnotations annotations) {
      this.annotations = annotations;
    }

    private boolean hasByte() {
      if (offset < bytes.length) return true;
      if (nextLine >= annotations.numberOfLines()) return false;
      bytes = (annotations.getLine(nextLine++) + "\n").getBytes(StandardCharsets.UTF_8);
      offset = 0;
      return true;
    }

    @Override
    public int read() {
      return hasByte() ? bytes[offset++] & 0xff : -1;
    }

    @Override
    public int read(byte[] dest, int start, int length) {
      Objects.checkFromIndexSize(start, length, dest.length);
      if (length == 0) return 0;
      if (!hasByte()) return -1;
      int copied = Math.min(length, bytes.length - offset);
      System.arraycopy(bytes, offset, dest, start, copied);
      offset += copied;
      return copied;
    }

    @Override
    public void reset() {
      nextLine = 0;
      bytes = new byte[0];
      offset = 0;
    }
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.resources.IStorage#getContents()
   */
  public InputStream getContents() throws CoreException {
    if (contents instanceof Utf8Lines lines) return utf8Contents(lines.annotations);
    try {
      // Legacy callers provide a stream that can be reset to the beginning.
      contents.reset();
    } catch (IOException e) {
      SVNUIPlugin.log(SVNException.wrapException(e));
    }
    return contents;
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.resources.IEncodedStorage#getCharset()
   */
  public String getCharset() throws CoreException {
    if (contents instanceof Utf8Lines) return StandardCharsets.UTF_8.name();
    InputStream contents = getContents();
    try {
      String charSet = SVNUIPlugin.getCharset(getName(), contents);
      return charSet;
    } catch (IOException e) {
      throw new SVNException(
          new Status(
              IStatus.ERROR,
              SVNUIPlugin.ID,
              IResourceStatus.FAILED_DESCRIBING_CONTENTS,
              Policy.bind("RemoteAnnotationStorage.1", getFullPath().toString()),
              e)); //$NON-NLS-1$
    } finally {
      try {
        contents.close();
      } catch (IOException e1) {
        // Ignore
      }
    }
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.resources.IStorage#getFullPath()
   */
  public IPath getFullPath() {
    ISVNRepositoryLocation location = file.getRepository();
    SVNUrl repositoryUrl = location.getRepositoryRoot();
    String[] segments = repositoryUrl.getPathSegments();

    IPath path = new Path(null, "/");
    for (int i = 0; i < segments.length; i++) {
      path = path.append(segments[i]);
    }

    path = path.setDevice(repositoryUrl.getHost() + IPath.DEVICE_SEPARATOR);
    path = path.append(file.getRepositoryRelativePath());
    return path;
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.resources.IStorage#getName()
   */
  public String getName() {
    return file.getName();
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.resources.IStorage#isReadOnly()
   */
  public boolean isReadOnly() {
    return true;
  }
}
