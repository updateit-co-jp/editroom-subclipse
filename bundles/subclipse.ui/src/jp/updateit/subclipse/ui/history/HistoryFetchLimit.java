/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.history;

/** Numeric boundary shared by the history view and the history-selection dialog. */
public final class HistoryFetchLimit {
  private HistoryFetchLimit() {}

  public static int withLookahead(int pageSize) {
    // Pagination requests one more entry, but JavaHL accepts only a signed 32-bit limit.
    return pageSize == Integer.MAX_VALUE ? Integer.MAX_VALUE : pageSize + 1;
  }
}
