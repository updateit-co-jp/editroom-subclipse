/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package jp.updateit.subclipse.ui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Standalone check that core and UI texts have Japanese counterparts. Run at the repository root. */
public class JapaneseMessagesTest {
  private static final String UI = "bundles/subclipse.ui/src/jp/updateit/subclipse/ui/messages";

  /**
   * The first two are compared with editor titles that are always English, so a translation would
   * never match. The last is a commit message that is stored in the repository.
   */
  private static final Set<String> ENGLISH_ONLY =
      Set.of(
          "ResolveTreeConflictWizard_compare",
          "ResolveTreeConflictWizard_compare2",
          "BranchTagOperation.3");

  public static void main(String[] args) throws IOException {
    List<String> problems = new ArrayList<>();
    for (String base : List.of(UI, "bundles/subclipse.core/src/jp/updateit/subclipse/core/messages",
        "bundles/subclipse.ui/plugin", "bundles/subclipse.core/plugin")) {
      if (!Files.exists(Path.of(base + ".properties"))) continue;
      Properties en = load(base + ".properties");
      Properties ja = load(base + "_ja.properties");
      for (String key : new TreeSet<>(en.stringPropertyNames())) {
        String text = ja.getProperty(key);
        if (text == null) {
          if (!ENGLISH_ONLY.contains(key)) problems.add(base + ": missing " + key);
        } else if (!arguments(text).equals(arguments(en.getProperty(key)))) {
          problems.add(base + ": placeholders differ in " + key);
        }
      }
    }
    Properties ja = load(UI + "_ja.properties");
    // This text is compared with the property name, and the other names a directory.
    same(problems, ja, "BranchTagWizardCopyPage.8", "svn:externals");
    same(problems, ja, "BuiltInConflictsCompareInput.1", ".svn");
    // Mutually exclusive choices must remain distinguishable.
    distinct(problems, ja, "ResolveDialog.", "resolved", "useMine", "useMineConflicts",
        "useTheirs", "useTheirsConflicts", "useBase");
    distinct(problems, ja, "ConflictHandlingWizardPage_", "4", "6", "8", "16", "17", "18", "19");
    distinct(problems, ja, "CommitDialog.", "keepLocks", "includeUnversioned", "showCompare");
    if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
  }

  private static Properties load(String file) throws IOException {
    Properties properties = new Properties();
    try (InputStream in = Files.newInputStream(Path.of(file))) {
      properties.load(in);
    }
    return properties;
  }

  private static Set<String> arguments(String text) {
    Set<String> result = new TreeSet<>();
    Matcher matcher = Pattern.compile("\\{\\d+\\}").matcher(text);
    while (matcher.find()) result.add(matcher.group());
    return result;
  }

  private static void same(List<String> problems, Properties ja, String key, String expected) {
    if (!expected.equals(ja.getProperty(key))) problems.add(key + " must stay " + expected);
  }

  private static void distinct(
      List<String> problems, Properties ja, String prefix, String... keys) {
    Set<String> labels = new TreeSet<>();
    for (String key : keys) {
      if (!labels.add(ja.getProperty(prefix + key, key).replaceAll("\\(&.\\)", ""))) {
        problems.add("duplicate choice " + prefix + key);
      }
    }
  }
}
