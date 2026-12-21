/**
 * ***************************************************************************** Copyright (c) 2009
 * CollabNet. All rights reserved. This program and the accompanying materials are made available
 * under the terms of the Eclipse Public License v1.0 which accompanies this distribution, and is
 * available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: CollabNet - initial API and implementation
 * ****************************************************************************
 */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package com.collabnet.subversion.merge.wizards;

import com.collabnet.subversion.merge.Activator;
import com.collabnet.subversion.merge.DesktopDownloadMergeInputProvider;
import com.collabnet.subversion.merge.IChangeSetMergeInput;
import com.collabnet.subversion.merge.IChangeSetMergeInputProvider;
import com.collabnet.subversion.merge.IMergeInputProvider;
import com.collabnet.subversion.merge.Messages;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Objects;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.SVNUIPlugin;

public class MergeWizard extends Wizard {
  private IResource[] resources;
  private IChangeSetMergeInput[] changeSetMergeInputs;
  private IWorkbenchPart targetPart;
  private IMergeInputProvider[] mergeInputProviders;
  private MergeWizardMainPage mainPage;
  private MergeWizardBestPracticesPage bestPracticesPage;

  private MergeWizardLastPage lastPage;
  //	private MergeWizardResourceSelectionPage resourceSelectionPage;
  private IWizardPage[][] pages;
  //	private ChangeSetMergeInputProvider changeSetMergeInputProvider;
  private IChangeSetMergeInputProvider changeSetMergeInputProvider;

  private String commonRoot;

  private String[] urlStrings;

  private boolean checkBestPractices;
  private boolean retrieveRevisionsMethodChanged;

  public static final String LAST_RELATIVE_PATH_CHOICE = "MergeWizard.relativePath"; // $NON-NLS-1$
  public static final String LAST_RETRIEVE_ELIGIBLE_REVISIONS_SEPARATELY =
      "MergeWizard.retrieveEligibleRevisionsSeparately"; //$NON-NLS-1$

  public MergeWizard(IResource[] resources, IWorkbenchPart targetPart) {
    super();
    this.resources = resources;
    this.targetPart = targetPart;
  }

  public MergeWizard(IChangeSetMergeInput[] changeSetMergeInputs, IWorkbenchPart targetPart) {
    super();
    this.changeSetMergeInputs = changeSetMergeInputs;
    this.targetPart = targetPart;
  }

  public void addPages() {
    super.addPages();
    setWindowTitle(Messages.MergeWizard_title);
    // A resource may disappear between menu enablement and opening the wizard.
    // Never give providers a URL array with fewer entries than the selection.
    if (changeSetMergeInputs == null && !prepareSelection()) {
      addPage(
          new WizardPage("unavailable", Messages.MergeWizard_title, null) {
            public void createControl(Composite parent) {
              Label message = new Label(parent, SWT.WRAP);
              message.setText(Messages.MergeWizard_selectionChanged);
              setControl(message);
              setPageComplete(false);
            }
          });
      return;
    }
    try {
      mergeInputProviders = Activator.getMergeInputProviders();
      if (changeSetMergeInputs == null) {
        // The download page is a fallback for the dedicated change-set entry point,
        // not an executable merge method. Do not change the shared provider cache.
        mergeInputProviders =
            Arrays.stream(mergeInputProviders)
                .filter(provider -> provider.getClass() != DesktopDownloadMergeInputProvider.class)
                .toArray(IMergeInputProvider[]::new);
      }
    } catch (Exception e) {
      Activator.handleError(e);
    }
    if (changeSetMergeInputs == null) {
      mainPage =
          new MergeWizardMainPage(
              "main",
              Messages.MergeWizard_selectType,
              Activator.getDefault().getImageDescriptor(Activator.IMAGE_MERGE_WIZARD),
              mergeInputProviders); //$NON-NLS-1$
      addPage(mainPage);
    }
    //		else {
    //			resourceSelectionPage = new MergeWizardResourceSelectionPage("resourceSelection", "Select
    // the merge target", Activator.getDefault().getImageDescriptor(Activator.IMAGE_MERGE_WIZARD));
    //			addPage(resourceSelectionPage);
    //		}

    bestPracticesPage =
        new MergeWizardBestPracticesPage(
            "bestPractices",
            Messages.MergeWizard_bestPractices,
            Activator.getDefault().getImageDescriptor(Activator.IMAGE_MERGE_WIZARD)); // $NON-NLS-1$
    if (changeSetMergeInputs == null) addPage(bestPracticesPage);
    pages = new WizardPage[mergeInputProviders.length][];
    for (int i = 0; i < mergeInputProviders.length; i++) {
      IWizardPage[] providerPages = mergeInputProviders[i].getWizardPages(true);
      pages[i] = providerPages;
      if (changeSetMergeInputs != null
          && mergeInputProviders[i] instanceof IChangeSetMergeInputProvider)
        changeSetMergeInputProvider = (IChangeSetMergeInputProvider) mergeInputProviders[i];
    }
    for (int i = 0; i < pages.length; i++) {
      IWizardPage[] providerPages = pages[i];
      if (providerPages != null) {
        if (changeSetMergeInputs == null
            || mergeInputProviders[i] instanceof IChangeSetMergeInputProvider) {
          for (int j = 0; j < providerPages.length; j++) {
            addPage(providerPages[j]);
            if (changeSetMergeInputs != null
                && providerPages[j] instanceof IMergeWizardChangeSetPage)
              addPage(bestPracticesPage);
          }
        }
      }
    }
    lastPage =
        new MergeWizardLastPage(
            "last",
            Messages.MergeWizard_selectOptions,
            Activator.getDefault().getImageDescriptor(Activator.IMAGE_MERGE_WIZARD)); // $NON-NLS-1$
    addPage(lastPage);
  }

