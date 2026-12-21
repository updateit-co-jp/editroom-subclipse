/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.ui.console;

/** Simple circular buffer that keeps the most recent lines. */
public class ConsoleDocument {
  public static final int COMMAND = 0; // command text
  public static final int MESSAGE = 1; // message received
  public static final int ERROR = 2; // error received
  public static final int STATUS = 3; // status text
  public static final int DELIMITER = 4; // delimiter text between runs

  private int[] lineTypes;
  private String[] lines;

  private int writeIndex = 0;
  private int lineCount = 0;

  private static final int BUFFER_SIZE = 200;

  protected static class ConsoleLine {
    public String line;
    public int type;

    ConsoleLine(String line, int type) {
      this.line = line;
      this.type = type;
    }
  }

  /** Creates an empty console document. */
  public ConsoleDocument() {}

  /** Clears the console document. */
  public void clear() {
    lineTypes = null;
    lines = null;
    writeIndex = 0;
    lineCount = 0;
  }

  /** Appends a line of the specified type to the end of the console. */
  public void appendConsoleLine(int type, String line) {
    if (lines == null) {
      lines = new String[BUFFER_SIZE];
      lineTypes = new int[BUFFER_SIZE];
    }
    lines[writeIndex] = line;
    lineTypes[writeIndex] = type;

    writeIndex = (writeIndex + 1) % BUFFER_SIZE;
    if (lineCount < BUFFER_SIZE) lineCount++;
  }

  public ConsoleLine[] getLines() {
    ConsoleLine[] docLines = new ConsoleLine[lineCount];
    int index = (writeIndex + BUFFER_SIZE - lineCount) % BUFFER_SIZE;
    for (int i = 0; i < docLines.length; i++) {
      docLines[i] = new ConsoleLine(lines[index], lineTypes[index]);
      if (++index >= BUFFER_SIZE) {
        index = 0;
      }
    }
    return docLines;
  }

  public boolean isEmpty() {
    return lineCount == 0;
  }
}
