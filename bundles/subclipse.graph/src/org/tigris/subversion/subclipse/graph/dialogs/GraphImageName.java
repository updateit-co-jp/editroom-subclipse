/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.graph.dialogs;

import java.util.Locale;

final class GraphImageName {
  private GraphImageName() {}

  static String complete(String name, String format) {
    String lower = name.toLowerCase(Locale.ROOT);
    boolean jpeg = format.equals("JPEG");
    String suffix = jpeg ? ".jpg" : "." + format.toLowerCase(Locale.ROOT);
    if (lower.endsWith(suffix) || (jpeg && lower.endsWith(".jpeg"))) return name;
    return name + suffix;
  }
}
