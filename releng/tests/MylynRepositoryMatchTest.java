/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.mylyn.tests;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import org.eclipse.mylyn.tasks.core.IRepositoryManager;
import org.eclipse.mylyn.tasks.core.TaskRepository;
import org.tigris.subversion.subclipse.mylyn.SubclipseTeamPlugin;

/**
 * Invoke verify() from a test copy of the Mylyn plug-in in Eclipse. The manager is read-only
 * and in memory; no real tracker is needed and registrations are not changed.
 */
public final class MylynRepositoryMatchTest {
  private static final String ROOT = "https://example.invalid";
  private static final String PROJECT = ROOT + "/issue";
  private static final String TASK = PROJECT + "/%BUGID%";

  public static void verify() {
    String partial = ROOT + "/iss";
    expect(-1, null, PROJECT);
    expect(-1, TASK);
    expect(-1, TASK, partial);
    expect(-1, PROJECT + "-archive/%BUGID%", PROJECT);
    expect(-1, PROJECT + "&other", PROJECT);
    expect(-1, ROOT + "2/issues/%BUGID%", ROOT);
    expect(-1, ROOT + "/Issue/%BUGID%", PROJECT);
    expect(0, PROJECT, PROJECT);
    expect(0, TASK, PROJECT);
    expect(0, TASK, PROJECT + "/");
    expect(0, TASK, ROOT + "/");
    expect(1, TASK, ROOT, PROJECT);
    expect(0, TASK, PROJECT, ROOT);
    expect(1, TASK, partial, PROJECT);
    expect(0, TASK, PROJECT, PROJECT);
    expect(0, PROJECT + "#%BUGID%", PROJECT);
    expect(1, PROJECT + "?id=%BUGID%", ROOT, PROJECT);
    expect(1, PROJECT + "?id=%BUGID%", PROJECT, PROJECT + "?id=");
    expect(1, PROJECT + "?project=A&id=%BUGID%", PROJECT, PROJECT + "?project=A");
    expect(0, PROJECT + "?project=AB&id=%BUGID%", PROJECT, PROJECT + "?project=A");
  }

  private static void expect(int index, String url, String... bases) {
    var repositories = Arrays.stream(bases).map(base -> new TaskRepository("local", base)).toList();
    var manager =
        (IRepositoryManager)
            Proxy.newProxyInstance(
                IRepositoryManager.class.getClassLoader(),
                new Class<?>[] {IRepositoryManager.class},
                (proxy, method, args) -> {
                  if (method.getName().equals("getAllRepositories")) return repositories;
                  throw new AssertionError(method.getName());
                });
    var actual = SubclipseTeamPlugin.getRepository(url, manager);
    var expected = index < 0 ? null : repositories.get(index);
    if (actual != expected) {
      throw new AssertionError(url + ": expected " + expected + ", got " + actual);
    }
  }
}
