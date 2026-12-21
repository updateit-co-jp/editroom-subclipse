/**
 * ***************************************************************************** copied from:
 * org.eclipse.ui.internal.dialogs.ContainerCheckedTreeViewer
 *
 * <p>Copyright (c) 2000, 2003 IBM Corporation and others. All rights reserved. This program and the
 * accompanying materials are made available under the terms of the Common Public License v1.0 which
 * accompanies this distribution, and is available at http://www.eclipse.org/legal/cpl-v10.html
 *
 * <p>Contributors: IBM Corporation - initial API and implementation
 * *****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
// Update It: the former in-tree implementation is replaced by the public workbench viewer.
package jp.updateit.subclipse.ui.internal;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Tree;

/**
 * Retain the original constructor descriptors for clients of the exported UI package.
 * The Eclipse workbench owns the checkbox and expansion behavior.
 */
public class ContainerCheckedTreeViewer extends org.eclipse.ui.dialogs.ContainerCheckedTreeViewer {
  public ContainerCheckedTreeViewer(Composite parent) {
    super(parent);
  }

  public ContainerCheckedTreeViewer(Composite parent, int style) {
    super(parent, style);
  }

  public ContainerCheckedTreeViewer(Tree tree) {
    super(tree);
  }

  @Override
  public void setCheckedElements(Object[] elements) {
    // A partially checked parent is already "checked" to the workbench. Clear the
    // previous scope so that selecting that same parent also selects its children.
    super.setCheckedElements(new Object[0]);
    setGrayedElements(new Object[0]);
    if (elements.length > 0) super.setCheckedElements(elements);
  }
}
