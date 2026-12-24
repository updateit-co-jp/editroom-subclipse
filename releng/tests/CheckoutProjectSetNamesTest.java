/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.core;

public final class CheckoutProjectSetNamesTest {
  public static void main(String[] args) throws Exception {
    SVNProjectSetCapability.validateReferenceNames(new String[0]);
    SVNProjectSetCapability.validateReferenceNames(new String[] {
        "0.9.3,https://example.invalid/trunk,first", "0.9.3,relative/path,second",
        "1.0,https://example.invalid/ignored,first"});
    rejects("0.9.3,https://example.invalid/branch,first");
    rejects("0.9.3,/some/local/path,FIRST");
    try {
      SVNProjectSetCapability.validateReferenceNames(new String[] {"0.9.3,url"});
      throw new AssertionError("Malformed project reference accepted");
    } catch (IllegalArgumentException expected) {
      // A malformed reference always aborts instead of performing a partial checkout.
    }
  }

  private static void rejects(String duplicate) throws Exception {
    try {
      SVNProjectSetCapability.validateReferenceNames(new String[] {
          "0.9.3,https://example.invalid/trunk,first", duplicate});
      throw new AssertionError("Duplicate PSF project accepted");
    } catch (SVNException e) {
      if (!e.getMessage().toLowerCase(java.util.Locale.ROOT).contains("first"))
        throw new AssertionError(e);
    }
  }
}
