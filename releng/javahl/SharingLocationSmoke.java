/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.wizards.ConfigurationWizardMainPage;
import jp.updateit.subclipse.ui.wizards.sharing.RepositorySelectionPage;
import jp.updateit.subclipse.ui.wizards.sharing.SharingWizard;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNUrl;

final class SharingLocationSmoke {
  static void run(Shell shell, Path root) throws Exception {
    var fixtures = Files.createTempDirectory(root, "sharing-location-");
    var core = SVNProviderPlugin.getPlugin();
    var client = core.getSVNClient();
    var a = fixtures.resolve("repo-a");
    var b = fixtures.resolve("repo-b");
    var wizard = new SharingWizard() {
      String resolvedURL() throws Exception { return getLocation().getLocation(); }
    };
    WizardDialog dialog = new WizardDialog(shell, wizard);
    try {
      for (Path repo : new Path[] {a, b}) {
        client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
      }
      var aURL = new SVNUrl(a.toUri().toASCIIString()).toString();
      var bURL = new SVNUrl(b.toUri().toASCIIString()).toString();
      var props = new Properties();
      props.setProperty("url", aURL);
      var location = core.getRepositories().createRepository(props);
      core.getRepositories().addOrUpdateRepository(location);
      var project = ResourcesPlugin.getWorkspace().getRoot().getProject("SharingLocationFixture");
      var monitor = new NullProgressMonitor();
      project.create(monitor);
      project.open(monitor);
      wizard.init(PlatformUI.getWorkbench(), project);
      dialog.setBlockOnOpen(false);
      dialog.open();
      var selection = (RepositorySelectionPage) wizard.getPage("importPage");
      var create = (ConfigurationWizardMainPage) wizard.getPage("createLocationPage");
      var tableField = RepositorySelectionPage.class.getDeclaredField("table");
      tableField.setAccessible(true);
      var table = (TableViewer) tableField.get(selection);
      var controls = (Composite) selection.getControl();
      var newRepo = radio(controls, Policy.bind("RepositorySelectionPage.useNew"));
      var existingRepo = radio(controls, Policy.bind("RepositorySelectionPage.useExisting"));
      table.setSelection(new StructuredSelection(location));
      check(selection.getLocation().getLocation().equals(location.getLocation()), "known location not selected");

      for (int i=0; i<2; i++) {
        select(newRepo, existingRepo);
        check(wizard.getNextPage(selection) == create, "did not navigate to new repository");
        // A programmatic/asynchronous viewer event can occur independently of a disabled widget.
        table.setSelection(StructuredSelection.EMPTY);
        table.setSelection(new StructuredSelection(location));
        check(selection.getLocation() == null, "existing location escaped its inactive branch");
        dialog.showPage(create);
        combo((Composite) create.getControl()).setText(bURL);
        check(wizard.resolvedURL().equals(bURL), "sharing operation did not resolve B");
        dialog.showPage(selection);
        select(existingRepo, newRepo);
        check(wizard.resolvedURL().equals(location.getLocation()), "return to existing location lost A");
      }
      System.out.println("PASS SharingWizard mode, stale table events and actual repository selection");
    } finally {
      dialog.close();
      core.getSVNClientManager().returnSVNClient(client);
    }
  }

  private static void select(Button radio, Button other) {
    other.setSelection(false);
    radio.setSelection(true);
    radio.notifyListeners(SWT.Selection, new Event());
  }

  private static Button radio(Composite root, String text) {
    for (Control c : root.getChildren()) {
      if (c instanceof Button b && b.getText().equals(text)) return b;
    }
    throw new AssertionError(text);
  }

  private static Combo combo(Composite root) {
    for (Control c : root.getChildren()) {
      if (c instanceof Combo box) return box;
      if (c instanceof Composite child) {
        var box = combo(child);
        if (box != null) return box;
      }
    }
    return null;
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
