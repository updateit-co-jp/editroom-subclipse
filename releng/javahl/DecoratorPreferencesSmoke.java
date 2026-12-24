/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.p2smoke;

import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.preferences.SVNDecoratorPreferencesPage;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.eclipse.ui.preferences.IWorkbenchPreferenceContainer;

/** Reopen the full Workbench preference dialog with the SVN decoration page remembered (#367). */
final class DecoratorPreferencesSmoke {
  private static final String PAGE = "jp.updateit.subclipse.ui.SVNDecoratorPreferences";

  static void run(Shell shell) {
    var store = SVNUIPlugin.getPlugin().getPreferenceStore();
    String key = ISVNUIConstants.PREF_FILETEXT_DECORATION;
    String previous = store.getString(key);
    boolean wasDefault = store.isDefault(key);
    String sample = "decor-test {name}";
    // Keep the release runtime quick; increase to e.g. 300 for the manual stress run.
    int reopens = Math.max(3, Integer.getInteger("subclipse.test.decoratorReopens", 5));
    try {
      for (int i = 0; i <= reopens; i++) {
        PreferenceDialog dialog = PreferencesUtil.createPreferenceDialogOn(shell, null, null, null);
        dialog.setBlockOnOpen(false);
        try {
          dialog.open();
          if (i == 0) ((IWorkbenchPreferenceContainer) dialog).openPage(PAGE, null);
          require(dialog.getSelectedPage() instanceof SVNDecoratorPreferencesPage,
              "Workbench did not restore the decoration page on open " + i);
          var page = (SVNDecoratorPreferencesPage) dialog.getSelectedPage();
          var area = (Composite) page.getControl();
          if (i == 0 || i == reopens) {
            CTabFolder tabs = find(area, CTabFolder.class);
            require(tabs != null && tabs.getItemCount() == 3 && tabs.getSelectionIndex() == 0,
                "missing tabs or General is not selected");
            // SWT page traversal is used for Ctrl+Page Down/Up.
            tabs.traverse(SWT.TRAVERSE_PAGE_NEXT);
            require(tabs.getSelectionIndex() == 1 && tabs.getSelection().getControl().isVisible(),
                "cannot navigate to Text");
            Text format = find((Composite) tabs.getSelection().getControl(), Text.class);
            require(format != null && (i == 0 || sample.equals(format.getText())), "saved format missing");
            format.setText(sample);
            Tree preview = find(area, Tree.class);
            require(preview != null && java.util.Arrays.stream(preview.getItem(0).getItems())
                .anyMatch(item -> item.getText().startsWith("decor-test ")), "preview was not refreshed");
            tabs.traverse(SWT.TRAVERSE_PAGE_NEXT);
            require(tabs.getSelectionIndex() == 2 && tabs.getSelection().getControl().isVisible(),
                "cannot navigate to Icons");
            tabs.traverse(SWT.TRAVERSE_PAGE_PREVIOUS);
            require(tabs.getSelectionIndex() == 1, "cannot navigate back to Text");
          }
          var applyAndClose = dialog.getShell().getDefaultButton();
          require(applyAndClose != null && applyAndClose.isEnabled(), "Apply and Close unavailable");
          applyAndClose.notifyListeners(SWT.Selection, new Event());
          require(dialog.getShell() == null || dialog.getShell().isDisposed(), "dialog stayed open");
          require(sample.equals(store.getString(key)), "format was not saved");
        } finally {
          if (dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close();
        }
      }
      System.out.println("PASS SVN decoration preferences: " + reopens + " remembered-page reopens");
    } finally {
      if (wasDefault) store.setToDefault(key);
      else store.setValue(key, previous);
      SVNUIPlugin.getPlugin().savePluginPreferences();
    }
  }

  private static <T extends Control> T find(Composite parent, Class<T> type) {
    for (Control child : parent.getChildren()) {
      if (type.isInstance(child)) return type.cast(child);
      if (child instanceof Composite nested) {
        T result = find(nested, type);
        if (result != null) return result;
      }
    }
    return null;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
