/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.subclipse.p2smoke;

import java.nio.file.*;
import java.util.Map;
import java.util.Arrays;
import jp.updateit.editroom.subclipse.core.CheckoutApproval;
import jp.updateit.subclipse.core.*;
import jp.updateit.subclipse.core.commands.CheckoutCommand;
import org.eclipse.core.resources.*;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.IPath;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
/** Run only in the disposable workspace and repository created by test_linux_eclipse.py. */
final class CheckoutApprovalSmoke {
  private final Path temp;
  private final String sample;
  private CheckoutApprovalSmoke(Path temp, String sample) { this.temp=temp; this.sample=sample; }
  private final IWorkspaceRoot workspace=ResourcesPlugin.getWorkspace().getRoot();
  private ISVNRemoteFolder trunk;
  private IProject project(String name) {return workspace.getProject("CheckoutApproval-" + name);}
  private Path ws() {return workspace.getLocation().toFile().toPath();}
  private CheckoutApproval capture(IProject p,IPath parent) throws Exception {
    return CheckoutApproval.capture(p,parent,()->false).confirmed();
  }
  private void checkout(IProject p,IPath parent,CheckoutApproval approval) throws Exception {
    CheckoutCommand cmd=new CheckoutCommand(new ISVNRemoteFolder[]{trunk},new IProject[]{p},parent);
    if (approval!=null) cmd.setCheckoutApprovals(Map.of(p,approval));
    cmd.setRefreshProjects(false);cmd.run(new NullProgressMonitor());
  }
  private static void check(boolean ok,String name) {if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
  static void run(Path temp, SVNUrl url, String sample) throws Exception {
    CheckoutApprovalSmoke smoke = new CheckoutApprovalSmoke(temp, sample);
    smoke.exercise(url);
  }

  private void exercise(SVNUrl url) throws Exception {
    var repo=SVNProviderPlugin.getPlugin().getRepository(url.toString());
    trunk=repo.getRootFolder();
    Path ws=ws();
    checkout(project("fresh"),null,null);
    check(Files.isRegularFile(ws.resolve("CheckoutApproval-fresh").resolve(sample)),"direct fresh checkout");
    Path existing=Files.createDirectory(ws.resolve("CheckoutApproval-existing"));Files.writeString(existing.resolve("old"),"old");
    try {
      checkout(project("existing"),null,null);
      throw new AssertionError("a direct call accepted an existing folder without approval");
    } catch (SVNException expected) {
      check(Files.readString(existing.resolve("old")).equals("old"), "unapproved existing checkout rejected");
    }
    checkout(project("existing"),null,capture(project("existing"),null));
    check(Files.isRegularFile(existing.resolve(sample))&&!Files.exists(existing.resolve("old")),"confirmed ordinary existing checkout");
    var a=project("first");var b=project("second");var aApproval=capture(a,null);var bApproval=capture(b,null);
    CheckoutCommand cmd=new CheckoutCommand(new ISVNRemoteFolder[]{trunk,trunk},new IProject[]{a,b}) {
      protected void basicRun(IProject p,ISVNRemoteFolder resource,IProgressMonitor progress) throws SVNException {
        super.basicRun(p,resource,progress);
        if (p.equals(a)) {
          try {Files.createDirectory(ws.resolve("CheckoutApproval-second"));Files.writeString(ws.resolve("CheckoutApproval-second/keep"),"unapproved");}
          catch(java.io.IOException e) {throw new AssertionError(e);}
        }
      }
    };
    cmd.setCheckoutApprovals(Map.of(a,aApproval,b,bApproval));cmd.setRefreshProjects(false);
    try {cmd.run(new NullProgressMonitor());throw new AssertionError("later folder accepted");}
    catch(SVNException expected){check(Files.isRegularFile(ws.resolve("CheckoutApproval-first").resolve(sample))&&Files.readString(ws.resolve("CheckoutApproval-second/keep")).equals("unapproved")&&!Files.exists(ws.resolve("CheckoutApproval-second/.svn")),"multi-checkout later new folder not deleted");}
    Path custom=Files.createDirectory(temp.resolve("checkout-approval-custom"));
    Path sameName=Files.createDirectory(ws.resolve("CheckoutApproval-separate"));Files.writeString(sameName.resolve("keep"),"workspace");
    IProject separate=project("separate");IPath parent=IPath.fromPath(custom);
    checkout(separate,parent,capture(separate,parent));
    check(Files.readString(sameName.resolve("keep")).equals("workspace")&&Files.isRegularFile(custom.resolve("CheckoutApproval-separate").resolve(sample)),"custom checkout preserves other folder");
    IProject registered=project("registered");registered.create(null);registered.open(null);
    Path original = registered.getLocation().toFile().toPath();
    checkout(registered, null, capture(registered, null));
    check(Files.isRegularFile(original.resolve(sample)) && Files.isRegularFile(original.resolve(".project")),
        "confirmed registered project checkout");
    testRegisteredLinkedChild();
    System.out.println("PASS ALL CHECKOUT APPROVALS");
  }

  /** A later linked child must prevent deletion of an earlier ordinary child. */
  private void testRegisteredLinkedChild() throws Exception {
    Path seed = Files.createDirectory(temp.resolve("approval-links-seed"));
    Files.writeString(Files.createDirectory(seed.resolve("candidate-a")).resolve("file"), "repository");
    Files.writeString(Files.createDirectory(seed.resolve("candidate-b")).resolve("file"), "repository");
    Path repo = temp.resolve("approval-links-repo");
    SVNUrl url = new SVNUrl(repo.toUri().toASCIIString().replaceFirst("/$", ""));
    var manager = SVNProviderPlugin.getPlugin().getSVNClientManager();
    var client = manager.getSVNClient();
    try {
      client.createRepository(repo.toFile(), ISVNClientAdapter.REPOSITORY_FSTYPE_FSFS);
      client.doImport(seed.toFile(), url, "approval link fixture", true);
    } finally {
      manager.returnSVNClient(client);
    }
    trunk = SVNProviderPlugin.getPlugin().getRepository(url.toString()).getRootFolder();

    IProject project = project("linked");
    project.create(null);
    project.open(null);
    Path folder = project.getLocation().toFile().toPath();
    Files.writeString(Files.createDirectory(folder.resolve("candidate-a")).resolve("file"), "local-a");
    Files.writeString(Files.createDirectory(folder.resolve("candidate-b")).resolve("file"), "local-b");
    project.refreshLocal(IResource.DEPTH_INFINITE, null);
    // Use the actual Eclipse member order, so the ordinary candidate precedes the linked one.
    IResource[] candidates = Arrays.stream(project.members())
        .filter(r -> r.getName().startsWith("candidate-")).toArray(IResource[]::new);
    check(candidates.length == 2, "registered link fixture has two cleanup candidates");
    Path earlier = candidates[0].getLocation().toFile().toPath();
    Path later = candidates[1].getLocation().toFile().toPath();
    Path outside = Files.writeString(temp.resolve("approval-link-outside"), "outside");
    Path link = Files.createSymbolicLink(later.resolve("link"), outside);
    project.refreshLocal(IResource.DEPTH_INFINITE, null);
    String earlierContents = Files.readString(earlier.resolve("file"));
    String laterContents = Files.readString(later.resolve("file"));
    try {
      checkout(project, null, capture(project, null));
      throw new AssertionError("checkout accepted a planned registered linked child deletion");
    } catch (SVNException expected) {
      check(expected.getMessage().contains(link.toString()), "checkout reports the precise linked child");
      check(Files.readString(earlier.resolve("file")).equals(earlierContents)
          && Files.readString(later.resolve("file")).equals(laterContents)
          && Files.isSymbolicLink(link) && Files.readString(outside).equals("outside")
          && !Files.exists(folder.resolve(".svn")),
          "registered checkout detects linked child before either candidate is deleted");
    }
  }

}
