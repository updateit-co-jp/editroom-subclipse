/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.ui.editor;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.ui.IEditorPart;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Keeps JDT's implicit storage-path lookup consistent with the actual working copy. */
public final class RemoteJavaEditorContext {
  public static final String JAVA_EDITOR = "org.eclipse.jdt.ui.CompilationUnitEditor"; //$NON-NLS-1$
  public static final String TEXT_EDITOR = "org.eclipse.ui.DefaultTextEditor"; //$NON-NLS-1$
  private static final String JAVA_NATURE = "org.eclipse.jdt.core.javanature"; //$NON-NLS-1$

  public record Decision(String editorId, String projectName, boolean localStorage, String notice) {
    public void showNotice(IEditorPart part) {
      if (notice != null) {
        part.getEditorSite().getActionBars().getStatusLineManager().setMessage(Policy.bind(notice));
      }
    }
  }

  private RemoteJavaEditorContext() {}

  public static Decision plain(String editorId) {
    return new Decision(editorId, null, false, null);
  }

  public static Decision resolve(ISVNRemoteFile file, String editorId, IResource origin) {
    if (!JAVA_EDITOR.equals(editorId)) return plain(editorId);
    Set<String> javaProjects = new LinkedHashSet<>();
    Map<String, SVNUrl> roots = new LinkedHashMap<>();
    String preferred = null;
    for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
      if (!isJavaProject(project)) continue;
      String name = project.getName();
      javaProjects.add(name);
      if (!SVNWorkspaceRoot.isManagedBySubclipse(project)) continue;
      SVNUrl root = statusUrl(project);
      if (root != null) roots.put(name, root);
      if (origin != null && project.equals(origin.getProject())) {
        // A switched resource may have a URL outside its project's root.
        SVNUrl exact = statusUrl(origin);
        if (sameUrl(exact, file.getUrl()) || prefixLength(root, file.getUrl()) >= 0) {
          preferred = name;
        }
      }
    }
    String owner = preferred != null ? preferred : selectOwner(roots, file.getUrl());
    try {
      Path temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath(); //$NON-NLS-1$
      if (!onlyOwner(segments(temp), javaProjects, owner)) {
        // The standard JDT document provider scans *all* absolute path segments and offers
        // no project hint on IStorageEditorInput. Don't allow a wrong dependency context.
        return new Decision(TEXT_EDITOR, null, true, "RemoteFileEditorInput.tempContextConflict"); //$NON-NLS-1$
      }
    } catch (IOException | IllegalArgumentException e) {
      // A flat text input needs no local file and can still show the historical bytes.
      return new Decision(TEXT_EDITOR, null, false, "RemoteFileEditorInput.tempUnavailable"); //$NON-NLS-1$
    }
    String notice = owner == null ? "RemoteFileEditorInput.noVerifiedJavaProject" : null; //$NON-NLS-1$
    return new Decision(JAVA_EDITOR, owner, true, notice);
  }

  static Set<String> currentJavaProjects() {
    Set<String> projects = new LinkedHashSet<>();
    for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
      if (isJavaProject(project)) projects.add(project.getName());
    }
    return projects;
  }

  static String[] segments(Path path) {
    // Use the Eclipse path rules here too (including Windows drive/UNC forms).
    return org.eclipse.core.runtime.Path.fromOSString(path.toString()).segments();
  }

  static boolean onlyOwner(String[] path, Set<String> javaProjects, String owner) {
    return Arrays.stream(path).noneMatch(name -> javaProjects.contains(name) && !name.equals(owner));
  }

  private static boolean isJavaProject(IProject project) {
    try {
      return project.isOpen() && project.hasNature(JAVA_NATURE);
    } catch (CoreException e) {
      return false;
    }
  }

  private static LocalResourceStatus cachedStatus(IResource resource) {
    try {
      return SVNProviderPlugin.getPlugin().getStatusCacheManager().getStatusFromCache(resource);
    } catch (SVNException e) {
      return null;
    }
  }

  private static SVNUrl statusUrl(IResource resource) {
    LocalResourceStatus status = cachedStatus(resource);
    return status != null && status.isManaged() ? status.getUrl() : null;
  }

  static String selectOwner(Map<String, SVNUrl> roots, SVNUrl remote) {
    int longest = -1;
    String owner = null;
    for (var entry : roots.entrySet()) {
      int length = prefixLength(entry.getValue(), remote);
      if (length < 0) continue;
      if (length == longest) {
        owner = null; // Multiple local Java projects share the same SVN root.
      } else if (length > longest) {
        longest = length;
        owner = entry.getKey();
      }
    }
    return owner;
  }

  private static boolean sameUrl(SVNUrl left, SVNUrl right) {
    return left != null && right != null && left.toString().equals(right.toString());
  }

  private static int prefixLength(SVNUrl root, SVNUrl remote) {
    if (root == null || remote == null) return -1;
    try {
      URI left = URI.create(root.toString());
      URI right = URI.create(remote.toString());
      if (!Objects.equals(left.getScheme(), right.getScheme())
          || !Objects.equals(left.getRawAuthority(), right.getRawAuthority())) {
        return -1;
      }
      String prefix = left.getRawPath();
      String path = right.getRawPath();
      if (path == null || prefix == null) return -1;
      if (path.equals(prefix) || path.startsWith(prefix.endsWith("/") ? prefix : prefix + "/")) { //$NON-NLS-1$ //$NON-NLS-2$
        return prefix.length();
      }
    } catch (IllegalArgumentException e) {
      // A URL without a lossless URI representation is not an ownership hint.
    }
    return -1;
  }
}
