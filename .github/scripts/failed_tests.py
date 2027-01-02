# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import os
import pathlib
import sys
import xml.etree.ElementTree as ElementTree

RESULTS = pathlib.Path("app/build/test-results/testDebugUnitTest")


def failed():
    for path in sorted(RESULTS.glob("*.xml")):
        for case in ElementTree.parse(path).getroot().iter("testcase"):
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is not None:
                reason = (problem.get("message") or problem.text or "").strip().splitlines()
                yield f"{case.get('classname').rsplit('.', 1)[-1]}.{case.get('name')}", reason[0][:200] if reason else ""


def main():
    found = list(failed())
    if not found:
        return 1
    lines = [f"{name}: {reason}" for name, reason in found]
    for line in lines:
        print(f"::{sys.argv[1]}::Failed test {line}")
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
        summary.write("## Failed tests\n\n" + "\n".join(f"- `{line}`" for line in lines) + "\n\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
