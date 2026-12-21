#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""ソースファイルのライセンスヘッダーを検査・修正する。

規則は docs/license-headers.md を参照。

  releng/license-headers.py            # 検査(直す必要があれば終了コード 1)
  releng/license-headers.py --apply    # 修正する
"""

import argparse
import datetime
import re
import subprocess
import sys
from pathlib import PurePosixPath

# フォーク地点: 上流 subclipse/subclipse の最後のコミット。
FORK_BASE = "776381af"
OWNER = "update it, Inc."
OLD_PACKAGE, NEW_PACKAGE = "org.tigris.subversion.subclipse", "jp.updateit.subclipse"

# 対象ファイルのコメント形式。
BLOCK = {".java"}
HASH = {".properties", ".sh", ".py"}
# 取り込んだ第三者の成果物や生成物は対象外。
EXCLUDED_PREFIXES = (".mvn/", ".travis-archive/", "bundles/subclipse.doc/")

LICENSE_WORDS = re.compile(r"copyright|license|SPDX", re.I)
PROPRIETARY = re.compile("confidential and " + "proprietary", re.I)
YEARS = re.compile(r"Copyright \(c\) (\d{4})(?:-(\d{4}))?")
JAVA_CODE_LINE = re.compile(r"^\s*(package|import)\s.*$", re.M)
BLOCK_COMMENT = re.compile(r"\s*(/\*.*?\*/)", re.S)

NEW_LINES = [
    "Copyright (c) {years} {owner} All rights reserved.",
    "",
    "This program and the accompanying materials are made available under the",
    "terms of the Eclipse Public License v1.0 which accompanies this distribution,",
    "and is available at http://www.eclipse.org/legal/epl-v10.html",
]
MOD_LINES = [
    "Modifications Copyright (c) {years} {owner} All rights reserved.",
    "Licensed under the Eclipse Public License v1.0.",
]


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


def ext(path):
    return PurePosixPath(path).suffix


def wrap(lines, kind, years):
    lines = [l.format(years=years, owner=OWNER) for l in lines]
    if kind == "block":
        return "/**\n" + "".join((" * " + l).rstrip() + "\n" for l in lines) + " */"
    return "\n".join(("# " + l).rstrip() for l in lines)


def decode(raw):
    text = raw.decode("utf-8", errors="surrogateescape")
    return text.replace("\r\n", "\n"), ("\r\n" if "\r\n" in text else "\n")


def split_file(text, kind):
    """(接頭部, ヘッダーのコメント一覧, 本文) に分ける。接頭部は shebang など。"""
    if kind == "block":
        blocks, pos = [], 0
        while True:
            m = BLOCK_COMMENT.match(text, pos)
            if not m:
                break
            blocks.append(m.group(1))
            pos = m.end()
        return "", blocks, text[pos:].lstrip("\n")
    lines = text.split("\n")
    i = 0
    prefix = []
    while i < len(lines) and i < 2 and (lines[i].startswith("#!") or re.match(r"#.*coding[:=]", lines[i])):
        prefix.append(lines[i])
        i += 1
    blocks = []
    while True:
        j = i
        while j < len(lines) and lines[j] == "":
            j += 1
        k = j
        while k < len(lines) and lines[k].startswith("#"):
            k += 1
        if k == j:
            break
        blocks.append("\n".join(lines[j:k]))
        i = k
    rest = "\n".join(lines[i:]).lstrip("\n")
    return "\n".join(prefix), blocks, rest


def join_file(prefix, blocks, body, kind):
    sep = "\n" if kind == "block" else "\n\n"
    out = (prefix + "\n" if prefix else "") + sep.join(blocks) + "\n"
    if body:
        out += ("\n" if kind == "hash" else "") + body
    return out


def norm(s):
    return re.sub(r"\s+", " ", s).strip()


def body_key(body, path):
    """実コードの比較用。パッケージ名の一括変更と package/import 行の差は無視する。"""
    body = body.replace(OLD_PACKAGE, NEW_PACKAGE)
    body = body.replace(OLD_PACKAGE.replace(".", "/"), NEW_PACKAGE.replace(".", "/"))
    if ext(path) == ".java":
        body = JAVA_CODE_LINE.sub("", body)
    return norm(body)


def years_text(old, this_year):
    start = this_year
    if old:
        m = YEARS.search(old)
        if m:
            start = min(int(m.group(1)), this_year)
    return str(start) if start == this_year else f"{start}-{this_year}"


def is_license(block):
    return bool(LICENSE_WORDS.search(block))


def target_files():
    files = git("ls-files", "--cached", "--others", "--exclude-standard").split("\n")
    return sorted(f for f in set(files)
                  if f and ext(f) in BLOCK | HASH and not f.startswith(EXCLUDED_PREFIXES))


def rename_map(base):
    """現在のパス -> フォーク地点でのパス(名前変更を追う)。"""
    mapping = {}
    for line in git("-c", "diff.renameLimit=20000", "diff", "--name-status", "-M", base).splitlines():
        parts = line.split("\t")
        if parts[0][0] == "R":
            mapping[parts[2]] = parts[1]
    return mapping


def read_base(base, path):
    try:
        raw = subprocess.check_output(["git", "show", f"{base}:{path}"], stderr=subprocess.DEVNULL)
    except subprocess.CalledProcessError:
        return None
    return decode(raw)[0]


def desired(path, base, renames, this_year):
    """修正後の内容を返す。(None, None) は触らない、(None, 理由) は手動確認。"""
    kind = "block" if ext(path) in BLOCK else "hash"
    with open(path, "rb") as f:
        text, eol = decode(f.read())
    prefix, blocks, body = split_file(text, kind)
    headers = [b for b in blocks if is_license(b)]
    others = [b for b in blocks if not is_license(b)]
    old_path = path.replace(NEW_PACKAGE.replace(".", "/"), OLD_PACKAGE.replace(".", "/"))
    base_text = None
    for candidate in (renames.get(path), path, old_path):
        if candidate and base_text is None:
            base_text = read_base(base, candidate)

    foreign = [b for b in headers if "Copyright" in b and OWNER not in b
               and "udi-subclipse contributors" not in b]
    if base_text is None and not foreign:  # フォーク後の新規ファイル
        ours = [b for b in headers if OWNER in b]
        years = years_text(ours[0] if ours else "", this_year)
        new = join_file(prefix, [wrap(NEW_LINES, kind, years)] + others, body, kind)
    else:
        if base_text is None:  # 他者の著作権表示を持つ新規ファイル(他者の成果物の派生)
            base_set = {norm(b) for b in foreign}
        else:
            b_prefix, b_blocks, b_body = split_file(base_text, kind)
            if body_key(body, path) == body_key(b_body, path):
                return None, None  # 上流から実コードの変更なし: 触らない
            base_set = {norm(b) for b in b_blocks}
        ours = [b for b in headers if OWNER in b]
        years = years_text(ours[0] if ours else "", this_year)
        mod = wrap(MOD_LINES, kind, years)
        kept = [b for b in blocks if not (is_license(b) and norm(b) not in base_set)]
        last = max((i for i, b in enumerate(kept) if norm(b) in base_set and is_license(b)), default=-1)
        kept.insert(last + 1, mod)
        new = join_file(prefix, kept, body, kind)
    return new.replace("\n", eol), None


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    parser.add_argument("--apply", action="store_true", help="修正する(省略時は検査のみ)")
    parser.add_argument("--base", default=FORK_BASE, help="フォーク地点のコミット")
    parser.add_argument("--year", type=int, default=datetime.date.today().year)
    args = parser.parse_args()

    renames = rename_map(args.base)
    counts = {"ok": 0, "fixed": 0, "manual": 0}
    for path in target_files():
        new, problem = desired(path, args.base, renames, args.year)
        if problem:
            counts["manual"] += 1
            print(f"MANUAL {path}: {problem}")
            continue
        with open(path, "rb") as f:
            current = f.read().decode("utf-8", errors="surrogateescape")
        if new is None or new == current:
            counts["ok"] += 1
        else:
            counts["fixed"] += 1
            print(f"{'FIX' if args.apply else 'NEEDS-FIX'} {path}")
            if args.apply:
                with open(path, "wb") as f:
                    f.write(new.encode("utf-8", errors="surrogateescape"))
        if PROPRIETARY.search(new if new is not None else current):
            counts["manual"] += 1
            print(f"MANUAL {path}: 機密文言が残っています")
    print(f"ok={counts['ok']} to-fix={counts['fixed']} manual={counts['manual']}")
    return 1 if (counts["manual"] or (counts["fixed"] and not args.apply)) else 0


if __name__ == "__main__":
    sys.exit(main())
