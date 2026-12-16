/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/** Run from the checkout root with java releng/tests/SettingsContributionsTest.java. */
public class SettingsContributionsTest {
  public static void main(String[] args) throws Exception {
    Document plugin =
        DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(new File("bundles/subclipse.ui/plugin.xml"));
    String commands = "/plugin/extension[@point='org.eclipse.ui.commands']/command/@id";
    Set<String> missing = values(plugin, "//action/@definitionId");
    missing.removeIf(id -> !id.startsWith("org.tigris.subversion.subclipse."));
    missing.removeAll(values(plugin, commands));

    String prefs = "/plugin/extension[@point='org.eclipse.ui.preferencePages']/page";
    Set<String> keywords = values(plugin, prefs + "/keywordReference/@id");
    keywords.removeAll(values(plugin, "/plugin/extension[@point='org.eclipse.ui.keywords']/keyword/@id"));
    if (!missing.isEmpty() || !keywords.isEmpty()) {
      throw new AssertionError("Missing commands: " + missing + "; missing keywords: " + keywords);
    }
  }

  private static Set<String> values(Document plugin, String query) throws Exception {
    NodeList nodes =
        (NodeList) XPathFactory.newInstance().newXPath().evaluate(query, plugin, XPathConstants.NODESET);
    if (nodes.getLength() == 0) {
      throw new AssertionError("Not found: " + query);
    }
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < nodes.getLength(); ++i) {
      ids.add(nodes.item(i).getNodeValue());
    }
    return ids;
  }
}
