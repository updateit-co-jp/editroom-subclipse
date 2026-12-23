/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.graph.cache;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Date;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;

/** Validate the actual on-disk graph cache format and its alignment for subsequent records. */
public final class GraphCacheLongMessageTest {
  public static void main(String[] args) throws Exception {
    String ascii = "a";
    String jp = "日";
    String emoji = "😀";
    String[] originals = {"short", ascii.repeat(64000), ascii.repeat(64001), ascii.repeat(64100),
        ascii.repeat(64396), ascii.repeat(64397), ascii.repeat(65535), ascii.repeat(65536),
        jp.repeat(22000), ascii.repeat(65529) + emoji, ascii.repeat(65529) + emoji + "!",
        "\0".repeat(32768), emoji.repeat(11000), "following"};
    String[] expected = originals.clone();
    expected[7] = ascii.repeat(65532) + "...";
    expected[8] = jp.repeat(21844) + "...";
    expected[10] = ascii.repeat(65529) + "...";
    expected[11] = "\0".repeat(32766) + "...";
    expected[12] = emoji.repeat(10922) + "...";

    Path dir = Files.createTempDirectory("graph-message-test-");
    Cache cache = new Cache(dir.toFile(), "repo");
    try {
      cache.startUpdate();
      for (int i = 0; i < originals.length; i++) {
        var lm = new LogMessage(i + 1, "user", new Date(0), originals[i]);
        lm.setChangedPaths(new LogMessageChangePath[0]);
        cache.update(lm);
        if (!originals[i].equals(lm.getMessage())) throw new AssertionError("source modified");
      }
      cache.finishUpdate();
      try (var log = new RandomAccessFile(dir.resolve("repo/logMessages").toFile(), "r")) {
        ISVNLogMessage[] buffer = new ISVNLogMessage[1];
        for (int i = 0; i < expected.length; i++) {
          if (log.getFilePointer() != cache.getSeek(i + 1)) throw new AssertionError("seek " + i);
          cache.readNext(log, buffer, 1);
          if (!expected[i].equals(buffer[0].getMessage())) throw new AssertionError("entry " + i);
        }
        if (log.getFilePointer() != log.length()) throw new AssertionError("trailing data");
      }
    } finally {
      cache.close();
      try (var paths = Files.walk(dir)) {
        for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }
}
