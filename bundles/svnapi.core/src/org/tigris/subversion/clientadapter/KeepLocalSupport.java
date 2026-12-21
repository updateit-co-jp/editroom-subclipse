/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package org.tigris.subversion.clientadapter;

import java.io.IOException;
import java.nio.file.Path;

/** Optional working-copy capability. Ordinary adapters' remove operation does not keep files. */
public interface KeepLocalSupport {
  /** Read-only preflight. Never accept a URL or translate this into a repository-side delete. */
  Prepared prepareKeepLocal(Path directory) throws IOException;

  @FunctionalInterface
  interface Prepared {
    /** Revalidate the exact preflight and stage local changes only; never commit or force. */
    void stage() throws IOException;
  }
}
