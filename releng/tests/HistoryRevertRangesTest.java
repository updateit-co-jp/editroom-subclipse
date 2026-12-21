/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.history;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;
import java.util.TreeSet;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNRevisionRange;

/** Standalone check; compile with HistoryRevertRanges.java and the core adapter JAR on the classpath. */
public final class HistoryRevertRangesTest {
  private static int checks;

  private static void expect(long[] selected, long... expected) {
    long[] copy = selected.clone();
    SVNRevisionRange[] ranges = HistoryRevertRanges.from(selected);
    long[] actual = new long[2 * ranges.length];
    int i = 0;
    for (SVNRevisionRange range : ranges) {
      actual[i++] = ((SVNRevision.Number) range.getFromRevision()).getNumber();
      actual[i++] = ((SVNRevision.Number) range.getToRevision()).getNumber();
    }
    if (!Arrays.equals(expected, actual) || !Arrays.equals(copy, selected))
      throw new AssertionError(Arrays.toString(selected) + " => " + Arrays.toString(actual));
    checks++;
  }

  public static void main(String[] args) {
    expect(new long[0]);
    expect(new long[] {1}, 1, 0);
    expect(new long[] {2, 3, 4}, 4, 1);
    expect(new long[] {4, 2}, 4, 3, 2, 1);
    expect(new long[] {3, 2, 2, 6, 7, 5}, 7, 4, 3, 1);
    expect(new long[] {2, 0, 1});
    expect(new long[] {-1, 4});
    expect(new long[] {Long.MAX_VALUE, 1}, Long.MAX_VALUE, Long.MAX_VALUE - 1, 1, 0);

    // Enumerate each generated interval independently. No hidden revision may be included.
    Random random = new Random(229L);
    for (int round = 0; round < 1000; round++) {
      long[] rows = random.longs(random.nextInt(64), 1, 100).toArray();
      TreeSet<Long> expected = new TreeSet<>(Collections.reverseOrder());
      for (long revision : rows) expected.add(revision);
      long previousEnd = Long.MAX_VALUE;
      for (SVNRevisionRange range : HistoryRevertRanges.from(rows)) {
        long from = ((SVNRevision.Number) range.getFromRevision()).getNumber();
        long to = ((SVNRevision.Number) range.getToRevision()).getNumber();
        if (from >= previousEnd || from <= to) throw new AssertionError("range order");
        for (long r = from; r > to; r--) {
          if (expected.isEmpty() || expected.pollFirst() != r) throw new AssertionError("r" + r);
        }
        previousEnd = to;
      }
      if (!expected.isEmpty()) throw new AssertionError("missed " + expected);
      checks++;
    }
    System.out.println("HistoryRevertRangesTest PASS " + checks);
  }
}
