/**
 * ***************************************************************************** Copyright (c) 2005,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
package jp.updateit.subclipse.ui.repository;

import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerFilter;
import jp.updateit.subclipse.core.ISVNRemoteFile;

public class RepositoryFilters {
  public static final ViewerFilter FOLDERS_ONLY =
      new ViewerFilter() {
        public boolean select(Viewer viewer, Object parentElement, Object element) {
          return !(element instanceof ISVNRemoteFile);
        }
      };
}
