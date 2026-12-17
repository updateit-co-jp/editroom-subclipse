/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and are available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.core.commands;

import java.util.HashSet;
import java.util.Set;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;

/** Standalone regression for the Revert command's path ordering and duplicate selections. */
public final class RevertedAddsTest {
  public static void main(String[] args) {
    Set<IPath> reverted = new HashSet<>();
    IPath folder = new Path("/project/追加");
    check(false, folder, reverted);
    reverted.add(folder);
    check(true, folder, reverted);
    // A sibling (e.g. 追加!f) can appear between the folder and its child in Collator order.
    check(false, new Path("/project/追加!f"), reverted);
    check(true, folder.append("file.txt"), reverted);
    check(true, folder.append("nested/child.txt"), reverted);
    check(false, new Path("/project/追加2/other.txt"), reverted);
    check(false, new Path("/elsewhere/追加/file.txt"), reverted);
    IPath file = new Path("/project/x");
    reverted.add(file);
    check(true, file, reverted);
    check(false, new Path("/project/X"), reverted);
    check(false, new Path("/project"), reverted);
    System.out.println("RevertedAddsTest: 10 checks passed");
  }

  private static void check(boolean expected, IPath path, Set<IPath> reverted) {
    if (expected != RevertResourcesCommand.alreadyReverted(path, reverted))
      throw new AssertionError(path);
  }
}
