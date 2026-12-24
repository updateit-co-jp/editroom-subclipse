#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
# SPDX-License-Identifier: EPL-1.0

set -euo pipefail
cd "$(dirname -- "$0")/../.."
classes=$(mktemp -d)
trap 'rm -rf -- "$classes"' EXIT

javac --release 21 -encoding UTF-8 -d "$classes" \
  bundles/subclipse.ui/src/jp/updateit/subclipse/ui/wizards/generatediff/PatchClipboardText.java \
  releng/javahl/PatchClipboardTextSmoke.java \
  bundles/subclipse.graph/src/jp/updateit/subclipse/graph/dialogs/GraphImageName.java \
  releng/tests/GraphImageNameTest.java
java -cp "$classes" jp.updateit.subclipse.ui.wizards.generatediff.PatchClipboardTextSmoke
java -cp "$classes" jp.updateit.subclipse.graph.dialogs.GraphImageNameTest

python3 -B releng/tests/test_unified_visibility.py
python3 -B releng/tests/test_svnkit_free_site.py
python3 -B releng/release-plan.py --test
python3 -B releng/tests/test_stable_runtime_gate.py
