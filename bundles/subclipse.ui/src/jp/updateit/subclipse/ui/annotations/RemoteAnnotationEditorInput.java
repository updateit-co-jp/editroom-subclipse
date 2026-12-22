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

/** An editor input for a cvs annotation response */
public class RemoteAnnotationEditorInput extends RemoteFileEditorInput
    implements IWorkbenchAdapter, IStorageEditorInput {

  InputStream contents;

  public RemoteAnnotationEditorInput(ISVNRemoteFile file, InputStream contents) {
    super(file, new NullProgressMonitor());
    this.contents = contents;
  }

  protected void initializeStorage(ISVNRemoteFile file, IProgressMonitor monitor)
      throws TeamException {
    if (contents != null) {
      storage = new RemoteAnnotationStorage(file, contents);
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
