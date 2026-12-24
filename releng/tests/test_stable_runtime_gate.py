#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
# SPDX-License-Identifier: EPL-1.0
"""Fail-closed regression fixtures for the Stable release runtime evidence gate."""
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

SPEC = importlib.util.spec_from_file_location("stable_gate",
                                             Path(__file__).resolve().parents[1] / "stable-runtime-gate.py")
gate = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(gate)
RUN = 51542441063
ATTEMPT = 2
SOURCE = "bdbcb855f545e5040eb3b1c57081b50812665218"
SHA = "11061137269a62475a2493069c9d6a41ac85d1c44ebe45e268e2a25ae665fbeb"
ARCHIVE = 17750795013
REPO = "updateit-co-jp/editroom-subclipse"


class FakeGitHub:
    repo = REPO

    def __init__(self):
        self.run = {"id": RUN, "head_sha": SOURCE, "run_attempt": ATTEMPT, "event": "push"}
        self.jobs = []
        self.checks = {}
        self.notes = {}
        self.artifacts = [{"id": ARCHIVE, "name": "unified-javaHL-preview", "expired": False}]
        self.proofs = {}
        for i, platform in enumerate(gate.MATRIX):
            jid = 101 + i
            job = {"id": jid, "run_id": RUN, "run_attempt": 1, "name": gate.job_name(platform),
                   "labels": [platform[2]], "status": "completed", "conclusion": "success",
                   "runner_id": 1000 + i, "runner_name": "GitHub Actions runner", "head_sha": SOURCE,
                   "check_run_url": f"https://api.github.com/repos/{REPO}/check-runs/{jid}",
                   "steps": [{"name": n, "status": "completed", "conclusion": "success"}
                             for n in gate.BASE_STEPS + platform[4]]}
            self.jobs.append(job)
            self.checks[jid] = {"id": jid, "name": job["name"], "head_sha": SOURCE,
                                "status": "completed", "conclusion": "success",
                                "app": {"slug": "github-actions", "owner": {"login": "github"}},
                                "output": {"annotations_count": 0}}
            self.notes[jid] = []
            aid = 201 + i
            self.artifacts.append({"id": aid, "name": gate.proof_name(platform, 1), "expired": False})
            self.proofs[aid] = gate.proof(platform, SOURCE, SHA, ARCHIVE, RUN, 1)

    def get(self, path):
        if path == f"actions/runs/{RUN}":
            return self.run
        return self.checks[int(path.rsplit("/", 1)[1])]

    def collection(self, path, key):
        return self.jobs if key == "jobs" else self.artifacts

    def annotations(self, jid, count):
        rows = self.notes[jid]
        if len(rows) != count:
            raise gate.Hold("annotation evidence incomplete")
        return rows

    def read_proof(self, artifact):
        if artifact.get("expired") is not False:
            raise gate.Hold("expired artifact")
        return self.proofs[artifact["id"]]

    def unacquired(self, index, conclusion="cancelled", runner_id=0):
        job = self.jobs[index]
        jid = job["id"]
        job.update(conclusion=conclusion, runner_id=runner_id, runner_name="", steps=[])
        self.checks[jid]["conclusion"] = conclusion
        self.notes[jid] = [{"annotation_level": "failure", "path": ".github", "message": gate.UNACQUIRED}]
        self.checks[jid]["output"]["annotations_count"] = len(self.notes[jid])
        self.artifacts = [a for a in self.artifacts if a["id"] != index + 201]

    def verify(self):
        return gate.evaluate(self, RUN, ATTEMPT, SOURCE, SOURCE, ARCHIVE, SHA)


