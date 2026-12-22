/* SPDX-License-Identifier: EPL-1.0 */
package jp.updateit.subclipse.ui.wizards.dialogs;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.wizard.IWizardContainer;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.synchronize.SyncInfo;
import org.eclipse.team.core.synchronize.SyncInfoSet;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;

final class CommitBuildOutputWarning {
  private static final int DISPLAY_LIMIT = 10;

  private CommitBuildOutputWarning() {}

  static boolean confirm(
      Shell shell, IWizardContainer container, IResource[] selection,
      Map<?, ?> statuses, SyncInfoSet sync) {
    // The UI also runs in installations without JDT. Do not activate or install it there.
    if (Platform.getBundle("org.eclipse.jdt.core") == null) return true;

    var cache = SVNProviderPlugin.getPlugin().getStatusCacheManager();
    List<IResource> candidates = new ArrayList<>();
    for (IResource resource : selection) {
      try {
        LocalResourceStatus cached = cache.getStatusFromCache(resource);
        if (isWrite(resource, cached, statuses == null ? null : statuses.get(resource), sync)) {
          candidates.add(resource);
        }
      } catch (SVNException e) {
        // No usable status means the resource cannot be positively identified here.
      }
    }
    if (candidates.isEmpty()) return true;

    List<String> outputs = new ArrayList<>();
    try {
      // Read local classpath/WC metadata outside the UI thread; never run an SVN update.
      container.run(true, true, monitor -> {
        try {
          outputs.addAll(JdtBuildOutputs.find(candidates, monitor));
        } catch (LinkageError e) {
          // An optional bundle may be installed but unavailable to the resolver.
        }
        if (monitor.isCanceled()) throw new InterruptedException();
      });
    } catch (InterruptedException e) {
      return false;
    } catch (InvocationTargetException e) {
      SVNUIPlugin.log(IStatus.WARNING, Policy.bind("CommitBuildOutput.title"), e.getCause());
      return true;
    }
    if (outputs.isEmpty()) return true;

    String paths = String.join("\n", outputs.subList(0, Math.min(DISPLAY_LIMIT, outputs.size())));
    if (outputs.size() > DISPLAY_LIMIT) {
      paths += "\n" + Policy.bind("CommitBuildOutput.more",
          Integer.toString(outputs.size() - DISPLAY_LIMIT));
    }
    // Refuse by default so pressing Enter again cannot bypass the warning.
    return new MessageDialog(
        shell,
        Policy.bind("CommitBuildOutput.title"),
        null,
        Policy.bind("CommitBuildOutput.message", paths),
        MessageDialog.WARNING,
        new String[] {
          Policy.bind("CommitBuildOutput.review"), Policy.bind("CommitBuildOutput.continue")
        },
        0).open() == 1;
  }

  static boolean isWrite(IResource resource, LocalResourceStatus cached, Object status, SyncInfoSet sync) {
    if (!resource.exists() || resource.isLinked(IResource.CHECK_ANCESTORS)) return false;
    SyncInfo info = sync == null ? null : sync.getSyncInfo(resource);
    int syncChange = info == null ? SyncInfo.IN_SYNC : SyncInfo.getChange(info.getKind());
    // Disallow warnings on scheduled or missing deletes even when keep-local left the path on
    // disk, and on a Synchronize deletion regardless of stale native cache information.
    if (syncChange == SyncInfo.DELETION
        || (cached != null && (cached.isDeleted() || cached.isMissing() || cached.isSwitched()))) {
      return false;
    }
    SVNStatusKind kind = cached == null
        ? (status instanceof SVNStatusKind svnStatus ? svnStatus : null)
        : cached.getTextStatus();
    if (kind == SVNStatusKind.DELETED || kind == SVNStatusKind.MISSING || kind == SVNStatusKind.IGNORED) {
      return false;
    }
    if (kind == SVNStatusKind.ADDED || kind == SVNStatusKind.UNVERSIONED
        || kind == SVNStatusKind.REPLACED || syncChange == SyncInfo.ADDITION) {
      return true;
    }
    // A directory's property edit alone (for example svn:ignore) is not build output.
    return resource.getType() == IResource.FILE
        && (kind == SVNStatusKind.MODIFIED || kind == SVNStatusKind.MERGED
            || (kind == null && syncChange == SyncInfo.CHANGE));
  }
}
