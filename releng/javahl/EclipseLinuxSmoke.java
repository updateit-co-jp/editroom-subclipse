/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.application.WorkbenchAdvisor;
import org.osgi.framework.Bundle;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.clientadapter.ISVNClientWrapper;
import org.tigris.subversion.subclipse.core.ISVNCoreConstants;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.SVNProviderPlugin;
import org.tigris.subversion.subclipse.ui.ISVNUIConstants;
import org.tigris.subversion.subclipse.ui.Policy;
import org.tigris.subversion.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.subclipse.ui.history.HistoryFetchLimit;
import org.tigris.subversion.subclipse.ui.preferences.SVNPreferencesPage;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Test-only Equinox application. Only manipulates repositories under the supplied fixture root. */
public final class EclipseLinuxSmoke implements IApplication {
  private static final String LEGACY = "org.tigris.subversion.clientadapter.svnkit";
  private static final String SAMPLE = "file with space.txt";
  private static final String ORIGINAL = "repository original\n";
  private static final String CHANGED = "this text came from the existing working copy\n";
  private static final String NATIVE = "jp.updateit.subclipse.javahl";
  private static final String UI = "jp.updateit.subclipse.ui";
  private static final String OLD_UI = "org.tigris.subversion.subclipse.ui";
  private static volatile String wrapperCase;
  private static Thread fixtureThread;
  private static int availabilityCalls;
  private static int getAdapterCalls;

  /** Registered only in the isolated broken-provider fixture, never in a product bundle. */
  public static final class FixtureJavaHL implements ISVNClientWrapper {
    @Override public String getAdapterID() { return "javahl"; }
    @Override public void setDisplayName(String name) {}
    @Override public String getDisplayName() { return "Test JavaHL"; }
    @Override public String getVersionString() { return ""; }
    @Override public String getLoadErrors() { return "Test JavaHL unavailable"; }
    @Override public boolean isAvailable() {
      if (Thread.currentThread() == fixtureThread) availabilityCalls++;
      // OSGi can query the fixture before IApplication.start has selected a test mode.
      return wrapperCase != null && !wrapperCase.equals("preferences-unavailable");
    }
    @Override public ISVNClientAdapter getAdapter() {
      if (Thread.currentThread() == fixtureThread) getAdapterCalls++;
      if ("preferences-linkage".equals(wrapperCase)) throw new UnsatisfiedLinkError("Test-only JavaHL failure");
      return null;
    }
  }

  @Override
  public Object start(IApplicationContext context) throws Exception {
    String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    require(args.length == 5, "Expected mode, fixture, native version, core bundle version, legacy adapter flag");
    String mode = args[0];
    Path root = Path.of(args[1]).toRealPath();
    String version = args[2];
    if (mode.startsWith("preferences-")) {
      fixtureThread = Thread.currentThread();
      wrapperCase = mode;
    }
    require(
        org.osgi.framework.FrameworkUtil.getBundle(SVNProviderPlugin.class).getVersion().toString().equals(args[3]),
        "unexpected Subclipse core version");
    if (mode.equals("fresh")) {
      var elements = Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.startup");
      var element = Arrays.stream(elements)
          .filter(it -> (NATIVE + ".linuxJavaHLStartup").equals(it.getDeclaringExtension().getUniqueIdentifier()))
          .findFirst().orElseThrow(() -> new AssertionError("missing Linux JavaHL startup extension"));
      Object startup = element.createExecutableExtension("class");
      startup.getClass().getMethod("earlyStartup").invoke(startup);
      // Regular core operations below will still initialize JavaHL and use the same owner.
    }
    if (mode.startsWith("preferences-")) {
      require(Platform.getBundle(NATIVE) == null, "isolated preference test includes the production JavaHL host");
      testPreferenceSaving(mode);
      int beforeCreation = getAdapterCalls;
      int beforeLookup = availabilityCalls;
      expectNoClient();
      int expected = mode.equals("preferences-null") || mode.equals("preferences-linkage") ? 1 : 0;
      require(getAdapterCalls - beforeCreation == expected, "unexpected creation attempts");
      require((availabilityCalls == beforeLookup) == mode.equals("preferences-empty"), "unexpected provider lookup");
      require(Activator.getDefault().getClientAdapter("svnkit") == null, "unexpected fallback");
      System.out.println("PASS SUBCLIPSE_ECLIPSE " + mode);
      return EXIT_OK;
    } else if (mode.equals("broken")) {
      testPreferenceSaving(mode);
      testMissingLibrary();
    } else {
      require(mode.equals("fresh") || mode.equals("legacy") || mode.equals("upgrade"), "mode");
      testLocalRepository(mode, root, version, Boolean.parseBoolean(args[4]));
      if (mode.equals("fresh")) testPreferenceSaving(mode);
    }
    // The runner records actual modules while this exact JVM is still alive.
    if (!mode.equals("legacy")) {
      Path ready = root.resolve(mode + ".ready");
      Path checked = root.resolve(mode + ".checked");
      Files.createFile(ready);
      long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
      while (!Files.exists(checked) && System.nanoTime() < until) Thread.sleep(50);
      require(Files.exists(checked), "runner did not verify JVM native-module origins");
    }
    System.out.println("PASS SUBCLIPSE_ECLIPSE " + mode);
    return EXIT_OK;
  }

