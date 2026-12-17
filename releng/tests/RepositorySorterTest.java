/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Run once normally and once with -Dsubclipse.ui.repository.sortByRevision=false. */
public final class RepositorySorterTest {
  @SuppressWarnings("unchecked")
  public static void main(String[] args) {
    Comparator<String> order = new RepositorySorter().getComparator();
    boolean versions =
        Boolean.parseBoolean(System.getProperty("subclipse.ui.repository.sortByRevision", "true"));

    List<String> expected = List.of("v1.rc10", "v1.src", "v1rc2");
    for (int i = 0; i < expected.size(); i++) {
      List<String> names = new ArrayList<>(expected);
      Collections.rotate(names, i);
      verifyOrder(names, expected, order);
      Collections.reverse(names);
      verifyOrder(names, expected, order);
    }

    List<String> labels = new ArrayList<>();
    for (String prefix : List.of("v1", "V1", "v1.2", "v1.10", "v2", "v10", "v01")) {
      for (String suffix :
          List.of(
              "", ".", ".src", ".rc10", ".rc2", "rc2", "rc10", "-r2", "-r11", ".0", ".1.2",
              ".11.1", "..2", "版2", "版10")) {
        labels.add(prefix + suffix);
      }
    }
    labels.addAll(List.of("v12345678901234567890", "v9999999999999999999", "v", ""));
    int n = labels.size();
    int[][] cmp = new int[n][n];
    for (int i = 0; i < n; i++) {
      for (int j = 0; j < n; j++) {
        String a = labels.get(i);
        String b = labels.get(j);
        cmp[i][j] = Integer.signum(order.compare(a, b));
        if (!versions && cmp[i][j] != Integer.signum(a.compareToIgnoreCase(b))) {
          throw new AssertionError("Text ordering: " + a + ", " + b);
        }
      }
    }
    for (int i = 0; i < n; i++) {
      for (int j = 0; j < n; j++) {
        if (cmp[i][j] != -cmp[j][i]) {
          throw new AssertionError("Opposite directions: " + labels.get(i) + ", " + labels.get(j));
        }
        if (cmp[i][j] > 0) continue;
        for (int k = 0; k < n; k++) {
          if (cmp[j][k] <= 0 && cmp[i][k] > 0) {
            throw new AssertionError(
                "Transitivity: " + labels.get(i) + ", " + labels.get(j) + ", " + labels.get(k));
          }
        }
      }
    }
    if (order.compare("v1.2", "V1.2") != 0) throw new AssertionError("Case changed");
    if (versions) {
      if (order.compare("v1.2", "v1.10") >= 0
          || order.compare("v1.2-rc2", "V1.2-rc10") >= 0
          || order.compare("v9999999999999999999", "v12345678901234567890") >= 0) {
        throw new AssertionError("Version ordering changed");
      }
    }
    System.out.println("Version ordering " + versions + ": " + n + " names passed");
  }

  private static void verifyOrder(
      List<String> input, List<String> expected, Comparator<String> order) {
    List<String> sorted = new ArrayList<>(input);
    sorted.sort(order);
    if (!sorted.equals(expected)) throw new AssertionError(input + " -> " + sorted);
  }
}
