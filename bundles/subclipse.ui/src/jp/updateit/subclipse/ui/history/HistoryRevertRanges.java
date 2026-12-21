/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.history;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNRevisionRange;

/** Reverse-merge only explicitly selected revision numbers, newest first. */
final class HistoryRevertRanges {
  private HistoryRevertRanges() {}

  static SVNRevisionRange[] from(long... selected) {
    long[] numbers = selected.clone();
    Arrays.sort(numbers);
    if (numbers.length == 0 || numbers[0] <= 0) return new SVNRevisionRange[0];

    List<SVNRevisionRange> ranges = new ArrayList<>();
    int i = numbers.length - 1;
    while (i >= 0) {
      long newest = numbers[i];
      // A filtered-out revision is a gap, even if the two rows are adjacent in the viewer.
      while (i > 0 && numbers[i - 1] >= numbers[i] - 1) i--;
      ranges.add(
          new SVNRevisionRange(
              new SVNRevision.Number(newest), new SVNRevision.Number(numbers[i] - 1)));
      i--;
    }
    return ranges.toArray(new SVNRevisionRange[0]);
  }
}
