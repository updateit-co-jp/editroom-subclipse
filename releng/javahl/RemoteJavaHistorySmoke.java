/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */

package jp.updateit.subclipse.p2smoke;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.eclipse.core.filebuffers.FileBuffers;
import org.eclipse.core.filebuffers.LocationKind;
import org.eclipse.core.resources.IEncodedStorage;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import jp.updateit.subclipse.core.repo.SVNRepositoryLocation;
import jp.updateit.subclipse.core.resources.RemoteFile;
import jp.updateit.subclipse.ui.annotations.RemoteAnnotationEditorInput;
import jp.updateit.subclipse.ui.editor.RemoteFileEditorInput;

/** Exercise the file buffer used by JDT with real versioned storage, without opening a workbench. */
final class RemoteJavaHistorySmoke {
  private static final String JAVA_EDITOR = "org.eclipse.jdt.ui.CompilationUnitEditor";
  private static final String TEXT_EDITOR = "org.eclipse.ui.DefaultTextEditor";
  private static final String NAME = "履歴.java";
  private static final String LEFT = "left folder";
  private static final String RIGHT = "right folder";
  private static final String FIRST = "// left r1\nclass Fixture {}\n";
  private static final String SECOND = "// left r2\nclass Fixture {}\n";
  private static final String OTHER = "// other path\nclass Fixture {}\n";

  private record Sample(String folder, int revision, String contents) {}

  static void run(Path root, ISVNClientAdapter client) throws Exception {
    var monitor = new NullProgressMonitor();
    Path repository = root.resolve("java history repo");
    Path seed = Files.createDirectory(root.resolve("java history seed"));
    Files.writeString(Files.createDirectory(seed.resolve(LEFT)).resolve(NAME), FIRST);
    Files.writeString(Files.createDirectory(seed.resolve(RIGHT)).resolve(NAME), OTHER);
    client.createRepository(repository.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    String location = repository.toUri().toASCIIString().replaceFirst("/$", "");
    SVNUrl url = new SVNUrl(location);
    client.doImport(seed.toFile(), url, "test r1", true);
    Path working = root.resolve("java history working copy");
    client.checkout(url, working.toFile(), SVNRevision.HEAD, true);
    Path workingFile = working.resolve(LEFT).resolve(NAME);
    Files.writeString(workingFile, SECOND);
    require(client.commit(new java.io.File[] {workingFile.toFile()}, "test r2", false) == 2,
        "expected r2 in the disposable Java fixture");

    Path tempRoot = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
    var paths = new HashSet<Path>();
    // Only LEFT is also a workspace project; JDT finds the class path through that path segment.
    var project = ResourcesPlugin.getWorkspace().getRoot().getProject(LEFT);
    project.create(monitor);
    project.open(monitor);
    for (Sample sample : List.of(new Sample(LEFT, 1, FIRST), new Sample(LEFT, 2, SECOND),
        new Sample(RIGHT, 1, OTHER))) {
      SVNUrl fileUrl = url.appendPath(sample.folder()).appendPath(NAME);
      var revision = new SVNRevision.Number(sample.revision());
      var file = new RemoteFile(null, SVNRepositoryLocation.fromString(location), fileUrl,
          revision, revision, null, null);
      var raw = RemoteFileEditorInput.forEditor(file, monitor, TEXT_EDITOR).getStorage();
      var input = RemoteFileEditorInput.forEditor(file, monitor, JAVA_EDITOR);
      var storage = input.getStorage();
      var full = storage.getFullPath();
      require(full != null && full.isAbsolute() && full.equals(input.getPath()),
          "JDT storage must use the same absolute local path as the editor input");
      Path path = full.toFile().toPath();
      require(paths.add(path) && Files.isRegularFile(path) && path.toString().endsWith(".java"),
          "history entries must use distinct existing Java files");
      requireLocation(path, sample, tempRoot);
      require(Files.readString(path).equals(sample.contents()), "wrong historical bytes");
      require(NAME.equals(storage.getName()) && storage.isReadOnly(),
          "historical file name or read-only storage changed");
      require(fileUrl.equals(input.getSVNRemoteFile().getUrl())
              && input.getToolTipText().equals(fileUrl.toString()) && !full.equals(raw.getFullPath()),
          "the Java path must not replace the SVN URL, displayed URL or text storage path");
      require(raw instanceof IEncodedStorage original && storage instanceof IEncodedStorage encoded
              && Objects.equals(original.getCharset(), encoded.getCharset()),
          "historical storage charset changed");
      require(full.equals(storage.getFullPath()), "an available temporary file must be reused");

      var buffers = FileBuffers.getTextFileBufferManager();
      buffers.connect(full, LocationKind.NORMALIZE, monitor);
      try {
        require(sample.contents().equals(
                buffers.getTextFileBuffer(full, LocationKind.NORMALIZE).getDocument().get()),
            "JDT's file-buffer path did not read the selected revision");
      } finally {
        buffers.disconnect(full, LocationKind.NORMALIZE, monitor);
      }
      Files.delete(path);
      var replacement = storage.getFullPath();
      require(replacement != null && !full.equals(replacement)
              && sample.contents().equals(Files.readString(replacement.toFile().toPath())),
          "deleted historical temporary file was not regenerated");
      requireLocation(replacement.toFile().toPath(), sample, tempRoot);
      testAnnotation(file, sample, tempRoot);
    }
    project.delete(true, true, monitor);
    require(SECOND.equals(Files.readString(workingFile)), "reading history changed the working copy");
    System.out.println("PASS historical Java storage, revision identity, file buffer and retry");
  }

  /** The annotation view opens the same Java editor with its own storage. */
  private static void testAnnotation(RemoteFile file, Sample sample, Path tempRoot)
      throws Exception {
    byte[] bytes = sample.contents().getBytes(StandardCharsets.UTF_8);
    var raw = new RemoteAnnotationEditorInput(file, new ByteArrayInputStream(bytes), TEXT_EDITOR)
        .getStorage();
    var storage = new RemoteAnnotationEditorInput(file, new ByteArrayInputStream(bytes), JAVA_EDITOR)
        .getStorage();
    var full = storage.getFullPath();
    require(full != null && !full.equals(raw.getFullPath()), "annotation path is not local");
    Path path = full.toFile().toPath();
    requireLocation(path, sample, tempRoot);
    // The path and the editor both read the single annotation stream.
    require(Files.readString(path).equals(sample.contents()), "wrong annotated bytes");
    try (var contents = storage.getContents()) {
      require(new String(contents.readAllBytes(), StandardCharsets.UTF_8).equals(sample.contents()),
          "annotation contents cannot be read after creating the local file");
    }
    require(storage.isReadOnly() && NAME.equals(storage.getName())
            && raw instanceof IEncodedStorage original && storage instanceof IEncodedStorage encoded
            && Objects.equals(original.getCharset(), encoded.getCharset()),
        "annotation storage properties changed");
  }

  private static void requireLocation(Path path, Sample sample, Path tempRoot) throws Exception {
    Path parent = path.toRealPath().getParent();
    if (sample.folder().equals(LEFT)) {
      require(parent.getFileName().toString().equals(LEFT),
          "the workspace project name must remain in the path used by JDT");
      parent = parent.getParent().getParent();
    }
    require(parent.equals(tempRoot),
        "a historical Java file must be backed by the configured system temporary directory");
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private RemoteJavaHistorySmoke() {}
}
