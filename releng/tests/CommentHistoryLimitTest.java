/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.comments;

import java.util.Arrays;
import org.eclipse.jface.preference.PreferenceStore;
import org.tigris.subversion.subclipse.ui.ISVNUIConstants;

/** In-memory preference and SAX event tests. No workbench, disk history or SVN client is needed. */
public class CommentHistoryLimitTest {
  private static final String LIMIT = ISVNUIConstants.PREF_COMMENTS_TO_SAVE;

  public static void main(String[] args) {
    PreferenceStore prefs = new PreferenceStore();
    prefs.setDefault(LIMIT, 10);
    prefs.setValue(LIMIT, 0);
    CommentsManager.commentTemplates = new String[] {"template"};
    CommentsManager.previousComments = new String[] {"prior"};
    CommentsManager manager = new CommentsManager(prefs);
    manager.addComment("ordinary");
    expect(manager);
    prefs.setValue(LIMIT, 1);
    manager.addComment("one");
    manager.addComment("two");
    manager.addComment("template");
    expect(manager, "two");
    prefs.setValue(LIMIT, 3);
    manager.addComment("three");
    manager.addComment("four");
    manager.addComment("three");
    expect(manager, "three", "four", "two");
    prefs.setValue(LIMIT, 2);
    prefs.setValue(LIMIT, 3);
    expect(manager, "three", "four");
    prefs.setValue(LIMIT, 0);
    manager.addComment("not retained");
    prefs.setToDefault(LIMIT);
    expect(manager);
    for (int i = 0; i < 15; i++) manager.addComment("comment " + i);
    if (manager.getPreviousComments().length != 10) throw new AssertionError();

    prefs.setValue(LIMIT, -1);
    manager.addComment("invalid limit");
    expect(manager);
    for (int limit : new int[] {0, 1, 10, 100}) {
      prefs.setValue(LIMIT, limit);
      readHistory(limit);
      if (CommentsManager.previousComments.length != limit) throw new AssertionError(limit);
      for (int i = 0; i < limit; i++) {
        if (!("コメント " + i).equals(manager.getPreviousComments()[i])) throw new AssertionError(i);
      }
      manager.addComment("new");
      if (manager.getPreviousComments().length != limit) throw new AssertionError(limit);
    }
  }

  private static void readHistory(int limit) {
    CommentHistoryContentHandler handler = new CommentHistoryContentHandler(limit);
    String history = CommentsManager.ELEMENT_COMMIT_HISTORY;
    String entry = CommentsManager.ELEMENT_COMMIT_COMMENT;
    handler.startElement("", "", history, null);
    for (int i = 0; i < 105; i++) {
      handler.startElement("", "", entry, null);
      char[] chars = ("コメント " + i).toCharArray();
      handler.characters(chars, 0, 2);
      handler.characters(chars, 2, chars.length - 2);
      handler.endElement("", "", entry);
    }
    handler.endElement("", "", history);
  }

  private static void expect(CommentsManager manager, String... expected) {
    if (!Arrays.equals(manager.getPreviousComments(), expected))
      throw new AssertionError(Arrays.toString(manager.getPreviousComments()));
  }
}
