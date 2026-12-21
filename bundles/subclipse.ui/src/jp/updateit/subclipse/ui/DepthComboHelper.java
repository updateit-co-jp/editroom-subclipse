/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui;

import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import jp.updateit.subclipse.core.ISVNCoreConstants;

public class DepthComboHelper {
  private record Choice(String legacyName, int depth, String labelKey) {}

  private static final String CHOICE_KEY = DepthComboHelper.class.getName() + ".choice.";
  private static final Choice[] CHOICES = {
    new Choice(ISVNUIConstants.DEPTH_UNKNOWN, ISVNCoreConstants.DEPTH_UNKNOWN, "Depth.workingCopy"),
    new Choice(ISVNUIConstants.DEPTH_INFINITY, ISVNCoreConstants.DEPTH_INFINITY, "Depth.recursive"),
    new Choice(
        ISVNUIConstants.DEPTH_IMMEDIATES, ISVNCoreConstants.DEPTH_IMMEDIATES, "Depth.children"),
    new Choice(ISVNUIConstants.DEPTH_FILES, ISVNCoreConstants.DEPTH_FILES, "Depth.files"),
    new Choice(ISVNUIConstants.DEPTH_EMPTY, ISVNCoreConstants.DEPTH_EMPTY, "Depth.item"),
    new Choice(ISVNUIConstants.DEPTH_EXCLUDE, ISVNCoreConstants.DEPTH_EXCLUDE, "Depth.exclude")
  };

  public static void addDepths(Combo combo, boolean includeUnknown, String defaultSelection) {
    addDepths(combo, includeUnknown, false, defaultSelection);
  }

  public static void addDepths(
      Combo combo, boolean includeUnknown, boolean includeExclude, String defaultSelection) {
    for (Choice choice : CHOICES) {
      if (!includeUnknown && choice.depth() == ISVNCoreConstants.DEPTH_UNKNOWN) continue;
      if (!includeExclude && choice.depth() == ISVNCoreConstants.DEPTH_EXCLUDE) continue;

      int index = combo.getItemCount();
      combo.add(Policy.bind(choice.labelKey()));
      combo.setData(CHOICE_KEY + index, choice);
      if (choice.legacyName().equals(defaultSelection)) combo.select(index);
    }
  }

  /** Exclusion requires a sticky depth, but must not overwrite the user's normal choice. */
  public static void bindOptions(
      Combo combo, Button changeDepth, Runnable validate, Button... normalOptions) {
    class Listener extends SelectionAdapter {
      private boolean excluding;
      private boolean normalSelection;

      void refresh() {
        if (!excluding) normalSelection = changeDepth.getSelection();
        excluding = getDepth(combo) == ISVNCoreConstants.DEPTH_EXCLUDE;
        changeDepth.setSelection(excluding || normalSelection);
        changeDepth.setEnabled(!excluding);
        for (Button option : normalOptions) option.setVisible(!excluding);
      }

      @Override
      public void widgetSelected(SelectionEvent event) {
        refresh();
        validate.run();
      }
    }
    Listener listener = new Listener();
    listener.refresh();
    combo.addSelectionListener(listener);
  }

  public static int getDepth(Combo combo) {
    Object data = combo.getData(CHOICE_KEY + combo.getSelectionIndex());
    if (data instanceof Choice choice) return choice.depth();

    // Keep accepting controls populated by callers with the original public constants.
    String text = combo.getText();
    for (Choice choice : CHOICES) {
      if (choice.legacyName().equals(text)) return choice.depth();
    }
    return ISVNCoreConstants.DEPTH_UNKNOWN;
  }
}
