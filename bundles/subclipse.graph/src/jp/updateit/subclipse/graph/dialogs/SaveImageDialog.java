/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
package jp.updateit.subclipse.graph.dialogs;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.draw2d.Graphics;
import org.eclipse.draw2d.IFigure;
import org.eclipse.draw2d.SWTGraphics;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.gef.LayerConstants;
import org.eclipse.gef.editparts.LayerManager;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.TrayDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.events.FocusAdapter;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import jp.updateit.subclipse.graph.Activator;
import jp.updateit.subclipse.graph.editors.RevisionGraphEditor;
import jp.updateit.subclipse.ui.Policy;

public class SaveImageDialog extends TrayDialog {
  private RevisionGraphEditor editor;
  private Combo fileTypeCombo;
  private Text fileText;
  private Button browseButton;
  private int lastOutput;

  private IDialogSettings settings = Activator.getDefault().getDialogSettings();

  private Button okButton;

  private static final int BMP = 0;
  private static final int JPEG = 1;
  private static final int PNG = 2;
  private static final String LAST_OUTPUT = "SaveImageDialog.lastOutput";

  public SaveImageDialog(Shell parentShell, RevisionGraphEditor editor) {
    super(parentShell);
    this.editor = editor;
    int shellStyle = getShellStyle();
    setShellStyle(shellStyle | SWT.RESIZE);
    try {
      lastOutput = settings.getInt(LAST_OUTPUT);
    } catch (Exception e) {
    }
  }

  protected Control createDialogArea(Composite parent) {
    getShell().setText(Policy.bind("GraphImageSave.title"));

    Composite composite = new Composite(parent, SWT.NULL);
    GridLayout layout = new GridLayout();
    layout.numColumns = 3;
    composite.setLayout(layout);
    composite.setLayoutData(new GridData(GridData.FILL_BOTH));

    Label typeLabel = new Label(composite, SWT.NONE);
    typeLabel.setText(Policy.bind("GraphImageSave.type"));
    fileTypeCombo = new Combo(composite, SWT.READ_ONLY);
    GridData gd = new GridData();
    gd.horizontalSpan = 2;
    fileTypeCombo.setLayoutData(gd);
    fileTypeCombo.add("BMP");
    fileTypeCombo.add("JPEG");
    fileTypeCombo.add("PNG");

    Label fileLabel = new Label(composite, SWT.NONE);
    fileLabel.setText(Policy.bind("GraphImageSave.file"));
    fileText = new Text(composite, SWT.BORDER);
    gd = new GridData(GridData.HORIZONTAL_ALIGN_FILL | GridData.GRAB_HORIZONTAL);
    gd.widthHint = 300;
    fileText.setLayoutData(gd);
    browseButton = new Button(composite, SWT.PUSH);
    browseButton.setText(Policy.bind("GraphImageSave.browse"));
    browseButton.addSelectionListener(
        new SelectionAdapter() {
          public void widgetSelected(SelectionEvent arg0) {
            selectFile();
          }
        });

    switch (lastOutput) {
      case BMP:
        fileTypeCombo.setText("BMP");
        break;
      case JPEG:
        fileTypeCombo.setText("JPEG");
        break;
      case PNG:
        fileTypeCombo.setText("PNG");
        break;
      default:
        fileTypeCombo.setText("BMP");
        break;
    }

    ModifyListener modifyListener =
        new ModifyListener() {
          public void modifyText(ModifyEvent e) {
            okButton.setEnabled(outputFile() != null);
          }
        };
    fileText.addModifyListener(modifyListener);
    fileTypeCombo.addModifyListener(modifyListener);

    FocusListener focusListener =
        new FocusAdapter() {
          public void focusGained(FocusEvent e) {
            ((Text) e.getSource()).selectAll();
          }

          public void focusLost(FocusEvent e) {
            ((Text) e.getSource()).setText(((Text) e.getSource()).getText());
          }
        };
    fileText.addFocusListener(focusListener);

    return composite;
  }

  protected Button createButton(Composite parent, int id, String label, boolean defaultButton) {
    Button button = super.createButton(parent, id, label, defaultButton);
    if (id == IDialogConstants.OK_ID) {
      okButton = button;
      okButton.setEnabled(false);
    }
    return button;
  }

