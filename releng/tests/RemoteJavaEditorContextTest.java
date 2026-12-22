/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.ui.editor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.eclipse.core.runtime.Path;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public final class RemoteJavaEditorContextTest {
  public static void main(String[] args) throws Exception {
    SVNUrl remote = new SVNUrl("svn://127.0.0.1:3691/svn/root/src/Fixture.java");
    Map<String, SVNUrl> projects = new LinkedHashMap<>();
    projects.put("Fixture.java", new SVNUrl("svn://127.0.0.1:3691/svn/root-alternate"));
    projects.put("SameFolderElsewhere", new SVNUrl("svn://127.0.0.1:3692/svn/root"));
    projects.put("Parent", new SVNUrl("svn://127.0.0.1:3691/svn"));
    SVNUrl owner = new SVNUrl("svn://127.0.0.1:3691/svn/root");
    projects.put("Different local label", owner);
    expect("Different local label".equals(RemoteJavaEditorContext.selectOwner(projects, remote)),
        "the most specific verified working copy must win, not a URL string match");
    projects.put("Second checkout", owner);
    expect(RemoteJavaEditorContext.selectOwner(projects, remote) == null,
        "cannot assume which local project is correct when two checkouts match");
    expect(RemoteJavaEditorContext.selectOwner(
        Map.of("Unrelated", new SVNUrl("svn://127.0.0.1:3691/svn/root-2")), remote) == null,
        "sibling directory prefix must not match, even on the same SVN host");
    expect(RemoteJavaEditorContext.selectOwner(Map.of("Authority", owner),
        new SVNUrl("svn://127.0.0.2:3691/svn/root/src/Fixture.java")) == null,
        "same directories on another repository host do not establish ownership");

    String[] windows = Path.forWindows("C:\\Users\\Other\\Temp\\Different local label\\svn.java").segments();
    String[] unc = Path.forWindows("\\\\Sharing\\Temp\\Different local label\\svn.java").segments();
    String[] posix = Path.forPosix("/tmp/Neutral/Different local label/svn.java").segments();
    expect(!RemoteJavaEditorContext.onlyOwner(windows,
        Set.of("Other", "Different local label"), "Different local label"),
        "JDT can match names in the Windows temporary folder's ancestors");
    expect(!RemoteJavaEditorContext.onlyOwner(unc,
        Set.of("Sharing", "Different local label"), "Different local label"),
        "the UNC host/share are also segments JDT can see");
    expect(RemoteJavaEditorContext.onlyOwner(posix,
        Set.of("Fixture.java", "Different local label"), "Different local label"),
        "the original file name need not appear in the physical path");
    expect(RemoteJavaEditorContext.onlyOwner(Path.forPosix("/tmp/svn123.java").segments(),
        Set.of("Different local label"), null), "a flat private file can safely use the default JRE");
    System.out.println("PASS historical Java editor ownership, ambiguous matches and TEMP paths");
  }

  private static void expect(boolean result, String message) {
    if (!result) throw new AssertionError(message);
  }
}