  @Override
  public void stop() {}

  private static Button findCheck(Composite parent, String label) {
    for (Control child : parent.getChildren()) {
      if (child instanceof Button button
          && (button.getStyle() & SWT.CHECK) != 0
          && button.getText().equals(label)) return button;
      if (child instanceof Composite composite) {
        Button match = findCheck(composite, label);
        if (match != null) return match;
      }
    }
    return null;
  }

  private static Button tagsCheckbox(SVNPreferencesPage page) {
    Button control = findCheck((Composite) page.getControl(), Policy.bind("SVNPreferencePage.showTags"));
    require(control != null, "show-tags setting is missing from Team > SVN");
    return control;
  }

  private static void testPreferenceSaving(String mode) throws Exception {
    var preferences = InstanceScope.INSTANCE.getNode(UI);
    preferences.put("pref_svninterface", "svnkit");  // Existing setting from a dev1/dev2 profile.
    preferences.flush();
    Display display = PlatformUI.createDisplay();
    var failure = new AtomicReference<Throwable>();
    var completed = new java.util.concurrent.atomic.AtomicBoolean();
    try {
      PlatformUI.createAndRunWorkbench(display, new WorkbenchAdvisor() {
        @Override
        public String getInitialWindowPerspectiveId() {
          return "org.eclipse.ui.resourcePerspective";
        }

        @Override
        public void postStartup() {
          display.asyncExec(() -> {
            try {
              saveAndReopenPreferences(display, mode);
              completed.set(true);
            } catch (Throwable error) {
              failure.set(error);
            } finally {
              PlatformUI.getWorkbench().close();
            }
          });
        }
      });
    } finally {
      display.dispose();
    }
    if (failure.get() != null) throw new AssertionError("Team > SVN failed (" + mode + ")", failure.get());
    require(completed.get(), "workbench did not open Team > SVN for " + mode);
  }

