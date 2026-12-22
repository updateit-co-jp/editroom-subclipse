/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.core.resources;

import org.eclipse.core.commands.operations.IOperationHistoryListener;
import org.eclipse.core.commands.operations.OperationHistoryEvent;
import org.eclipse.core.commands.operations.OperationHistoryFactory;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.IPackageFragment;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.ltk.core.refactoring.RefactoringCore;
import org.eclipse.ltk.core.refactoring.history.IRefactoringExecutionListener;
import org.eclipse.ltk.core.refactoring.history.RefactoringExecutionEvent;

/** Tells {@link PackageRename} when JDT renames a package including its subpackages. */
public final class PackageRenameListener {
  // IJavaRefactorings.RENAME_PACKAGE and the documented argument names of its descriptor.
  private static final String RENAME_PACKAGE = "org.eclipse.jdt.ui.rename.package"; // $NON-NLS-1$

  private static final IRefactoringExecutionListener REFACTORING =
      PackageRenameListener::refactoring;
  private static final IOperationHistoryListener FAILURE =
      event -> {
        // The refactoring history reports only successful ends.
        if (event.getEventType() == OperationHistoryEvent.OPERATION_NOT_OK) PackageRename.end();
      };

  private PackageRenameListener() {}

  public static void register() {
    RefactoringCore.getHistoryService().addExecutionListener(REFACTORING);
    OperationHistoryFactory.getOperationHistory().addOperationHistoryListener(FAILURE);
  }

  public static void unregister() {
    RefactoringCore.getHistoryService().removeExecutionListener(REFACTORING);
    OperationHistoryFactory.getOperationHistory().removeOperationHistoryListener(FAILURE);
  }

  private static void refactoring(RefactoringExecutionEvent event) {
    switch (event.getEventType()) {
      case RefactoringExecutionEvent.ABOUT_TO_PERFORM, RefactoringExecutionEvent.ABOUT_TO_REDO ->
          begin(event, false);
      case RefactoringExecutionEvent.ABOUT_TO_UNDO -> begin(event, true);
      default -> PackageRename.end();
    }
  }

  private static void begin(RefactoringExecutionEvent event, boolean undo) {
    PackageRename.end();
    var descriptor = event.getDescriptor().requestDescriptor(null);
    if (descriptor == null || !RENAME_PACKAGE.equals(descriptor.getID())) return;
    var contribution = RefactoringCore.getRefactoringContribution(RENAME_PACKAGE);
    if (contribution == null) return;
    var arguments = contribution.retrieveArgumentMap(descriptor);
    String input = arguments.get("input"); // $NON-NLS-1$
    String name = arguments.get("name"); // $NON-NLS-1$
    if (input == null
        || name == null
        || name.isEmpty()
        || descriptor.getProject() == null
        || !Boolean.parseBoolean(arguments.get("hierarchical"))) { // $NON-NLS-1$
      return;
    }
    IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
    // The handle is relative to the project named by the descriptor.
    var project = JavaCore.create(root.getProject(descriptor.getProject()));
    if (!(JavaCore.create(project.getHandleIdentifier() + input) instanceof IPackageFragment pack)
        || pack.isDefaultPackage()) {
      return;
    }
    IPath oldPath = pack.getPath();
    IPath newPath =
        oldPath
            .removeLastSegments(pack.getElementName().split("\\.").length) // $NON-NLS-1$
            .append(name.replace('.', '/'));
    PackageRename.begin(root.getFolder(undo ? newPath : oldPath), root.getFolder(undo ? oldPath : newPath));
  }
}
