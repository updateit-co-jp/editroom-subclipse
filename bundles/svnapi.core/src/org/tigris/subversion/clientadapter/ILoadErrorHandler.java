package org.tigris.subversion.clientadapter;

public interface ILoadErrorHandler {

  public void handleLoadError(ISVNClientWrapper clientWrapper);

  /** Report a verified missing runtime for the bundled Windows adapter, if the UI supports it. */
  default void missingWindowsRuntime() {}
}
