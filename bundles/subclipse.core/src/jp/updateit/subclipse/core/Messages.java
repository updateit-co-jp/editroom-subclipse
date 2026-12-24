/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.core;

import org.eclipse.osgi.util.NLS;

public class Messages extends NLS {
  private static final String BUNDLE_NAME =
      "jp.updateit.subclipse.core.messages"; //$NON-NLS-1$
  public static String CheckoutCommand_duplicateProjectName;
  public static String SVNTeamProviderType_0;
  public static String SVNTeamProviderType_1;
  public static String SVNTeamProviderType_upgrade;
  public static String SVNTeamProviderType_addTitle;
  public static String SVNTeamProviderType_addQuestion;

  static {
    // initialize resource bundle
    NLS.initializeMessages(BUNDLE_NAME, Messages.class);
  }

  private Messages() {}
}
