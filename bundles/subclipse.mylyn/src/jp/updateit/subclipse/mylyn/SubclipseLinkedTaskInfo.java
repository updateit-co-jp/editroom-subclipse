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

import java.util.regex.PatternSyntaxException;
import org.eclipse.core.resources.IResource;
import org.eclipse.mylyn.internal.tasks.core.AbstractTask;
import org.eclipse.mylyn.internal.tasks.ui.TasksUiPlugin;
import org.eclipse.mylyn.tasks.core.TaskRepository;
import org.eclipse.mylyn.team.ui.AbstractTaskReference;
import org.eclipse.team.core.TeamException;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.internal.core.subscribers.CheckedInChangeSet;
import jp.updateit.subclipse.core.ISVNRemoteResource;
import jp.updateit.subclipse.core.ISVNResource;
import jp.updateit.subclipse.core.SVNClientManager;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.history.LogEntry;
import jp.updateit.subclipse.core.sync.SVNStatusSyncInfo;
import jp.updateit.subclipse.ui.settings.ProjectProperties;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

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
      } else if (svnResource != null) {
        props = getRemoteProperties(svnResource);
      }
      if (props != null) trackerUrl = props.getUrl();
    } catch (SVNException | SVNClientException ex) {
      // Project properties are optional. Keep links from the log message available.
    }

    String text = getText();
    if (text != null && !text.isEmpty()) {
      String[] urls = links(props, text);
      if (urls != null && urls.length > 0) taskFullUrl = urls[0];
    }
    initialized = true;
  }

  private static String[] links(ProjectProperties props, String text) {
    if (props != null && (props.getLogregex() == null || !props.getLogregex().isBlank())) {
      try {
        return props.getLinkList(text).getUrls();
      } catch (PatternSyntaxException ex) {
        // An invalid tracker expression must not hide URLs in the original comment.
      }
    }
    return ProjectProperties.getUrls(text).getUrls();
  }

  private static ProjectProperties getRemoteProperties(ISVNResource resource)
      throws SVNException, SVNClientException {
    if (resource.getUrl() == null) return null;
    SVNClientManager manager = SVNProviderPlugin.getPlugin().getSVNClientManager();
    ISVNClientAdapter client = manager.getSVNClient();
    try {
      ISVNProperty[] properties = client.getProperties(resource.getUrl());
      if (properties == null) return null;

      // Mylyn is optional and can be updated separately from the installed UI bundle.
      // Reuse its link parser, using only the existing ProjectProperties API.
      ProjectProperties props = new ProjectProperties();
      for (ISVNProperty property : properties) {
        switch (property.getName()) {
          case "bugtraq:url" -> props.setUrl(resolveTrackerUrl(resource, property.getValue()));
          case "bugtraq:message" -> props.setMessage(property.getValue());
          case "bugtraq:logregex" -> props.setLogregex(property.getValue());
          case "bugtraq:number" -> props.setNumber(Boolean.parseBoolean(property.getValue()));
          case "bugtraq:append" -> props.setAppend(Boolean.parseBoolean(property.getValue()));
        }
      }
      return props;
    } finally {
      manager.returnSVNClient(client);
    }
  }

  // Resolve the two relative forms without parsing or escaping the literal %BUGID% token.
  private static String resolveTrackerUrl(ISVNResource resource, String url) {
    if (url == null) return null;
    if (url.startsWith("^/")) {
      var repository = resource.getRepository();
      if (repository == null || repository.getUrl() == null) return null;
      SVNUrl root = repository.getUrl();
      String path = url.substring(1);
      while (path.startsWith("/../") && root.getParent() != null) {
        root = root.getParent();
        path = path.substring(3);
      }
      return root + path;
    }
    if (url.startsWith("/")) {
      String location = resource.getUrl().toString();
      int scheme = location.indexOf("://");
      if (scheme < 0) return null;
      int slash = location.indexOf('/', scheme + 3);
      return (slash < 0 ? location : location.substring(0, slash)) + url;
    }
    return url;
  }
}
