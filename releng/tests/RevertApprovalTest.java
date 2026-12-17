/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and are available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.core.commands;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;

/** Standalone snapshot checks using a real file and lightweight Eclipse resource handles. */
public final class RevertApprovalTest {
  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("revert-approval");
    Path path = dir.resolve("test.bin");
    try {
      Files.writeString(path, "keep");
      var time = Files.getLastModifiedTime(path);
      var stamp = new AtomicLong(100);
      var children = new ArrayList<IResource>();
      var file = resource(IFile.class, path, stamp, List.of());
      var folder = resource(IFolder.class, dir, new AtomicLong(50), children);
      var empty = snapshot(folder);
      children.add(file);
      var original = snapshot(folder);
      check(!empty.equals(original));
      check(original.equals(snapshot(folder)));
      stamp.incrementAndGet();
      check(!original.equals(snapshot(folder)));
      stamp.decrementAndGet();
      Files.writeString(path, "Edit");
      Files.setLastModifiedTime(path, time);
      check(!original.equals(snapshot(folder)));
      Files.writeString(path, "keep");
      check(original.equals(snapshot(folder)));
      children.clear();
      check(!original.equals(snapshot(folder)));
      check(empty.equals(snapshot(folder)));
      Files.write(path, new byte[256 * 1024]);
      for (int cancelAt : new int[] {1, 3}) {
        var monitor =
            new NullProgressMonitor() {
              private int checks;

              public boolean isCanceled() {
                return ++checks >= cancelAt;
              }
            };
        try {
          RevertApproval.fingerprint(path, monitor);
          throw new AssertionError("cancellation was ignored");
        } catch (OperationCanceledException expected) {
          // Before opening the file and between chunks.
        }
      }
      System.out.println("RevertApprovalTest: 9 checks passed");
    } finally {
      Files.deleteIfExists(path);
      Files.delete(dir);
    }
  }

  private static Map<?, ?> snapshot(IResource resource) throws Exception {
    return RevertApproval.snapshot(resource, new NullProgressMonitor());
  }

  private static void check(boolean success) {
    if (!success) throw new AssertionError();
  }

  private static IResource resource(
      Class<? extends IResource> type, Path path, AtomicLong stamp, List<IResource> children) {
    return (IResource)
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (self, method, args) ->
                switch (method.getName()) {
                  case "isAccessible", "isSynchronized" -> true;
                  case "isLinked" -> false;
                  case "getLocation" -> org.eclipse.core.runtime.Path.fromOSString(path.toString());
                  case "getModificationStamp" -> stamp.get();
                  case "hashCode" -> System.identityHashCode(self);
                  case "equals" -> args[0] == self;
                  case "accept" -> {
                    IResourceVisitor visitor = (IResourceVisitor) args[0];
                    if (visitor.visit((IResource) self)) {
                      for (IResource child : children) visitor.visit(child);
                    }
                    yield null;
                  }
                  default -> throw new AssertionError(method.getName());
                });
  }
}
