/**
 * ***************************************************************************** Copyright (c) 2006
 * Subclipse project and others. All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0 which accompanies this
 * distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Eugene Kuleshov - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.mylyn;

import org.eclipse.mylyn.tasks.core.IRepositoryManager;
import org.eclipse.mylyn.tasks.core.TaskRepository;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

/**
 * The activator class controls the plug-in life cycle
 *
 * @author Eugene Kuleshov
 */
public class SubclipseTeamPlugin extends AbstractUIPlugin implements IStartup {

  public static final String PLUGIN_ID = "jp.updateit.subclipse.mylyn";

  private static SubclipseTeamPlugin plugin;

  public SubclipseTeamPlugin() {}

  public void earlyStartup() {
    // all done in start
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.runtime.Plugins#start(org.osgi.framework.BundleContext)
   */
  public void start(BundleContext context) throws Exception {
    super.start(context);
    plugin = this;
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.runtime.Plugin#stop(org.osgi.framework.BundleContext)
   */
  public void stop(BundleContext context) throws Exception {
    plugin = null;
    super.stop(context);
  }

  public static TaskRepository getRepository(String url, IRepositoryManager repositoryManager) {
    if (url == null) return null;
    TaskRepository best = null;
    int length = 0;
    for (TaskRepository repository : repositoryManager.getAllRepositories()) {
      String base = repository.getUrl();
      if (base != null && base.length() > length && matchesRepository(url, base)) {
        best = repository;
        length = base.length();
      }
    }
    return best;
  }

  // bugtraq:url may still contain the literal %BUGID% placeholder; it is not a parsed URI.
  private static boolean matchesRepository(String url, String base) {
    if (!url.startsWith(base)) return false;
    if (url.length() == base.length() || base.endsWith("/") || base.endsWith("#")) return true;
    char next = url.charAt(base.length());
    if (next == '/' || next == '?' || next == '#') return true;
    return base.contains("?")
        && (next == '&' || base.endsWith("?") || base.endsWith("&") || base.endsWith("="));
  }

  /**
   * Returns the shared instance
   *
   * @return the shared instance
   */
  public static SubclipseTeamPlugin getDefault() {
    return plugin;
  }
}
