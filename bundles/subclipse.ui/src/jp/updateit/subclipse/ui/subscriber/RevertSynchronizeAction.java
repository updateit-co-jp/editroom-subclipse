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

package jp.updateit.subclipse.ui.subscriber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.team.core.synchronize.FastSyncInfoFilter;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.ui.synchronize.ISynchronizeModelElement;
import org.eclipse.team.ui.synchronize.ISynchronizePageConfiguration;
import org.eclipse.team.ui.synchronize.SynchronizeModelAction;
import org.eclipse.team.ui.synchronize.SynchronizeModelOperation;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.core.util.Util;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.SVNUIPlugin;

public class RevertSynchronizeAction extends SynchronizeModelAction {
  private String url;

  @SuppressWarnings("rawtypes")
  private HashMap statusMap;

  public RevertSynchronizeAction(String text, ISynchronizePageConfiguration configuration) {
    super(text, configuration);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.ui.synchronize.SynchronizeModelAction#getSyncInfoFilter()
   */
  protected FastSyncInfoFilter getSyncInfoFilter() {
    return new FastSyncInfoFilter() {
      @SuppressWarnings("rawtypes")
      public boolean select(SyncInfo info) {
        SyncInfoDirectionFilter outgoingFilter =
            new SyncInfoDirectionFilter(new int[] {SyncInfo.OUTGOING, SyncInfo.CONFLICTING});
        if (!outgoingFilter.select(info)) return false;
        IStructuredSelection selection = getStructuredSelection();
        Iterator iter = selection.iterator();
        boolean removeUnAdded =
            SVNUIPlugin.getPlugin()
                .getPreferenceStore()
                .getBoolean(ISVNUIConstants.PREF_REMOVE_UNADDED_RESOURCES_ON_REPLACE);

        while (iter.hasNext()) {
          ISynchronizeModelElement element = (ISynchronizeModelElement) iter.next();
          IResource resource = element.getResource();
          if (resource == null) continue;
          if (resource.isLinked()) return false;
          if (!removeUnAdded) {
            ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
            try {
              if (!svnResource.isManaged()) return false;
            } catch (SVNException e) {
              return false;
            }
          }
        }
        return true;
      }
    };
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  protected SynchronizeModelOperation getSubscriberOperation(
      ISynchronizePageConfiguration configuration, IDiffElement[] elements) {
    statusMap = new HashMap();
    url = null;
    IStructuredSelection selection = getStructuredSelection();
    if (selection.size() == 1) {
      ISynchronizeModelElement element = (ISynchronizeModelElement) selection.getFirstElement();
      IResource resource = element.getResource();
      if (resource != null) {
        ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
        try {
          url = svnResource.getStatus().getUrlString();
          if ((url == null) || (resource.getType() == IResource.FILE))
            url = Util.getParentUrl(svnResource);
        } catch (SVNException e) {
          SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        }
      }
    }
    List selectedResources = new ArrayList(elements.length);
    for (int i = 0; i < elements.length; i++) {
      if (elements[i] instanceof ISynchronizeModelElement) {
        selectedResources.add(((ISynchronizeModelElement) elements[i]).getResource());
      }
    }
    IResource[] resources = new IResource[selectedResources.size()];
    selectedResources.toArray(resources);

    for (IResource resource : resources) {
      ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
      if (svnResource != null) {
        try {
          if (resource instanceof IContainer) {
            statusMap.put(resource, svnResource.getStatus().getPropStatus());
          } else {
            statusMap.put(resource, svnResource.getStatus().getTextStatus());
          }
        } catch (SVNException e) {
          // ignore
        }
      }
    }

    return new RevertSynchronizeOperation(configuration, elements, url, resources, statusMap);
  }
}
