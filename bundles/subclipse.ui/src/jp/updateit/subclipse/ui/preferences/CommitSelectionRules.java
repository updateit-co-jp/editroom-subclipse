/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.preferences;

import java.util.HashSet;
import java.util.Set;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.core.synchronize.SyncInfoSet;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** Literal workspace project name plus project-relative folder. Not a filesystem path or a glob. */
public final class CommitSelectionRules {
  private final Set<String> folders = new HashSet<>();
  private int invalidLine;

  public CommitSelectionRules(String text) {
    int number = 0;
    for (String line : text.split("\\r\\n|\\n|\\r", -1)) {
      number++;
      if (line.isEmpty()) continue;
      String[] parts = line.split("/", -1);
      boolean valid = parts.length >= 2 && line.indexOf('\\') < 0 && line.indexOf(':') < 0;
      for (String part : parts) {
        valid &= !part.isEmpty() && part.strip().equals(part) && !part.equals(".")
            && !part.equals("..") && !part.equalsIgnoreCase(".svn")
            && part.chars().noneMatch(Character::isISOControl);
      }
      if (!valid) {
        invalidLine = number;
        folders.clear(); // A malformed imported preference must never deselect anything.
        return;
      }
      folders.add(line);
    }
  }

  public int invalidLine() { return invalidLine; }
  public boolean isEmpty() { return folders.isEmpty(); }

  public boolean initiallyUnchecked(IResource resource, LocalResourceStatus status, SyncInfoSet syncSet) {
    if (!matches(resource.getProject().getName(), resource.getProjectRelativePath().toString(),
        resource instanceof IContainer)) return false;
    if (syncSet != null) {
      SyncInfo info = syncSet.getSyncInfo(resource);
      if (info == null || SyncInfo.getDirection(info.getKind()) != SyncInfo.OUTGOING) return false;
      int change = SyncInfo.getChange(info.getKind());
      if (change != SyncInfo.ADDITION && change != SyncInfo.CHANGE) return false;
    }
    if (status == LocalResourceStatus.NONE || status.hasTreeConflict() || status.isPropConflicted()
        || status.isCopied() || status.getMovedFromAbspath() != null || status.getMovedToAbspath() != null) return false;
    SVNStatusKind text = status.getTextStatus();
    return status.isAdded() || status.isUnversioned() || status.isTextModified()
        || ((SVNStatusKind.NORMAL.equals(text) || SVNStatusKind.NONE.equals(text)) && status.isPropModified());
  }

  public boolean matches(String projectName, String relativePath, boolean isFolder) {
    if (relativePath.isEmpty()) return false;
    String path = projectName + "/" + relativePath;
    // The configured path denotes a directory: a file of the same name is not a match.
    if (isFolder && folders.contains(path)) return true;
    int end = path.lastIndexOf('/');
    while (end > projectName.length()) {
      if (folders.contains(path.substring(0, end))) return true;
      end = path.lastIndexOf('/', end - 1);
    }
    return false;
  }
}
