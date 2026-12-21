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
package jp.updateit.subclipse.ui.actions;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Iterator;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.viewers.IStructuredSelection;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNProperty;

/** ancestor to all actions that work on ISVNProperty objects */
public abstract class SVNPropertyAction extends SVNAction {

  /**
   * return the ISVNLocalResource associated to this property or null
   *
   * @param svnProperty
   * @return
   */
  protected ISVNLocalResource getSVNLocalResource(ISVNProperty svnProperty) {
    File file = svnProperty.getFile();
    if (file == null || !file.exists()) {
      return null;
    }

    // A project below the property path is not the target of the operation.
    IPath path = new Path(file.getAbsolutePath());
    for (IResource resource : SVNWorkspaceRoot.getResourcesFor(path, false)) {
      IPath location = resource.getLocation();
      if (resource.isAccessible()
          && location != null
          && location.toFile().equals(file.getAbsoluteFile())) {
        return SVNWorkspaceRoot.getSVNResourceFor(resource);
      }
    }
    return null;
  }

  /** The resource may disappear while an action or a modal dialog is open. */
  protected ISVNLocalResource requireTarget(ISVNProperty property, ISVNLocalResource original)
      throws InvocationTargetException {
    ISVNLocalResource target = getSVNLocalResource(property);
    if (target == null
        || (original != null && !target.getIResource().equals(original.getIResource()))) {
      throw new InvocationTargetException(
          new SVNException(Policy.bind("SVNPropertyAction.targetUnavailable"))); // $NON-NLS-1$
    }
    return target;
  }

  /** Returns the selected svn properties */
  protected ISVNProperty[] getSelectedSvnProperties() {
    ArrayList resources = null;
    if (selection instanceof IStructuredSelection && !selection.isEmpty()) {
      resources = new ArrayList();
      Iterator elements = ((IStructuredSelection) selection).iterator();
      while (elements.hasNext()) {
        Object next = elements.next();
        if (next instanceof ISVNProperty) {
          resources.add(next);
          continue;
        }
        if (next instanceof IAdaptable) {
          IAdaptable a = (IAdaptable) next;
          Object adapter = a.getAdapter(ISVNProperty.class);
          if (adapter instanceof ISVNProperty) {
            resources.add(adapter);
            continue;
          }
        }
      }
    }
    if (resources != null && !resources.isEmpty()) {
      ISVNProperty[] result = new ISVNProperty[resources.size()];
      resources.toArray(result);
      return result;
    }
    return new ISVNProperty[0];
  }
}
