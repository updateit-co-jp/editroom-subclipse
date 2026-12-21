/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
// SPDX-License-Identifier: EPL-1.0
package properties;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.ui.svnproperties.SvnPropertiesView;

/**
 * Invoke run(window) on the UI thread of a disposable Eclipse workbench with a perspective open.
 * No working copy or SVN client is required. The first window's properties view is closed.
 */
public final class SvnPropertiesWindowTest {
  private static final class Reads {
    int count;

    ISVNLocalResource resource() {
      return (ISVNLocalResource)
          Proxy.newProxyInstance(
              ISVNLocalResource.class.getClassLoader(),
              new Class<?>[] {ISVNLocalResource.class},
              (proxy, method, args) -> {
                switch (method.getName()) {
                  case "getName":
                    return "test";
                  case "getStatus":
                    count++;
                    return LocalResourceStatus.NONE;
                  case "isManaged":
                    return false;
                  case "getIResource":
                    return ResourcesPlugin.getWorkspace().getRoot();
                  default:
                    throw new AssertionError(method);
                }
              });
    }
  }

  public static void run(IWorkbenchWindow first) throws Exception {
    IWorkbenchPage page = first.getActivePage();
    SvnPropertiesView a = (SvnPropertiesView) page.showView(SvnPropertiesView.VIEW_ID);
    IWorkbenchWindow second =
        first.getWorkbench().openWorkbenchWindow(page.getPerspective().getId(), page.getInput());
    try {
      IWorkbenchPage other = second.getActivePage();
      SvnPropertiesView b = (SvnPropertiesView) other.showView(SvnPropertiesView.VIEW_ID);
      Reads left = new Reads();
      Reads right = new Reads();
      a.showSvnProperties(left.resource());
      b.showSvnProperties(right.resource());
      left.count = right.count = 0;
      SvnPropertiesView.refreshView();
      if (left.count != 1 || right.count != 1) throw new AssertionError("Refresh both views");

      other.hideView(b);
      left.count = right.count = 0;
      SvnPropertiesView.refreshView();
      if (left.count != 1 || right.count != 0) throw new AssertionError("Refresh just the survivor");
    } finally {
      second.close();
      page.hideView(a);
    }
  }
}
