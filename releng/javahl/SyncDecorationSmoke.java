/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.sync.SVNWorkspaceSubscriber;
import jp.updateit.subclipse.ui.subscriber.SVNSynchronizeParticipant;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.viewers.ILabelDecorator;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

final class SyncDecorationSmoke {
  static void run(Shell shell, Path root) throws Exception {
    var fixture = Files.createTempDirectory(root, "sync-decoration-");
    var seed = Files.createDirectory(fixture.resolve("seed"));
    var observer = fixture.resolve("observer");
    var repository = fixture.resolve("repo");
    var url = new SVNUrl(repository.toUri().toASCIIString());
    var project = ResourcesPlugin.getWorkspace().getRoot().getProject("DirectionFixture");
    var wc = ResourcesPlugin.getWorkspace().getRoot().getLocation().append(project.getName()).toFile().toPath();
    var monitor = new NullProgressMonitor();
    var core = SVNProviderPlugin.getPlugin();
    var client = core.getSVNClient();
    try {
      for (String path : new String[] {"incoming-edit.txt", "outgoing-edit.txt", "conflict.txt"})
        Files.writeString(seed.resolve(path), "r1\n");
      client.createRepository(repository.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
      client.doImport(seed.toFile(), url, "fixture", true);
      client.checkout(url, wc.toFile(), SVNRevision.HEAD, true);
      client.checkout(url, observer.toFile(), SVNRevision.HEAD, true);

      Files.writeString(observer.resolve("incoming-add.txt"), "new on server\n");
      client.addFile(observer.resolve("incoming-add.txt").toFile());
      Files.writeString(observer.resolve("incoming-edit.txt"), "server edit\n");
      Files.writeString(observer.resolve("conflict.txt"), "server conflict\n");
      client.commit(new File[] {observer.toFile()}, "remote changes", true);
      Files.writeString(wc.resolve("outgoing-add.txt"), "new here\n");
      client.addFile(wc.resolve("outgoing-add.txt").toFile());
      Files.writeString(wc.resolve("outgoing-edit.txt"), "local edit\n");
      Files.writeString(wc.resolve("conflict.txt"), "local conflict\n");

      project.create(monitor);
      project.open(monitor);
      project.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
      var subscriber = SVNWorkspaceSubscriber.getInstance();
      subscriber.refresh(new IResource[] {project}, IResource.DEPTH_INFINITE, monitor);
      int in = SyncInfo.INCOMING, out = SyncInfo.OUTGOING;
      int add = SyncInfo.ADDITION, edit = SyncInfo.CHANGE;
      var expected = Map.of("incoming-add.txt", in|add, "incoming-edit.txt", in|edit,
          "outgoing-add.txt", out|add, "outgoing-edit.txt", out|edit, "conflict.txt", SyncInfo.CONFLICTING|edit);

      // Use the actual participant decorator. Supply the Eclipse Team tree model's two inputs
      // (resource and kind) from the real SVN subscriber, without scripting a workbench view.
      var participant = new SVNSynchronizeParticipant();
      var type = Arrays.stream(SVNSynchronizeParticipant.class.getDeclaredClasses())
          .filter(c -> c.getSimpleName().equals("SVNParticipantLabelDecorator")).findFirst().orElseThrow();
      Class<?> model = participant.getClass().getClassLoader()
          .loadClass("org.eclipse.team.ui.synchronize.ISynchronizeModelElement");
      var constructor = type.getDeclaredConstructor(SVNSynchronizeParticipant.class);
      constructor.setAccessible(true);
      var decorator = (ILabelDecorator) constructor.newInstance(participant);
      Image teamImage = new Image(shell.getDisplay(), 22, 16);
      try {
        for (var entry : expected.entrySet()) {
          var resource = project.getFile(entry.getKey());
          var info = subscriber.getSyncInfo(resource);
          require(info != null && info.getKind() == entry.getValue(),
                  entry.getKey() + ": expected " + entry.getValue() + "; got " + info);
          var node = Proxy.newProxyInstance(model.getClassLoader(), new Class<?>[]{model},
              (proxy, method, args) -> switch (method.getName()) {
                case "getKind" -> info.getKind();
                case "getResource" -> resource;
                default -> throw new AssertionError(method.getName());
              });
          require(decorator.decorateImage(teamImage, node) == teamImage,
                  "the participant replaced the Eclipse Team icon for " + entry.getKey());
          if (SyncInfo.getDirection(info.getKind()) == in) {
            String label = decorator.decorateText(entry.getKey(), node);
            require(label != null && label.startsWith(entry.getKey() + " ("),
                    "missing incoming revision label for " + entry.getKey());
          }
        }
      } finally {
        decorator.dispose();
        teamImage.dispose();
      }
      System.out.println("PASS SVN subscriber and Synchronize decorator: incoming/outgoing add/edit and conflict");
    } finally {
      core.getSVNClientManager().returnSVNClient(client);
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
