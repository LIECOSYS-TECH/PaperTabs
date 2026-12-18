import argparse
import datetime
import re
import subprocess
import sys

GROUPS = [
    ("feat", "Features"),
    ("fix", "Fixes"),
    ("security", "Security"),
    ("sec", "Security"),
    ("perf", "Performance"),
    ("refactor", "Refactoring"),
    ("docs", "Documentation"),
]
SUBJECT = re.compile(r"^(?P<type>[a-zA-Z]+)(?:\((?P<scope>[^)]+)\))?(?P<bang>!)?: (?P<desc>.+)$")
RELEASE_TAG = re.compile(r"^v\d+\.\d+\.\d+$")
HEADER = (
    "# Changelog\n\n"
    "All notable changes to **PaperTabs** are generated automatically from "
    "[Conventional Commits](https://www.conventionalcommits.org/) when a release is published.\n"
)
NO_CHANGES = "No user-facing changes."


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def previous_tag():
    result = subprocess.run(
        ["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*"],
        capture_output=True,
        text=True,
    )
    return result.stdout.strip() if result.returncode == 0 else ""


def release_tags():
    tags = git("tag", "--list", "v[0-9]*", "--sort=v:refname").split()
    return [tag for tag in tags if RELEASE_TAG.match(tag)]


def tag_date(tag):
    return git("log", "-1", "--format=%as", tag).strip()


def commits_between(start, end):
    revision = f"{start}..{end}" if start else end
    raw = git("log", revision, "--no-merges", "--format=%s%x1f%b%x1e")
    for record in raw.split("\x1e"):
        record = record.strip("\n")
        if not record:
            continue
        subject, _, body = record.partition("\x1f")
        yield subject.strip(), body


def build_sections(start, end="HEAD"):
    buckets = {label: [] for _, label in GROUPS}
    for subject, body in commits_between(start, end):
        match = SUBJECT.match(subject)
        if not match:
            continue
        kind = match.group("type").lower()
        label = next((lbl for key, lbl in GROUPS if key == kind), None)
        if label is None:
            continue
        description = match.group("desc").strip()
        description = description[0].upper() + description[1:]
        scope = match.group("scope")
        breaking = bool(match.group("bang")) or "BREAKING CHANGE" in body
        line = "- " + (f"**{scope}:** " if scope else "") + description + (" **(BREAKING)**" if breaking else "")
        if line not in buckets[label]:
            buckets[label].append(line)
    parts = []
    for label in dict.fromkeys(lbl for _, lbl in GROUPS):
        if buckets[label]:
            parts.append(f"### {label}\n" + "\n".join(buckets[label]) + "\n")
    return "\n".join(parts).strip()


def rebuild_changelog(path, version, today):
    tags = release_tags()
    entries = []
    previous = ""
    for tag in tags:
        entries.append((tag[1:], tag_date(tag), build_sections(previous, tag) or NO_CHANGES))
        previous = tag
    if f"v{version}" not in tags:
        entries.append((version, today, build_sections(previous, "HEAD") or NO_CHANGES))
    entries.reverse()
    body = "\n".join(f"## [{ver}] - {date}\n\n{notes}\n" for ver, date, notes in entries)
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(HEADER + ("\n" + body if body else ""))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", required=True, help="version without the leading v")
    parser.add_argument("--notes", required=True, help="file to write the release notes to")
    parser.add_argument("--changelog", help="CHANGELOG.md to rebuild from git tags")
    args = parser.parse_args()

    notes = build_sections(previous_tag())
    with open(args.notes, "w", encoding="utf-8") as handle:
        handle.write(notes + "\n" if notes else "")

    if args.changelog:
        rebuild_changelog(args.changelog, args.version, datetime.date.today().isoformat())
    return 0


if __name__ == "__main__":
    sys.exit(main())