  public boolean canFinish() {
    if (lastPage == null) return false;
    if ((mainPage != null && !mainPage.isPageComplete()) || !lastPage.isPageComplete())
      return false;
    if ((mainPage != null && mainPage.showBestPracticesPage())
        && !bestPracticesPage.isPageComplete()) return false;
    IWizardPage[] providerPages;
    if (changeSetMergeInputProvider == null)
      providerPages = mainPage.getSelectedMergeInputProvider().getWizardPages(false);
    else providerPages = changeSetMergeInputProvider.getWizardPages(false);
    if (providerPages == null) return true;
    for (int i = 0; i < providerPages.length; i++) {
      if (!providerPages[i].isPageComplete()) return false;
    }
    return true;
  }

  public IWizardPage getNextPage(IWizardPage page) {
    if (lastPage == null) return null;
    if (page instanceof MergeWizardLastPage) return null;
    if (page instanceof MergeWizardMainPage) {
      if (mainPage.showBestPracticesPage() && checkBestPractices) {
        if (bestPracticesPage.isPageShown()) return bestPracticesPage;
        else {
          if (bestPracticesPage.needsChecks()) bestPracticesPage.performChecks(true);
          if (bestPracticesPage.hasWarnings()) return bestPracticesPage;
        }
      }

      checkBestPractices = true;

      IWizardPage[] providerPages = mainPage.getSelectedMergeInputProvider().getWizardPages(false);
      if (providerPages == null || providerPages.length == 0) {
        if (!Activator.getDefault().isDesktopInstalled()) {
          return null;
        } else {
          return lastPage;
        }
      }
      return providerPages[0];
    }
    if (page instanceof IMergeWizardChangeSetPage) {
      if (changeSetMergeInputs != null) {
        IMergeWizardChangeSetPage changeSetPage = (IMergeWizardChangeSetPage) page;
        if (changeSetPage.showBestPracticesPage()) {
          if (bestPracticesPage.isPageShown()) return bestPracticesPage;
          else {
            if (bestPracticesPage.needsChecks()) bestPracticesPage.performChecks(true);
            if (bestPracticesPage.hasWarnings()) return bestPracticesPage;
          }
        }
      }
    }
    //		if (page instanceof MergeWizardResourceSelectionPage) {
    //			if (resourceSelectionPage.showBestPracticesPage()) {
    //				if (bestPracticesPage.isPageShown()) return bestPracticesPage;
    //				else {
    //					bestPracticesPage.performChecks(true);
    //					if (bestPracticesPage.hasWarnings()) return bestPracticesPage;
    //				}
    //			}
    //
    //			IWizardPage[] providerPages = changeSetMergeInputProvider.getWizardPages(false);
    //			return providerPages[0];
    //		}
    if (page instanceof MergeWizardBestPracticesPage) {
      IWizardPage[] providerPages;
      if (changeSetMergeInputProvider == null)
        providerPages = mainPage.getSelectedMergeInputProvider().getWizardPages(false);
      else providerPages = changeSetMergeInputProvider.getWizardPages(false);
      if (providerPages == null || providerPages.length == 0) return lastPage;
      if (changeSetMergeInputProvider == null) return providerPages[0];
      else return providerPages[1];
    }
    IWizardPage nextPage;
    if (changeSetMergeInputProvider == null)
      nextPage = mainPage.getSelectedMergeInputProvider().getNextPage(page);
    else nextPage = changeSetMergeInputProvider.getNextPage(page);
    if (nextPage == null) {
      if (mainPage != null && mainPage.getSelectedMergeInputProvider().showOptionsPage())
        return lastPage;
      if (changeSetMergeInputProvider != null && changeSetMergeInputProvider.showOptionsPage())
        return lastPage;
    }
    return nextPage;
  }

