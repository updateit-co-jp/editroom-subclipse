/**
 * ***************************************************************************** Copyright (c) 2006
 * Subclipse project and others. All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0 which accompanies this
 * distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Eugene Kuleshov - initial API and implementation
 * ****************************************************************************
 */
package org.tigris.subversion.subclipse.mylyn;

import org.eclipse.core.resources.IResource;
import org.eclipse.mylyn.internal.tasks.core.AbstractTask;
import org.eclipse.mylyn.internal.tasks.ui.TasksUiPlugin;
import org.eclipse.mylyn.tasks.core.TaskRepository;
import org.eclipse.mylyn.team.ui.AbstractTaskReference;
import org.eclipse.team.core.TeamException;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.internal.core.subscribers.CheckedInChangeSet;
import org.tigris.subversion.subclipse.core.ISVNRemoteResource;
import org.tigris.subversion.subclipse.core.ISVNResource;
import org.tigris.subversion.subclipse.core.SVNClientManager;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.SVNProviderPlugin;
import org.tigris.subversion.subclipse.core.history.LogEntry;
import org.tigris.subversion.subclipse.core.sync.SVNStatusSyncInfo;
import org.tigris.subversion.subclipse.ui.settings.ProjectProperties;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;

/**
 * <code>ILinkedTaskInfo</code> implementation for lazy loading of the Subversion info.
 *
 * @author Eugene Kuleshov
 */
class SubclipseLinkedTaskInfo extends AbstractTaskReference {
  private IResource resource;
  private CheckedInChangeSet changeSet;
  private LogEntry logEntry;

  private boolean initialized;
  private String trackerUrl;
  private String taskFullUrl;
  private String comment;

  SubclipseLinkedTaskInfo(IResource resource, CheckedInChangeSet changeSet) {
    this.resource = resource;
    this.changeSet = changeSet;
  }

  SubclipseLinkedTaskInfo(LogEntry logEntry) {
    this.logEntry = logEntry;
    this.comment = logEntry.getComment();
  }

  public String getRepositoryUrl() {
    init();
    if (trackerUrl == null) return null;
    TaskRepository repository =
        SubclipseTeamPlugin.getRepository(trackerUrl, TasksUiPlugin.getRepositoryManager());
    return repository == null ? null : repository.getRepositoryUrl();
  }

  public String getTaskUrl() {
    init();
    return taskFullUrl;
  }

  public AbstractTask getTask() {
    return null;
  }

  public String getTaskId() {
    return null;
  }

  public String getText() {
    if (comment == null && changeSet != null) comment = readChangeSetComment();
    return comment;
  }

  private String readChangeSetComment() {
    // The synchronization view can remove a member after Mylyn has adapted the set.
    SyncInfo info = changeSet.getSyncInfoSet().getSyncInfo(resource);
    if (!(info instanceof SVNStatusSyncInfo)
        || !(info.getRemote() instanceof ISVNRemoteResource remote)) {
      return changeSet.getComment();
    }
    try {
      SVNRevision rev = remote.getLastChangedRevision();
      if (rev == null) return changeSet.getComment();
      ISVNLogMessage[] messages =
          remote.getLogMessages(rev, rev, SVNRevision.START, false, false, 1, false);
      if (messages != null && messages.length > 0 && messages[0] != null) {
        String full = messages[0].getMessage();
        if (full != null) return full;
      }
    } catch (TeamException ex) {
      // The change set already has a comment even if the full log is unavailable.
    }
    return changeSet.getComment();
  }

  private void init() {
    // TaskFinder asks for both URLs. A missing repository or link is a valid result.
    if (initialized) return;

    ProjectProperties props = null;
    try {
      ISVNResource svnResource = logEntry == null ? null : logEntry.getResource();
      IResource local = svnResource == null ? resource : svnResource.getResource();
      if (local != null
          && (changeSet == null || changeSet.getSyncInfoSet().getSyncInfo(local) != null)) {
        props = ProjectProperties.getProjectProperties(local);
        if (props != null) trackerUrl = props.getUrl();
      } else if (svnResource != null) {
        trackerUrl = getRemoteTrackerUrl(svnResource);
      }
    } catch (SVNException | SVNClientException ex) {
      // Project properties are optional. Keep links from the log message available.
    }

    String text = getText();
    if (text != null && !text.isEmpty()) {
      String[] urls =
          props == null
              ? ProjectProperties.getUrls(text).getUrls()
              : props.getLinkList(text).getUrls();
      if (urls != null && urls.length > 0) taskFullUrl = urls[0];
    }
    initialized = true;
  }

  private static String getRemoteTrackerUrl(ISVNResource resource)
      throws SVNException, SVNClientException {
    if (resource.getUrl() == null) return null;
    SVNClientManager manager = SVNProviderPlugin.getPlugin().getSVNClientManager();
    ISVNClientAdapter client = manager.getSVNClient();
    try {
      ISVNProperty[] properties = client.getProperties(resource.getUrl());
      if (properties != null) {
        for (ISVNProperty property : properties) {
          if ("bugtraq:url".equals(property.getName())) return property.getValue();
        }
      }
      return null;
    } finally {
      manager.returnSVNClient(client);
    }
  }
}
