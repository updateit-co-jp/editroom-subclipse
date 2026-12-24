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
import jp.updateit.subclipse.core.ISVNCoreConstants;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.history.HistoryFetchLimit;
import jp.updateit.subclipse.ui.preferences.SVNPreferencesPage;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Test-only Equinox application. Only manipulates repositories under the supplied fixture root. */
public final class EclipseLinuxSmoke implements IApplication {
  private static final String SAMPLE = "file with space.txt";
  private static final String ORIGINAL = "repository original\n";
  private static final String CHANGED = "edited by the JavaHL test\n";
  private static final String NATIVE = "jp.updateit.subclipse.javahl";
  private static final String UI = "jp.updateit.subclipse.ui";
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

  /** Independently contributed test adapter. Selecting it or probing it would violate JavaHL-only policy. */
  public static final class FixtureSvnKit implements ISVNClientWrapper {
    @Override public String getAdapterID() { return "svnkit"; }
    @Override public void setDisplayName(String name) {}
    @Override public String getDisplayName() { return "Independent test adapter"; }
    @Override public String getVersionString() { return ""; }
    @Override public String getLoadErrors() { throw new AssertionError("SVNKit diagnostics were queried"); }
    @Override public boolean isAvailable() { throw new AssertionError("SVNKit availability was queried"); }
    @Override public ISVNClientAdapter getAdapter() { throw new AssertionError("SVNKit was selected"); }
  }

  @Override
  public Object start(IApplicationContext context) throws Exception {
    String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    require(args.length == 4, "Expected mode, fixture, native version and core bundle version");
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
    boolean fixtureRegistered = Arrays.stream(Platform.getExtensionRegistry()
            .getConfigurationElementsFor("org.tigris.subversion.clientadapter.wrapper"))
        .anyMatch(e -> FixtureSvnKit.class.getName().equals(e.getAttribute("class")));
    require(fixtureRegistered, "independent SVNKit fixture not registered with Eclipse");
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
      testPreferenceSaving(mode, root);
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
      testPreferenceSaving(mode, root);
      testMissingLibrary();
    } else {
      require(mode.equals("fresh"), "mode");
      testLocalRepository(root, version);
      testPreferenceSaving(mode, root);
    }
    // The runner records actual modules while this exact JVM is still alive.
    Path ready = root.resolve(mode + ".ready");
    Path checked = root.resolve(mode + ".checked");
    Files.createFile(ready);
    long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    while (!Files.exists(checked) && System.nanoTime() < until) Thread.sleep(50);
    require(Files.exists(checked), "runner did not verify JVM native-module origins");
    System.out.println("PASS independent SVNKit fixture remains unused: " + mode);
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

