/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
package org.tigris.subversion.subclipse.ui.wizards.generatediff;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.RepositoryProvider;
import org.tigris.subversion.subclipse.core.ISVNLocalResource;
import org.tigris.subversion.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.subclipse.core.SVNTeamProvider;
import org.tigris.subversion.subclipse.core.resources.SVNWorkspaceRoot;
import org.tigris.subversion.subclipse.ui.Policy;
import org.tigris.subversion.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;

/**
 * An operation to run the SVN diff operation on a set of resources. The result of the diff is
 * written to a file. If there are no differences found, the user is notified and the output file is
 * not created.
 */
public class GenerateDiffFileOperation implements IRunnableWithProgress {
  private static String ECLIPSE_PATCH_HEADER = "### Eclipse Workspace Patch 1.0"; // $NON-NLS-1$
  private static String ECLIPSE_PROJECT_MARKER = "#P "; // $NON-NLS-1$
  private static String EOL = System.getProperty("line.separator");

  private final PatchDestination destination;
  private IResource[] resources;
  private IResource[] unaddedResources;
  private Shell shell;
  private boolean recursive;
  private boolean toClipboard;
  private ArrayList newFiles;
  private IResource[] selectedResources;
  private final boolean eclipseFormat;
  private final boolean projectRelative;

  GenerateDiffFileOperation(
      IResource[] resources,
      IResource[] unaddedResources,
      File file,
      boolean toClipboard,
      boolean recursive,
      boolean eclipseFormat,
      boolean projectRelative,
      Shell shell) throws IOException {
    this.resources = resources;
    this.unaddedResources = unaddedResources;
    this.destination =
        toClipboard || resources.length == 0 ? null : new PatchDestination(file.toPath());
    this.eclipseFormat = eclipseFormat;
    this.projectRelative = projectRelative;
    this.shell = shell;
    this.recursive = recursive;
    this.toClipboard = toClipboard;
  }

  boolean requiresOverwriteConfirmation() {
    return destination != null && destination.exists();
  }

  // Hash the existing file off the UI thread before the user sees the overwrite question.
  void prepareOverwrite(IProgressMonitor monitor)
      throws InvocationTargetException, InterruptedException {
    try {
      monitor.beginTask(Policy.bind("GenerateSVNDiff.working"), IProgressMonitor.UNKNOWN);
      destination.prepare(monitor);
    } catch (PatchDestination.Changed changed) {
      throw destinationChanged(changed);
    } catch (IOException e) {
      throw new InvocationTargetException(e);
    } finally {
      monitor.done();
    }
  }

  private static InvocationTargetException destinationChanged(PatchDestination.Changed changed) {
    return new InvocationTargetException(
        new IOException(Policy.bind("GenerateSVNDiff.destinationChanged"), changed));
  }

  /**
   * Convenience method that maps the given resources to their providers. The returned Hashtable has
   * keys which are ITeamProviders, and values which are Lists of IResources that are shared with
   * that provider.
   *
   * @return a hashtable mapping providers to their resources
   */
  protected Hashtable getProviderMapping(IResource[] resources) {
    Hashtable result = new Hashtable();
    for (int i = 0; i < resources.length; i++) {
      RepositoryProvider provider = RepositoryProvider.getProvider(resources[i].getProject());
      List list = (List) result.get(provider);
      if (list == null) {
        list = new ArrayList();
        result.put(provider, list);
      }
      list.add(resources[i]);
    }
    return result;
  }
  /** @see IRunnableWithProgress#run(IProgressMonitor) */
  public void run(IProgressMonitor monitor) throws InvocationTargetException, InterruptedException {
    try {
      monitor.beginTask("", 500); // $NON-NLS-1$
      monitor.setTaskName(Policy.bind("GenerateSVNDiff.working")); // $NON-NLS-1$
      if (resources.length == 0) return;

      PatchDestination.checkCanceled(monitor);
      if (!toClipboard) destination.prepare(monitor);
      Path patch = Files.createTempFile("subclipse-diff-", ".patch");
      try {
        generatePatch(patch.toFile(), monitor);
        PatchDestination.checkCanceled(monitor);
        if (Files.size(patch) == 0) {
          Display.getDefault()
              .syncExec(
                  () -> {
                    if (!monitor.isCanceled() && !shell.isDisposed()) {
                      MessageDialog.openInformation(
                          shell,
                          Policy.bind("GenerateSVNDiff.noDiffsFoundTitle"),
                          Policy.bind("GenerateSVNDiff.noDiffsFoundMsg"));
                    }
                  });
        } else if (toClipboard) {
          String text = new String(Files.readAllBytes(patch));
          Display.getDefault()
              .syncExec(
                  () -> {
                    if (monitor.isCanceled() || shell.isDisposed()) return;
                    Clipboard clipboard = new Clipboard(shell.getDisplay());
                    try {
                      clipboard.setContents(
                          new String[] {text}, new Transfer[] {TextTransfer.getInstance()});
                    } finally {
                      clipboard.dispose();
                    }
                  });
          PatchDestination.checkCanceled(monitor);
        } else {
          destination.publish(patch, monitor);
        }
      } finally {
        Files.deleteIfExists(patch);
      }
    } catch (PatchDestination.Changed changed) {
      throw destinationChanged(changed);
    } catch (InterruptedException canceled) {
      throw canceled;
    } catch (Exception e) {
      throw new InvocationTargetException(e);
    } finally {
      monitor.done();
    }
  }

