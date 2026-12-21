/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package org.tigris.subversion.clientadapter.javahl;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.apache.subversion.javahl.ClientException;
import org.apache.subversion.javahl.SVNClient;
import org.apache.subversion.javahl.types.Depth;
import org.apache.subversion.javahl.types.Info;
import org.apache.subversion.javahl.types.NodeKind;
import org.apache.subversion.javahl.types.Revision;
import org.apache.subversion.javahl.types.Status;
import org.tigris.subversion.clientadapter.KeepLocalSupport;

/** Only working-copy/local JavaHL calls. Never fall back to normal remove or recursive revert. */
final class KeepLocalFolder {
  private KeepLocalFolder() {}

  private static final String IGNORE = "svn:ignore";
  private record Identity(String root, String uuid, String url, long revision) {}
  private record Snapshot(Identity parent, Identity folder, String original, String updated) {}

  static KeepLocalSupport.Prepared prepare(Path path) throws IOException {
    return prepare(path, SVNClient::new);
  }

  static KeepLocalSupport.Prepared prepare(Path path, Supplier<SVNClient> clients) throws IOException {
    Path dir = path.toAbsolutePath().normalize();
    SVNClient client = clients.get();
    Snapshot before;
    try {
      before = inspect(client, dir);
    } catch (ClientException e) {
      throw new IOException(e.getMessage(), e);
    } finally {
      client.dispose();
    }
    return () -> stage(dir, before, clients);
  }

