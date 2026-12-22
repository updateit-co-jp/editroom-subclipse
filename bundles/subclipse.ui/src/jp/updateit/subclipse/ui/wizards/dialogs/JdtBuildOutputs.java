/* SPDX-License-Identifier: EPL-1.0 */
package jp.updateit.subclipse.ui.wizards.dialogs;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.JavaCore;
import jp.updateit.subclipse.core.SVNProviderPlugin;

/** Isolated behind the optional JDT bundle: the SVN workbench does not require Java tooling. */
final class JdtBuildOutputs {
  private JdtBuildOutputs() {}

  private record Candidate(IResource resource, Path path, Path wc) {}
  private record Output(Path path, Path wc) {}

  static List<String> find(List<IResource> resources, IProgressMonitor monitor) {
    Map<Path, Path> workingCopies = new HashMap<>();
    List<Candidate> candidates = new ArrayList<>();
    for (IResource resource : resources) {
      if (monitor.isCanceled()) return List.of();
      Path path = location(resource);
      Path project = location(resource.getProject());
      if (path == null || project == null || !path.startsWith(project) || path.equals(project)) continue;
      Path wc = workingCopy(path, workingCopies);
      if (wc != null && wc.equals(workingCopy(project, workingCopies)) && noSymbolicLinks(wc, path)) {
        candidates.add(new Candidate(resource, path, wc));
      }
    }
    if (candidates.isEmpty()) return List.of();

    var workspace = ResourcesPlugin.getWorkspace().getRoot();
    Set<Output> outputs = new LinkedHashSet<>();
    // Nested Eclipse projects need not be nested in the workspace's logical tree. Compare the
    // actual local path but never cross a working-copy or symbolic-link boundary.
    for (IProject project : workspace.getProjects()) {
      if (monitor.isCanceled()) return List.of();
      Path path = location(project);
      if (!project.isAccessible() || path == null
          || candidates.stream().noneMatch(c -> c.path.startsWith(path))) continue;
      try {
        if (!project.hasNature(JavaCore.NATURE_ID)) continue;
        var java = JavaCore.create(project);
        Set<IPath> configured = new LinkedHashSet<>();
        configured.add(java.getOutputLocation());
        for (IClasspathEntry entry : java.getRawClasspath()) {
          if (entry.getEntryKind() == IClasspathEntry.CPE_SOURCE) configured.add(entry.getOutputLocation());
        }
        for (IPath folder : configured) {
          if (folder == null || !folder.isAbsolute() || !project.getFullPath().isPrefixOf(folder)
              || project.getFullPath().equals(folder)) continue;
          Path destination = location(workspace.getFolder(folder));
          if (destination == null || !destination.startsWith(path) || path.equals(destination)) continue;
          Path wc = workingCopy(destination, workingCopies);
          if (wc != null && wc.equals(workingCopy(path, workingCopies))
              && noSymbolicLinks(wc, destination)) outputs.add(new Output(destination, wc));
        }
      } catch (CoreException e) {
        // A closed/broken Java project does not justify guessing an output folder.
      }
    }

    Set<String> matches = new TreeSet<>();
    for (Candidate candidate : candidates) {
      if (outputs.stream().anyMatch(output ->
          output.wc.equals(candidate.wc) && candidate.path.startsWith(output.path))) {
        matches.add(candidate.resource.getFullPath().toString());
      }
    }
    return List.copyOf(matches);
  }

  private static Path location(IResource resource) {
    if (resource == null || resource.isLinked(IResource.CHECK_ANCESTORS)) return null;
    IPath path = resource.getLocation();
    if (path == null) return null;
    return path.toFile().toPath().toAbsolutePath().normalize();
  }

  private static Path workingCopy(Path path, Map<Path, Path> cache) {
    if (path == null) return null;
    if (cache.containsKey(path)) return cache.get(path);
    Path result = Files.isDirectory(
        path.resolve(SVNProviderPlugin.getPlugin().getAdminDirectoryName()),
        LinkOption.NOFOLLOW_LINKS) ? path : workingCopy(path.getParent(), cache);
    cache.put(path, result);
    return result;
  }

  private static boolean noSymbolicLinks(Path wc, Path path) {
    for (Path current = path; current != null && current.startsWith(wc); current = current.getParent()) {
      if (Files.isSymbolicLink(current)) return false;
    }
    return true;
  }
}
