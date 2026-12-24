/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.graph.editors;

import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import jp.updateit.subclipse.graph.cache.Cache;
import jp.updateit.subclipse.graph.cache.CacheException;
import jp.updateit.subclipse.graph.cache.LogMessage;
import jp.updateit.subclipse.graph.cache.LogMessageChangePath;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNLogMessageCallback;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** An interrupted history append must leave a cache that the next attempt can continue. */
public final class GraphHistoryInterruptionTest {
  private static final int HEAD = 6;
  private static Path temp;
  private static int caches;

  public static void main(String[] args) throws Exception {
    temp = Files.createTempDirectory("graph-history-interruption-");
    try {
      for (boolean merged : new boolean[] {false, true}) {
        Path complete = newCache();
        retrieve(complete, merged, client(merged, 0, false), new NullProgressMonitor());
        verify(complete);
        int callbacks = events(1, merged).size();
        for (int at = 1; at <= callbacks; at++) {
          for (boolean clientStops : new boolean[] {true, false}) {
            interrupt(complete, merged, at, clientStops, true);
            interrupt(complete, merged, at, clientStops, false);
          }
        }
        crashes(complete, merged);
      }
      legacyIndex();
      concurrentGraphAccess();
    } finally {
      try (var paths = Files.walk(temp)) {
        for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  /** Cancel, or fail to write, at one callback; then retry without clearing the cache. */
  private static void interrupt(
      Path complete, boolean merged, int at, boolean clientStops, boolean cancel)
      throws Exception {
    String label = (cancel ? "cancel" : "I/O error") + " at " + at + ", merged " + merged;
    Path repo = newCache();
    NullProgressMonitor monitor = new NullProgressMonitor();
    boolean failed = false;
    try {
      retrieve(repo, merged, new Client(merged, at, clientStops, cancel, monitor).proxy(), monitor);
    } catch (SVNClientException | CacheException e) {
      failed = true;
    }
    // Only top-level revisions and their direct children are stored, so only they can fail.
    int depth = 0;
    for (ISVNLogMessage event : events(1, merged).subList(0, at - 1)) {
      if (event == null) depth--;
      else if (event.hasChildren()) depth++;
    }
    boolean canFail =
        cancel ? clientStops : events(1, merged).get(at - 1) != null && depth < 2;
    check(failed == canFail, label + ": wrong outcome");
    byte[] index = Files.readAllBytes(repo.resolve("revisions"));
    check(isPrefix(index, Files.readAllBytes(complete.resolve("revisions"))), label + ": index");
    byte[] log = Files.readAllBytes(repo.resolve("logMessages"));
    check(isPrefix(log, Files.readAllBytes(complete.resolve("logMessages"))), label + ": log");
    if (failed || cancel) {
      // Everything that was complete before the interruption is still there.
      long done = 0;
      List<ISVNLogMessage> events = events(1, merged);
      for (int i = 0, level = 0; i < at - 1; i++) {
        ISVNLogMessage event = events.get(i);
        if (event == null) level--;
        else if (event.hasChildren()) level++;
        if (level == 0) done++;
      }
      check(index.length / Long.BYTES == done, label + ": kept " + index.length / Long.BYTES);
    }
    retrieve(repo, merged, client(merged, 0, false), new NullProgressMonitor());
    same(complete, repo, label);
    verify(repo);
  }

  /** The process can end at any byte, with the index written before (old) or after the record. */
  private static void crashes(Path complete, boolean merged) throws Exception {
    byte[] log = Files.readAllBytes(complete.resolve("logMessages"));
    byte[] index = Files.readAllBytes(complete.resolve("revisions"));
    long[] starts = new long[HEAD + 1];
    for (int i = 0; i < HEAD; i++) starts[i] = ByteBuffer.wrap(index).getLong(i * Long.BYTES);
    starts[HEAD] = log.length;
    for (int length = 0; length <= log.length; length++) {
      for (boolean indexFirst : new boolean[] {true, false}) {
        int indexed = 0;
        while (indexed < HEAD
            && (indexFirst ? starts[indexed] <= length : starts[indexed + 1] <= length)) indexed++;
        int done = 0;
        while (done < HEAD && starts[done + 1] <= length) done++;
        for (int torn : new int[] {0, 3}) {
          Path repo = newCache();
          Files.write(repo.resolve("logMessages"), Arrays.copyOf(log, length));
          int bytes = Math.min(index.length, indexed * Long.BYTES + torn);
          Files.write(repo.resolve("revisions"), Arrays.copyOf(index, bytes));
          Cache cache = cache(repo);
          cache.discardIncompleteTail();
          check(cache.getLatestRevision() == done, "crash at byte " + length + " kept "
              + cache.getLatestRevision() + " of " + done);
          retrieve(repo, merged, client(merged, 0, false), new NullProgressMonitor());
          same(complete, repo, "crash at byte " + length);
        }
      }
    }
  }

  /** Earlier versions also indexed merged children. Do not cut the record that contains them. */
  private static void legacyIndex() throws Exception {
    Path complete = newCache();
    Cache cache = cache(complete);
    LogMessage parent = log(3, true);
    parent.setChildMessages(new LogMessage[] {log(1, false), log(2, false)});
    cache.startUpdate();
    cache.update(log(1, false));
    cache.update(log(2, false));
    cache.update(parent);
    for (ISVNLogMessage child : parent.getChildMessages()) cache.update(child);
    cache.update(null);
    cache.finishUpdate();
    byte[] log = Files.readAllBytes(complete.resolve("logMessages"));
    byte[] index = Files.readAllBytes(complete.resolve("revisions"));
    check(index.length == 3 * Long.BYTES, "legacy fixture");
    // Children have no count of their own children, unlike a top-level record.
    int child = (int) (ByteBuffer.wrap(index).getLong(Long.BYTES)) - Integer.BYTES;
    int second = log.length - child;
    int first = second - child;
    ByteBuffer legacy = ByteBuffer.allocate(index.length + 2 * Long.BYTES).put(index);
    legacy.putLong(first).putLong(second);
    Files.write(complete.resolve("revisions"), legacy.array());
    cache.discardIncompleteTail();
    check(Arrays.equals(log, Files.readAllBytes(complete.resolve("logMessages"))),
        "legacy record was cut");
    check(Arrays.equals(index, Files.readAllBytes(complete.resolve("revisions"))),
        "legacy index was not repaired");
  }

  /** A reader cannot see the body of an in-flight append, and UI cache clearing never waits. */
  private static void concurrentGraphAccess() throws Exception {
    Path repo = newCache();
    Cache writer = cache(repo);
    writer.startUpdate();
    writer.update(log(1, false));
    writer.finishUpdate();
    var pool = Executors.newSingleThreadExecutor();
    CountDownLatch waiting = new CountDownLatch(1);
    Cache.lockCaches(new NullProgressMonitor());
    try {
      writer.startUpdate();
      writer.update(log(2, true)); // partial record: no merged child count written yet

      var reader = pool.submit(() -> {
        check(!Cache.tryLockForClear(), "UI cleared a cache during graph update");
        waiting.countDown();
        Cache.lockCaches(new NullProgressMonitor());
        try {
          Cache cache = cache(repo);
          cache.discardIncompleteTail();
          var root = cache.findRootNodeForRepositoryPath("/T", 2, null);
          check(cache.createGraph(root.getPath(), root.getRevision(), null).getNodes().length == 2,
              "reader saw a partial record");
        } finally {
          Cache.unlockCaches();
        }
        return null;
      });
      check(waiting.await(5, TimeUnit.SECONDS), "reader did not start");
      try {
        reader.get(300, TimeUnit.MILLISECONDS);
        throw new AssertionError("reader ran during cache update");
      } catch (TimeoutException expected) {
        // It must wait for the final child and index entry.
      }
      writer.update(log(1, false));
      writer.update(null);
      writer.finishUpdate();
      Cache.unlockCaches();
      try {
        reader.get(5, TimeUnit.SECONDS);
      } finally {
        Cache.lockCaches(new NullProgressMonitor());
      }

      CountDownLatch checkingCancel = new CountDownLatch(1);
      NullProgressMonitor canceled = new NullProgressMonitor() {
        @Override
        public boolean isCanceled() {
          checkingCancel.countDown();
          return super.isCanceled();
        }
      };
      var cancelledWaiter = pool.submit(() -> {
        try {
          Cache.lockCaches(canceled);
          try {
            throw new AssertionError("cancelled waiter acquired the lock");
          } finally {
            Cache.unlockCaches();
          }
        } catch (OperationCanceledException expected) {
          return null;
        }
      });
      check(checkingCancel.await(5, TimeUnit.SECONDS), "cancelled waiter did not start");
      canceled.setCanceled(true);
      cancelledWaiter.get(5, TimeUnit.SECONDS);
    } finally {
      writer.close();
      Cache.unlockCaches();
      pool.shutdownNow();
      check(pool.awaitTermination(5, TimeUnit.SECONDS), "reader did not terminate");
    }
    check(Cache.tryLockForClear(), "cache remains locked after completing graph operations");
    Cache.unlockCaches();
  }

  private static Path newCache() throws Exception {
    Path repo = temp.resolve("repo" + ++caches);
    cache(repo);
    return repo;
  }

  private static Cache cache(Path repo) {
    return new Cache(repo.getParent().toFile(), repo.getFileName().toString());
  }

  private static void retrieve(
      Path repo, boolean merged, ISVNClientAdapter client, NullProgressMonitor monitor)
      throws Exception {
    Cache cache = cache(repo);
    try {
      GraphBackgroundTask.retrieveHistory(cache, client, new SVNUrl("file:///fixture/repository"),
          HEAD, null, monitor, 10, merged);
    } finally {
      cache.close();
    }
  }

  private static ISVNClientAdapter client(boolean merged, int at, boolean clientStops) {
    return new Client(merged, at, clientStops, false, null).proxy();
  }

  /** Delivers log messages like JavaHL: a parent, its merged children, then null. */
  private record Client(
      boolean merged, int at, boolean stops, boolean cancel, NullProgressMonitor monitor) {
    ISVNClientAdapter proxy() {
      return (ISVNClientAdapter) Proxy.newProxyInstance(ISVNClientAdapter.class.getClassLoader(),
          new Class<?>[] {ISVNClientAdapter.class}, (proxy, method, args) -> {
            if (method.getName().equals("cancelOperation")) return null;
            int first = (int) ((SVNRevision.Number) args[1]).getNumber();
            ISVNLogMessageCallback callback = (ISVNLogMessageCallback) args[9];
            int count = 0;
            for (ISVNLogMessage event : events(first, merged)) {
              boolean now = ++count == at;
              if (now && cancel) monitor.setCanceled(true);
              // Longer than writeUTF accepts, so writing fails after part of the record.
              if (now && !cancel && event != null) event = unwritable(event);
              try {
                callback.singleMessage(event);
              } catch (RuntimeException e) {
                if (stops) throw e;
              }
              if (now && cancel && stops) throw new SVNClientException("canceled");
            }
            return null;
          });
    }
  }

  private static List<ISVNLogMessage> events(int first, boolean merged) {
    List<ISVNLogMessage> events = new ArrayList<>();
    for (int revision = first; revision <= HEAD; revision++) {
      boolean parent = merged && revision % 3 == 0;
      events.add(log(revision, parent));
      if (parent) {
        // Distinct children per parent; one of them has merged history itself.
        events.add(log(revision - 2, false));
        events.add(log(revision - 1, true));
        events.add(log(1, false));
        events.add(null);
        events.add(null);
      }
    }
    return events;
  }

  private static LogMessage log(int revision, boolean children) {
    return log(revision, "tester", children);
  }

  private static LogMessage unwritable(ISVNLogMessage original) {
    return log((int) original.getRevision().getNumber(), "x".repeat(70000), original.hasChildren());
  }

  private static LogMessage log(int revision, String author, boolean children) {
    LogMessage log = new LogMessage(revision, author, new Date(0), "message") {
      @Override
      public boolean hasChildren() {
        return children;
      }
    };
    log.setChangedPaths(new LogMessageChangePath[] {
        new LogMessageChangePath(revision == 1 ? 'A' : 'M', "/T")});
    return log;
  }

  private static void verify(Path repo) throws Exception {
    Cache cache = cache(repo);
    check(cache.getLatestRevision() == HEAD, "wrong cache length");
    try (var file = new RandomAccessFile(repo.resolve("logMessages").toFile(), "r")) {
      for (int revision = 1; revision <= HEAD; revision++) {
        file.seek(cache.getSeek(revision));
        ISVNLogMessage[] buffer = new ISVNLogMessage[1];
        cache.readNext(file, buffer, 1);
        check(buffer[0].getRevision().getNumber() == revision, "wrong revision " + revision);
      }
    }
    var root = cache.findRootNodeForRepositoryPath("/T", HEAD, null);
    check(cache.createGraph(root.getPath(), root.getRevision(), null).getNodes().length == HEAD,
        "incomplete graph");
  }

  private static void same(Path expected, Path actual, String label) throws Exception {
    for (String file : new String[] {"revisions", "logMessages"}) {
      check(Files.mismatch(expected.resolve(file), actual.resolve(file)) == -1,
          label + ": " + file + " differs after the retry");
    }
  }

  private static boolean isPrefix(byte[] part, byte[] whole) {
    return part.length <= whole.length
        && Arrays.equals(part, 0, part.length, whole, 0, part.length);
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