  private static void testPreferenceSaving(String mode, Path root) throws Exception {
    var preferences = InstanceScope.INSTANCE.getNode(UI);
    preferences.put("pref_svninterface", "svnkit");  // A third-party adapter preference must not select SVNKit.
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
              if (mode.equals("fresh") && Platform.OS_LINUX.equals(Platform.getOS()))
                KeepLocalWorkbenchTest.run(display, root);
              if (mode.equals("fresh"))
                SharingLocationSmoke.run(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), root);
              if (mode.equals("fresh"))
                SyncDecorationSmoke.run(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), root);
              saveAndReopenPreferences(display, mode);
              if (mode.equals("fresh")) {
                var workbenchShell = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                CommitSelectionSmoke.run(workbenchShell);
                if ("gtk".equals(SWT.getPlatform())) DecoratorPreferencesSmoke.run(workbenchShell);
              }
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

  private static void testLocalRepository(Path root, String version) throws Exception {
    var core = SVNProviderPlugin.getPlugin();
    var manager = core.getSVNClientManager();
    require("javahl".equals(manager.getSvnClientInterface()), "JavaHL not selected by Subclipse");
    require(Activator.getDefault().getClientAdapter("svnkit") == null, "SVNKit adapter available");
    require(Activator.getDefault().getClientAdapter("commandline") == null, "CLI adapter available");

    ISVNClientAdapter client = core.getSVNClient();
    try {
      client.setConfigDirectory(root.resolve("svn-config").toFile());
      String impl = client.getClass().getName();
      require(impl.equals("jp.updateit.editroom.subclipse.javahl.AnnotationClient"), impl);
      inspectVersions(version);
      System.out.println("Actual Subclipse client: " + impl);
      AnnotationEncodingSmoke.run(root, client);
      seed(client, root, "fresh repo");
      require(HistoryFetchLimit.withLookahead(25) == 26, "lost ordinary history lookahead");
      int maxLimit = HistoryFetchLimit.withLookahead(Integer.MAX_VALUE);
      require(maxLimit == Integer.MAX_VALUE, "history lookahead overflowed");
      require(client.getLogMessages(url(root.resolve("fresh repo")), SVNRevision.HEAD, SVNRevision.HEAD,
          new SVNRevision.Number(0), false, false, maxLimit, false).length > 0,
          "actual JavaHL failed to retrieve history at the largest accepted preference");
      System.out.println("PASS JavaHL log with maximum history preference");
      exercise(client, url(root.resolve("fresh repo")),
          root.resolve("fresh wc"), root.resolve("fresh observer"));
      testCleanupCancellation(client, url(root.resolve("fresh repo")));
    } finally {
      manager.returnSVNClient(client);
    }
    CheckoutApprovalSmoke.run(root, url(root.resolve("fresh repo")), SAMPLE);
  }

  private static void testCleanupCancellation(ISVNClientAdapter client, SVNUrl repo) throws Exception {
    var workspace = org.eclipse.core.resources.ResourcesPlugin.getWorkspace();
    var root = workspace.getRoot();
    var first = root.getProject("CleanupFirst");
    var second = root.getProject("CleanupSecond");
    var selected = new org.eclipse.core.resources.IProject[] {first, second};
    var monitor = new org.eclipse.core.runtime.NullProgressMonitor();
    for (var project : selected) {
      client.checkout(repo, root.getLocation().append(project.getName()).toFile(), SVNRevision.HEAD, true);
      project.create(monitor);
      project.open(monitor);
      org.eclipse.team.core.RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
    }
    class CleanupMonitor extends org.eclipse.core.runtime.NullProgressMonitor {
      final boolean cancelAfterFirst;
      int targets;
      boolean done;
      CleanupMonitor(boolean cancelAfterFirst) { this.cancelAfterFirst = cancelAfterFirst; }
      @Override public void worked(int amount) {
        if (amount == 100 && ++targets == 1 && cancelAfterFirst) setCanceled(true);
      }
      @Override public void done() { done = true; }
    }
    var command = new jp.updateit.subclipse.core.commands.CleanupResourcesCommand(
        new jp.updateit.subclipse.core.resources.SVNWorkspaceRoot(first), selected);
    for (int expected : new int[] {0, 1, 2}) {
      var progress = new CleanupMonitor(expected == 1);
      if (expected == 0) progress.setCanceled(true);
      boolean cancelled = false;
      try {
        command.run(progress);
      } catch (SVNException e) {
        if (!e.operationInterrupted()) throw e;
        cancelled = true;
      }
      require(progress.done && progress.targets == expected && cancelled == (expected < 2),
          "Cleanup cancel boundary: expected " + expected + " completed targets, got "
              + progress.targets + ", cancelled=" + cancelled);
    }
    for (var project : selected) {
      require(Files.readString(project.getLocation().append(SAMPLE).toFile().toPath()).equals(CHANGED),
          "Cleanup changed repository content");
    }
    System.out.println("PASS JavaHL Cleanup: cancelled before start and between working copies; normal run unchanged");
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
      ISVNClientAdapter client, SVNUrl repo, Path first, Path second) throws Exception {
    client.checkout(repo, first.toFile(), SVNRevision.HEAD, true);
    Path changed = first.resolve(SAMPLE);
    Path observed = second.resolve(SAMPLE);
    require(Files.readString(changed).equals(ORIGINAL), "first working-copy content");
    client.checkout(repo, second.toFile(), SVNRevision.HEAD, true);
    require(Files.readString(observed).equals(ORIGINAL), "observer's r1 content");
    Files.writeString(changed, CHANGED);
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
