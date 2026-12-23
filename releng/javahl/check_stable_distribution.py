# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Require reviewed approval for the exact pinned Win/Mac inputs before a Stable Draft."""
from argparse import ArgumentParser
from pathlib import Path
import re

from prepare_windows_release import check_release_approval, input_pin, is_approval_record, properties

MAC_PLATFORMS = ("macos-aarch64", "macos-x86_64")


def check(directory):
    windows, _, _ = input_pin(directory)
    check_release_approval(directory, windows)
    pins = properties(directory / "javahl-release.properties")
    approval = properties(directory / "macos-distribution.properties")
    if not is_approval_record(approval.get("approval.record", "")):
        raise ValueError("macOS redistribution has no reviewed approval record")
    for platform in MAC_PLATFORMS:
        key = f"sha256.{platform}"
        expected = pins.get(key, "")
        if not re.fullmatch(r"[0-9a-f]{64}", expected) or approval.get(f"approved.{key}") != expected:
            raise ValueError(f"{platform} redistribution has no approval for this exact pinned ZIP")


if __name__ == "__main__":
    cli = ArgumentParser(description=__doc__)
    cli.parse_args()
    try:
        check(Path(__file__).resolve().parent)
    except (OSError, ValueError, KeyError) as error:
        cli.exit(1, f"Stable JavaHL distribution: {error}\n")
    print("Stable JavaHL: checked exact Windows and both macOS approval pins")
