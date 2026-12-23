#!/usr/bin/env python3
# SPDX-License-Identifier: EPL-1.0
# Copyright (c) 2026 udi-subclipse contributors.
"""Reject new Java packages outside the EDITROOM namespace."""
import argparse
from pathlib import Path
import re
import subprocess

PACKAGE_ROOT = "jp.updateit.editroom.subclipse"
SUFFIXES = (".java", ".java.in")
PATHS = tuple("*" + suffix for suffix in SUFFIXES)
# Ignore comments and literals, including Java text blocks used by test fixtures.
NON_CODE = re.compile(r'/\*.*?\*/|//[^\r\n]*|"""(?:\\.|(?!""")[\s\S])*"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', re.S)
IDENTIFIER = r"[A-Za-z_$][\w$]*"
PACKAGE = re.compile(r"\bpackage\s+(" + IDENTIFIER + r"(?:\s*\.\s*" + IDENTIFIER + r")*)\s*;", re.M)


def git(root, *args, data=None):
    return subprocess.check_output(["git", "-C", str(root), *args], input=data)


def java_path(path):
    return (path.endswith(SUFFIXES)
            and Path(path).name not in ("module-info.java", "module-info.java.in"))


def package_of(data):
    clean = NON_CODE.sub(" ", data.decode("utf-8-sig"))
    match = PACKAGE.search(clean)
    return re.sub(r"\s+", "", match[1]) if match else None


def baseline_packages(root, base):
    # Read only Java source blobs, and keep Git object names (not filenames) in
    # the batch protocol so that paths containing whitespace are safe.
    paths = {}
    for entry in git(root, "ls-tree", "-r", "-z", base).split(b"\0"):
        if not entry:
            continue
        fields, name = entry.split(b"\t", 1)
        path = name.decode("utf-8", "surrogateescape")
        mode, kind, oid = fields.split()
        if mode in (b"100644", b"100755") and kind == b"blob" and java_path(path):
            paths[path] = oid
    oids = list(dict.fromkeys(paths.values()))
    batch = git(root, "cat-file", "--batch", data=b"".join(oid + b"\n" for oid in oids))
    offset = 0
    packages = {}
    for oid in oids:
        sep = batch.index(b"\n", offset)
        actual, kind, size = batch[offset:sep].split()
        if actual != oid or kind != b"blob":
            raise ValueError("Unexpected Git object while reading the Java namespace baseline")
        start = sep + 1
        end = start + int(size)
        packages[oid] = package_of(batch[start:end])
        offset = end + 1
    return {path: packages[oid] for path, oid in paths.items()}


def violations(root, base):
    base = git(root, "rev-parse", "--verify", "--end-of-options", base + "^{commit}").decode().strip()
    base = git(root, "merge-base", base, "HEAD").decode().strip()
    changed = [name.decode("utf-8", "surrogateescape") for name in
               git(root, "diff", "--name-only", "-z", "--diff-filter=ACMRT", base, "--", *PATHS).split(b"\0")
               if name]
    changed = [path for path in changed if java_path(path)]
    if not changed:
        return [], 0
    paths = baseline_packages(root, base)
    packages = {name for name in paths.values() if name}
    errors = []
    for path in changed:
        file = root / path
        if file.is_symlink():
            errors.append(f"{path}: a Java source must be a regular file")
            continue
        package = package_of(file.read_bytes())
        if package:
            if package == PACKAGE_ROOT or package.startswith(PACKAGE_ROOT + ".") or package in packages:
                continue
        elif path in paths and paths[path] is None:
            # Existing unnamed files may be maintained; do not add new ones.
            continue
        errors.append(f"{path}: {package or '(unnamed)'} must use {PACKAGE_ROOT}.* for a new package")
    return errors, len(changed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, help="PR base branch or commit")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    try:
        errors, count = violations(root, args.base)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Could not inspect Java packages: {exc}\n")
    if errors:
        parser.exit(1, "\n".join(errors) + "\n")
    print(f"Java package naming passed ({count} changed Java source files)")


if __name__ == "__main__":
    main()
