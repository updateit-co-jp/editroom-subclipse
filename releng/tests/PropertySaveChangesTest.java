/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
// SPDX-License-Identifier: EPL-1.0
package jp.updateit.subclipse.ui.actions;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.runtime.Path;

/** Standalone regression checks for the short-lived Save As change listener. */
public final class PropertySaveChangesTest {
  private static IResourceDelta delta(String path, int kind, int flags, IResourceDelta... children) {
    return (IResourceDelta)
        Proxy.newProxyInstance(
            IResourceDelta.class.getClassLoader(),
            new Class<?>[] {IResourceDelta.class},
            (p, method, args) ->
                switch (method.getName()) {
                  case "getKind" -> kind;
                  case "getFlags" -> flags;
                  case "getFullPath" -> new Path(path);
                  case "getAffectedChildren" -> children;
                  default -> throw new AssertionError(method);
                });
  }

  private static boolean changed(IResourceDelta... children) {
    PropertySaveChanges tracker = new PropertySaveChanges();
    IResourceChangeEvent event =
        (IResourceChangeEvent)
            Proxy.newProxyInstance(
                IResourceChangeEvent.class.getClassLoader(),
                new Class<?>[] {IResourceChangeEvent.class},
                (p, method, args) -> {
                  if (!method.getName().equals("getDelta")) throw new AssertionError(method);
                  return delta("/", IResourceDelta.CHANGED, 0, children);
                });
    tracker.resourceChanged(event);
    return tracker.mayHaveChanged(new Path("/p/out/file"));
  }

  public static void main(String[] args) {
    String file = "/p/out/file";
    if (changed()
        || changed(delta(file, IResourceDelta.CHANGED, IResourceDelta.MARKERS))
        || changed(delta("/p/output", IResourceDelta.REMOVED, 0))
        || changed(delta(file + "2", IResourceDelta.ADDED, 0))
        || !changed(delta(file, IResourceDelta.ADDED, 0))
        || !changed(delta(file, IResourceDelta.CHANGED, IResourceDelta.CONTENT))
        || !changed(delta(file, IResourceDelta.CHANGED, IResourceDelta.TYPE))
        || !changed(delta("/p/out", IResourceDelta.CHANGED, IResourceDelta.REPLACED))
        || !changed(delta("/p", IResourceDelta.REMOVED, 0))) {
      throw new AssertionError("Unexpected target change detection");
    }
    IResourceDelta[] large = new IResourceDelta[5000];
    for (int i = 0; i < large.length; i++) {
      large[i] = delta("/q/item" + i, IResourceDelta.ADDED, 0);
    }
    if (!changed(large)) throw new AssertionError("Uncertain target treated as unchanged");
    System.out.println("Property save: 10 change checks passed");
  }
}
