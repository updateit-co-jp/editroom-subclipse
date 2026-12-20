/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package org.tigris.subversion.subclipse.ui.history;

/** Numeric boundary shared by the history view and the history-selection dialog. */
public final class HistoryFetchLimit {
  private HistoryFetchLimit() {}

  public static int withLookahead(int pageSize) {
    // Pagination requests one more entry, but JavaHL accepts only a signed 32-bit limit.
    return pageSize == Integer.MAX_VALUE ? Integer.MAX_VALUE : pageSize + 1;
  }
}
