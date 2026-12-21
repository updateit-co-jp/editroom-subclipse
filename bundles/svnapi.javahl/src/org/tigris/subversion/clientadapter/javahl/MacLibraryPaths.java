/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.tigris.subversion.clientadapter.javahl;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import javax.management.JMException;
import javax.management.ObjectName;

/** Query this JVM, never an external process. Only the HotSpot macOS format is supported. */
final class MacLibraryPaths {
  private MacLibraryPaths() {}

  static List<String> read() throws IOException {
    try {
      var server = ManagementFactory.getPlatformMBeanServer();
      var command = new ObjectName("com.sun.management:type=DiagnosticCommand");
      Object result = server.invoke(command, "vmDynlibs", null, null);
      if (result instanceof String report) return parse(report);
      throw new IOException("The JVM returned no macOS native library inventory.");
    } catch (JMException e) {
      throw new IOException("This JVM does not expose VM.dynlibs for JavaHL verification.", e);
    }
  }

  static List<String> parse(String report) throws IOException {
    List<String> lines = report.lines().toList();
    if (lines.isEmpty() || !"Dynamic libraries:".equals(lines.get(0))) {
      throw new IOException("Unexpected macOS VM.dynlibs header.");
    }
    List<String> paths = new ArrayList<>();
    for (String line : lines.subList(1, lines.size())) {
      if (line.isBlank()) continue;
      int tab = line.indexOf('\t');
      if (tab <= 0 || tab != line.lastIndexOf('\t')) {
        throw new IOException("Unexpected macOS VM.dynlibs entry.");
      }
      String path = line.substring(tab + 1);
      if (path.isBlank() || path.indexOf('\uFFFD') >= 0) {
        throw new IOException("Ambiguous macOS VM.dynlibs path.");
      }
      paths.add(path);
    }
    if (paths.isEmpty()) throw new IOException("Empty macOS VM.dynlibs inventory.");
    return paths;
  }
}
