/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/** Standalone check with bundles/subclipse.ui/src on the class path. */
public class HistoryRevisionMessagesTest {
  public static void main(String[] args) {
    String bundle = "org.tigris.subversion.subclipse.ui.messages";
    for (Locale locale :
        new Locale[] {Locale.ROOT, Locale.JAPAN, Locale.CHINA, Locale.TAIWAN}) {
      ResourceBundle messages = ResourceBundle.getBundle(bundle, locale);
      // Policy.bind(key) returns the text as-is for headings and multi-selection.
      check(messages.getString("HistoryView.createTagFromRevision"), false);
      check(messages.getString("HistoryView.revertChangesFromRevisions"), false);
      // Both single-revision actions pass the revision number as a string.
      for (String key :
          new String[] {
            "HistoryView.createTagFromRevisionNumber", "HistoryView.revertChangesFromRevision"
          }) {
        String label = MessageFormat.format(messages.getString(key), "123456");
        check(label, true);
      }
    }
  }

  private static void check(String label, boolean numbered) {
    if (label.isBlank()
        || label.contains("{")
        || label.contains("}")
        || numbered != label.contains("123456")) {
      throw new AssertionError(label);
    }
  }
}
