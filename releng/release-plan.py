"""Classify a release or tagless rehearsal; only dev5 waives the native test matrix."""
import re
import sys

VERSION = r"v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
PREVIEW = r"[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*"


def plan(tag):
    if not re.fullmatch(rf"{VERSION}(?:-{PREVIEW})?", tag):
        raise ValueError(f"invalid release tag: {tag}")
    preview = "-" in tag
    return {
        "prerelease": preview,
        "native-previews": preview,
        "native-test-waived": tag == "v5.0.0-dev5",
    }


if __name__ == "__main__":
    if sys.argv[1:] == ["--test"]:
        for tag, expected in [
            ("v5.0.0", (False, False, False)),
            ("v5.0.0-dev5", (True, True, True)),
            ("v5.0.0-dev6", (True, True, False)),
            ("v5.0.0-dev50", (True, True, False)),
            ("v5.1.0-dev5", (True, True, False)),
            ("v5.0.0-RC.1", (True, True, False)),
        ]:
            assert tuple(plan(tag).values()) == expected
        try:
            plan("main")
        except ValueError:
            pass
        else:
            raise AssertionError("branch name accepted as a release tag")
        print("PASS release policy: exact dev5 exception, subsequent preview tests, stable restrictions")
    else:
        for key, value in plan(sys.argv[1]).items():
            print(f"{key}={str(value).lower()}")
