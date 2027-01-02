# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import json
import os
import re
import subprocess

SERIES = (0, 1)
APP_FILES = {"build.gradle.kts", "settings.gradle.kts", "gradle.properties"}
APP_DIRS = ("app/", "gradle/")
TAG = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")
SHA = re.compile(r"\[([0-9a-f]{7,64})\]")


def code_of(major, minor, patch):
    return major * 10000 + minor * 100 + patch


def is_app(path):
    if path == "app/src/main/assets/CREDITS.md":
        return True
    if path.lower().endswith((".md", ".yml", ".yaml")):
        return False
    return path in APP_FILES or path.startswith(APP_DIRS)


def published(releases):
    max_patch, max_code, latest_sha = -1, -1, ""
    for release in releases:
        tag = TAG.match(release.get("tagName", ""))
        if release.get("isDraft") or not tag:
            continue
        major, minor, patch = (int(x) for x in tag.groups())
        max_code = max(max_code, code_of(major, minor, patch))
        if (major, minor) == SERIES and patch >= max_patch:
            max_patch = patch
            sha = SHA.search(release.get("name", "") or "")
            latest_sha = sha.group(1) if sha else ""
    return max_patch, max_code, latest_sha


def changes_since(sha):
    exists = subprocess.run(["git", "cat-file", "-e", f"{sha}^{{commit}}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if exists.returncode != 0:
        return None
    diff = subprocess.run(["git", "diff", "--name-only", "--no-renames", "-z", sha, "HEAD"], capture_output=True, text=True)
    return [x for x in diff.stdout.split("\0") if x] if diff.returncode == 0 else None


def write(variable, text):
    with open(os.environ[variable], "a", encoding="utf-8") as out:
        out.write(text)


def test_number(releases, base):
    draft = re.compile(r"^v?" + re.escape(base) + r"-test(?:\.(\d+))?(?:\.\d+)?$")
    found = [draft.match(release.get("tagName", "")) for release in releases]
    return max([int(tag.group(1) or 1) for tag in found if tag], default=0) + 1


def main():
    listed = subprocess.check_output(["gh", "release", "list", "--limit", "1000", "--json", "tagName,name,isDraft"], text=True)
    releases = json.loads(listed)
    max_patch, max_code, latest_sha = published(releases)
    changed = changes_since(latest_sha) if max_patch >= 0 and latest_sha else None

    if changed is not None and not any(is_app(x) for x in changed):
        latest = f"{SERIES[0]}.{SERIES[1]}.{max_patch}"
        text = f"## Build: skipped\n\nSkipped: no app changes since the last release (v{latest}, `{latest_sha[:12]}`)."
        if changed:
            text += "\n\nChanged non-app files:\n\n" + "\n".join(f"- `{x}`" for x in changed)
        write("GITHUB_STEP_SUMMARY", text + "\n")
        write("GITHUB_OUTPUT", "skip=true\n")
        print(f"Skipped: no app changes since v{latest}.")
        return

    patch = max_patch + 1
    if patch > 99:
        raise SystemExit("Patch number is above 99. Raise SERIES.")
    version_code = code_of(*SERIES, patch)
    if version_code < max_code:
        raise SystemExit(f"versionCode {version_code} is below a published release ({max_code}). Raise SERIES.")

    version_name = f"{SERIES[0]}.{SERIES[1]}.{patch}"
    if os.environ.get("RELEASE_MODE", "draft") == "draft":
        version_name += f"-test.{test_number(releases, version_name)}"
    write("GITHUB_OUTPUT", f"version_name={version_name}\nversion_code={version_code}\nskip=false\n")
    print(f"Resolved version: {version_name} (code {version_code})")


if __name__ == "__main__":
    main()
