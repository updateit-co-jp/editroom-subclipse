/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
// SPDX-License-Identifier: EPL-1.0
package jp.updateit.subclipse.ui.operations;

import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import org.eclipse.core.runtime.IProgressMonitor;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.SVNClientException;

/** Detect local edits while downloading a replacement, including unversioned children. */
final class LocalReplacementState {
  private LocalReplacementState() {}

  static byte[] capture(ISVNClientAdapter client, File target, IProgressMonitor monitor)
      throws SVNClientException {
    Policy.checkCanceled(monitor);
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      try (DataOutputStream out =
          new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
        writeItem(target.toPath(), out, new byte[16_384], monitor);
        Policy.checkCanceled(monitor);
        ISVNProperty[] properties = client.getProperties(target, true);
        if (properties == null) throw new IOException("Missing property list");
        for (ISVNProperty property : properties) {
          if (property == null || property.getFile() == null || property.getName() == null) {
            throw new IOException("Missing property identity");
          }
        }
        Arrays.sort(
            properties,
            Comparator.comparing(ISVNProperty::getFile).thenComparing(ISVNProperty::getName));
        for (ISVNProperty property : properties) {
          Policy.checkCanceled(monitor);
          // The original tree may now be at its temporary backup name.
          out.writeUTF(target.toPath().relativize(property.getFile().toPath()).toString());
          out.writeUTF(property.getName());
          byte[] value = property.getData();
          if (value == null) throw new IOException("Missing property value");
          out.writeInt(value.length);
          out.write(value);
        }
      }
      Policy.checkCanceled(monitor);
      return digest.digest();
    } catch (IOException | NoSuchAlgorithmException e) {
      throw new SVNClientException(
          Policy.bind("ReplaceWithRemoteOperation.checkFailed", target.getPath()), e);
    }
  }

  static void requireUnchanged(
      ISVNClientAdapter client, File target, byte[] original, IProgressMonitor monitor)
      throws SVNClientException {
    if (!Arrays.equals(original, capture(client, target, monitor))) {
      throw new SVNClientException(
          Policy.bind("ReplaceWithRemoteOperation.changed", target.getPath()));
    }
  }

  private static void writeItem(
      Path path, DataOutputStream out, byte[] buffer, IProgressMonitor monitor) throws IOException {
    Policy.checkCanceled(monitor);
    BasicFileAttributes attributes =
        Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    if (attributes.isSymbolicLink()) {
      out.writeByte('L');
      out.writeUTF(Files.readSymbolicLink(path).toString());
    } else if (attributes.isDirectory()) {
      out.writeByte('D');
      File[] children = path.toFile().listFiles(f -> !".svn".equals(f.getName()));
      if (children == null) throw new IOException(path.toString());
      Arrays.sort(children);
      out.writeInt(children.length);
      for (File child : children) {
        out.writeUTF(child.getName());
        writeItem(child.toPath(), out, buffer, monitor);
      }
    } else if (attributes.isRegularFile()) {
      out.writeByte('F');
      out.writeLong(attributes.size());
      long total = 0;
      try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
        int count;
        while ((count = input.read(buffer)) != -1) {
          Policy.checkCanceled(monitor);
          total += count;
          out.write(buffer, 0, count);
        }
      }
      if (total != attributes.size()) throw new IOException(path.toString());
    } else {
      throw new IOException(path.toString());
    }
  }
}
