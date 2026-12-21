/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.p2smoke;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.osgi.framework.Bundle;
import org.tigris.subversion.clientadapter.Activator;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNPromptUserPassword;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Test-only Equinox application. Only manipulates repositories under the supplied fixture root. */
public final class EclipseWindowsSmoke implements IApplication {
  private static final String SAMPLE = "file with space.txt";
  private static final String ORIGINAL = "repository original\n";
  private static final String CHANGED = "this text came from the existing working copy\n";
  private static final String NATIVE = "jp.updateit.subclipse.javahl";

  @Override
  public Object start(IApplicationContext context) throws Exception {
    String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    require(args.length == 4, "Expected mode, fixture, native version, core bundle version");
    String mode = args[0];
    Path root = Path.of(args[1]).toRealPath();
    String version = args[2];
    require(
        Platform.getBundle(SVNProviderPlugin.ID).getVersion().toString().equals(args[3]),
        "unexpected Subclipse core version");
    if (mode.equals("broken")) {
      testMissingLibrary();
    } else if (mode.equals("https") || mode.equals("https-untrusted")) {
      testHttps(root, version, mode.equals("https"));
    } else {
      require(mode.equals("fresh"), "mode");
      testLocalRepository(root, version);
    }
    // The runner records actual modules while this exact JVM is still alive.
    Path ready = root.resolve(mode + ".ready");
    Path checked = root.resolve(mode + ".checked");
    Files.createFile(ready);
    long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    while (!Files.exists(checked) && System.nanoTime() < until) Thread.sleep(50);
    require(Files.exists(checked), "runner did not verify JVM native-module origins");
    System.out.println("PASS SUBCLIPSE_ECLIPSE " + mode);
    return EXIT_OK;
  }

  @Override
  public void stop() {}

  private static void testMissingLibrary() throws Exception {
    require(Platform.getBundle(NATIVE) != null, "JavaHL host omitted from missing DLL test");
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
    require(Activator.getDefault().getClientAdapter("commandline") == null, "command-line fallback");
    require(Activator.getDefault().getClientAdapter("javahl") == null, "JavaHL fallback");
  }

  private static void testHttps(Path root, String version, boolean trusted) throws Exception {
    Path fixture = root.resolve("https-fixture");
    String location = Files.readString(fixture.resolve("url.txt")).strip();
    require(location.matches("https://127[.]0[.]0[.]1:[1-9][0-9]{0,4}/svn"), "loopback URL required");
    SVNUrl repository = new SVNUrl(location);
    var core = SVNProviderPlugin.getPlugin();
    var manager = core.getSVNClientManager();
    manager.setConfigDir(fixture.resolve(trusted ? "trusted" : "untrusted").toFile());
    String password = trusted ? Files.readString(fixture.resolve("password.txt")).strip() : "";
    int[] prompts = new int[2]; // password, certificate failures
    var prompt = (ISVNPromptUserPassword) Proxy.newProxyInstance(
        ISVNPromptUserPassword.class.getClassLoader(), new Class<?>[] {ISVNPromptUserPassword.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "prompt", "promptUser" -> {
            require(String.valueOf(args[0]).contains(location.substring(0, location.length() - 4)),
                "authentication challenge must refer to the disposable fixture");
            prompts[0]++;
            yield trusted;
          }
          case "askTrustSSLServer" -> {
            prompts[1]++;
            yield ISVNPromptUserPassword.Reject;
          }
          case "getUsername" -> "fixture";
          case "getPassword" -> password;
          case "askYesNo", "userAllowedSave", "promptSSH", "promptSSL" -> false;
          case "getSSHPort" -> 0;
          case "toString" -> "Loopback test authentication";
          default -> null;
        });
    // Use the same repo/core client and callback dispatch as Eclipse, without modal dialogs.
    core.setSvnPromptUserPassword(prompt);
    ISVNClientAdapter client = core.getSVNClient();
    try {
      require(client.getClass().getName().endsWith(".JhlClientAdapter"), "JavaHL was not selected");
      inspectVersions(version);
      if (trusted) {
        exercise(client, repository, fixture.resolve("checked-out"), fixture.resolve("observer"), ORIGINAL);
        require(prompts[0] > 0, "the Eclipse credential callback was not called");
        require(prompts[1] == 0, "the configured fixture authority did not validate the certificate");
        System.out.println("PASS: Eclipse JavaHL checkout, commit and update over authenticated HTTPS");
      } else {
        try {
          client.checkout(repository, fixture.resolve("must-not-checkout").toFile(), SVNRevision.HEAD, true);
          throw new AssertionError("Checkout accepted an untrusted certificate");
        } catch (SVNClientException expected) {
          require(prompts[1] > 0 && prompts[0] == 0, "untrusted TLS did not stop before authentication");
        }
        System.out.println("PASS: Eclipse JavaHL rejected the unknown CA before requesting credentials");
      }
    } finally {
      manager.returnSVNClient(client);
      core.setSvnPromptUserPassword(null);
    }
  }

  private static void testLocalRepository(Path root, String version) throws Exception {
    var core = SVNProviderPlugin.getPlugin();
    var manager = core.getSVNClientManager();
    require(manager.getSvnClientInterface().equals("javahl"), "JavaHL not selected by Subclipse");
    require(Activator.getDefault().getClientAdapter("commandline") == null, "CLI available");
    ISVNClientAdapter client = core.getSVNClient();
    try {
      client.setConfigDirectory(root.resolve("svn-config").toFile());
      String impl = client.getClass().getName();
      require(impl.endsWith(".JhlClientAdapter"), impl);
      inspectVersions(version);
      System.out.println("Actual Subclipse client: " + impl);
      seed(client, root, "fresh repo");
      exercise(client, url(root.resolve("fresh repo")),
          root.resolve("fresh wc"), root.resolve("fresh observer"), ORIGINAL);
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
