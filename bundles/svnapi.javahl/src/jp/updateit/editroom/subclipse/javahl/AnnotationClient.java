/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.javahl;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.subversion.javahl.ClientException;
import org.apache.subversion.javahl.ISVNClient;
import org.apache.subversion.javahl.types.Revision;
import org.tigris.subversion.clientadapter.WorkingCopyBlame;
import org.tigris.subversion.svnclientadapter.ISVNAnnotations;
import org.tigris.subversion.svnclientadapter.ISVNNotifyListener;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNScheduleKind;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import org.tigris.subversion.svnclientadapter.javahl.JhlAnnotations;
import org.tigris.subversion.svnclientadapter.javahl.JhlClientAdapter;
import org.tigris.subversion.svnclientadapter.javahl.JhlConverter;

/** Uses the original adapter session and annotation metadata, but never discards the line bytes. */
public final class AnnotationClient extends JhlClientAdapter implements WorkingCopyBlame {
  private static final Pattern CHARSET = Pattern.compile(
      "(?i);\\s*charset\\s*=\\s*(?:\"([^\"]+)\"|([^;\\s]+))");

  @Override
  public ISVNAnnotations annotate(SVNUrl url, SVNRevision from, SVNRevision to, SVNRevision peg,
      boolean ignoreMimeType, boolean merged) throws SVNClientException {
    return read(url.toString(), from, to, peg, ignoreMimeType, merged, null);
  }

  @Override
  public ISVNAnnotations annotate(File file, SVNRevision from, SVNRevision to, SVNRevision peg,
      boolean ignoreMimeType, boolean merged) throws SVNClientException {
    return annotateWithCharset(file, from, to, peg, ignoreMimeType, merged, null);
  }

  @Override
  public ISVNAnnotations annotateWithCharset(File file, SVNRevision from, SVNRevision to,
      SVNRevision peg, boolean ignoreMimeType, boolean merged, String fallback)
      throws SVNClientException {
    var info = getInfoFromWorkingCopy(file);
    String target = info.getSchedule() == SVNScheduleKind.ADD && info.getCopyUrl() != null
        ? info.getCopyUrl().toString() : fileToSVNPath(file, false);
    return read(target, from, to, peg, ignoreMimeType, merged, fallback);
  }

  private ISVNAnnotations read(String target, SVNRevision from, SVNRevision to, SVNRevision peg,
      boolean ignoreMimeType, boolean merged, String fallback) throws SVNClientException {
    Revision start = JhlConverter.convert(from == null ? new SVNRevision.Number(1) : from);
    Revision end = JhlConverter.convert(to == null ? SVNRevision.HEAD : to);
    Revision anchor = JhlConverter.convert(peg == null ? SVNRevision.HEAD : peg);
    notificationHandler.setCommand(ISVNNotifyListener.Command.ANNOTATE);
    notificationHandler.logCommandLine("blame" + (merged ? " -g " : " ") + target + "@" + anchor);
    notificationHandler.setBaseDir();
    while (true) {
      RawLines lines = new RawLines();
      try {
        lines.fetch(svnClient, target, anchor, start, end, ignoreMimeType, merged);
      } catch (ClientException e) {
        if (merged && e.getAprError() == 200007) {
          merged = false; // Older servers without merge tracking.
          continue;
        }
        if (e.getAprError() == 160013 && !anchor.equals(end)) {
          if (peg == null && to instanceof SVNRevision.Number) {
            anchor = end; // The explicitly selected path can have disappeared at today's HEAD.
            continue;
          }
          if (to == null || SVNRevision.HEAD.equals(to)) {
            end = anchor; // Preserve the old default-end fallback for a deleted historical path.
            continue;
          }
          // An explicit numeric end must never be silently replaced by a different revision.
        }
        throw reported(e);
      }
      try {
        // HEAD can advance while the request is running: consult the revision actually annotated.
        Revision actual = lines.end < 0 ? end : Revision.getInstance(lines.end);
        byte[] mime = svnClient.propertyGet(target, "svn:mime-type", actual, anchor);
        lines.decode(decoder(mime, fallback));
        return lines;
      } catch (ClientException e) {
        throw reported(e);
      }
    }
  }

  private SVNClientException reported(ClientException e) {
    notificationHandler.logException(e);
    var result = new SVNClientException(e);
    result.setAprError(e.getAprError());
    return result;
  }

  private static CharsetDecoder decoder(byte[] mime, String fallback) throws SVNClientException {
    String name = fallback;
    if (mime != null) {
      var match = CHARSET.matcher(new String(mime, StandardCharsets.UTF_8));
      if (match.find()) name = match.group(1) == null ? match.group(2) : match.group(1);
    }
    if (name == null || name.isBlank()) {
      // No historical declaration or workspace fallback: retain readable text and blame metadata.
      return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
          .onUnmappableCharacter(CodingErrorAction.REPLACE);
    }
    try {
      return Charset.forName(name).newDecoder();
    } catch (IllegalArgumentException e) {
      throw new SVNClientException("Unsupported annotation charset: " + name, e);
    }
  }

  private static final class RawLines extends JhlAnnotations {
    private final List<byte[]> data = new ArrayList<>();
    long end = -1;

    void fetch(ISVNClient client, String target, Revision peg, Revision start, Revision endRevision,
        boolean ignoreMimeType, boolean merged) throws ClientException {
      client.blame(target, peg, start, endRevision, ignoreMimeType, merged, null,
          (first, last) -> end = last,
          (line, rev, props, mergedRev, mergedProps, path, local, bytes) -> {
            // Let the existing adapter retain its exact revision, merge, author and date semantics.
            int before = numberOfLines();
            super.singleLine(line, rev, props, mergedRev, mergedProps, path, "", local);
            // It omits uncommitted lines, so keep only the bytes of lines it retained.
            if (numberOfLines() > before) data.add(bytes);
          });
    }

    void decode(CharsetDecoder decoder) throws SVNClientException {
      for (int i = 0; i < data.size(); i++) {
        try {
          getAnnotation(i).setLine(decoder.decode(ByteBuffer.wrap(data.get(i))).toString());
          data.set(i, null);
        } catch (CharacterCodingException e) {
          throw new SVNClientException("Annotation line " + (i + 1) + " is not valid " + decoder.charset()
              + " as declared by svn:mime-type or the Eclipse text encoding.", e);
        }
      }
      data.clear();
    }
  }
}
