// SPDX-License-Identifier: EPL-1.0
package org.tigris.subversion.subclipse.ui.operations;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.tigris.subversion.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/**
 * Standalone after ./mvnw clean verify. Use the subclipse.ui and subclipse.core target/classes,
 * Eclipse Platform plug-ins and svnapi.core/lib/* on the class path. No SVN server is contacted.
 */
public final class RemoteReplacementTest {
  enum Scenario {
    CANCELLED, FETCH_FAILURE, CANCEL_AFTER_FETCH, CANCEL_AFTER_SAVE, SAVE_FAILURE, INSTALL_FAILURE,
    RECOVERY_FAILURE, TARGET_REAPPEARS, CLEANUP_FAILURE, SUCCESS
  }

  public static void main(String[] args) throws Exception {
    new SVNUIPlugin();
    for (Scenario scenario : Scenario.values()) verify(scenario);
    System.out.println("Remote replacement: " + Scenario.values().length + " cases passed");
  }

  private static void verify(Scenario scenario) throws Exception {
    Path dir = Files.createTempDirectory("subclipse-remote-replace");
    try {
      Path target = Files.writeString(dir.resolve("local.txt"), "edited");
      NullProgressMonitor monitor = new NullProgressMonitor();
      monitor.setCanceled(scenario == Scenario.CANCELLED);
      ISVNClientAdapter client =
          (ISVNClientAdapter)
              Proxy.newProxyInstance(
                  ISVNClientAdapter.class.getClassLoader(),
                  new Class<?>[] {ISVNClientAdapter.class},
                  (self, method, args) -> {
                    if (scenario == Scenario.CANCELLED) throw new AssertionError("SVN after cancel");
                    switch (method.getName()) {
                      case "copy":
                        if (scenario == Scenario.FETCH_FAILURE) throw new SVNClientException("fetch");
                        Files.writeString(((File) args[1]).toPath(), "remote");
                        monitor.setCanceled(scenario == Scenario.CANCEL_AFTER_FETCH);
                        break;
                      case "move":
                        Path from = ((File) args[0]).toPath();
                        Path to = ((File) args[1]).toPath();
                        if ((boolean) args[2] || Files.exists(to)) throw new AssertionError("overwrite");
                        if ((from.equals(target) && scenario == Scenario.SAVE_FAILURE)
                            || (to.equals(target) && scenario == Scenario.RECOVERY_FAILURE)
                            || (to.equals(target) && scenario == Scenario.INSTALL_FAILURE
                                && Files.readString(from).equals("remote"))) {
                          throw new SVNClientException("move");
                        }
                        Files.move(from, to);
                        if (scenario == Scenario.CANCEL_AFTER_SAVE) monitor.setCanceled(true);
                        if (scenario == Scenario.TARGET_REAPPEARS && from.equals(target)) {
                          Files.writeString(target, "unrelated");
                        }
                        break;
                      case "remove":
                        Path removed = ((File[]) args[0])[0].toPath();
                        if (removed.equals(target)) throw new AssertionError("removed original");
                        if (scenario == Scenario.CLEANUP_FAILURE) throw new SVNClientException("cleanup");
                        Files.delete(removed);
                        break;
                      default:
                        throw new AssertionError(method);
                    }
                    return null;
                  });
      String error = null;
      try {
        ReplaceWithRemoteOperation.replace(
            client, target.toFile(), new SVNUrl("file:///test/source"), SVNRevision.HEAD, monitor);
        if (scenario != Scenario.SUCCESS) throw new AssertionError(scenario);
      } catch (OperationCanceledException cancelled) {
        if (!monitor.isCanceled()) throw cancelled;
      } catch (SVNClientException failure) {
        if (scenario == Scenario.SUCCESS || monitor.isCanceled()) throw failure;
        error = failure.getMessage();
      }
      String expected =
          switch (scenario) {
            case RECOVERY_FAILURE -> null;
            case TARGET_REAPPEARS -> "unrelated";
            case SUCCESS, CLEANUP_FAILURE -> "remote";
            default -> "edited";
          };
      if (expected == null ? Files.exists(target) : !Files.readString(target).equals(expected)) {
        throw new AssertionError(scenario);
      }
      boolean needsRecovery = scenario == Scenario.RECOVERY_FAILURE
          || scenario == Scenario.TARGET_REAPPEARS || scenario == Scenario.CLEANUP_FAILURE;
      try (var paths = Files.list(dir)) {
        var leftovers = paths.filter(p -> !p.equals(target)).toList();
        if (needsRecovery) {
          if (leftovers.size() != 1 || !Files.readString(leftovers.get(0)).equals("edited")
              || error == null || !error.contains(leftovers.get(0).toString())) {
            throw new AssertionError("Original was not retained and identified: " + scenario);
          }
        } else if (!leftovers.isEmpty()) throw new AssertionError("Unexpected leftovers: " + scenario);
      }
    } finally {
      try (var paths = Files.list(dir)) {
        for (Path path : paths.toList()) Files.delete(path);
      }
      Files.delete(dir);
    }
  }
}
