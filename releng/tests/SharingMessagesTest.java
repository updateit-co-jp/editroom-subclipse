/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui;

import java.util.Locale;
import java.util.ResourceBundle;

/** Standalone check with bundles/subclipse.ui/src on the class path. */
public class SharingMessagesTest {
  public static void main(String[] args) {
    String bundle = "org.tigris.subversion.subclipse.ui.messages";
    for (Locale locale : new Locale[] {Locale.ROOT, Locale.JAPAN}) {
      ResourceBundle messages = ResourceBundle.getBundle(bundle, locale);
      // The question is read with Policy.bind(key) without a substitution argument.
      String question = messages.getString("SharingWizard.couldNotImportLong");
      if (question.contains("{0}") || !(question.endsWith("?") || question.endsWith("？"))) {
        throw new AssertionError(question);
      }
      if (locale.equals(Locale.JAPAN)) {
        if (!question.contains("チェックアウト") || !question.contains("接続")) {
          throw new AssertionError(question);
        }
        String reason =
            messages.getString("CannotSharePage_2")
                + "project 1"
                + messages.getString("CannotSharePage_0");
        if (!reason.contains("ワークスペース")
            || !reason.contains("ローカル")
            || !messages.getString("CannotSharePage_1").contains("共用")) {
          throw new AssertionError(reason);
        }
      }
    }
  }
}