  public boolean performFinish() {
    if (lastPage == null) return false;
    IMergeInputProvider selectedMergeInputProvider;
    if (changeSetMergeInputProvider == null)
      selectedMergeInputProvider = mainPage.getSelectedMergeInputProvider();
    else selectedMergeInputProvider = changeSetMergeInputProvider;
    return selectedMergeInputProvider.performMerge(mainPage, lastPage, targetPart);
  }

  public IResource[] getResources() {
    return resources;
  }

  public IChangeSetMergeInput[] getChangeSetMergeInputs() {
    return changeSetMergeInputs;
  }

  // This will go.
  public IResource getResource() {
    resources = getResources();
    if (resources == null || resources.length == 0) return null;
    return resources[0];
  }

  public void setResources(IResource[] resources) {
    this.resources = resources;
    commonRoot = null;
    urlStrings = null;
  }

  public MergeWizardBestPracticesPage getBestPracticesPage() {
    return bestPracticesPage;
  }

  public boolean isRetrieveRevisionsMethodChanged() {
    return retrieveRevisionsMethodChanged;
  }

  public void setRetrieveRevisionsMethodChanged(boolean retrieveRevisionsMethodChanged) {
    this.retrieveRevisionsMethodChanged = retrieveRevisionsMethodChanged;
  }

  public boolean suggestMergeSources() {
    return SVNUIPlugin.getPlugin()
        .getPreferenceStore()
        .getBoolean(ISVNUIConstants.PREF_SUGGEST_MERGE_SOURCES);
  }

  public boolean needsProgressMonitor() {
    return true;
  }

  public IMergeInputProvider getSelectedMergeInputProvider() {
    if (changeSetMergeInputProvider != null) return changeSetMergeInputProvider;
    return mainPage != null ? mainPage.getSelectedMergeInputProvider() : null;
  }

  public void setCommonRoot(String commonRoot) {
    this.commonRoot = commonRoot;
  }

  private boolean prepareSelection() {
    if (resources == null || resources.length == 0) return false;
    IResource[] selected = resources.clone();
    String[] resolved = new String[selected.length];
    commonRoot = null;
    urlStrings = null;
    try {
      PlatformUI.getWorkbench()
          .getProgressService()
          .run(true, true, monitor -> resolveUrls(selected, resolved, monitor));
    } catch (InterruptedException e) {
      return false;
    } catch (InvocationTargetException e) {
      Activator.handleError(Messages.MergeWizard_selectionChanged, e);
      return false;
    }
    // While the workbench was pumping events, the selection could have changed.
    if (!Arrays.equals(selected, resources)
        || Arrays.stream(resolved).anyMatch(Objects::isNull)
        || !Arrays.stream(selected).allMatch(IResource::isAccessible)) return false;
    String first = resolved[0];
    String root = resolved.length == 1 ? first : null;
    if (resolved.length > 1) {
      for (int i = first.indexOf('/'); i >= 0; i = first.indexOf('/', i + 1)) {
        String prefix = first.substring(0, i + 1);
        if (!Arrays.stream(resolved).allMatch(url -> url.startsWith(prefix))) break;
        root = first.substring(0, i);
      }
    }
    if (root == null) return false;
    urlStrings = resolved;
    commonRoot = root;
    return true;
  }

  private static void resolveUrls(IResource[] selected, String[] resolved, IProgressMonitor monitor)
      throws InvocationTargetException, InterruptedException {
    ISVNRepositoryLocation repository = null;
    for (int i = 0; i < selected.length; i++) {
      if (monitor.isCanceled()) throw new InterruptedException();
      IResource resource = selected[i];
      if (resource == null
          || !resource.isAccessible()
          || !resource.isSynchronized(IResource.DEPTH_ZERO)) return;
      ISVNLocalResource local = SVNWorkspaceRoot.getSVNResourceFor(resource);
      if (local == null) return;
      try {
        LocalResourceStatus status = local.getStatus();
        if (status == null || status.getUrlString() == null || status.getUrlString().isBlank()) return;
        ISVNRepositoryLocation current = status.getRepository();
        if (current == null || (repository != null && !repository.equals(current))) return;
        repository = current;
        resolved[i] = status.getUrlString();
      } catch (SVNException e) {
        throw new InvocationTargetException(e);
      }
    }
    if (monitor.isCanceled()) throw new InterruptedException();
  }

  public String getCommonRoot() {
    if (commonRoot == null) prepareSelection();
    return commonRoot;
  }

  public String[] getUrlStrings() {
    if (commonRoot == null) commonRoot = getCommonRoot();
    return urlStrings;
  }

  public IWorkbenchPart getTargetPart() {
    return targetPart;
  }
}
