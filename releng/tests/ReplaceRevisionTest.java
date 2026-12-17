/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.tigris.subversion.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNInfo;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** No server needed. A failed or cancelled probe must not permit the destructive step. */
public final class ReplaceRevisionTest {
  private enum Result {
    BEFORE,
    BORROW,
    DURING,
    ERROR,
    NO_INFO,
    SUCCESS
  }

  public static void main(String[] args) throws Exception {
    for (Result result : Result.values()) exercise(result);
    System.out.println("Replacement preflight checks passed (" + Result.values().length + ").");
  }

  private static void exercise(Result result) throws Exception {
    SVNRevision requested = new SVNRevision.Number(43);
    SVNUrl url = new SVNUrl("https://example.invalid/svn/project");
    NullProgressMonitor monitor = new NullProgressMonitor();
    monitor.setCanceled(result == Result.BEFORE);
    StringBuilder calls = new StringBuilder();
    ISVNClientAdapter client =
        proxy(
            ISVNClientAdapter.class,
            (self, method, args) -> {
              if (!method.getName().equals("getInfo")
                  || args.length != 3
                  || !url.equals(args[0])
                  || args[1] != requested
                  || args[2] != requested) throw new AssertionError(method);
              calls.append("info ");
              if (result == Result.ERROR) throw new SVNClientException("unavailable");
              if (result == Result.NO_INFO) return null;
              if (result == Result.DURING) monitor.setCanceled(true);
              return proxy(ISVNInfo.class, (p, m, a) -> null);
            });
    ISVNRepositoryLocation repository =
        proxy(
            ISVNRepositoryLocation.class,
            (self, method, args) -> {
              if (method.getName().equals("getSVNClient")) {
                calls.append("borrow ");
                if (result == Result.BORROW) monitor.setCanceled(true);
                return client;
              }
              if (!method.getName().equals("returnSVNClient") || args[0] != client)
                throw new AssertionError(method);
              calls.append("return");
              return null;
            });
    try {
      boolean available = ReplaceOperation.verifyRevision(repository, url, requested, monitor);
      if (result != (available ? Result.SUCCESS : Result.NO_INFO)) throw new AssertionError(result);
    } catch (InterruptedException e) {
      if (!monitor.isCanceled()) throw e;
    } catch (SVNException e) {
      if (result != Result.ERROR) throw e;
    }
    String expected =
        switch (result) {
          case BEFORE -> "";
          case BORROW -> "borrow return";
          default -> "borrow info return";
        };
    if (!expected.contentEquals(calls)) throw new AssertionError(result + ": " + calls);
  }

  private static <T> T proxy(Class<T> type, InvocationHandler handler) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
  }
}