  private static void saveAndReopenPreferences(Display display, String mode) {
    int beforeCreation = getAdapterCalls;
    var preferences = InstanceScope.INSTANCE.getNode(UI);
    Shell shell = new Shell(display);
    var page = new SVNPreferencesPage();
    try {
      page.init(PlatformUI.getWorkbench());
      page.createControl(shell);
      Button tags = tagsCheckbox(page);
      boolean expected = !tags.getSelection();
      tags.setSelection(expected);
      require(page.performOk(), "Team > SVN refused to save");
      require(SVNUIPlugin.getPlugin().getPreferenceStore()
          .getBoolean(ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE) == expected, "preference was not stored");
      require(preferences.getBoolean(ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE, !expected) == expected,
          "preference was not written to workspace scope");
      var reopened = new SVNPreferencesPage();
      try {
        reopened.init(PlatformUI.getWorkbench());
        reopened.createControl(shell);
        require(tagsCheckbox(reopened).getSelection() == expected, "reopened preference lost selected value");
      } finally {
        reopened.dispose();
      }
      testRestoreDefaults(shell);
      require("svnkit".equals(preferences.get("pref_svninterface", "")), "legacy preference was changed");
      // The workbench may query availability while opening Team > SVN.
      // Saving a setting must not create a client on the preference thread.
      checkHistoryLimit(page);
      require(getAdapterCalls == beforeCreation, "saving preferences attempted to create a JavaHL client");
      System.out.println("PASS Team > SVN saved and reopened preferences: " + mode);
    } finally {
      page.dispose();
      shell.dispose();
    }
  }

  private static Button findPushButton(Composite parent, String label) {
    for (Control child : parent.getChildren()) {
      if (child instanceof Button b && (b.getStyle() & SWT.PUSH) != 0 && b.getText().equals(label)) return b;
      if (child instanceof Composite nested) {
        Button match = findPushButton(nested, label);
        if (match != null) return match;
      }
    }
    return null;
  }

  private static void testRestoreDefaults(Shell shell) {
    var ui = SVNUIPlugin.getPlugin().getPreferenceStore();
    var core = SVNProviderPlugin.getPlugin().getPluginPreferences();
    var legacyUi = SVNUIPlugin.getPlugin().getPluginPreferences();
    String tags = ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE;
    String nested = ISVNCoreConstants.PREF_SHARE_NESTED_PROJECTS;
    String skipWarning = ISVNUIConstants.PREF_COMMIT_TO_TAGS_PATH_WITHOUT_WARNING;
    String limit = ISVNUIConstants.PREF_LOG_ENTRIES_TO_FETCH;
    String onError = ISVNUIConstants.PREF_ALLOW_COMMIT_WITH_ERRORS;
    boolean defaultTags = ui.getDefaultBoolean(tags);
    boolean defaultNested = core.getDefaultBoolean(nested);
    boolean defaultSkip = legacyUi.getDefaultBoolean(skipWarning);
    int defaultLimit = ui.getDefaultInt(limit);
    String defaultError = ui.getDefaultString(onError);
    String otherError = "always".equals(defaultError) ? "never" : "always";
    ui.setValue(tags, !defaultTags);
    core.setValue(nested, !defaultNested);
    legacyUi.setValue(skipWarning, !defaultSkip);
    // Older releases could persist a negative count. Recovery must not require
    // overwriting that value when the user only previews defaults and cancels.
    int invalidLegacy = -1;
    ui.setValue(limit, invalidLegacy);
    ui.setValue(onError, otherError);
    require(defaultLimit >= 0, "invalid default history limit");
    for (boolean save : new boolean[] {false, true}) {
      var page = new SVNPreferencesPage();
      try {
        page.init(PlatformUI.getWorkbench());
        page.createControl(shell);
        require(tagsCheckbox(page).getSelection() != defaultTags, "opening did not load saved settings");
        require(!page.isValid(), "existing negative history limit was treated as valid");
        var controls = (Composite) page.getControl();
        Button defaults = findPushButton(controls, org.eclipse.jface.resource.JFaceResources.getString("defaults"));
        require(defaults != null && defaults.isEnabled(), "JFace Restore Defaults button unavailable");
        defaults.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
        require(tagsCheckbox(page).getSelection() == defaultTags, "Restore Defaults did not reset UI checkbox");
        require(findCheck(controls, Policy.bind("SVNPreferencePage.shareNestedProjects")).getSelection() == defaultNested,
            "Restore Defaults did not reset core checkbox");
        require(findCheck(controls, Policy.bind("SVNPreferencePage.warnOnCommitToTagPath")).getSelection() != defaultSkip,
            "Restore Defaults inverted tag warning");
        require(page.isValid(), "defaults failed validation");
        require(ui.getBoolean(tags) != defaultTags && core.getBoolean(nested) != defaultNested
            && legacyUi.getBoolean(skipWarning) != defaultSkip && ui.getInt(limit) == invalidLegacy
            && otherError.equals(ui.getString(onError)), "Restore Defaults wrote preferences before OK");
        if (save) {
          require(page.performOk(), "could not save restored defaults");
        } else {
          require(page.performCancel(), "could not cancel restored defaults");
        }
      } finally {
        page.dispose();
      }
    }
    require(ui.getBoolean(tags) == defaultTags && core.getBoolean(nested) == defaultNested
        && legacyUi.getBoolean(skipWarning) == defaultSkip && ui.getInt(limit) == defaultLimit
        && defaultError.equals(ui.getString(onError)), "OK did not persist the restored settings");
    System.out.println("PASS Team > SVN Restore Defaults, Cancel, reopen and OK");
  }