  protected void okPressed() {
    File output = outputFile();
    if (output == null) return;
    String fileName = output.getPath();
    int format = fileTypeCombo.getSelectionIndex();
    int imageType =
        switch (format) {
          case JPEG -> SWT.IMAGE_JPEG;
          case PNG -> SWT.IMAGE_PNG;
          default -> SWT.IMAGE_BMP;
        };
    try {
      GraphImageFile target = new GraphImageFile(output.toPath());
      if (target.exists()
          && !MessageDialog.openConfirm(
              getShell(),
              Policy.bind("ReplaceWithAction.confirmOverwrite"),
              Policy.bind("HistoryView.overwriteOutfile", fileName))) return;

      BusyIndicator.showWhile(
          getShell().getDisplay(),
          () -> {
            ImageLoader loader = new ImageLoader();
            loader.data = new ImageData[] {renderGraph()};
            try {
              target.save(stream -> loader.save(stream, imageType));
            } catch (IOException e) {
              throw new UncheckedIOException(e);
            }
          });
    } catch (IOException | UncheckedIOException | SWTException | IllegalArgumentException e) {
      Throwable reason = e instanceof UncheckedIOException ? e.getCause() : e;
      String message =
          switch (reason) {
            case FileAlreadyExistsException ignored -> Policy.bind("GraphImageSave.changed");
            case AccessDeniedException ignored -> Policy.bind("GraphImageSave.unwritable");
            case EOFException ignored -> Policy.bind("GraphImageSave.noData");
            default -> reason.getLocalizedMessage();
          };
      MessageDialog.openError(
          getShell(),
          Policy.bind("GraphImageSave.errorTitle"),
          Policy.bind("GraphImageSave.error", fileName, message));
      return;
    }

    settings.put(LAST_OUTPUT, format);
    super.okPressed();
  }

  private ImageData renderGraph() {
    GraphicalViewer viewer = editor.getViewer();
    LayerManager layers = (LayerManager) viewer.getEditPartRegistry().get(LayerManager.ID);
    IFigure figure = layers.getLayer(LayerConstants.PRINTABLE_LAYERS);
    Rectangle bounds = figure.getBounds();
    if (bounds.width <= 0 || bounds.height <= 0)
      throw new IllegalArgumentException(Policy.bind("GraphImageSave.empty"));

    Image image = new Image(viewer.getControl().getDisplay(), bounds.width, bounds.height);
    try {
      GC target = new GC(image);
      try {
        copyCanvasStyle(viewer.getControl(), target);
        Graphics graphics = new SWTGraphics(target);
        try {
          figure.paint(graphics);
        } finally {
          graphics.dispose();
        }
      } finally {
        target.dispose();
      }
      return image.getImageData();
    } finally {
      image.dispose();
    }
  }

  private static void copyCanvasStyle(Control canvas, GC target) {
    GC source = new GC(canvas);
    try {
      target.setBackground(source.getBackground());
      target.setForeground(source.getForeground());
      target.setFont(source.getFont());
      target.setLineStyle(source.getLineStyle());
      target.setLineWidth(source.getLineWidth());
    } finally {
      source.dispose();
    }
  }

  private File outputFile() {
    String name = fileText.getText().trim();
    if (name.isEmpty()) return null;
    File entered = new File(name);
    if (!entered.isAbsolute() || entered.isDirectory()) return null;
    File output = new File(GraphImageName.complete(name, fileTypeCombo.getText()));
    if (!output.equals(entered) && output.isDirectory()) return null;
    File parent = output.getParentFile();
    return parent != null && parent.isDirectory() ? output : null;
  }

  private void selectFile() {
    FileDialog d = new FileDialog(getShell(), SWT.PRIMARY_MODAL | SWT.SAVE);
    d.setText(Policy.bind("GraphImageSave.choose"));
    d.setFileName(
        GraphImageName.complete(editor.getEditorInput().getName(), fileTypeCombo.getText()));
    String file = d.open();
    if (file != null) {
      IPath path = new Path(file);
      fileText.setText(path.toOSString());
    }
  }
}
