/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/

package com.collabnet.subversion.merge.wizards;

final class MergeMethodPreference {
  private MergeMethodPreference() {}

  // The old English labels, including their mnemonics, are persisted dialog settings.
  // Keep these exact values across locale changes, upgrades and downgrades.
  // These are the runtime implementation classes in plugin.xml, not the extension-point ID.
  private static final String BUILTIN = "com.collabnet.subversion.merge.";

  static String value(String providerClass, String label) {
    return switch (providerClass) {
      case BUILTIN + "StandardMergeInputProvider" -> "Merge a &range of revisions";
      case BUILTIN + "AdvancedMergeInputProvider" -> "Merge two different &trees";
      case BUILTIN + "BlockMergeInputProvider" ->
          "Manually record merge information (&block one or more revisions)";
      case BUILTIN + "UnblockMergeInputProvider" ->
          "Manually remove merge information (&unblock one or more revisions)";
      default -> label; // External providers continue to use their own display name.
    };
  }
}
