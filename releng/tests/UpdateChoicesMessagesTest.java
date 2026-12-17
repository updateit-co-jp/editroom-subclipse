/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/** Standalone check with bundles/subclipse.ui/src on the class path. */
public class UpdateChoicesMessagesTest {
  public static void main(String[] args) {
    String name = "org.tigris.subversion.subclipse.ui.messages";
    ResourceBundle en = ResourceBundle.getBundle(name, Locale.ROOT);
    ResourceBundle ja = ResourceBundle.getBundle(name, Locale.JAPAN);
    List<String> prefixes = List.of(
        "SwitchDialog.", "UpdateDialog.", "SvnDialog.", "SvnWizardSwitchPage.",
        "SvnWizardUpdatePage.", "SvnWizardCompareMultipleResourcesWithBranchTagPage.");
    for (String prefix : prefixes) {
      List<String> keys = en.keySet().stream().filter(k -> k.startsWith(prefix)).toList();
      if (keys.isEmpty()) throw new AssertionError(prefix);
      for (String key : keys) {
        String label = ja.getString(key);
        if (label.isBlank() || label.equals(en.getString(key))) throw new AssertionError(key);
      }
    }
    // Mutually exclusive choices must not become indistinguishable after translation.
    distinct(ja, 2, 3);
    distinct(ja, 5, 6, 7, 8);
    distinct(ja, 10, 11, 13, 14);
  }

  private static void distinct(ResourceBundle messages, int... choices) {
    long count = java.util.Arrays.stream(choices)
        .mapToObj(i -> messages.getString("SvnWizardUpdatePage." + i))
        .distinct()
        .count();
    if (count != choices.length) throw new AssertionError("Duplicate conflict options");
  }
}
