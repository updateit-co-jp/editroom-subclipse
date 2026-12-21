/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.conflicts;

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNInfo;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** Standalone regression test for the default target in the tree-conflict wizard. */
public final class LocalCopyTargetTest {
  private static final Map<File, ISVNInfo> origins = new HashMap<>();
  private static final SVNClientException failure = new SVNClientException("info unavailable");
  private static int borrowed;
  private static int returned;

  private static final ISVNClientAdapter client =
      stub(ISVNClientAdapter.class, (proxy, method, args) -> {
        if (!method.getName().equals("getInfoFromWorkingCopy")) throw new AssertionError(method);
        if (!origins.containsKey(args[0])) throw failure;
        return origins.get(args[0]);
      });

  private static final ISVNRepositoryLocation repository =
      stub(ISVNRepositoryLocation.class, (proxy, method, args) -> {
        switch (method.getName()) {
          case "getSVNClient":
            borrowed++;
            return client;
          case "returnSVNClient":
            if (args[0] != client) throw new AssertionError("Returned another client");
            returned++;
            return null;
          default:
            throw new AssertionError(method);
        }
      });

  public static void main(String[] args) throws Exception {
    SVNUrl root = new SVNUrl("file:///scratch/project");
    SVNUrl source = root.appendPath("sample.txt");
    ISVNStatus unrelated = copy(root.appendPath("subsample.txt"));
    ISVNStatus child = copy(root.appendPath("src/sample.txt"));
    ISVNStatus elsewhere = copy(new SVNUrl("file:///other/project/sample.txt"));
    ISVNStatus right = copy(source);
    check(null, source);
    check(null, null, right);
    if (borrowed != 0) throw new AssertionError("Unexpected client allocation");
    check(null, source, unrelated);
    check(null, source, child);
    check(null, source, elsewhere);
    check(right, source, unrelated, right, child);
    check(right, source, right, elsewhere, unrelated);
    check(null, source, right, copy(source));
    SVNUrl japanese = root.appendPath("名前 変更.txt");
    ISVNStatus escaped = copy(new SVNUrl(japanese.toString()));
    check(escaped, japanese, escaped);
    SVNUrl percent = new SVNUrl("file:///scratch/project/a%2520b.txt");
    ISVNStatus literal = copy(percent);
    ISVNStatus space = copy(new SVNUrl("file:///scratch/project/a%20b.txt"));
    check(null, percent, space);
    check(literal, percent, space, literal);
    check(null, new SVNUrl("file:///scratch/project/a%2523b.txt"),
        copy(new SVNUrl("file:///scratch/project/a%23b.txt")));
    check(null, new SVNUrl("file:///scratch/project/e%CC%81.txt"),
        copy(new SVNUrl("file:///scratch/project/%C3%A9.txt")));
    check(null, source, right, copy(null));
    ISVNStatus missing = copy(source);
    origins.put(missing.getFile(), null);
    check(null, source, missing, right);
    origins.remove(missing.getFile());
    try {
      check(null, source, right, missing);
      throw new AssertionError("Expected the info failure");
    } catch (SVNClientException ex) {
      if (ex != failure) throw ex;
    }
    if (borrowed != returned || borrowed != 14) throw new AssertionError("Client leak");
    System.out.println("PASS: local copy targets and client ownership");
  }

  private static ISVNStatus copy(SVNUrl url) {
    File path = new File("copy-" + origins.size());
    origins.put(path, stub(ISVNInfo.class, (proxy, method, args) -> {
      if (!method.getName().equals("getCopyUrl")) throw new AssertionError(method);
      return url;
    }));
    return stub(ISVNStatus.class, (proxy, method, args) -> switch (method.getName()) {
      case "isCopied" -> true;
      case "getTextStatus" -> SVNStatusKind.ADDED;
      case "getFile" -> path;
      default -> throw new AssertionError(method);
    });
  }

  private static void check(ISVNStatus wanted, SVNUrl source, ISVNStatus... candidates)
      throws Exception {
    ISVNStatus conflict = stub(ISVNStatus.class, (proxy, method, args) -> {
      if (!method.getName().equals("getUrl")) throw new AssertionError(method);
      return source;
    });
    if (wanted != ResolveTreeConflictWizard.findLocalCopy(repository, conflict, candidates)) {
      throw new AssertionError("Unexpected merge target");
    }
  }

  private static <T> T stub(Class<T> type, InvocationHandler handler) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
  }
}
