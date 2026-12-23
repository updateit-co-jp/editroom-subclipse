/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.graph.cache;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Date;

/** Exercises the cache writer, backward search, copy-from history and decoded refresh path. */
public final class GraphCacheRootTest {
  public static void main(String[] args) throws Exception {
    Path temp = Files.createTempDirectory("graph-root-");
    Cache cache = new Cache(temp.toFile(), "repo");
    try {
      cache.startUpdate();
      add(cache, 1, new LogMessageChangePath('A', "/C++"),
          new LogMessageChangePath('A', "/a b"), new LogMessageChangePath('A', "/%2B"));
      for (int i = 2; i <= 1025; i++) add(cache, i);
      add(cache, 1026, new LogMessageChangePath('A', "/copy", "/%2B", 1));
      cache.finishUpdate();

      check(cache.findRootNode("/C++", 1026, null), "/C++");
      check(cache.findRootNode("/C%2B%2B", 1026, null), "/C++");
      check(cache.findRootNode("/a%20b", 1026, null), "/a b");
      check(cache.findRootNode("/%252B", 1026, null), "/%2B");
      check(cache.findRootNode("/copy", 1026, null), "/%2B");
      check(cache.findRootNodeForRepositoryPath("/%2B", 1026, null), "/%2B");

      int[] read = {0};
      try {
        cache.findRootNode("/absent", 1026, () -> {
          if (++read[0] > 1026) throw new AssertionError("duplicate revision");
        });
        throw new AssertionError("reported absent path as found");
      } catch (CacheException expected) {
        if (read[0] != 1026 || !expected.getMessage().contains("/absent")) throw expected;
      }
    } finally {
      cache.close();
      try (var paths = Files.walk(temp)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private static void add(Cache cache, int revision, LogMessageChangePath... paths) {
    LogMessage log = new LogMessage(revision, "tester", new Date(0), "change");
    log.setChangedPaths(paths);
    cache.update(log);
  }

  private static void check(Node n, String path) {
    if (!path.equals(n.getPath()) || n.getRevision() != 1) {
      throw new AssertionError(n.getPath() + "@" + n.getRevision());
    }
  }
}
