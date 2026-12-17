/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.PropertyResourceBundle;

/** Run with the Subclipse UI source folder on the classpath. No display or files are written. */
public class GraphImageSaveMessagesTest {
  public static void main(String[] args) throws Exception {
    boolean ja = Locale.getDefault().getLanguage().equals("ja");
    String file = ja ? "messages_ja.properties" : "messages.properties";
    try (var in = GraphImageSaveMessagesTest.class.getResourceAsStream(file)) {
      var messages = new PropertyResourceBundle(in);
      for (String key : new String[] {
        "action", "title", "type", "file", "browse", "choose", "errorTitle", "error", "empty",
        "changed", "unwritable", "noData"
      }) {
        String value = messages.getString("GraphImageSave." + key);
        if (value.isBlank() || (ja && value.chars().allMatch(ch -> ch < 128)))
          throw new AssertionError(file + ": " + key);
      }

      String path = "/reports/グラフ {1} 'A'.PNG";
      String reason = messages.getString("GraphImageSave.empty");
      String dialog = MessageFormat.format(messages.getString("GraphImageSave.error"), path, reason);
      if (!dialog.contains(path) || !dialog.contains(reason) || dialog.lines().count() != 3)
        throw new AssertionError(dialog);
    }
  }
}