  private static void testMissingLibrary() throws Exception {
    require(Platform.getBundle(NATIVE) != null, "JavaHL host omitted from missing native library test");
    expectNoClient();
    require(Activator.getDefault().getClientAdapter("svnkit") == null, "SVNKit fallback");
    require(Activator.getDefault().getClientAdapter("commandline") == null, "command-line fallback");
    require(Activator.getDefault().getClientAdapter("javahl") == null, "JavaHL fallback");
  }

  private static void expectNoClient() throws Exception {
    var manager = SVNProviderPlugin.getPlugin().getSVNClientManager();
    try {
      ISVNClientAdapter selected = manager.getSVNClient();
      manager.returnSVNClient(selected);
      throw new AssertionError("Missing bundled native dependency returned a client");
    } catch (SVNException expected) {
      String message = expected.getMessage();
      require(
          message != null && message.contains("JavaHL"),
          "expected JavaHL diagnostic, got: " + message);
      System.out.println("Unavailable as expected: " + message);
    }
  }

  private static Text findHistoryLimit(Composite parent) {
    Control[] children = parent.getChildren();
    for (int i = 0; i < children.length; i++) {
      if (children[i] instanceof Label label
          && label.getText().equals(Policy.bind("SVNPreferencePage.logEntriesToFetch"))
          && i + 1 < children.length && children[i + 1] instanceof Text limit) return limit;
      if (children[i] instanceof Composite composite) {
        Text match = findHistoryLimit(composite);
        if (match != null) return match;
      }
    }
    return null;
  }

  private static void checkHistoryLimit(SVNPreferencesPage page) {
    var ui = SVNUIPlugin.getPlugin().getPreferenceStore();
    String key = ISVNUIConstants.PREF_LOG_ENTRIES_TO_FETCH;
    int saved = ui.getInt(key);
    var limit = findHistoryLimit((Composite) page.getControl());
    require(limit != null, "history limit field missing");
    Button tags = tagsCheckbox(page);
    boolean savedTags = ui.getBoolean(ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE);
    tags.setSelection(!savedTags);
    for (String invalid : new String[] {"", "-1", "abc", "2147483648"}) {
      limit.setText(invalid);
      require(!page.isValid() && page.getErrorMessage() != null, "accepted invalid history limit: " + invalid);
      require(!page.performOk(), "saved invalid history limit: " + invalid);
      require(ui.getInt(key) == saved && ui.getBoolean(ISVNUIConstants.PREF_SHOW_TAGS_IN_REMOTE) == savedTags,
          "invalid page partially changed saved settings");
    }
    for (String valid : new String[] {"0", " 25 ", "2147483647"}) {
      limit.setText(valid);
      require(page.isValid() && page.getErrorMessage() == null, "rejected valid history limit: " + valid);
      require(page.performOk() && ui.getInt(key) == Integer.parseInt(valid.trim()), "did not save valid limit");
    }
    limit.setText(Integer.toString(saved));
    tags.setSelection(savedTags);
    require(page.performOk(), "could not restore original test settings");
    System.out.println("PASS Team > SVN history input boundaries and atomic saving");
  }

