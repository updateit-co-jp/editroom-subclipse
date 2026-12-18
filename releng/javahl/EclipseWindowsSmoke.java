/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.nio.file.attribute.FileTime;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceStatus;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.osgi.framework.Bundle;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.SVNProviderPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Test-only Equinox application. Only manipulates repositories under the supplied fixture root. */
public final class EclipseWindowsSmoke implements IApplication {
  private static final String LEGACY = "org.tigris.subversion.clientadapter.svnkit";
  private static final String SAMPLE = "file with space.txt";
  private static final String ORIGINAL = "repository original\n";
  private static final String CHANGED = "this text came from the existing working copy\n";
  private static final String NATIVE = "jp.updateit.subclipse.javahl";

  @Override
  public Object start(IApplicationContext context) throws Exception {
    String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    require(args.length == 5, "Expected mode, fixture, native version, core bundle version, legacy adapter flag");
    String mode = args[0];
    Path root = Path.of(args[1]).toRealPath();
    String version = args[2];
    require(
        Platform.getBundle(SVNProviderPlugin.ID).getVersion().toString().equals(args[3]),
        "unexpected Subclipse core version");
    if (mode.equals("broken")) {
      testMissingLibrary();
    } else {
      require(mode.equals("fresh") || mode.equals("legacy") || mode.equals("upgrade"), "mode");
      testLocalRepository(mode, root, version, Boolean.parseBoolean(args[4]));
    }
    // The runner records actual modules while this exact JVM is still alive.
    if (!mode.equals("legacy")) {
      Path ready = root.resolve(mode + ".ready");
      Path checked = root.resolve(mode + ".checked");
      Files.createFile(ready);
      long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
      while (!Files.exists(checked) && System.nanoTime() < until) Thread.sleep(50);
      require(Files.exists(checked), "runner did not verify JVM native-module origins");
    }
    System.out.println("PASS SUBCLIPSE_ECLIPSE " + mode);
    return EXIT_OK;
  }

  @Override
  public void stop() {}

  private static void testMissingLibrary() throws Exception {
    require(Platform.getBundle(NATIVE) != null, "JavaHL host omitted from missing DLL test");
    var manager = SVNProviderPlugin.getPlugin().getSVNClientManager();
    try {
      ISVNClientAdapter selected = manager.getSVNClient();
      manager.returnSVNClient(selected);
      throw new AssertionError("Missing bundled native dependency returned a client");
    } catch (SVNException expected) {
      String message = expected.getMessage();
      require(
          message != null && message.contains("JavaHL"),
          "expected JavaHL diagnostic, got: " + message);
      System.out.println("Unavailable as expected: " + message);
    }
    require(Activator.getDefault().getClientAdapter("svnkit") == null, "SVNKit fallback");
    require(Activator.getDefault().getClientAdapter("commandline") == null, "command-line fallback");
    require(Activator.getDefault().getClientAdapter("javahl") == null, "JavaHL fallback");
  }

