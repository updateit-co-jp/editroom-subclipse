/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.runtime.NullProgressMonitor;

/** The parent stamp alone cannot authorize the removal of a newly added descendant. */
public final class ReplaceApprovalTest {
  public static void main(String[] args) throws Exception {
    checkExternalEdit();
    long[] stamp = {17};
    IResource[] members = new IResource[1];
    IResource file = resource(IFile.class, stamp, null);
    IResource folder = resource(IFolder.class, new long[] {23}, members);
    NullProgressMonitor monitor = new NullProgressMonitor();
    ReplaceApproval approval = new ReplaceApproval(new IResource[] {file, folder});
    if (!approval.matches(file) || !approval.matchesDeletion(folder, monitor))
      throw new AssertionError("unchanged input");

    stamp[0]++;
    if (approval.matches(file)) throw new AssertionError("edit made after confirmation");
    members[0] = file;
    if (!approval.matches(folder) || approval.matchesDeletion(folder, monitor))
      throw new AssertionError("new child under an unchanged parent");

    monitor.setCanceled(true);
    try {
      approval.matchesDeletion(folder, monitor);
      throw new AssertionError("cancelled enumeration continued");
    } catch (InterruptedException expected) {
      // Nothing else should be processed.
    }
    System.out.println("Replacement approval checks passed.");
  }

  private static void checkExternalEdit() throws Exception {
    var path = Files.createTempFile("replace-approval-", ".txt");
    try {
      IFile file =
          (IFile)
              Proxy.newProxyInstance(
                  IFile.class.getClassLoader(),
                  new Class<?>[] {IFile.class},
                  (self, method, args) ->
                      switch (method.getName()) {
                        case "getModificationStamp" -> 17L;
                        case "getLocation" -> org.eclipse.core.runtime.Path.fromOSString(path.toString());
                        case "isAccessible" -> true;
                        case "isLinked" -> false;
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> args[0] == self;
                        default -> throw new AssertionError(method);
                      });
      Files.writeString(path, "first");
      var saved = Files.getLastModifiedTime(path);
      var monitor = new NullProgressMonitor();
      var approval = new ReplaceApproval(new IResource[] {file});
      approval.capture(true, monitor);
      if (!approval.matchesContent(file, null, monitor))
        throw new AssertionError("unchanged file");
      Files.writeString(path, "later");
      Files.setLastModifiedTime(path, saved);
      if (!approval.matches(file) || approval.matchesContent(file, null, monitor))
        throw new AssertionError("same timestamp and length, different bytes");
      monitor.setCanceled(true);
      try {
        approval.matchesContent(file, null, monitor);
        throw new AssertionError("cancelled comparison accepted");
      } catch (InterruptedException expected) {
        // Cancelled reads must not authorize a replacement.
      }
    } finally {
      Files.deleteIfExists(path);
    }
  }

  private static IResource resource(Class<?> type, long[] stamp, IResource[] members) {
    return (IResource)
        Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] {type},
            (self, method, args) ->
                switch (method.getName()) {
                  case "getModificationStamp" -> stamp[0];
                  case "isSynchronized" -> true;
                  case "isLinked" -> false;
                  case "hashCode" -> System.identityHashCode(self);
                  case "equals" -> args[0] == self;
                  case "accept" -> {
                    IResourceVisitor visitor = (IResourceVisitor) args[0];
                    if (visitor.visit((IResource) self) && members[0] != null)
                      visitor.visit(members[0]);
                    yield null;
                  }
                  default -> throw new AssertionError(method);
                });
  }
}
