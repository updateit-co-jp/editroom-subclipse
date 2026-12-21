#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
# Licensed under the Eclipse Public License v1.0.
# Usage: test-keep-local.sh /absolute/path/to/svn-javahl.jar /absolute/path/to/libsvnjavahl-1.so
set -euo pipefail
api=$(realpath "$1"); native=$(realpath "$2")
repo=$(cd "$(dirname "$0")/../.." && pwd)
t=$(mktemp -d); trap 'rm -rf -- "$t"' EXIT
export HOME="$t/home"; mkdir -p "$HOME/.subversion" "$t/classes"
javac --release 21 -proc:none -cp "$api" -d "$t/classes" \
  "$repo/bundles/svnapi.core/src/org/tigris/subversion/clientadapter/KeepLocalSupport.java" \
  "$repo/bundles/svnapi.javahl/src/org/tigris/subversion/clientadapter/javahl/KeepLocalFolder.java" "$repo/releng/javahl/KeepLocalTestDriver.java"
cd "$t"
run() { java -Dsubversion.native.library="$native" -cp "$t/classes:$api" org.tigris.subversion.clientadapter.javahl.KeepLocalTestDriver "$1" "$t/$2"; }
svnadmin create repo
url="file://$t/repo"
svn checkout -q "$url" wc
for n in generated other 'ambiguous[01]'; do mkdir -p "wc/module/$n"; echo baseline >"wc/module/$n/generated.txt"; done
echo sibling >wc/module/source.txt
svn add -q wc/module
printf 'first\n*.log\n' >old
svn propset -q svn:ignore -F old wc/module
svn commit -qm initial wc
svn update -q wc
run reject wc
run reject 'wc/module/ambiguous[01]'
wcdir=wc/module/generated
# Direct root and hidden nested WC must refuse even if status skips the unversioned subtree.
svn checkout -q "$url/module/other" "$wcdir/nested"
run reject "$wcdir"
run reject "$wcdir/nested"
mv "$wcdir/nested" "$t/detached"
ln -s "$t/detached" "$wcdir/alias"
run reject "$wcdir"
unlink "$wcdir/alias"
svn propset -q svn:externals '^/module/other external-other' "$wcdir"
svn commit -qm 'temporary external definition' "$wcdir"
run reject "$wcdir"
svn propdel -q svn:externals "$wcdir"; svn ci -qm 'remove fixture external definition' "$wcdir"
svn switch -q --ignore-ancestry "$url/module/other" "$wcdir"
run reject "$wcdir"
svn switch -q --ignore-ancestry "$url/module/generated" "$wcdir"
svn update -q wc
svn update -q --set-depth exclude "$wcdir/generated.txt"
run reject "$wcdir"
svn update -q --set-depth infinity "$wcdir/generated.txt"
svn propset -q unrelated 'must not be overwritten' wc/module
run reject "$wcdir"
test "$(svn propget --strict unrelated wc/module)" = 'must not be overwritten'
svn revert -q wc/module
echo not-committed >"$wcdir/addition"; svn add -q "$wcdir/addition"
run reject "$wcdir"; svn revert -q "$wcdir/addition"
svn delete -q "$wcdir/generated.txt"; run reject "$wcdir"; svn revert -q "$wcdir/generated.txt"
run changed-after-confirm "$wcdir"
grep -q 'changed after preflight' "$wcdir/generated.txt"
svn propget --strict svn:ignore wc/module | cmp old -
svn revert -q "$wcdir/generated.txt"
# A real conflict must be refused too.
svn checkout -q "$url" peer
echo peer >peer/module/generated/generated.txt; svn ci -qm 'peer change' peer
echo local >"$wcdir/generated.txt"; svn up -q wc
run reject "$wcdir"
svn revert -q "$wcdir/generated.txt"
echo untouched >>wc/module/source.txt
echo keep-untracked >"$wcdir/unversioned"
run stage "$wcdir"
test "$(cat "$wcdir/generated.txt")" = peer
test "$(cat "$wcdir/unversioned")" = keep-untracked
svn status "$wcdir" | grep '^D ' >/dev/null
svn status wc/module/source.txt | grep '^M ' >/dev/null
{ cat old; echo generated; } >new
svn propget --strict svn:ignore wc/module | cmp new -
svn ls "$url/module/generated" | grep -Fx generated.txt
# Existing literal entry is not duplicated.
svn checkout -q "$url" existing
{ cat old; echo generated; } >expected
svn propset -q svn:ignore -F expected existing/module; svn commit -qm 'existing literal entry' existing/module
run stage existing/module/generated
svn propget --strict svn:ignore existing/module | cmp expected -
svn checkout -qr1 "$url" retry
svn propset -q svn:ignore -F new retry/module
svn propset -q unrelated never-overwrite retry/module
run reject retry/module/generated
svn propdel -q unrelated retry/module
run stage retry/module/generated
svn status retry/module/generated | grep '^D ' >/dev/null
svn checkout -qr1 "$url" partial
run partial partial/module/generated
test -z "$(svn status partial/module/generated)"
test "$(svn propget --strict svn:ignore partial/module)" = 'another editor'
test "$(cat partial/module/generated/generated.txt)" = baseline
# WC BASE property comparisons must not contact the repository or require credentials.
svn checkout -qr1 "$url" offline
mv repo unavailable-repo
run stage offline/module/generated
svn status offline/module/generated | grep '^D ' >/dev/null
mv unavailable-repo repo
echo 'PASS keep-local JavaHL: clean/changed, no commit, exact ignore, siblings, external/switch/conflict/link/WC guards'
