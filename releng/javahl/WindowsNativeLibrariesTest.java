/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.tigris.subversion.clientadapter.javahl;

import com.sun.jna.Pointer;
import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Exercise the Java logic only. Never load a candidate Windows DLL. */
public final class WindowsNativeLibrariesTest {
  private static final Path DLL = Path.of("日本語 java", "libsvnjavahl-1.dll").toAbsolutePath();

  static class Stub implements WindowsNativeLibraries.Access {
    int count = 1;
    int calls;
    String name = DLL.toString();
    boolean retainFailure;
    List<String> events = new ArrayList<>();

    @Override
    public Closeable retain(String path, int flags) throws IOException {
      require(path.equals(DLL.toString()) && flags == 0x900);
      events.add("retain");
      if (retainFailure) throw new IOException("failed");
      return () -> events.add("release");
    }

    @Override
    public int modules(Pointer[] modules) {
      calls++;
      if (count <= modules.length) {
        for (int i = 0; i < count; i++) modules[i] = new Pointer(i + 1L);
      }
      return count;
    }

    @Override
    public int name(Pointer module, char[] buffer) {
      if (name.length() >= buffer.length) return buffer.length;
      name.getChars(0, name.length(), buffer, 0);
      buffer[name.length()] = 0;
      return name.length();
    }
  }

  static void require(boolean value) {
    if (!value) throw new AssertionError();
  }

  private static void rejected(Stub stub) throws Exception {
    try {
      WindowsNativeLibraries.read(stub);
      throw new AssertionError("incomplete inventory accepted");
    } catch (IOException expected) {
      // An incomplete list cannot establish where JavaHL is running.
    }
  }

  static class RuntimeStub implements WindowsNativeLibraries.RuntimeProbe {
    static final Path SYSTEM = Path.of("trusted system directory").toAbsolutePath();
    final Set<Path> absent = new HashSet<>();
    final Set<String> loaded = new HashSet<>();
    int probes;

    @Override
    public Path systemDirectory() {
      probes++;
      return SYSTEM;
    }

    @Override
    public boolean alreadyLoaded(String name) {
      return loaded.contains(name);
    }

    @Override
    public boolean fileNotFound(Path path) {
      return absent.contains(path);
    }
  }

  private static void verifyRuntimeCheck() throws Exception {
    var probe = new RuntimeStub();
    var status126 = new WindowsNativeLibraries.ModuleLoadException(DLL, 126);
    String runtime = "msvcp140.dll";
    Path systemFile = RuntimeStub.SYSTEM.resolve(runtime);
    Path sibling = DLL.resolveSibling(runtime);

    // Error 126 alone is not evidence: an unrelated module may be missing.
    require(WindowsNativeLibraries.missingRuntime(status126, probe).isEmpty());
    probe.absent.add(sibling);
    // A System32 DLL exists, or its status is otherwise inconclusive.
    require(WindowsNativeLibraries.missingRuntime(status126, probe).isEmpty());
    probe.absent.add(systemFile);
    require(WindowsNativeLibraries.missingRuntime(status126, probe).equals(List.of(runtime)));
    probe.loaded.add(runtime); // An already-loaded copy (e.g. the JDK's) may satisfy the import.
    require(WindowsNativeLibraries.missingRuntime(status126, probe).isEmpty());
    probe.loaded.clear();
    probe.absent.remove(sibling);
    require(WindowsNativeLibraries.missingRuntime(status126, probe).isEmpty()); // local DLL exists
    probe.absent.add(sibling);
    int previous = probe.probes;
    for (int error : new int[] {5, 127, 193}) {
      require(WindowsNativeLibraries.missingRuntime(
          new WindowsNativeLibraries.ModuleLoadException(DLL, error), probe).isEmpty());
    }
    require(probe.probes == previous); // Access denied, missing symbol, wrong architecture.
    System.out.println("PASS Windows VC++ runtime diagnosis (absent, found, loaded and other errors)");
  }

  public static void main(String[] args) throws Exception {
    var stub = new Stub();
    stub.count = 213;
    stub.name = "日".repeat(320) + DLL.toString();
    var paths = WindowsNativeLibraries.read(stub);
    require(stub.calls == 2 && paths.size() == 213 && paths.getLast().equals(stub.name));
    stub.count = 0;
    rejected(stub);
    stub.count = 65537;
    rejected(stub);
    stub.count = 1;
    stub.name = "";
    rejected(stub);
    stub.name = "n".repeat(32768);
    rejected(stub);
    rejected(new Stub() {
      @Override public int modules(Pointer[] modules) { return 1; }
    });
    rejected(new Stub() {
      @Override public int name(Pointer module, char[] buffer) {
        buffer[1] = 'x';
        return 1;
      }
    });

    WindowsNativeLibraries.load(DLL, stub, name -> {
      require(name.equals(DLL.toString()));
      stub.events.add("register");
    });
    require(stub.events.equals(List.of("retain", "register", "release")));
    stub.events.clear();
    try {
      WindowsNativeLibraries.load(DLL, stub, name -> { throw new UnsatisfiedLinkError(); });
      throw new AssertionError("JNI registration failure ignored");
    } catch (UnsatisfiedLinkError expected) {
      require(stub.events.equals(List.of("retain", "release")));
    }
    stub.events.clear();
    stub.retainFailure = true;
    try {
      WindowsNativeLibraries.load(DLL, stub, name -> { throw new AssertionError(); });
      throw new AssertionError("DLL load failure ignored");
    } catch (IOException expected) {
      require(stub.events.equals(List.of("retain")));
    }
    stub.events.clear();
    try {
      WindowsNativeLibraries.load(Path.of("libsvnjavahl-1.dll"), stub, name -> { throw new AssertionError(); });
      throw new AssertionError("relative path accepted");
    } catch (IOException expected) {
      require(stub.events.isEmpty());
    }
    verifyRuntimeCheck();
    System.out.println("PASS Windows JavaHL loader, reference lifetime and inventory (stub)");
  }
}
