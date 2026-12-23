/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/

package com.collabnet.subversion.merge.wizards;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Compile with MergeMethodPreference.java; run from the checkout root. */
public class MergeMethodPreferenceTest {
  public static void main(String[] args) throws Exception {
    Path dir = Path.of("bundles/subclipse.merge");
    Properties en = load(dir.resolve("plugin.properties"));
    Properties ja = load(dir.resolve("plugin_ja.properties"));
    for (String key : en.stringPropertyNames()) {
      if (ja.getProperty(key, "").isBlank()) throw new AssertionError("Missing " + key);
    }
    NodeList inputs =
        DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(dir.resolve("plugin.xml").toFile())
            .getElementsByTagName("mergeInput");
    Set<String> choices = new HashSet<>();
    for (int i = 0; i < inputs.getLength(); i++) {
      Element input = (Element) inputs.item(i);
      Element extension = (Element) input.getParentNode();
      if (!"jp.updateit.subclipse.merge.mergeInputProviders"
          .equals(extension.getAttribute("point"))) continue;
      String type = input.getAttribute("class");
      String key = input.getAttribute("name").substring(1);
      String old = en.getProperty(key);
      String localized = ja.getProperty(key);
      if (!MergeMethodPreference.value(type, localized).equals(MergeMethodPreference.value(type, old))
          || old.equals(localized)
          || !old.equals(MergeMethodPreference.value(type, localized))
          || !old.equals(MergeMethodPreference.value(type, old))
          || !choices.add(localized)) {
        throw new AssertionError(key);
      }
    }
    if (choices.size() != 4) throw new AssertionError(choices);
    String external = "custom.StandardMergeInputProvider";
    if (!"Example".equals(MergeMethodPreference.value(external, "Example"))) {
      throw new AssertionError("External extension changed");
    }
  }

  private static Properties load(Path path) throws Exception {
    Properties labels = new Properties();
    try (InputStream input = Files.newInputStream(path)) {
      labels.load(input);
    }
    return labels;
  }
}