class GateTests(unittest.TestCase):
    def test_all_pass_and_previous_attempt_proofs_preserved(self):
        self.assertEqual([r[1] for r in FakeGitHub().verify()], ["PASS"] * 4)

    def test_unassigned_every_platform_including_linux_and_windows(self):
        for index in range(4):
            for conclusion in ("cancelled", "failure"):
                with self.subTest(index=index, conclusion=conclusion):
                    api = FakeGitHub()
                    api.unacquired(index, conclusion, None if index % 2 else 0)
                    statuses = [r[1] for r in api.verify()]
                    self.assertTrue(statuses[index].startswith("SKIP"))
                    self.assertEqual(statuses.count("PASS"), 3)

    def test_observed_mac_capacity_or_all_unavailable(self):
        for indexes in ((2, 3), (0, 1, 2, 3)):
            api = FakeGitHub()
            for i in indexes:
                api.unacquired(i)
            arm = api.jobs[2]["id"]
            api.notes[arm].append({"annotation_level": "notice", "path": ".github",
                "message": "Due to capacity constraints, jobs targeting macOS arm64 runners may experience longer queue times."})
            api.checks[arm]["output"]["annotations_count"] = 2
            rows = api.verify()
            self.assertEqual(sum(r[1].startswith("SKIP") for r in rows), len(indexes))
            report = gate.report(REPO, RUN, SOURCE, SHA, rows)
            self.assertIn("SKIP はテスト合格ではありません", report)
            self.assertIn(SHA, report)
            self.assertIn("未実施", report)

    def test_hard_fail_even_with_unassigned_text(self):
        changes = [
            lambda a: a.jobs[1].update(runner_id=91),
            lambda a: a.jobs[1].update(runner_name="acquired"),
            lambda a: a.jobs[1].update(steps=[{"name": "Set up job", "status": "completed", "conclusion": "cancelled"}]),
            lambda a: a.jobs[1].update(status="queued"),
            lambda a: a.jobs[1].update(conclusion="skipped"),
            lambda a: a.jobs[1].pop("runner_id"),
            lambda a: a.jobs[1].pop("steps"),
            lambda a: a.notes[102][0].update(message="Capacity constraints may cause delays"),
            lambda a: a.notes[102][0].update(annotation_level="notice"),
            lambda a: a.notes[102][0].update(path="source.java"),
            lambda a: a.notes[102].clear(),
            lambda a: a.checks[102].update(app={"slug": "other", "owner": {"login": "other"}}),
            lambda a: a.checks[102].update(conclusion="failure"),
            lambda a: a.artifacts.append({"id": 202, "name": gate.proof_name(gate.MATRIX[1], 1), "expired": False}),
        ]
        for i, change in enumerate(changes):
            with self.subTest(case=i):
                api = FakeGitHub()
                api.unacquired(1)
                change(api)
                with self.assertRaises(gate.Hold):
                    api.verify()

    def test_unrelated_failure_annotation_not_waived(self):
        api = FakeGitHub()
        api.unacquired(3)
        api.notes[104].append({"annotation_level": "failure", "path": ".github", "message": "Checkout failed"})
        api.checks[104]["output"]["annotations_count"] = 2
        with self.assertRaises(gate.Hold):
            api.verify()

    def test_real_failure_or_started_then_cancelled_always_holds(self):
        for status in ("failure", "cancelled", "timed_out", "skipped"):
            api = FakeGitHub()
            api.jobs[0]["conclusion"] = status
            api.checks[101]["conclusion"] = status
            with self.assertRaises(gate.Hold):
                api.verify()

    def test_proof_missing_or_not_same_candidate_never_passes(self):
        variants = [
            lambda a: a.artifacts.pop(1),
            lambda a: a.artifacts[1].update(expired=True),
            lambda a: a.artifacts[1].update(name=gate.proof_name(gate.MATRIX[0], 2)),
            lambda a: a.proofs[201].update(source="f" * 40),
            lambda a: a.proofs[201].update(candidate_sha256="f" * 64),
            lambda a: a.proofs[201].update(archive_id=ARCHIVE + 1),
            lambda a: a.proofs[201].update(archive_run=RUN + 1),
            lambda a: a.proofs[201].update(attempt=2),
            lambda a: a.proofs[201].update(arch="aarch64"),
            lambda a: a.jobs[0]["steps"].pop(),
            lambda a: a.jobs[0]["steps"][0].update(conclusion="failure"),
            lambda a: a.jobs[0]["steps"][1].update(conclusion="skipped"),
            lambda a: a.artifacts[0].update(expired=True),
        ]
        for i, variant in enumerate(variants):
            with self.subTest(case=i):
                api = FakeGitHub()
                variant(api)
                with self.assertRaises(gate.Hold):
                    api.verify()

    def test_exact_matrix_and_run(self):
        for change in (
            lambda a: a.jobs.pop(),
            lambda a: a.jobs.append(dict(a.jobs[0])),
            lambda a: a.jobs[0].update(labels=["self-hosted"]),
            lambda a: a.jobs[0].update(run_id=RUN + 1),
            lambda a: a.jobs[0].update(head_sha="e" * 40),
            lambda a: a.jobs[0].update(run_attempt=ATTEMPT + 1),
            lambda a: a.run.update(run_attempt=ATTEMPT + 1),
        ):
            api = FakeGitHub()
            change(api)
            with self.assertRaises(gate.Hold):
                api.verify()

    def test_partial_rerun_success_evidence_must_match_attempt(self):
        api = FakeGitHub()
        api.jobs[2]["run_attempt"] = 2
        with self.assertRaises(gate.Hold):
            api.verify()
        api.proofs[203] = gate.proof(gate.MATRIX[2], SOURCE, SHA, ARCHIVE, RUN, 2)
        api.artifacts[3]["name"] = gate.proof_name(gate.MATRIX[2], 2)
        self.assertEqual([x[1] for x in api.verify()], ["PASS"] * 4)

    def test_archive_checksum_and_source(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            data = b"dummy unified p2 zip"
            digest = hashlib.sha256(data).hexdigest()
            (root / "source.sha").write_text(SOURCE + "\n")
            (root / "candidate.sha256").write_text(f"{digest}  candidate.zip\n")
            (root / "candidate.zip").write_bytes(data)
            self.assertEqual(gate.archive_sha(root, SOURCE, digest), digest)
            (root / "candidate.zip").write_bytes(b"different")
            with self.assertRaises(gate.Hold):
                gate.archive_sha(root, SOURCE, digest)
            (root / "candidate.zip").write_bytes(data)
            (root / "source.sha").write_text("f" * 40)
            with self.assertRaises(gate.Hold):
                gate.archive_sha(root, SOURCE, digest)

    def test_paginated_evidence_must_be_complete(self):
        class Pages(gate.GitHub):
            def get(self, path, binary=False):
                page = int(path.rsplit("=", 1)[1])
                if path.startswith("check-runs"):
                    return [{"message": "proof"}] if page == 1 else []
                return {"total_count": 2, "jobs": [{"id": page}]}
        api = Pages(REPO)
        self.assertEqual(api.collection("actions/runs/1/jobs?filter=latest", "jobs"),
                         [{"id": 1}, {"id": 2}])
        with self.assertRaises(gate.Hold):
            api.annotations(1, 2)

    def test_proof_zip_digest_no_extra_entries(self):
        result = gate.proof(gate.MATRIX[0], SOURCE, SHA, ARCHIVE, RUN, 1)

        class Download(gate.GitHub):
            def get(self, path, binary=False):
                return self.data

        api = Download(REPO)
        for name in ("runtime-proof.json", "../runtime-proof.json"):
            buffer = io.BytesIO()
            with zipfile.ZipFile(buffer, "w") as archive:
                archive.writestr(name, json.dumps(result))
            api.data = buffer.getvalue()
            artifact = {"id": 1, "expired": False, "size_in_bytes": len(api.data),
                        "digest": "sha256:" + hashlib.sha256(api.data).hexdigest()}
            if name == "runtime-proof.json":
                self.assertEqual(api.read_proof(artifact), result)
                artifact["digest"] = "sha256:" + "a" * 64
            with self.assertRaises(gate.Hold):
                api.read_proof(artifact)


if __name__ == "__main__":
    unittest.main()
