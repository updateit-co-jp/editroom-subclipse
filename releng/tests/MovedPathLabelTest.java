/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.util;

import org.eclipse.core.runtime.IPath;

/** Run with JDK 21 and the Eclipse 4.36 plug-ins on the class path. No workspace is required. */
public final class MovedPathLabelTest {
  private static int checks;

  public static void main(String[] args) {
    IPath root = IPath.fromOSString("/work/ws");
    check(root, IPath.fromOSString("/work/ws/sample/old.txt"), "/sample/old.txt");
    check(root, IPath.fromOSString("/work/ws/project/日本語/a b.tmp"), "/project/日本語/a b.tmp");
    check(IPath.fromOSString("/"), IPath.fromOSString("/project/file"), "/project/file");
    unchanged(root, IPath.fromOSString("/work/ws-new/sample/old.txt"));
    unchanged(root, IPath.fromOSString("/other/work/別のプロジェクト/a b.txt"));
    unchanged(IPath.fromOSString("/work/long-workspace"), IPath.fromOSString("/src/a"));
    unchanged(root, root);
    unchanged(null, IPath.fromOSString("/src/project/a.txt"));

    IPath windowsRoot = IPath.forWindows("C:\\work\\ws");
    check(windowsRoot, IPath.forWindows("C:\\work\\ws\\example\\a.txt"), "/example/a.txt");
    unchanged(windowsRoot, IPath.forWindows("D:\\work\\ws\\example\\a.txt"));
    unchanged(windowsRoot, IPath.forWindows("C:\\work\\ws-other\\example\\a.txt"));
    IPath uncRoot = IPath.forWindows("//server/share/ws");
    check(uncRoot, IPath.forWindows("//server/share/ws/例/test.txt"), "/例/test.txt");
    unchanged(uncRoot, IPath.forWindows("//server/share/ws2/例/test.txt"));
    unchanged(uncRoot, IPath.forWindows("//other/share/ws/例/test.txt"));
    System.out.println("MovedPathLabelTest: " + checks + " checks passed");
  }

  private static void unchanged(IPath root, IPath path) {
    check(root, path, path.toOSString());
  }

  private static void check(IPath root, IPath path, String expected) {
    String actual = MovedPathLabel.forDisplay(root, path);
    if (!expected.equals(actual)) {
      throw new AssertionError(root + ", " + path + ": " + actual + " != " + expected);
    }
    checks++;
  }
}
