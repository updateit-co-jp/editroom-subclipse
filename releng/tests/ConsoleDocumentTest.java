/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.console;

/** Standalone regression check: no workbench, repository or test framework needed. */
public class ConsoleDocumentTest {
  public static void main(String[] args) {
    ConsoleDocument document = new ConsoleDocument();
    check(document, 0);
    for (int round = 0; round < 2; round++) {
      for (int n = 1; n <= 801; n++) {
        document.appendConsoleLine(n % 5, "line " + n);
        check(document, n);
      }
      document.clear();
      check(document, 0);
    }
  }

  private static void check(ConsoleDocument document, int count) {
    ConsoleDocument.ConsoleLine[] lines = document.getLines();
    if (lines.length != Math.min(count, 200) || document.isEmpty() != (count == 0)) {
      throw new AssertionError("Unexpected buffer size after " + count + " writes: " + lines.length);
    }
    for (int i = 0; i < lines.length; i++) {
      int n = count - lines.length + i + 1;
      if (lines[i].type != n % 5 || !("line " + n).equals(lines[i].line)) {
        throw new AssertionError("Unexpected entry " + i + " after " + count + " writes");
      }
    }
  }
}
