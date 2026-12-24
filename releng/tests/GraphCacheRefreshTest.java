/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.graph.cache;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNInfo;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNLogMessageCallback;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** The two refresh entry points must never publish partially rebuilt graph history. */
public final class GraphCacheRefreshTest {
  public static void main(String[] args) throws Exception {
    Path temp = Files.createTempDirectory("graph-refresh-test-");
    FailingCache cache = new FailingCache(temp);
    Path repo = temp.resolve("repo");
    try {
      cache.startUpdate();
      for (int rev = 1; rev <= 5; rev++) cache.update(log(rev, "original " + rev));
      cache.finishUpdate();
      byte[] revisions = Files.readAllBytes(repo.resolve("revisions"));
      byte[] messages = Files.readAllBytes(repo.resolve("logMessages"));
      Node selected = new Node();
      selected.setPath("/T");
      selected.setRevision(3);
      ISVNInfo info = (ISVNInfo) Proxy.newProxyInstance(
          ISVNInfo.class.getClassLoader(), new Class<?>[] {ISVNInfo.class},
          (proxy, method, arguments) -> {
            if ("getRepository".equals(method.getName())) return new SVNUrl("file:///fixture/repo");
            throw new AssertionError(method);
          });

      // Real refresh path, not merely a test of the file-move helper.
      for (int mode = 0; mode <= 3; mode++) {
        int failure = mode;
        expectFailure(() -> cache.refresh(List.of(selected), info, new NullProgressMonitor(), 10,
            client(callback -> {
              switch (failure) {
                case 0 -> throw new SVNClientException("unavailable repository");
                case 1 -> {
                  callback.singleMessage(log(3, "partial"));
                  throw new SVNClientException("failed after callback");
                }
                case 2 -> {} // No history returned, even though no error was thrown.
                case 3 -> callback.singleMessage(log(4, "wrong revision"));
                default -> throw new AssertionError();
              }
            })));
        unchanged(cache, repo, revisions, messages);
      }

      // User cancellation after a callback is not an error and leaves the pair alone.
      NullProgressMonitor monitor = new NullProgressMonitor();
      cache.refresh(List.of(selected), info, monitor, 10, client(callback -> {
        callback.singleMessage(log(3, "cancelled"));
        monitor.setCanceled(true);
      }));
      unchanged(cache, repo, revisions, messages);

      // Both overloads must preserve the pair if writing the temporary history fails.
      LogMessage bad = log(3, "invalid author");
      bad.setAuthor("a".repeat(65536));
      expectFailure(() -> cache.refresh(List.of(bad), new NullProgressMonitor(), 10));
      unchanged(cache, repo, revisions, messages);

      // Fail only after installing the new index; it must be restored as well.
      cache.failSecondMove = true;
      expectFailure(() -> cache.refresh(List.of(log(3, "replacement")),
          new NullProgressMonitor(), 10));
      cache.failSecondMove = false;
      unchanged(cache, repo, revisions, messages);

      // A successful callback stream with merged children preserves the index
      // and all later records. Children belong to the enclosing log record.
      LogMessage refreshed = log(3, "success");
      LogMessage[] children = {log(2, "merged child")};
      refreshed.setChildMessages(children);
      cache.refresh(List.of(selected), info, new NullProgressMonitor(), 10, client(callback -> {
        callback.singleMessage(refreshed);
        callback.singleMessage(children[0]);
        callback.singleMessage(null);
      }));
      check(cache.getLatestRevision() == 5, "nested logs changed top-level index");
      readback(cache, repo, 3, "success", true);
      readback(cache, repo, 4, "original 4", false);
      readback(cache, repo, 5, "original 5", false);

      // Refresh another record via the other overload, retaining merge children
      // and handling a subsequent successful refresh on the same Cache object.
      cache.refresh(List.of(log(4, "updated 4")), new NullProgressMonitor(), 10);
      check(cache.getLatestRevision() == 5, "refresh changed latest revision");
      readback(cache, repo, 3, "success", true);
      readback(cache, repo, 4, "updated 4", false);
      readback(cache, repo, 5, "original 5", false);
      noTemporaryFiles(repo);

      // Earlier versions appended an index entry for each nested log as well.
      // Such a cache must be repaired by a refresh, not rejected forever.
      byte[] index = Files.readAllBytes(repo.resolve("revisions"));
      Files.write(repo.resolve("revisions"), Arrays.copyOf(index, index.length + Long.BYTES));
      cache.refresh(List.of(log(5, "updated 5")), new NullProgressMonitor(), 10);
      check(cache.getLatestRevision() == 5, "legacy index was not rebuilt");
      readback(cache, repo, 3, "success", true);
      readback(cache, repo, 5, "updated 5", false);

      // Any other mismatch means that the stored history is incomplete.
      index = Files.readAllBytes(repo.resolve("revisions"));
      byte[] surplus = Arrays.copyOf(index, index.length + 2 * Long.BYTES);
      Files.write(repo.resolve("revisions"), surplus);
      expectFailure(() -> cache.refresh(List.of(log(5, "rejected")), new NullProgressMonitor(), 10));
      check(Arrays.equals(surplus, Files.readAllBytes(repo.resolve("revisions"))), "index replaced");
      readback(cache, repo, 5, "updated 5", false);
      noTemporaryFiles(repo);
    } finally {
      cache.close();
      try (var paths = Files.walk(temp)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  private static final class FailingCache extends Cache {
    boolean failSecondMove;

    FailingCache(Path temp) { super(temp.toFile(), "repo"); }

    @Override
    void replaceCacheFile(Path source, Path target) throws IOException {
      if (failSecondMove && source.getFileName().toString().equals("logMessages")) {
        throw new IOException("simulated failed installation of logMessages");
      }
      super.replaceCacheFile(source, target);
    }
  }

  @FunctionalInterface
  private interface Deliver { void run(ISVNLogMessageCallback callback) throws SVNClientException; }

  private static ISVNClientAdapter client(Deliver deliver) {
    return (ISVNClientAdapter) Proxy.newProxyInstance(ISVNClientAdapter.class.getClassLoader(),
        new Class<?>[] {ISVNClientAdapter.class}, (proxy, method, args) -> {
          if (!"getLogMessages".equals(method.getName())) throw new AssertionError(method);
          deliver.run((ISVNLogMessageCallback) args[args.length - 1]);
          return null;
        });
  }

  private static void expectFailure(Runnable operation) {
    try {
      operation.run();
      throw new AssertionError("refresh unexpectedly succeeded");
    } catch (CacheException expected) {
      // Error must reach the caller rather than being silently ignored.
    }
  }

  private static LogMessage log(int revision, String message) {
    LogMessage log = new LogMessage(revision, "tester", new Date(0), message);
    log.setChangedPaths(new LogMessageChangePath[] {
        new LogMessageChangePath(revision == 1 ? 'A' : 'M', "/T")});
    return log;
  }

  private static void unchanged(Cache cache, Path repo, byte[] rev, byte[] logs) throws Exception {
    check(cache.getLatestRevision() == 5, "lost revisions");
    check(Arrays.equals(rev, Files.readAllBytes(repo.resolve("revisions"))), "index overwritten");
    check(Arrays.equals(logs, Files.readAllBytes(repo.resolve("logMessages"))), "history overwritten");
    noTemporaryFiles(repo);
  }

  private static void noTemporaryFiles(Path repo) throws IOException {
    try (var files = Files.list(repo)) {
      check(files.count() == 2, "unexpected temporary or backup files");
    }
  }

  private static void readback(Cache cache, Path repo, int revision, String expected, boolean merged)
      throws IOException {
    ISVNLogMessage[] buffer = new ISVNLogMessage[1];
    try (var file = new RandomAccessFile(repo.resolve("logMessages").toFile(), "r")) {
      file.seek(cache.getSeek(revision));
      cache.readNext(file, buffer, 1);
      check(buffer[0].getRevision().getNumber() == revision
          && expected.equals(buffer[0].getMessage()), "wrong log at r" + revision);
      check(buffer[0].hasChildren() == merged, "wrong merge history at r" + revision);
      if (merged) check("merged child".equals(buffer[0].getChildMessages()[0].getMessage()),
          "merge child lost");
    }
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
