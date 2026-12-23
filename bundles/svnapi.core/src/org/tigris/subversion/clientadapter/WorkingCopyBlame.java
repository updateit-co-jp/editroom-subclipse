/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package org.tigris.subversion.clientadapter;

import java.io.File;
import org.tigris.subversion.svnclientadapter.ISVNAnnotations;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;

/** Optional adapter capability. The Eclipse setting is a fallback for unlabelled text only. */
public interface WorkingCopyBlame {
  ISVNAnnotations annotateWithCharset(File path, SVNRevision from, SVNRevision to, SVNRevision peg,
      boolean ignoreMimeType, boolean merged, String fallbackCharset) throws SVNClientException;
}
