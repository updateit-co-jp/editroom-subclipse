package org.tigris.subversion.clientadapter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Plugin;
import org.eclipse.core.runtime.Status;
import org.osgi.framework.BundleContext;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;

/** The activator class controls the plug-in life cycle */
public class Activator extends Plugin {

  // The plug-in ID
  public static final String PLUGIN_ID = "org.tigris.subversion.clientadapter";

  public static final String LOAD_ERROR_HANDLERS =
      "org.tigris.subversion.clientadapter.loadErrorHandlers";

  // The shared instance
  private static Activator plugin;

  private AdapterManager adapterManager;

  // cache of available wrappers
  private Map<String, ISVNClientWrapper> wrappers;

  private ILoadErrorHandler[] loadErrorHandlers;

  /** The constructor */
  public Activator() {}

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.runtime.Plugins#start(org.osgi.framework.BundleContext)
   */
  public void start(BundleContext context) throws Exception {
    super.start(context);
    adapterManager = new AdapterManager();
    plugin = this;
  }

  /*
   * (non-Javadoc)
   * @see org.eclipse.core.runtime.Plugin#stop(org.osgi.framework.BundleContext)
   */
  public void stop(BundleContext context) throws Exception {
    plugin = null;
    adapterManager = null;
    super.stop(context);
  }

  public ISVNClientWrapper getClientWrapper(String id) {
    if (id == null) return null;
    if (wrappers == null) wrappers = adapterManager.getClientWrappers();
    ISVNClientWrapper wrapper = wrappers.get(id);
    try {
      return wrapper != null && wrapper.isAvailable() ? wrapper : null;
    } catch (LinkageError e) {
      logClientError(id, e);
      return null;
    }
  }

  public ISVNClientAdapter getClientAdapter(String id) {
    if (id == null) return getAnyClientAdapter();
    ISVNClientWrapper wrapper = getClientWrapper(id);
    if (wrapper == null) return null;
    try {
      return wrapper.getAdapter();
    } catch (LinkageError e) {
      // Some wrappers first link the native library when creating the client.
      logClientError(id, e);
      return null;
    }
  }

  public ISVNClientAdapter getAnyClientAdapter() {
    if (wrappers == null) wrappers = adapterManager.getClientWrappers();
    for (String id : wrappers.keySet()) {
      if (id == null) continue;
      ISVNClientAdapter adapter = getClientAdapter(id);
      if (adapter != null) return adapter;
    }
    return null;
  }

  static void logClientError(String id, Throwable error) {
    Activator active = getDefault();
    if (active != null) {
      active.getLog().log(
          new Status(IStatus.ERROR, PLUGIN_ID, "Unable to load SVN client adapter: " + id, error));
    }
  }

  /**
   * Get all available client wrappers. This method also always refreshes the internal cache. In
   * theory perhaps a new wrapper could be installed after plugin is started
   *
   * @return
   */
  public ISVNClientWrapper[] getAllClientWrappers() {
    wrappers = adapterManager.getClientWrappers();
    return wrappers.values().toArray(new ISVNClientWrapper[wrappers.size()]);
  }

  /**
   * Returns the shared instance
   *
   * @return the shared instance
   */
  public static Activator getDefault() {
    return plugin;
  }

  public void handleLoadErrors(ISVNClientWrapper clientWrapper) {
    try {
      loadErrorHandlers = getLoadErrorHandlers();
      if (loadErrorHandlers != null) {
        for (int i = 0; i < loadErrorHandlers.length; i++) {
          loadErrorHandlers[i].handleLoadError(clientWrapper);
        }
      }
    } catch (Exception e) {
    }
  }

  private ILoadErrorHandler[] getLoadErrorHandlers() throws Exception {
    if (loadErrorHandlers == null) {
      List handlerList = new ArrayList();
      IExtensionRegistry extensionRegistry = Platform.getExtensionRegistry();
      IConfigurationElement[] configurationElements =
          extensionRegistry.getConfigurationElementsFor(LOAD_ERROR_HANDLERS);
      for (int i = 0; i < configurationElements.length; i++) {
        IConfigurationElement configurationElement = configurationElements[i];
        ILoadErrorHandler handler =
            (ILoadErrorHandler)
                configurationElement.createExecutableExtension("class"); // $NON-NLS-1$
        handlerList.add(handler);
      }
      loadErrorHandlers = new ILoadErrorHandler[handlerList.size()];
      handlerList.toArray(loadErrorHandlers);
    }
    return loadErrorHandlers;
  }
}