  private static void testLocalRepository(String mode, Path root, String version, boolean migrateSvnKit) throws Exception {
    var preferences = InstanceScope.INSTANCE.getNode(OLD_UI);
    Bundle legacy = Platform.getBundle(LEGACY);
    var core = SVNProviderPlugin.getPlugin();
    boolean old = mode.equals("legacy");
    if (old) {
      // Seed the state of a dev1 workspace whose user selected the legacy adapter.
      require((legacy != null) == migrateSvnKit && Platform.getBundle(NATIVE) == null,
          "dev1 feature selection");
      preferences.put("pref_svninterface", "svnkit");
      preferences.put("udi.p2smoke.marker", "keep-through-upgrade");
      preferences.flush();
      var repositories = core.getRepositories();
      SVNUrl repo = url(root.resolve("migration repo"));
      var location = repositories.getRepository(repo.toString(), false);
      location.setLabel("retained Linux fixture");
      repositories.addOrUpdateRepository(location);
      if (!migrateSvnKit) {
        require(
            Files.readString(root.resolve("existing WC").resolve(SAMPLE)).equals(CHANGED),
            "dev1 workspace fixture with an existing uncommitted edit");
        return;
      }
    }
    // dev1 without an optional adapter opens a modal warning if it initializes its client
    // manager. That case only sets up old workspace state; do not invoke the adapter at all.
    var manager = core.getSVNClientManager();
    if (old) {
      manager.setSvnClientInterface("svnkit");
    } else {
      require(
          manager.getSvnClientInterface().equals("javahl"), "JavaHL not selected by Subclipse");
      if (mode.equals("upgrade")) {
        require("svnkit".equals(preferences.get("pref_svninterface", "")), "legacy preference was modified");
        require(InstanceScope.INSTANCE.getNode(UI).get("udi.p2smoke.marker", null) == null,
            "fork imported an upstream preference without consent");
        require(
            "keep-through-upgrade".equals(preferences.get("udi.p2smoke.marker", "")),
            "legacy preference was modified");
        require((legacy != null) == migrateSvnKit, "legacy feature setting not preserved");
        require(legacy == null || legacy.getState() != Bundle.ACTIVE, "legacy adapter must stay inactive");
      } else {
        require(legacy == null, "SVNKit adapter in fresh Linux installation");
      }
      require(Activator.getDefault().getClientAdapter("svnkit") == null, "legacy adapter available");
      require(Activator.getDefault().getClientAdapter("commandline") == null, "CLI available");
    }
    ISVNClientAdapter client = core.getSVNClient();
    try {
      client.setConfigDirectory(root.resolve("svn-config").toFile());
      String impl = client.getClass().getName();
      if (old) {
        require(impl.contains(".svnkit.") && legacy.getState() == Bundle.ACTIVE, impl);
        // A local FSFS commit author is not a credential; setting it avoids an IDE prompt.
        client.setUsername("fixture");
      } else {
        require(impl.endsWith(".JhlClientAdapter"), impl);
        inspectVersions(version);
      }
      System.out.println("Actual Subclipse client: " + impl);
      if (mode.equals("fresh")) {
        seed(client, root, "fresh repo");
        require(HistoryFetchLimit.withLookahead(25) == 26, "lost ordinary history lookahead");
        int maxLimit = HistoryFetchLimit.withLookahead(Integer.MAX_VALUE);
        require(maxLimit == Integer.MAX_VALUE, "history lookahead overflowed");
        require(client.getLogMessages(url(root.resolve("fresh repo")), SVNRevision.HEAD, SVNRevision.HEAD,
            new SVNRevision.Number(0), false, false, maxLimit, false).length > 0,
            "actual JavaHL failed to retrieve history at the largest accepted preference");
        System.out.println("PASS JavaHL log with maximum history preference");
        if (!migrateSvnKit) {
          seed(client, root, "migration repo");
          Path existing = root.resolve("existing WC");
          client.checkout(url(root.resolve("migration repo")), existing.toFile(), SVNRevision.HEAD, true);
          Files.writeString(existing.resolve(SAMPLE), CHANGED);
        }
        exercise(client, url(root.resolve("fresh repo")),
            root.resolve("fresh wc"), root.resolve("fresh observer"), ORIGINAL);
      } else {
        SVNUrl repo = url(root.resolve("migration repo"));
        Path existing = root.resolve("existing WC");
        var repositories = core.getRepositories();
        if (old) {
          // SVNKit 1.8 cannot open an FSFS repository created in the current native format.
          seed(client, root, "migration repo");
          client.checkout(repo, existing.toFile(), SVNRevision.HEAD, true);
          require(Files.readString(existing.resolve(SAMPLE)).equals(ORIGINAL), "legacy checkout");
          Files.writeString(existing.resolve(SAMPLE), CHANGED);
        } else {
          require(
              Arrays.stream(repositories.getKnownRepositories(null)).noneMatch(
                  site -> repo.equals(site.getUrl())
                      && "retained Linux fixture".equals(site.getLabel())),
              "fork imported a legacy repository registration without consent");
          exercise(client, repo, existing, root.resolve("migration observer"), CHANGED);
          require(legacy == null || legacy.getState() != Bundle.ACTIVE, "SVNKit activated after upgrade");
        }
      }
    } finally {
      manager.returnSVNClient(client);
    }
  }

