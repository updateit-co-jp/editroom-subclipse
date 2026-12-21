/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package org.tigris.subversion.clientadapter;

public interface ILoadErrorHandler {

  public void handleLoadError(ISVNClientWrapper clientWrapper);

  /** Report a verified missing runtime for the bundled Windows adapter, if the UI supports it. */
  default void missingWindowsRuntime() {}
}
