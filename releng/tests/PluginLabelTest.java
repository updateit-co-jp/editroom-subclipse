/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;

/** Run from the checkout root with java releng/tests/PluginLabelTest.java. */
public class PluginLabelTest {
  public static void main(String[] args) throws Exception {
    Path dir = Path.of("bundles/subclipse.ui");
    NodeList elements =
        DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(dir.resolve("plugin.xml").toFile())
            .getElementsByTagName("*");
    Set<String> keys = new TreeSet<>();
    for (int i = 0; i < elements.getLength(); i++) {
      NamedNodeMap attributes = elements.item(i).getAttributes();
      for (int j = 0; j < attributes.getLength(); j++) {
        String value = attributes.item(j).getNodeValue();
        if (value.startsWith("%")) {
          keys.add(value.substring(1));
        }
      }
    }
    if (keys.isEmpty()) {
      throw new AssertionError("No labels found in plugin.xml");
    }

    // Inspect each file directly: ResourceBundle fallback would hide a missing translation.
    int missing = 0;
    for (String locale : new String[] {"", "_ja", "_zh", "_zh_TW"}) {
      String file = "plugin" + locale + ".properties";
      Properties labels = new Properties();
      try (InputStream input = Files.newInputStream(dir.resolve(file))) {
        labels.load(input);
      }
      Set<String> unresolved = new TreeSet<>(keys);
      unresolved.removeIf(key -> !labels.getProperty(key, "").isBlank());
      missing += unresolved.size();
      System.out.printf(
          "%s: %d keys, %d missing %s%n", file, keys.size(), unresolved.size(), unresolved);
    }
    if (missing != 0) {
      throw new AssertionError("Undefined labels: " + missing);
    }
  }
}
