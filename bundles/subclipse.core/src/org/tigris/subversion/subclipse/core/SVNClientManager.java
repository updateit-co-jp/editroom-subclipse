/**
 * ***************************************************************************** Copyright (c) 2004,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
package org.tigris.subversion.subclipse.core;

import java.io.File;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;

/**
 * Handles the creation of SVNClients
 *
 * @author Cedric Chabanois (cchab at tigris.org)
 */
public class SVNClientManager {
  private static String DEFAULT_ADMIN_DIR = ".svn";
  private String svnAdminDir = null;
  private File configDir = null;
  private boolean fetchChangePathOnDemand = true;
  private ISVNClientAdapter cachedClient;

  public static final String UNABLE_TO_LOAD_DEFAULT_CLIENT = "Unable to load default SVN Client";

  public void startup(IProgressMonitor monitor) throws CoreException {}

  public void shutdown(IProgressMonitor monitor) throws CoreException {}

  /** @deprecated JavaHL is required. Retained as a no-op for compatibility. */
  @Deprecated
  public void setSvnClientInterface(String svnClientInterface) {}

  public String getSvnClientInterface() {
    return Activator.JAVAHL_CLIENT;
  }

  public String getSvnAdminDirectory() {
    if (svnAdminDir == null) return DEFAULT_ADMIN_DIR;
    return svnAdminDir;
  }

  /** Updates the configuration directory for future and already-cached clients. */
  public synchronized void setConfigDir(File configDir) {
    this.configDir = configDir;
    if (cachedClient != null) {
      try {
        cachedClient.setConfigDirectory(configDir);
      } catch (SVNClientException e) {
        SVNProviderPlugin.log(SVNException.wrapException(e));
      }
    }
  }

  /** Returns a native JavaHL client or reports the missing prerequisite. */
  public synchronized ISVNClientAdapter getSVNClient() throws SVNException {
    if (cachedClient != null) return cachedClient;

    Activator adapters = Activator.getDefault();
    ISVNClientAdapter client =
        adapters == null ? null : adapters.getClientAdapter(Activator.JAVAHL_CLIENT);
    if (client == null) {
      throw new SVNException(Policy.bind("SVNClientManager.javahlRequired")); //$NON-NLS-1$
    }
    setupClientAdapter(client);
    if (client.isThreadsafe()) cachedClient = client;
    return client;
  }

  private void setupClientAdapter(ISVNClientAdapter svnClient) throws SVNException {
    if (configDir != null) {
      try {
        svnClient.setConfigDirectory(configDir);
      } catch (SVNClientException e) {
        throw SVNException.wrapException(e);
      }
    }
    if (SVNProviderPlugin.getPlugin().getSvnPromptUserPassword() != null)
      svnClient.addPasswordCallback(SVNProviderPlugin.getPlugin().getSvnPromptUserPassword());
    if (svnAdminDir == null) svnAdminDir = svnClient.getAdminDirectoryName();
  }

  /** @return Returns the fetchChangePathOnDemand. */
  public boolean isFetchChangePathOnDemand() {
    return fetchChangePathOnDemand;
  }
  /** @param fetchChangePathOnDemand The fetchChangePathOnDemand to set. */
  public void setFetchChangePathOnDemand(boolean fetchChangePathOnDemand) {
    this.fetchChangePathOnDemand = fetchChangePathOnDemand;
  }

  public void returnSVNClient(ISVNClientAdapter client) {
    if (client == null || client.isThreadsafe()) return;
    // For non-threadsafe clients we are done with the object so
    // let it clean up any resources it has allocated.
    client.dispose();
    client = null;
  }
}
