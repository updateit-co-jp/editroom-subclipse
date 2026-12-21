/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/** Verify the messages actually used by the Team > SVN preference page. */
public final class GeneralSvnPreferenceMessagesTest {
  public static void main(String[] args) {
    var name = "org.tigris.subversion.subclipse.ui.messages";
    var en = ResourceBundle.getBundle(name, Locale.ROOT);
    var ja = ResourceBundle.getBundle(name, Locale.JAPAN);
    for (String key : List.of("SVNPreferencePage.useJavaHLCommitHack", "SVNPreferencePage.shareNestedProjects",
        "SVNPreferencePage.warnOnCommitToTagPath", "SVNPreferencesPage.0", "SVNPreferencesPage.1",
        "SVNPreferencesPage.2", "SVNPreferencesPage.3", "SVNPreferencePage.commitWithErrors",
        "SVNPreferencePage.commitWithWarnings", "SVNPreferencePage.fetchChangePathOnDemand",
        "SVNPreferencePage.showOutOfDateFolders")) {
      if (ja.getString(key).isBlank() || ja.getString(key).equals(en.getString(key))) {
        throw new AssertionError("Missing Japanese preference label: " + key);
      }
    }
    if (ja.getString("SVNPreferencePage.fetchChangePathOnDemand").contains("即座")
        || ja.getString("SVNPreferencePage.showOutOfDateFolders").contains("使われていない")) {
      throw new AssertionError("Preference label describes a different behavior");
    }
  }
}
