#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
# SPDX-License-Identifier: EPL-1.0
"""Evidence gate for a stable Draft; no publishing or rerunning API calls."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

BASE_STEPS = ("Check the exact tested commit and candidate ZIP",
              "Record stable runtime evidence", "Upload stable runtime evidence")
MATRIX = (
    ("linux", "x86_64", "ubuntu-latest", "Linux x86_64", (
        "Exercise Linux Eclipse fresh installation and no fallback",
        "Run standalone Java regression tests against the installed candidate",
        "Check JDT build output confirmation in the real Team Commit dialog")),
    ("windows", "x86_64", "windows-2022", "Windows x86_64", (
        "Test fresh Windows Eclipse against the candidate",)),
    ("macos", "aarch64", "macos-15", "macOS Apple Silicon", (
        "Test fresh macOS Eclipse against the same candidate on both CPUs",
        "Set up Java 25 for the Eclipse 2026-12 Cocoa input regression",
        "Check first-open Team Commit keyboard input in Cocoa")),
    ("macos", "x86_64", "macos-15-intel", "macOS Intel", (
        "Test fresh macOS Eclipse against the same candidate on both CPUs",)),
)
UNACQUIRED = "The job was not acquired by Runner of type hosted even after multiple attempts"
PREFIX = "unified-release-runtime / runtime ("
PROOF_PREFIX = "stable-runtime-proof-"
HEX40 = re.compile(r"[a-f0-9]{40}")
HEX64 = re.compile(r"[a-f0-9]{64}")


class Hold(RuntimeError):
    """Missing, ambiguous or failed proof. Never a reason to waive a test."""


def require(condition, message):
    if not condition:
        raise Hold(message)


def positive(value):
    return type(value) is int and value > 0


def job_name(platform):
    os_name, arch, runner, _, _ = platform
    return f"{PREFIX}{os_name}, {arch}, {runner})"


def proof_name(platform, attempt):
    return f"{PROOF_PREFIX}{platform[0]}-{platform[1]}-attempt-{attempt}"


def archive_sha(path, source, expected_sha):
    require(HEX40.fullmatch(source) and HEX64.fullmatch(expected_sha), "Invalid source or candidate SHA")
    require((path / "source.sha").read_text(encoding="ascii").strip() == source,
            "Candidate source.sha differs")
    sidecar = (path / "candidate.sha256").read_text(encoding="ascii").strip()
    require(sidecar == f"{expected_sha}  candidate.zip", "Candidate checksum sidecar differs")
    with (path / "candidate.zip").open("rb") as reader:
        actual = hashlib.file_digest(reader, "sha256").hexdigest()
    require(actual == expected_sha, "Candidate ZIP checksum differs")
    return actual


def proof(platform, source, candidate_sha, archive_id, run_id, attempt):
    os_name, arch, runner, _, _ = platform
    return {"source": source, "candidate_sha256": candidate_sha,
            "archive_id": archive_id, "archive_run": run_id, "run_id": run_id,
            "attempt": attempt, "os": os_name, "arch": arch, "runner": runner}


class GitHub:
    """Read the full paginated Actions evidence using the workflow's read-only token."""
    def __init__(self, repo):
        self.repo = repo

    def get(self, path, binary=False):
        command = ["gh", "api", "--method", "GET", f"repos/{self.repo}/{path}"]
        if binary:
            command.append("--allow-escape-sequences")
        response = subprocess.run(command, capture_output=True, check=True).stdout
        return response if binary else json.loads(response)

    def collection(self, path, key):
        records = []
        total = None
        for page in range(1, 101):
            sep = "&" if "?" in path else "?"
            response = self.get(f"{path}{sep}per_page=100&page={page}")
            expected = response.get("total_count")
            require(type(expected) is int and expected >= 0 and (total is None or total == expected),
                    "Incomplete or changing collection")
            total = expected
            batch = response.get(key)
            require(isinstance(batch, list), f"Missing {key}")
            records.extend(batch)
            if len(records) == total:
                require(len({item.get("id") for item in records}) == total, f"Duplicate {key}")
                return records
            require(batch and len(records) < total, f"Incomplete {key}")
        raise Hold(f"Too many {key} pages")

    def annotations(self, check_id, count):
        require(type(count) is int and 0 <= count <= 10000, "Invalid annotation count")
        result = []
        for page in range(1, max(1, (count + 99) // 100) + 1):
            items = self.get(f"check-runs/{check_id}/annotations?per_page=100&page={page}")
            require(isinstance(items, list), "Missing check annotations")
            result.extend(items)
        require(len(result) == count, "Check annotation evidence incomplete")
        return result

    def read_proof(self, artifact):
        require(artifact.get("expired") is False and positive(artifact.get("id"))
                and positive(artifact.get("size_in_bytes")) and artifact["size_in_bytes"] <= 65536,
                "Runtime evidence artifact absent, expired or invalid")
        digest = artifact.get("digest")
        require(isinstance(digest, str) and re.fullmatch(r"sha256:[a-f0-9]{64}", digest),
                "Runtime evidence artifact digest absent")
        raw = self.get(f"actions/artifacts/{artifact['id']}/zip", binary=True)
        require(len(raw) <= 65536 and "sha256:" + hashlib.sha256(raw).hexdigest() == digest,
                "Runtime evidence artifact digest differs")
        with zipfile.ZipFile(io.BytesIO(raw)) as archive:
            require(archive.namelist() == ["runtime-proof.json"]
                    and archive.getinfo("runtime-proof.json").file_size <= 8192,
                    "Unexpected runtime evidence archive")
            return json.loads(archive.read("runtime-proof.json"))


def evaluate(api, run_id, attempt, event_sha, source, archive_id, candidate_sha):
    require(positive(run_id) and positive(attempt) and positive(archive_id)
            and HEX40.fullmatch(event_sha) and HEX40.fullmatch(source)
            and HEX64.fullmatch(candidate_sha), "Incomplete run/candidate identity")
    run = api.get(f"actions/runs/{run_id}")
    require(run.get("id") == run_id and run.get("head_sha") == event_sha
            and run.get("run_attempt") == attempt and run.get("event") in ("push", "workflow_dispatch"),
            "Workflow run identity differs")
    jobs = api.collection(f"actions/runs/{run_id}/jobs?filter=latest", "jobs")
    runtime_jobs = [job for job in jobs if str(job.get("name", "")).startswith(PREFIX)]
    expected_names = {job_name(platform) for platform in MATRIX}
    require(len(runtime_jobs) == len(MATRIX)
            and {job["name"] for job in runtime_jobs} == expected_names,
            "Missing, duplicate or unexpected runtime matrix jobs")
    artifacts = api.collection(f"actions/runs/{run_id}/artifacts", "artifacts")
    candidate = [a for a in artifacts if a.get("id") == archive_id]
    require(len(candidate) == 1 and candidate[0].get("name") == "unified-javaHL-preview"
            and candidate[0].get("expired") is False, "Unified candidate not available in this run")
    results = []
    for platform in MATRIX:
        os_name, arch, runner, title, steps = platform
        job = next(item for item in runtime_jobs if item["name"] == job_name(platform))
        job_id = job.get("id")
        try:
            job_attempt = job.get("run_attempt")
            require(positive(job_id) and job.get("run_id") == run_id
                    and job.get("head_sha") == event_sha and positive(job_attempt)
                    and job_attempt <= attempt and job.get("labels") == [runner]
                    and job.get("status") == "completed", "Invalid or incomplete runtime job")
            require(job.get("check_run_url") ==
                    f"https://api.github.com/repos/{api.repo}/check-runs/{job_id}",
                    "Missing or inconsistent check run")
            check = api.get(f"check-runs/{job_id}")
            require(check.get("id") == job_id and check.get("name") == job["name"]
                    and check.get("head_sha") == event_sha and check.get("status") == "completed"
                    and check.get("conclusion") == job.get("conclusion")
                    and check.get("app", {}).get("slug") == "github-actions"
                    and check.get("app", {}).get("owner", {}).get("login") == "github",
                    "Check run does not establish GitHub Actions job identity")
            annotations = api.annotations(job_id, check.get("output", {}).get("annotations_count"))
            require(all(item.get("annotation_level") in ("notice", "warning", "failure")
                        and isinstance(item.get("message"), str) for item in annotations),
                    "Malformed check annotations")
            failures = [item for item in annotations if item["annotation_level"] == "failure"]
            evidence = [a for a in artifacts if a.get("name") == proof_name(platform, job_attempt)]
            actual_steps = job.get("steps")
            require(isinstance(actual_steps, list), "Missing job step evidence")
            if job.get("conclusion") == "success":
                require(positive(job.get("runner_id")) and job.get("runner_name"),
                        "Successful job lacks an assigned runner")
                require(not failures and all(s.get("status") == "completed"
                            and s.get("conclusion") in ("success", "skipped") for s in actual_steps),
                        "Successful job contains a failed or cancelled step/annotation")
                for name in BASE_STEPS + steps:
                    matched = [s for s in actual_steps if s.get("name") == name]
                    require(len(matched) == 1 and matched[0].get("conclusion") == "success",
                            f"Required successful step absent: {name}")
                require(len(evidence) == 1, "Missing or ambiguous runtime archive evidence")
                require(api.read_proof(evidence[0]) ==
                        proof(platform, source, candidate_sha, archive_id, run_id, job_attempt),
                        "Runtime result does not identify this exact candidate")
                results.append((title, "PASS", job_id, job_attempt))
            else:
                require(job.get("conclusion") in ("cancelled", "failure")
                        and "runner_id" in job
                        and (job["runner_id"] is None or type(job["runner_id"]) is int and job["runner_id"] == 0)
                        and "runner_name" in job and job["runner_name"] in (None, "")
                        and actual_steps == [] and not evidence,
                        "Runtime did not succeed and does not have zero-step/no-runner evidence")
                # A capacity NOTICE by itself is not enough. The actual failed check must
                # attest the hosted runner was never acquired, with no unrelated error.
                require(bool(failures) and all(item.get("path") == ".github"
                            and item["message"].strip().rstrip(".") == UNACQUIRED
                            for item in failures), "No exclusive hosted-runner acquisition failure evidence")
                results.append((title, "SKIP（ホストランナー未割当・未実施）", job_id, job_attempt))
        except (Hold, KeyError, TypeError, ValueError, AttributeError, OSError, zipfile.BadZipFile,
                subprocess.SubprocessError) as error:
            raise Hold(f"{title}: {error}") from error
    return results


def report(repo, run_id, source, candidate_sha, results):
    lines = ["## Stable 実行テストの検証結果（公開前の人間確認用）", "",
             f"- コミット: `{source}`",
             f"- 統合 p2 ZIP SHA-256: `{candidate_sha}`", "",
             "| OS / CPU | 結果 | GitHub Actions |", "|---|---|---|"]
    for title, status, job_id, attempt in results:
        lines.append(f"| {title} | {status} | [試行 {attempt}](https://github.com/{repo}/actions/runs/{run_id}/jobs/{job_id}) |")
    lines += ["", "SKIP はテスト合格ではありません。GitHub がホストランナーを割り当てられず、"
              "テストが一度も始まらなかったことを確認した環境です。"
              "これらの環境は未検証として扱い、担当者が下書きと残る検証状況を確認してから手動で公開します。"]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("write-proof", "assess"))
    parser.add_argument("--source", required=True)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--archive-id", required=True, type=int)
    parser.add_argument("--archive-run", required=True, type=int)
    parser.add_argument("--candidate", required=True, type=Path)
    parser.add_argument("--os", choices=("linux", "windows", "macos"))
    parser.add_argument("--arch", choices=("x86_64", "aarch64"))
    args = parser.parse_args()
    try:
        run_id = int(os.environ["GITHUB_RUN_ID"])
        attempt = int(os.environ["GITHUB_RUN_ATTEMPT"])
        require(args.archive_run == run_id, "Stable runtime archive is not from this run")
        require(subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() == args.source,
                "Checked-out source differs")
        sha = archive_sha(args.candidate, args.source, args.sha256)
        if args.mode == "write-proof":
            values = [p for p in MATRIX if p[:2] == (args.os, args.arch)]
            require(len(values) == 1, "Invalid proof platform")
            out = Path("verified-runtime")
            out.mkdir()
            (out / "runtime-proof.json").write_text(json.dumps(proof(
                values[0], args.source, sha, args.archive_id, run_id, attempt)), encoding="utf-8")
        else:
            repo = os.environ["GITHUB_REPOSITORY"]
            api = GitHub(repo)
            rows = evaluate(api, run_id, attempt, os.environ["GITHUB_SHA"], args.source, args.archive_id, sha)
            summary = report(repo, run_id, args.source, sha, rows)
            print(summary)
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
                print(summary, file=out)
            # The report is built only from validated fixed platform names, SHAs, and numeric IDs.
            with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
                print("approved=true", file=out)
                print("report<<STABLE_RUNTIME_EVIDENCE_END", summary,
                      "STABLE_RUNTIME_EVIDENCE_END", sep="\n", file=out)
    except (Hold, KeyError, TypeError, ValueError, AttributeError, OSError, zipfile.BadZipFile,
            subprocess.SubprocessError) as error:
        print("HOLD: stable runtime evidence: " + str(error), file=sys.stderr)
        if "GITHUB_STEP_SUMMARY" in os.environ:
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
                print("Stable Draft 保留: 未検証の証跡、不整合、または実行失敗があるため公開候補には進みません。", file=out)
        sys.exit(1)


if __name__ == "__main__":
    main()
