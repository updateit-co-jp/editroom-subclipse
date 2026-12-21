/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.tigris.subversion.clientadapter.javahl;

import java.util.Locale;

final class NativeLibraryNames {
  private NativeLibraryNames() {}

  // NativeResources tries svnjavahl-1, libsvnjavahl-1 and svnjavahl.
  // System.mapLibraryName can add a second "lib" on Unix, or none on Windows.
  static boolean isJavaHlJni(String filename) {
    String name = filename.toLowerCase(Locale.ROOT);
    return name.startsWith("libsvnjavahl")
        || name.equals("svnjavahl-1.dll") || name.equals("svnjavahl.dll")
        || name.equals("liblibsvnjavahl-1.so") || name.startsWith("liblibsvnjavahl-1.so.")
        || (name.startsWith("liblibsvnjavahl-1.")
            && (name.endsWith(".dylib") || name.endsWith(".jnilib")));
  }
}