  private static void testLocalRepository(String mode, Path root, String version, boolean migrateSvnKit) throws Exception {
    var preferences = InstanceScope.INSTANCE.getNode("org.tigris.subversion.subclipse.ui");
    Bundle legacy = Platform.getBundle(LEGACY);
    var core = SVNProviderPlugin.getPlugin();
    boolean old = mode.equals("legacy");
    if (old) {
      // Seed the state of a dev1 workspace whose user selected the legacy adapter.
      require((legacy != null) == migrateSvnKit && Platform.getBundle(NATIVE) == null,
          "dev1 feature selection");
      preferences.put("pref_svninterface", "svnkit");
      preferences.put("udi.p2smoke.marker", "keep-through-upgrade");
      preferences.flush();
      var repositories = core.getRepositories();
      SVNUrl repo = url(root.resolve("migration repo"));
      var location = repositories.getRepository(repo.toString(), false);
      location.setLabel("retained Windows fixture");
      repositories.addOrUpdateRepository(location);
      if (!migrateSvnKit) {
        require(
            Files.readString(root.resolve("existing WC").resolve(SAMPLE)).equals(CHANGED),
            "dev1 workspace fixture with an existing uncommitted edit");
        return;
      }
    }
    // dev1 without an optional adapter opens a modal warning if it initializes its client
    // manager. That case only sets up old workspace state; do not invoke the adapter at all.
    var manager = core.getSVNClientManager();
    if (old) {
      manager.setSvnClientInterface("svnkit");
    } else {
      require(
          manager.getSvnClientInterface().equals("javahl"), "JavaHL not selected by Subclipse");
      if (mode.equals("upgrade")) {
        require("svnkit".equals(preferences.get("pref_svninterface", "")), "legacy preference");
        require(
            "keep-through-upgrade".equals(preferences.get("udi.p2smoke.marker", "")),
            "workspace preference did not survive");
        require((legacy != null) == migrateSvnKit, "legacy feature setting not preserved");
        require(legacy == null || legacy.getState() != Bundle.ACTIVE, "legacy adapter must stay inactive");
      } else {
        require(legacy == null, "SVNKit adapter in fresh Windows installation");
      }
      require(Activator.getDefault().getClientAdapter("svnkit") == null, "legacy adapter available");
      require(Activator.getDefault().getClientAdapter("commandline") == null, "CLI available");
    }
    ISVNClientAdapter client = core.getSVNClient();
    try {
      client.setConfigDirectory(root.resolve("svn-config").toFile());
      String impl = client.getClass().getName();
      if (old) {
        require(impl.contains(".svnkit.") && legacy.getState() == Bundle.ACTIVE, impl);
        // A local FSFS commit author is not a credential; setting it avoids an IDE prompt.
        client.setUsername("fixture");
      } else {
        require(impl.endsWith(".JhlClientAdapter"), impl);
        inspectVersions(version);
      }
      System.out.println("Actual Subclipse client: " + impl);
      if (mode.equals("fresh")) {
        seed(client, root, "fresh repo");
        if (!migrateSvnKit) {
          seed(client, root, "migration repo");
          Path existing = root.resolve("existing WC");
          client.checkout(url(root.resolve("migration repo")), existing.toFile(), SVNRevision.HEAD, true);
          Files.writeString(existing.resolve(SAMPLE), CHANGED);
        }
        checkProjectDeletion(client, url(root.resolve("fresh repo")));
      } else {
        SVNUrl repo = url(root.resolve("migration repo"));
        Path existing = root.resolve("existing WC");
        var repositories = core.getRepositories();
        if (old) {
          // SVNKit 1.8 cannot open an FSFS repository created in the current native format.
          seed(client, root, "migration repo");
          client.checkout(repo, existing.toFile(), SVNRevision.HEAD, true);
          require(Files.readString(existing.resolve(SAMPLE)).equals(ORIGINAL), "legacy checkout");
          Files.writeString(existing.resolve(SAMPLE), CHANGED);
        } else {
          require(
              Arrays.stream(repositories.getKnownRepositories(null)).anyMatch(
                  site -> repo.equals(site.getUrl())
                      && "retained Windows fixture".equals(site.getLabel())),
              "registered legacy repository missing");
          exercise(client, repo, existing, root.resolve("migration observer"), CHANGED);
          require(legacy == null || legacy.getState() != Bundle.ACTIVE, "SVNKit activated after upgrade");
        }
      }
    } finally {
      manager.returnSVNClient(client);
    }
  }

  private static void seed(ISVNClientAdapter client, Path root, String name) throws Exception {
    Path repo = root.resolve(name);
    Path files = Files.createDirectory(root.resolve(name + " seed"));
    Files.writeString(files.resolve(SAMPLE), ORIGINAL);
    client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    client.doImport(files.toFile(), url(repo), "seed r1", true);
  }

  private static SVNUrl url(Path repo) throws Exception {
    return new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
  }