  private static void stage(Path dir, Snapshot before, Supplier<SVNClient> clients) throws IOException {
    Path parent = dir.getParent();
    SVNClient client = clients.get();
    boolean started = false;
    try {
      require(before.equals(inspect(client, dir)), "The folder or parent changed since confirmation", dir);
      started = true;
      if (!Objects.equals(before.updated(), before.original())) {
        // Set the non-destructive property first. A failure here never schedules a delete.
        client.propertySetLocal(Set.of(parent.toString()), IGNORE, before.updated().getBytes(StandardCharsets.UTF_8),
            Depth.empty, null, false);
        Snapshot after = inspect(client, dir);
        require(after.parent().equals(before.parent()) && after.folder().equals(before.folder())
            && Objects.equals(after.original(), before.updated()), "The folder or parent changed during staging", dir);
      }
      client.remove(Set.of(dir.toString()), false /* force */, true /* keepLocal */, null, null, null);
      require(Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS), "The local folder is no longer present", dir);
    } catch (ClientException | IOException e) {
      if (started) throw new IOException("Staging did not finish. Do not commit: inspect the deletion status of "
          + dir + " and svn:ignore on " + parent + ". If only the intended ignore entry was staged, "
          + "resolve the cause and retry. No automatic revert: " + e.getMessage(), e);
      if (e instanceof IOException io) throw io;
      throw new IOException(e.getMessage(), e);
    } finally {
      client.dispose();
    }
  }

  private static Snapshot inspect(SVNClient client, Path dir) throws IOException, ClientException {
    Path parent = dir.getParent();
    require(parent != null && Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS), "Not an ordinary directory", dir);
    require(dir.equals(dir.toRealPath()), "Refusing a link or aliased path", dir);
    String name = dir.getFileName().toString();
    require(!name.isBlank() && name.equals(name.strip()) && !name.equalsIgnoreCase(".svn")
        && !name.equalsIgnoreCase("_svn") && name.chars().noneMatch(c -> Character.isISOControl(c)
            || "*?[]\\".indexOf(c) >= 0), "Not a literal svn:ignore pattern", dir);

    Info here = info(client, dir);
    Info above = info(client, parent);
    require(here.getWcroot() != null && Objects.equals(here.getWcroot(), above.getWcroot())
        && here.getReposUUID() != null && here.getReposUUID().equals(above.getReposUUID())
        && !dir.equals(Path.of(here.getWcroot())) && dir.startsWith(Path.of(here.getWcroot()))
        && directChild(above.getUrl(), here.getUrl(), name), "Not a direct child of the same working copy", dir);
    String old = readIgnore(client, parent);
    // Permit a retry after an interrupted operation only for the exact intended one-line diff.
    boolean onlyPlannedIgnore = canResumeIgnore(client, parent, name, old);
    for (Path p = parent; p != null && p.startsWith(Path.of(here.getWcroot())); p = p.getParent()) {
      // An ancestor can itself be switched even though its children are not marked switched.
      checkStatuses(client, p, Depth.empty, p.equals(parent) && onlyPlannedIgnore);
      if (p.equals(parent)) checkExternals(client, p, Depth.empty);
    }
    // Status omits excluded children, including individual files. Query the WC database as well.
    List<String> incomplete = new ArrayList<>(1);
    client.info(dir.toString(), Revision.UNSPECIFIED, Revision.UNSPECIFIED, Depth.infinity,
        true /* fetchExcluded */, true /* fetchActualOnly */, false /* includeExternals */, null, i -> {
          if ((!i.isHasWcInfo() || i.getSchedule() != Info.ScheduleKind.normal
              || i.getDepth() == Depth.exclude || (i.getKind() == NodeKind.dir && i.getDepth() != Depth.infinity)
              || (i.getKind() != NodeKind.dir && i.getKind() != NodeKind.file)
              || !Objects.equals(i.getWcroot(), here.getWcroot()) || !Objects.equals(i.getReposUUID(), here.getReposUUID()))
              && incomplete.isEmpty()) incomplete.add(i.getPath());
        });
    require(incomplete.isEmpty(), "Sparse, special or foreign versioned path: " + incomplete, dir);
    checkExternals(client, dir, Depth.infinity);
    // SVN status does not descend into unversioned/ignored directories. Do not follow symlinks,
    // reparse points, or nested WC administration under them either. An unreadable path is unsafe.
    Files.walkFileTree(dir, new SimpleFileVisitor<Path>() {
      private void check(Path p, BasicFileAttributes a) throws IOException {
        String n = p.getFileName().toString();
        require(!n.equalsIgnoreCase(".svn") && !n.equalsIgnoreCase("_svn") && !a.isSymbolicLink()
            && !a.isOther() && (a.isRegularFile() || a.isDirectory()), "Link, special file or nested working copy", p);
        if (a.isDirectory()) require(p.equals(p.toRealPath()), "Aliased directory", p);
      }
      @Override public FileVisitResult preVisitDirectory(Path p, BasicFileAttributes a) throws IOException {
        check(p, a); return FileVisitResult.CONTINUE;
      }
      @Override public FileVisitResult visitFile(Path p, BasicFileAttributes a) throws IOException {
        check(p, a); return FileVisitResult.CONTINUE;
      }
    });
    // Check local edits after the filesystem walk, as close as possible to remove.
    checkStatuses(client, dir, Depth.infinity, false);
    require(Objects.equals(old, readIgnore(client, parent)), "Parent ignore property changed", parent);
    return new Snapshot(identity(above), identity(here), old, appendName(old, name));
  }

  private static String appendName(String value, String name) {
    if (value != null && Arrays.asList(value.split("\\r?\\n", -1)).contains(name)) return value;
    String prefix = value == null ? "" : value;
    return prefix + (prefix.isEmpty() || prefix.endsWith("\n") ? "" : "\n") + name + "\n";
  }

  private static boolean canResumeIgnore(SVNClient c, Path parent, String name, String current)
      throws ClientException, IOException {
    if (current == null) return false;
    Map<String, byte[]> baseline = properties(c, parent, Revision.BASE);
    byte[] previous = baseline.remove(IGNORE);
    String base = previous == null ? null : StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(previous)).toString();
    if (Objects.equals(base, current) || !current.equals(appendName(base, name))) return false;
    Map<String, byte[]> working = properties(c, parent, Revision.WORKING);
    working.remove(IGNORE);
    return working.keySet().equals(baseline.keySet())
        && working.keySet().stream().allMatch(k -> Arrays.equals(working.get(k), baseline.get(k)));
  }

  private static Map<String, byte[]> properties(SVNClient c, Path p, Revision rev) throws ClientException {
    Map<String, byte[]> result = new HashMap<>();
    c.properties(p.toString(), rev, Revision.WORKING, Depth.empty, null,
        (String path, Map<String, byte[]> props) -> result.putAll(props));
    return result;
  }

  private static boolean directChild(String parent, String child, String name) {
    if (parent == null || child == null) return false;
    URI p = URI.create(parent.endsWith("/") ? parent : parent + "/");
    URI relative = p.relativize(URI.create(child));
    return !relative.isAbsolute() && name.equals(relative.getPath());
  }

  private static String readIgnore(SVNClient c, Path p) throws ClientException, IOException {
    byte[] value = c.propertyGet(p.toString(), IGNORE, Revision.WORKING, Revision.WORKING);
    return value == null ? null : StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(value)).toString();
  }

  private static Identity identity(Info i) {
    return new Identity(i.getWcroot(), i.getReposUUID(), i.getUrl(), i.getRev());
  }

  private static Info info(SVNClient c, Path p) throws ClientException, IOException {
    List<Info> items = new ArrayList<>(1);
    c.info(p.toString(), Revision.UNSPECIFIED, Revision.UNSPECIFIED, Depth.empty,
        false, false, false, null, items::add);
    require(items.size() == 1, "Cannot identify working copy", p);
    Info i = items.get(0);
    require(i.isHasWcInfo() && i.getKind() == NodeKind.dir && i.getSchedule() == Info.ScheduleKind.normal
        && i.getDepth() == Depth.infinity, "Not a normal fully populated working-copy directory", p);
    return i;
  }

  private static void checkExternals(SVNClient c, Path root, Depth depth) throws ClientException, IOException {
    List<String> external = new ArrayList<>();
    c.properties(root.toString(), Revision.WORKING, Revision.WORKING, depth, null,
        (String path, java.util.Map<String, byte[]> props) -> {
          if (props.containsKey("svn:externals") && external.isEmpty()) external.add(path);
        });
    require(external.isEmpty(), "Directory defines SVN externals: " + external, root);
  }

  private static void checkStatuses(SVNClient c, Path root, Depth depth, boolean permitIgnoreOnly) throws ClientException, IOException {
    boolean[] seen = {false};
    List<String> unsafe = new ArrayList<>(1);
    c.status(root.toString(), depth, false, true, true, true, true, false, null, (path, s) -> {
      boolean self = root.equals(Path.of(path));
      if (self) seen[0] = true;
      if (s == null) { if (unsafe.isEmpty()) unsafe.add(path); return; }
      Status.Kind n = s.getNodeStatus(), prop = s.getPropStatus();
      boolean planned = self && permitIgnoreOnly && n == Status.Kind.modified && prop == Status.Kind.modified;
      boolean clean = (planned || n == Status.Kind.normal && (prop == Status.Kind.normal || prop == Status.Kind.none))
          && (s.getNodeKind() != NodeKind.dir || s.getDepth() == Depth.infinity);
      boolean localOnly = !self && (n == Status.Kind.unversioned || n == Status.Kind.ignored);
      if ((!clean && !localOnly || s.isSwitched() || s.isCopied() || s.isConflicted() || s.isFileExternal()
          || s.isLocked() || s.getLocalLock() != null || s.getChangelist() != null) && unsafe.isEmpty())
        unsafe.add(path + " (" + n + "/" + prop + ")");
    });
    require(seen[0] && unsafe.isEmpty(), "Unsafe or unknown SVN status: " + unsafe, root);
  }

  private static void require(boolean ok, String why, Path p) throws IOException {
    if (!ok) throw new IOException(why + ": " + p);
  }
}
