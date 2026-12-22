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

import java.io.InputStream;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.team.core.TeamException;
import org.eclipse.ui.IStorageEditorInput;
import org.eclipse.ui.model.IWorkbenchAdapter;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.ui.editor.RemoteFileEditorInput;
import jp.updateit.subclipse.ui.editor.RemoteJavaEditorContext;

/** An editor input for a cvs annotation response */
public class RemoteAnnotationEditorInput extends RemoteFileEditorInput
    implements IWorkbenchAdapter, IStorageEditorInput {

  InputStream contents;

  /** Preserve the original public input API and its non-Java storage path. */
  public RemoteAnnotationEditorInput(ISVNRemoteFile file, InputStream contents) {
    this(file, contents, RemoteJavaEditorContext.plain(null));
  }

  public RemoteAnnotationEditorInput(ISVNRemoteFile file, InputStream contents, String editorId) {
    this(file, contents, RemoteJavaEditorContext.resolve(file, editorId, null));
  }

  RemoteAnnotationEditorInput(
      ISVNRemoteFile file, InputStream contents, RemoteJavaEditorContext.Decision context) {
    super(file, new NullProgressMonitor(), context);
    this.contents = contents;
  }

  protected void initializeStorage(ISVNRemoteFile file, IProgressMonitor monitor)
      throws TeamException {
    if (contents != null) {
      storage = localizeStorage(new RemoteAnnotationStorage(file, contents));
    }
  }

  /**
   * The annotated text belongs to the end revision chosen by the user, not to the revision of the
   * file, so an editor of the same file may show other lines and must not be reused.
   */
  @Override
  public boolean equals(Object o) {
    return this == o;
  }

  @Override
  public int hashCode() {
    return System.identityHashCode(this);
  }
}
