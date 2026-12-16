package org.tigris.subversion.clientadapter;

import java.util.HashMap;
import java.util.Map;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;

public class AdapterManager {

  // Use the registration ID defined by the upstream JavaHL adapter. This avoids
  // instantiating old SVNKit and other unsupported extensions in existing profiles.
  private static final String JAVAHL_EXTENSION_ID =
      "org.tigris.subversion.clientadapter.javahl.svnclient"; //$NON-NLS-1$

  private Map<String, ISVNClientWrapper> clients;

  public synchronized Map<String, ISVNClientWrapper> getClientWrappers() {
    if (clients == null) {
      IExtensionRegistry registry = Platform.getExtensionRegistry();
      clients =
          loadJavaHlWrapper(
              registry.getConfigurationElementsFor("org.tigris.subversion.clientadapter.wrapper"));
    }
    return clients;
  }

  static Map<String, ISVNClientWrapper> loadJavaHlWrapper(IConfigurationElement[] elements) {
    Map<String, ISVNClientWrapper> result = new HashMap<String, ISVNClientWrapper>();
    for (IConfigurationElement element : elements) {
      String extensionId = element.getAttribute("id"); //$NON-NLS-1$
      if (!JAVAHL_EXTENSION_ID.equals(extensionId)) continue;
      try {
        ISVNClientWrapper wrapper =
            (ISVNClientWrapper) element.createExecutableExtension("class"); //$NON-NLS-1$
        if (Activator.JAVAHL_CLIENT.equals(wrapper.getAdapterID())) {
          wrapper.setDisplayName(element.getAttribute("name")); //$NON-NLS-1$
          result.put(Activator.JAVAHL_CLIENT, wrapper);
        }
      } catch (Exception e) {
        Activator.logClientError(extensionId, e);
      } catch (LinkageError e) {
        Activator.logClientError(extensionId, e);
      }
    }
    return result;
  }
}
