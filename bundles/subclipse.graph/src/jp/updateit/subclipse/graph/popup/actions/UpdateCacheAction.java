package jp.updateit.subclipse.graph.popup.actions;

import java.lang.reflect.InvocationTargetException;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.team.core.TeamException;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.graph.editors.GraphBackgroundTask;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.actions.SVNAction;

public class UpdateCacheAction extends SVNAction {

  protected void execute(IAction action) throws InvocationTargetException, InterruptedException {
    final ISVNRemoteFolder[] selectedFolders = getSelectedRemoteFolders();
    GraphBackgroundTask task =
        new GraphBackgroundTask(
            SVNUIPlugin.getActivePage().getActivePart(), null, null, selectedFolders[0]);
    try {
      task.run();
    } catch (Exception e) {
      MessageDialog.openError(
          Display.getDefault().getActiveShell(),
          Policy.bind("UpdateCacheAction.title"),
          e.getMessage()); // $NON-NLS-1$
    }
  }

  protected boolean isEnabled() throws TeamException {
    return true;
  }
}