  private void generatePatch(File tmpFile, IProgressMonitor monitor) throws Exception {
    ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resources[0]);
    newFiles = new ArrayList(Arrays.asList(unaddedResources));
    if (!newFiles.isEmpty()) {
      Hashtable table = getProviderMapping(unaddedResources);
      for (Object key : table.keySet()) {
        SVNTeamProvider provider = (SVNTeamProvider) key;
        List list = (List) table.get(key);
        IResource[] providerResources = (IResource[]) list.toArray(new IResource[list.size()]);
        provider.add(providerResources, IResource.DEPTH_INFINITE, Policy.subMonitorFor(monitor, 100));
      }
    }
    try {
      monitor.worked(100);
      PatchDestination.checkCanceled(monitor);
      if (selectedResources != null && eclipseFormat) {
        Set<IResource> includedResources = new HashSet<>(Arrays.asList(unaddedResources));
        includedResources.addAll(Arrays.asList(resources));
        createEclipsePatch(includedResources.toArray(new IResource[0]), tmpFile, recursive, monitor);
      } else {
        ISVNRepositoryLocation repository = svnResource.getRepository();
        ISVNClientAdapter svnClient = repository.getSVNClient();
        try {
          File[] files = getVersionedFiles();
          if (selectedResources == null) {
            svnClient.diff(files, tmpFile, recursive);
          } else {
            File relativeToPath =
                projectRelative
                    ? selectedResources[0].getProject().getLocation().toFile()
                    : getRelativeToPath();
            if (relativeToPath.isFile()) relativeToPath = relativeToPath.getParentFile();
            svnClient.createPatch(files, relativeToPath, tmpFile, recursive);
          }
        } finally {
          repository.returnSVNClient(svnClient);
        }
      }
      monitor.worked(300);
    } finally {
      for (Object added : newFiles) {
        try {
          SVNWorkspaceRoot.getSVNResourceFor((IResource) added).revert();
        } catch (Exception e) {
          SVNUIPlugin.log(IStatus.ERROR, Policy.bind("GenerateSVNDiff.error"), e);
        }
      }
    }
  }

  private File getRelativeToPath() {
    if (selectedResources.length == 1) {
      return new File(selectedResources[0].getLocation().toString());
    }
    String commonRoot = null;
    String path = selectedResources[0].getLocation().toString();
    tag1:
    for (int i = 0; i < path.length(); i++) {
      String partialPath = path.substring(0, i + 1);
      if (partialPath.endsWith("/") || partialPath.endsWith("\\")) {
        for (int j = 1; j < selectedResources.length; j++) {
          if (!selectedResources[j].getLocation().toString().startsWith(partialPath)) break tag1;
        }
        commonRoot = partialPath.substring(0, i);
      }
    }
    if (commonRoot != null) return new File(commonRoot);
    return null;
  }

  private File[] getVersionedFiles() {
    ArrayList versionedFileList = new ArrayList();
    ArrayList unaddedResourceList = new ArrayList();
    for (int i = 0; i < unaddedResources.length; i++) unaddedResourceList.add(unaddedResources[i]);
    for (int i = 0; i < resources.length; i++) {
      if (!containsResource(unaddedResourceList, resources[i])
          || containsResource(newFiles, resources[i]))
        versionedFileList.add(new File(resources[i].getLocation().toOSString()));
    }
    File[] files = new File[versionedFileList.size()];
    versionedFileList.toArray(files);
    return files;
  }

  private boolean containsResource(ArrayList list, IResource resource) {
    if (list.contains(resource)) return true;
    IResource parent = resource;
    while (parent != null) {
      parent = parent.getParent();
      if (list.contains(parent)) return true;
    }
    return false;
  }

  public void setSelectedResources(IResource[] selectedResources) {
    this.selectedResources = selectedResources;
  }

  private void createEclipsePatch(
      IResource[] paths, File outputFile, boolean recurse, IProgressMonitor monitor)
      throws Exception {
    Map<IProject, List<File>> projects = new HashMap<>();
    for (IResource resource : paths) {
      projects
          .computeIfAbsent(resource.getProject(), key -> new ArrayList<>())
          .add(resource.getLocation().toFile());
    }

    try (OutputStream out = Files.newOutputStream(outputFile.toPath())) {
      boolean wroteHeader = false;
      for (Map.Entry<IProject, List<File>> entry : projects.entrySet()) {
        PatchDestination.checkCanceled(monitor);
        IProject project = entry.getKey();
        Path part = Files.createTempFile("subclipse-project-", ".patch");
        try {
          ISVNRepositoryLocation repository =
              SVNWorkspaceRoot.getSVNResourceFor(project).getRepository();
          ISVNClientAdapter client = repository.getSVNClient();
          try {
            client.createPatch(
                entry.getValue().toArray(new File[0]),
                project.getLocation().toFile(),
                part.toFile(),
                recurse);
          } finally {
            repository.returnSVNClient(client);
          }
          if (Files.size(part) == 0) continue;
          if (!wroteHeader) {
            out.write((ECLIPSE_PATCH_HEADER + EOL).getBytes());
            wroteHeader = true;
          }
          out.write((ECLIPSE_PROJECT_MARKER + project.getName() + EOL).getBytes());
          Files.copy(part, out);
        } finally {
          Files.deleteIfExists(part);
        }
      }
    }
  }
}
