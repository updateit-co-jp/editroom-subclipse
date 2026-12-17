/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.graph.dialogs;

/** Compile with GraphImageName.java. No files or display are needed. */
public class GraphImageNameTest {
  public static void main(String[] args) {
    check("PNG", "graph.PNG", "graph.PNG");
    check("PNG", "graph.png", "graph.png");
    check("JPEG", "graph.jpeg", "graph.jpeg");
    check("JPEG", "graph.JpEg", "graph.JpEg");
    check("JPEG", "graph.JPG", "graph.JPG");
    check("BMP", "graph.BmP", "graph.BmP");
    check("PNG", "graph", "graph.png");
    check("JPEG", "graph", "graph.jpg");
    check("BMP", "graph", "graph.bmp");
    check("PNG", "グラフ.履歴", "グラフ.履歴.png");
    check("JPEG", "a.jpg/graph", "a.jpg/graph.jpg");
    check("BMP", "Release Notes.txt", "Release Notes.txt.bmp");
    check("PNG", "graph.jpeg", "graph.jpeg.png");
  }

  private static void check(String format, String input, String expected) {
    String actual = GraphImageName.complete(input, format);
    if (!expected.equals(actual) || !actual.equals(GraphImageName.complete(actual, format))) {
      throw new AssertionError(format + ": " + input + " -> " + actual);
    }
  }
}
