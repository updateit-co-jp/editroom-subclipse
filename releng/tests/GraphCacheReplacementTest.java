/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.graph.cache;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/** Check root lookup and graph edges against SVN's replacement and copy-from semantics. */
public final class GraphCacheReplacementTest {
  public static void main(String[] args) throws Exception {
    Path temp = Files.createTempDirectory("graph-replacement-");
    try {
      fileReplacement(temp);
      replacedDirectory(temp, false);
      replacedDirectory(temp, true);
      replacementFromSameLineage(temp);
      childAddedToReplacedDirectory(temp, false);
      childAddedToReplacedDirectory(temp, true);
    } finally {
      try (var paths = Files.walk(temp)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private static void fileReplacement(Path temp) {
    Cache cache = new Cache(temp.toFile(), "file");
    try {
      cache.startUpdate();
      // svn log -v T@4: r4 M /T, r3 R /T (from /S:1), r1 A /S.
      add(cache, 1, change('A', "/T"), change('A', "/S"));
      add(cache, 2, change('M', "/T"));
      add(cache, 3, copy('R', "/T", "/S", 1));
      add(cache, 4, change('M', "/T"));
      // svn log -v T@5: r5 R /T, no copy-from.
      add(cache, 5, change('R', "/T"));
      add(cache, 6, change('M', "/T"));
      add(cache, 7, copy('A', "/new-copy", "/T", 5));
      // A copy from the older T generation remains linked to that generation.
      add(cache, 8, copy('A', "/old-copy", "/T", 2));
      cache.finishUpdate();

      Graph old = graph(cache, "/T", 2, "/T", 1);
      List<Node> oldNodes = nodes(old, "/T");
      revisions(oldNodes, 1, 2, 3);
      check(oldNodes.get(2).getAction() == 'D', "old T must end at replacement");
      check(old.getBranch("/new-copy") == null, "old T must not follow a later incarnation");
      revisions(nodes(old, "/old-copy"), 8);

      Graph copied = graph(cache, "/T", 4, "/S", 1);
      List<Node> copiedNodes = nodes(copied, "/T");
      revisions(copiedNodes, 3, 4, 5);
      Node replacement = copiedNodes.get(0);
      check(replacement.getAction() == 'R' && replacement.getParent() == null
          && replacement.getSource() == nodes(copied, "/S").get(0), "copy lineage");
      check(copiedNodes.get(1).getParent() == replacement, "edit follows replacement");
      check(copiedNodes.get(2).getAction() == 'D', "unrelated second replacement ends lineage");
      check(copied.getBranch("/new-copy") == null, "must not copy from ended T at r5");

      Graph fresh = graph(cache, "/T", 6, "/T", 5);
      revisions(nodes(fresh, "/T"), 5, 6);
      check(nodes(fresh, "/T").get(0).getAction() == 'R', "new replacement root");
      revisions(nodes(fresh, "/new-copy"), 7);
      check(fresh.getBranch("/old-copy") == null, "cannot follow copy of former T");
    } finally {
      cache.close();
    }
  }

  private static void replacedDirectory(Path temp, boolean reverse) {
    Cache cache = new Cache(temp.toFile(), "dir-" + reverse);
    try {
      cache.startUpdate();
      add(cache, 1, change('A', "/target"), change('A', "/target/f"), change('A', "/target/g"),
          change('A', "/source"), change('A', "/source/f"), change('A', "/source/g"));
      add(cache, 2, change('M', "/target/f"), change('M', "/target/g"));
      var parent = copy('R', "/target", "/source", 1);
      var child = change('R', "/target/f");
      if (reverse) add(cache, 3, child, parent);
      else add(cache, 3, parent, child);
      add(cache, 4, change('M', "/target/f"), change('M', "/target/g"));
      cache.finishUpdate();

      Graph retained = graph(cache, "/target/g", 4, "/source/g", 1);
      revisions(nodes(retained, "/target/g"), 3, 4);
      check(nodes(retained, "/target/g").get(0).getSource() == nodes(retained, "/source/g").get(0),
          "directory copy must follow retained child");
      Graph overwritten = graph(cache, "/source/f", 4, "/source/f", 1);
      check(overwritten.getBranch("/target/f") == null, "explicit child R overrides directory copy");
      Graph fresh = graph(cache, "/target/f", 4, "/target/f", 3);
      revisions(nodes(fresh, "/target/f"), 3, 4);
      Graph old = graph(cache, "/target/g", 2, "/target/g", 1);
      revisions(nodes(old, "/target/g"), 1, 2, 3);
      check(nodes(old, "/target/g").get(2).getAction() == 'D', "old descendant ends");
    } finally {
      cache.close();
    }
  }

  private static void replacementFromSameLineage(Path temp) {
    Cache cache = new Cache(temp.toFile(), "same");
    try {
      cache.startUpdate();
      add(cache, 1, change('A', "/T"));
      add(cache, 2, change('M', "/T"));
      add(cache, 3, copy('R', "/T", "/T", 1));
      add(cache, 4, change('M', "/T"));
      cache.finishUpdate();
      List<Node> ns = nodes(graph(cache, "/T", 4, "/T", 1), "/T");
      revisions(ns, 1, 2, 3, 4);
      check(ns.get(2).getSource() == ns.get(0) && ns.get(2).getParent() == null,
          "same-path replacement must connect to specified predecessor, not last edit");
      check(ns.get(3).getParent() == ns.get(2), "subsequent edit should follow replacement");
    } finally {
      cache.close();
    }
  }

  /** SVN logs "R /dir" and "A /dir/f" when a replaced directory gets a new child f. */
  private static void childAddedToReplacedDirectory(Path temp, boolean copied) {
    Cache cache = new Cache(temp.toFile(), "child-" + copied);
    try {
      cache.startUpdate();
      add(cache, 1, change('A', "/dir"), change('A', "/dir/f"), change('A', "/other"));
      add(cache, 2, change('M', "/dir/f"));
      add(cache, 3, change('R', "/dir"),
          copied ? copy('A', "/dir/f", "/other", 1) : change('A', "/dir/f"));
      add(cache, 4, change('M', "/dir/f"));
      cache.finishUpdate();

      List<Node> old = nodes(graph(cache, "/dir/f", 2, "/dir/f", 1), "/dir/f");
      revisions(old, 1, 2, 3);
      check(old.get(2).getAction() == 'D', "old child must end with its replaced directory");
      Graph current = copied ? graph(cache, "/dir/f", 4, "/other", 1)
          : graph(cache, "/dir/f", 4, "/dir/f", 3);
      revisions(nodes(current, "/dir/f"), 3, 4);
    } finally {
      cache.close();
    }
  }

  private static Graph graph(Cache cache, String path, int rev, String origin, int first) {
    Node root = cache.findRootNodeForRepositoryPath(path, rev, null);
    check(origin.equals(root.getPath()) && first == root.getRevision(), "wrong origin " + root);
    return cache.createGraph(root.getPath(), root.getRevision(), null);
  }

  @SuppressWarnings("unchecked")
  private static List<Node> nodes(Graph graph, String path) {
    Branch branch = graph.getBranch(path);
    check(branch != null, "missing branch " + path);
    return branch.getNodes();
  }

  private static void revisions(List<Node> nodes, long... expected) {
    check(nodes.size() == expected.length, "wrong revisions " + nodes);
    for (int i = 0; i < expected.length; i++)
      check(nodes.get(i).getRevision() == expected[i], "wrong revision " + nodes);
  }

  private static LogMessageChangePath change(char action, String path) {
    return new LogMessageChangePath(action, path);
  }

  private static LogMessageChangePath copy(char action, String path, String source, int revision) {
    return new LogMessageChangePath(action, path, source, revision);
  }

  private static void add(Cache cache, int revision, LogMessageChangePath... paths) {
    LogMessage log = new LogMessage(revision, "tester", new Date(0), "change");
    log.setChangedPaths(paths);
    cache.update(log);
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
