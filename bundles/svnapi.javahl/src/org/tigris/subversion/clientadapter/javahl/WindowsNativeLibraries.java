/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.tigris.subversion.clientadapter.javahl;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Windows only. Never change the current directory, PATH or process-wide DLL search settings. */
final class WindowsNativeLibraries {
  private static final int LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR = 0x100;
  private static final int LOAD_LIBRARY_SEARCH_SYSTEM32 = 0x800;

  private static final int ERROR_FILE_NOT_FOUND = 2;
  private static final int ERROR_MOD_NOT_FOUND = 126;
  private static final int INVALID_FILE_ATTRIBUTES = -1;
  // Direct, eager imports of the pinned JavaHL JNI DLL, checked when staging it.
  private static final List<String> VC_RUNTIME =
      List.of("msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll");

  private WindowsNativeLibraries() {}

  static final class ModuleLoadException extends IOException {
    private static final long serialVersionUID = 1L;
    final Path jni;
    final int code;

    ModuleLoadException(Path jni, int code) {
      super("LoadLibraryEx failed (Windows error " + code + ").");
      this.jni = jni;
      this.code = code;
    }
  }

  interface RuntimeProbe {
    Path systemDirectory() throws IOException;
    boolean alreadyLoaded(String name);
    boolean fileNotFound(Path path);
  }

  static boolean needsRuntimeCheck(ModuleLoadException error) {
    return error.code == ERROR_MOD_NOT_FOUND;
  }

  static List<String> missingRuntime(ModuleLoadException error) throws IOException {
    return needsRuntimeCheck(error) ? missingRuntime(error, new Win32()) : List.of();
  }

  static List<String> missingRuntime(ModuleLoadException error, RuntimeProbe probe) throws IOException {
    if (!needsRuntimeCheck(error)) return List.of();
    Path system = probe.systemDirectory();
    if (!system.isAbsolute() || !error.jni.isAbsolute()) return List.of();
    var missing = new ArrayList<String>();
    for (String name : VC_RUNTIME) {
      // The JVM or another module may already provide this DLL (e.g. from the
      // JDK). Probe only the exact paths allowed by LoadLibraryEx; access
      // errors, bad images, missing transitive DLLs etc. are not absence.
      if (!probe.alreadyLoaded(name) && probe.fileNotFound(system.resolve(name))
          && probe.fileNotFound(error.jni.resolveSibling(name))
          && !probe.alreadyLoaded(name)) {
        missing.add(name);
      }
    }
    return List.copyOf(missing);
  }

  static void load(Path jni) throws IOException {
    load(jni, new Win32(), System::load);
  }

  static List<String> read() throws IOException {
    return read(new Win32());
  }

  interface Access {
    Closeable retain(String path, int flags) throws IOException;
    int modules(Pointer[] modules) throws IOException;
    int name(Pointer module, char[] name) throws IOException;
  }

  // Keep one temporary reference while registering this exact JNI with the bundle class loader.
  static void load(Path jni, Access api, Consumer<String> register) throws IOException {
    if (!jni.isAbsolute()) throw new IOException("Expected an absolute JavaHL DLL path.");
    try (var library = api.retain(jni.toString(),
        LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32)) {
      register.accept(jni.toString());
    }
  }

  // HotSpot 21's Windows VM.dynlibs limits its output to 128 modules and ANSI MAX_PATH.
  static List<String> read(Access api) throws IOException {
    Pointer[] modules = new Pointer[128];
    int count;
    while ((count = api.modules(modules)) > modules.length) {
      if (count > 65536) throw new IOException("Unexpected Windows module count.");
      modules = new Pointer[Math.min(65536, count * 2)];
    }
    if (count <= 0) throw new IOException("Empty Windows library inventory.");
    List<String> paths = new ArrayList<>(count);
    char[] buffer = new char[32768];
    for (int i = 0; i < count; i++) {
      if (modules[i] == null) throw new IOException("Missing Windows module.");
      int length = api.name(modules[i], buffer);
      if (length <= 0 || length >= buffer.length || buffer[length] != 0) {
        throw new IOException("Missing or truncated Windows library path.");
      }
      paths.add(new String(buffer, 0, length));
    }
    return paths;
  }

  // Use only Kernel32's own-process and wide-character APIs. Do not inherit w32.ascii.
  public interface Kernel extends StdCallLibrary {
    Pointer GetCurrentProcess();
    boolean K32EnumProcessModules(Pointer process, Pointer[] modules, int bytes, IntByReference needed);
    int GetModuleFileNameW(Pointer module, char[] name, int size);
    Pointer LoadLibraryExW(WString path, Pointer file, int flags);
    boolean FreeLibrary(Pointer module);
    int GetSystemDirectoryW(char[] directory, int size);
    int GetFileAttributesW(WString path);
    Pointer GetModuleHandleW(WString name);
  }

  private static final class Win32 implements Access, RuntimeProbe {
    private final Kernel kernel = Native.load("kernel32", Kernel.class);
    private final Pointer self = kernel.GetCurrentProcess();

    @Override
    public Closeable retain(String path, int flags) throws IOException {
      Pointer library = kernel.LoadLibraryExW(new WString(path), null, flags);
      if (library == null) {
        int code = Native.getLastError();
        throw new ModuleLoadException(Path.of(path), code);
      }
      return () -> {
        if (!kernel.FreeLibrary(library)) throw error("FreeLibrary");
      };
    }

    @Override
    public int modules(Pointer[] modules) throws IOException {
      var bytes = new IntByReference();
      if (!kernel.K32EnumProcessModules(self, modules, modules.length * Native.POINTER_SIZE, bytes)) {
        throw error("EnumProcessModules");
      }
      if (bytes.getValue() % Native.POINTER_SIZE != 0) throw new IOException("Invalid module list size.");
      return bytes.getValue() / Native.POINTER_SIZE;
    }

    @Override
    public int name(Pointer module, char[] name) {
      return kernel.GetModuleFileNameW(module, name, name.length);
    }

    @Override
    public Path systemDirectory() throws IOException {
      char[] directory = new char[32768];
      int length = kernel.GetSystemDirectoryW(directory, directory.length);
      if (length <= 0 || length >= directory.length) throw error("GetSystemDirectory");
      return Path.of(new String(directory, 0, length));
    }

    @Override
    public boolean alreadyLoaded(String name) {
      // Borrow only; do not change the module reference count.
      return kernel.GetModuleHandleW(new WString(name)) != null;
    }

    @Override
    public boolean fileNotFound(Path path) {
      return kernel.GetFileAttributesW(new WString(path.toString())) == INVALID_FILE_ATTRIBUTES
          && Native.getLastError() == ERROR_FILE_NOT_FOUND;
    }

    private IOException error(String operation) {
      return new IOException(operation + " failed (Windows error " + Native.getLastError() + ").");
    }
  }
}
