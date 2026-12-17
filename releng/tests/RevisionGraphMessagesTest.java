/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/** Use bundles/subclipse.ui/src and bundles/subclipse.graph on the class path. */
public class RevisionGraphMessagesTest {
  public static void main(String[] args) {
    for (Locale locale : new Locale[] {Locale.ROOT, Locale.JAPAN}) {
      ResourceBundle ui =
          ResourceBundle.getBundle("org.tigris.subversion.subclipse.ui.messages", locale);
      checkLabels(
          ui,
          locale,
          "ViewGraphAction.0", "ViewGraphAction.1", "ViewGraphAction.viewGraph",
          "RefreshNodeAction.title", "UpdateCacheAction.title", "DeleteCacheAction.title",
          "DeleteCacheAction.noCache", "DeleteCacheAction.confirm", "DeleteCacheAction.deleteError");
      checkLabels(
          ResourceBundle.getBundle("plugin", locale),
          locale,
          "editor.name", "actionLabel.showGraph", "actionLabel.clearCache", "actionLabel.updateCache");
      String url = "https://example.invalid/svn/project/trunk";
      String prompt = MessageFormat.format(ui.getString("DeleteCacheAction.confirm"), url);
      String cache = Locale.JAPAN.equals(locale) ? "キャッシュ" : "cache";
      if (!prompt.contains(url) || !prompt.contains(cache)) throw new AssertionError(prompt);
    }
  }

  private static void checkLabels(ResourceBundle bundle, Locale locale, String... keys) {
    for (String key : keys) {
      String label = bundle.getString(key);
      if (label.isBlank() || label.equals(key)
          || (Locale.JAPAN.equals(locale) && label.chars().noneMatch(c -> c >= 0x3040))) {
        throw new AssertionError(key);
      }
    }
  }
}
