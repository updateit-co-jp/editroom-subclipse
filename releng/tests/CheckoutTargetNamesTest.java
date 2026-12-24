/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.lang.reflect.Proxy;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.commands.CheckoutCommand;
import jp.updateit.subclipse.ui.operations.CheckoutAsProjectOperation;

public final class CheckoutTargetNamesTest {
  public static void main(String[] args) throws Exception {
    CheckoutTargetNames.validate(new IProject[0]);
    CheckoutTargetNames.validate(projects("one", "two", "three"));
    rejects(() -> CheckoutTargetNames.validate(projects("same", "other", "same")), "same");
    rejects(() -> CheckoutTargetNames.validate(projects("sample", "SAMPLE")), "SAMPLE");

    CheckoutTargetNames names = new CheckoutTargetNames();
    names.add("prefix_project_suffix");
    rejects(() -> names.add("prefix_project_suffix"), "prefix_project_suffix");

    // No real workstation or SVN access: this must reject before touching the first remote folder.
    IProject[] duplicates = projects("first", "first");
    ISVNRemoteFolder[] remotes = new ISVNRemoteFolder[duplicates.length];
    rejects(() -> new CheckoutCommand(remotes, duplicates).run(new NullProgressMonitor()), "first");
    rejects(() -> new CheckoutAsProjectOperation(null, remotes, duplicates)
        .execute(new NullProgressMonitor()), "first");
  }

  private static IProject[] projects(String... names) {
    IProject[] result = new IProject[names.length];
    for (int i = 0; i < names.length; i++) {
      String name = names[i];
      result[i] = (IProject) Proxy.newProxyInstance(
          IProject.class.getClassLoader(), new Class<?>[] { IProject.class },
          (proxy, method, args) -> {
            if (method.getName().equals("getName")) return name;
            throw new AssertionError("Workspace operation attempted before validation: " + method);
          });
    }
    return result;
  }

  private interface Work { void run() throws Exception; }

  private static void rejects(Work work, String name) throws Exception {
    try {
      work.run();
      throw new AssertionError("Duplicate project accepted: " + name);
    } catch (SVNException e) {
      if (!e.getMessage().contains(name)) throw new AssertionError(e);
    }
  }
}