  private static void exercise(
      ISVNClientAdapter client, SVNUrl repo, Path first, Path second, String before) throws Exception {
    if (!Files.exists(first)) client.checkout(repo, first.toFile(), SVNRevision.HEAD, true);
    Path changed = first.resolve(SAMPLE);
    Path observed = second.resolve(SAMPLE);
    require(Files.readString(changed).equals(before), "first working-copy content");
    client.checkout(repo, second.toFile(), SVNRevision.HEAD, true);
    require(Files.readString(observed).equals(ORIGINAL), "observer's r1 content");
    if (before.equals(ORIGINAL)) Files.writeString(changed, CHANGED);
    require(client.commit(new java.io.File[] {changed.toFile()}, "test r2", false) == 2, "commit r2");
    require(client.update(second.toFile(), SVNRevision.HEAD, true) == 2, "update to r2");
    require(Files.readString(observed).equals(CHANGED), "observer recovered the committed content");
  }

  private static void checkProjectDeletion(ISVNClientAdapter client, SVNUrl repository) throws Exception {
    var workspace = ResourcesPlugin.getWorkspace().getRoot();
    for (String scenario : new String[] {"unsynchronized", "canceled", "unregister", "forced", "normal"}) {
      var project = workspace.getProject("delete-" + scenario);
      var location = workspace.getLocation().toFile().toPath().resolve(project.getName());
      client.checkout(repository, location.toFile(), SVNRevision.HEAD, true);
      project.create(null);
      project.open(null);
      project.refreshLocal(IResource.DEPTH_INFINITE, null);
      RepositoryProvider.map(project, "org.tigris.subversion.subclipse.core.svnnature");
      require(RepositoryProvider.getProvider(project) != null, "SVN move/delete hook was not registered");
      var database = location.resolve(".svn/wc.db");
      var before = Files.readAllBytes(database);
      var monitor = new NullProgressMonitor();

      if (scenario.equals("unsynchronized")) {
        var file = location.resolve(SAMPLE);
        Files.writeString(file, CHANGED);
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 10_000));
        require(!project.isSynchronized(IResource.DEPTH_INFINITE), "fixture did not become unsynchronized");
        try {
          project.delete(IResource.NONE, monitor);
          throw new AssertionError("unsynchronized delete did not stop");
        } catch (CoreException expected) {
          var status = expected.getStatus();
          require(status.getCode() == IResourceStatus.OUT_OF_SYNC_LOCAL
              || Arrays.stream(status.getChildren())
                  .anyMatch(child -> child.getCode() == IResourceStatus.OUT_OF_SYNC_LOCAL),
              "unexpected unsynchronized rescue: " + status);
        }
        require(project.exists(), "unsynchronized project disappeared");
      } else if (scenario.equals("canceled")) {
        monitor.setCanceled(true);
        try {
          project.delete(IResource.NONE, monitor);
          throw new AssertionError("canceled delete did not stop");
        } catch (OperationCanceledException | CoreException expected) {
          if (expected instanceof CoreException error) {
            require(error.getStatus().matches(org.eclipse.core.runtime.IStatus.CANCEL),
                "unexpected cancellation status: " + error.getStatus());
          }
        }
        require(project.exists(), "canceled project disappeared");
      } else if (scenario.equals("unregister")) {
        project.delete(IResource.NEVER_DELETE_PROJECT_CONTENT, monitor);
        require(!project.exists(), "unregister kept Eclipse project");
      } else {
        int flag = scenario.equals("forced") ? IResource.ALWAYS_DELETE_PROJECT_CONTENT : IResource.NONE;
        project.delete(flag, monitor);
        require(!project.exists() && !Files.exists(database), "Eclipse did not remove fixture contents");
      }
      if (scenario.equals("unsynchronized") || scenario.equals("canceled") || scenario.equals("unregister")) {
        require(Arrays.equals(before, Files.readAllBytes(database)), "working copy database changed");
      }
      System.out.println("PASS ECLIPSE PROJECT DELETE " + scenario);
    }
    if (System.getProperty("os.name").startsWith("Windows")) {
      verifyLockedWindowsDatabase(client, repository);
    }
  }

  private static void verifyLockedWindowsDatabase(ISVNClientAdapter client, SVNUrl repository)
      throws Exception {
    var workspace = ResourcesPlugin.getWorkspace().getRoot();
    var project = workspace.getProject("delete-windows-locked");
    var location = workspace.getLocation().toFile().toPath().resolve(project.getName());
    client.checkout(repository, location.toFile(), SVNRevision.HEAD, true);
    project.create(null);
    project.open(null);
    project.refreshLocal(IResource.DEPTH_INFINITE, null);
    RepositoryProvider.map(project, "org.tigris.subversion.subclipse.core.svnnature");
    require(RepositoryProvider.getProvider(project) != null, "missing SVN provider");
    Path database = location.resolve(".svn/wc.db");
    byte[] original = Files.readAllBytes(database);
    Path ready = location.getParent().resolve("locked-db-ready");
    Path shell = Path.of(System.getenv("SystemRoot"),
        "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
    ProcessBuilder command = new ProcessBuilder(shell.toString(), "-NoProfile", "-NonInteractive",
        "-Command", "$ErrorActionPreference='Stop'; "
            + "$share=[IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete; "
            + "$db=[IO.File]::Open($env:SUBCLIPSE_TEST_DB,[IO.FileMode]::Open,"
            + "[IO.FileAccess]::Read,$share); "
            + "try { [IO.File]::WriteAllText($env:SUBCLIPSE_TEST_READY,'ready'); "
            + "[Console]::ReadLine() | Out-Null } finally { $db.Dispose() }");
    command.environment().put("SUBCLIPSE_TEST_DB", database.toString());
    command.environment().put("SUBCLIPSE_TEST_READY", ready.toString());
    command.redirectError(ProcessBuilder.Redirect.INHERIT);
    Process process = command.start();
    try {
      long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
      while (!Files.exists(ready) && process.isAlive() && System.nanoTime() < until) Thread.sleep(50);
      require(process.isAlive() && Files.exists(ready), "fixture process did not open the database");
      try {
        project.delete(IResource.ALWAYS_DELETE_PROJECT_CONTENT, new NullProgressMonitor());
        throw new AssertionError("project deletion cleared a database open in a different process");
      } catch (CoreException expected) {
        // Check the failure was reported by the SVN hook, rather than a filesystem delete error.
        var status = expected.getStatus();
        require(status.getPlugin().equals(SVNProviderPlugin.ID)
            || Arrays.stream(status.getChildren())
                .anyMatch(child -> child.getPlugin().equals(SVNProviderPlugin.ID)), status.toString());
      }
      require(project.exists() && Arrays.equals(original, Files.readAllBytes(database)),
          "locked database or project was modified");
    } finally {
      process.getOutputStream().close();
      if (!process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly();
    }
    require(process.exitValue() == 0, "fixture could not release the database");
    project.delete(IResource.ALWAYS_DELETE_PROJECT_CONTENT, new NullProgressMonitor());
    require(!project.exists() && !Files.exists(database), "released database was not deleted");
    System.out.println("PASS ECLIPSE PROJECT DELETE Windows handle held and released");
  }

  private static void inspectVersions(String expected) throws Exception {
    Bundle host = Platform.getBundle(NATIVE);
    require(host != null, "no p2 JavaHL host");
    // JavaHL is deliberately private to the host's OSGi classloader.
    var natives = host.loadClass("org.apache.subversion.javahl.NativeResources");
    for (String method : new String[] {"getVersion", "getRuntimeVersion"}) {
      Object version = natives.getMethod(method).invoke(null);
      require(version != null, "null native version for " + method);
      Class<?> type = version.getClass();
      String numeric =
          type.getMethod("getMajor").invoke(version) + "."
              + type.getMethod("getMinor").invoke(version) + "."
              + type.getMethod("getPatch").invoke(version);
      require(expected.equals(numeric), method + ": " + numeric);
      System.out.println(method + ": " + numeric);
    }
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }
}
