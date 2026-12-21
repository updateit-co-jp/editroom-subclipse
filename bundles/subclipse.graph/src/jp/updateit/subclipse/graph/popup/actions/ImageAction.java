/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.graph.popup.actions;

import org.eclipse.jface.action.Action;
import org.eclipse.swt.widgets.Display;
import jp.updateit.subclipse.graph.IRevisionGraphConstants;
import jp.updateit.subclipse.graph.dialogs.SaveImageDialog;
import jp.updateit.subclipse.graph.editors.RevisionGraphEditor;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;

public class ImageAction extends Action {
  private RevisionGraphEditor editor;

  public ImageAction(RevisionGraphEditor editor) {
    super();
    this.editor = editor;
    setText(Policy.bind("GraphImageSave.action"));
    setImageDescriptor(
        SVNUIPlugin.getPlugin().getImageDescriptor(IRevisionGraphConstants.IMG_EXPORT_IMAGE));
  }

  public void run() {
    SaveImageDialog dialog = new SaveImageDialog(Display.getDefault().getActiveShell(), editor);
    dialog.open();
  }
}