  private static void seed(ISVNClientAdapter client, Path root, String name) throws Exception {
    Path repo = root.resolve(name);
    Path files = Files.createDirectory(root.resolve(name + " seed"));
    Files.writeString(files.resolve(SAMPLE), ORIGINAL);
    client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
    client.doImport(files.toFile(), url(repo), "seed r1", true);
  }

  private static SVNUrl url(Path repo) throws Exception {
    return new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
  }

  private static void exercise(
      ISVNClientAdapter client, SVNUrl repo, Path first, Path second, String before) throws Exception {
    if (!Files.exists(first)) client.checkout(repo, first.toFile(), SVNRevision.HEAD, true);
    Path changed = first.resolve(SAMPLE);
    Path observed = second.resolve(SAMPLE);
    require(Files.readString(changed).equals(before), "first working-copy content");
    client.checkout(repo, second.toFile(), SVNRevision.HEAD, true);
    require(Files.readString(observed).equals(ORIGINAL), "observer's r1 content");
    if (before.equals(ORIGINAL)) Files.writeString(changed, CHANGED);
    require(client.commit(new java.io.File[] {changed.toFile()}, "test r2", false) == 2, "commit r2");
    require(client.update(second.toFile(), SVNRevision.HEAD, true) == 2, "update to r2");
    require(Files.readString(observed).equals(CHANGED), "observer recovered the committed content");
  }

  private static void inspectVersions(String expected) throws Exception {
    Bundle host = Platform.getBundle(NATIVE);
    require(host != null, "no p2 JavaHL host");
    // JavaHL is deliberately private to the host's OSGi classloader.
    var natives = host.loadClass("org.apache.subversion.javahl.NativeResources");
    for (String method : new String[] {"getVersion", "getRuntimeVersion"}) {
      Object version = natives.getMethod(method).invoke(null);
      require(version != null, "null native version for " + method);
      Class<?> type = version.getClass();
      String numeric =
          type.getMethod("getMajor").invoke(version) + "."
              + type.getMethod("getMinor").invoke(version) + "."
              + type.getMethod("getPatch").invoke(version);
      require(expected.equals(numeric), method + ": " + numeric);
      System.out.println(method + ": " + numeric);
    }
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }
}
