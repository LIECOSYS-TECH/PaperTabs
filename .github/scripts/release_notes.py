# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import argparse
import datetime
import pathlib
import re
import subprocess
import sys

LABELS = ("New", "Changed", "Fixed", "Security", "Removed")
FALLBACK = {"feat": "New", "fix": "Fixed", "perf": "Changed", "security": "Security", "sec": "Security", "revert": "Changed"}
SUBJECT = re.compile(r"^(?P<type>[a-zA-Z]+)(?:\([^)]+\))?(?P<bang>!)?: (?P<desc>.+)$")
LINE = re.compile(r"^(?:[-*] )?(?P<label>" + "|".join(LABELS) + r"): (?P<text>.+)$")
RELEASE_TAG = re.compile(r"^v\d+\.\d+\.\d+$")
OVERRIDES = pathlib.Path(".github/release-notes")
CORRECTIONS = OVERRIDES / "corrections.txt"
HEADER = (
    "# Changelog\n\n"
    "What changed in each release of **PaperTabs**. This file is generated when a release is published, "
    "so edits made here are lost.\n"
)
NO_CHANGES = "Nothing you would notice. Only changes behind the scenes."


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def release_tags():
    tags = git("tag", "--list", "v[0-9]*", "--sort=v:refname").split()
    return [tag for tag in tags if RELEASE_TAG.match(tag)]


def tag_date(tag):
    return git("log", "-1", "--format=%as", tag).strip()


def commits_between(start, end):
    revision = f"{start}..{end}" if start else end
    raw = git("log", revision, "--reverse", "--no-merges", "--format=%s%x1f%b%x1e")
    for record in raw.split("\x1e"):
        record = record.strip("\n")
        if record:
            subject, _, body = record.partition("\x1f")
            yield subject.strip(), body


def sentence(text):
    text = text.strip()
    text = text[0].upper() + text[1:]
    return text if text.endswith((".", "!", "?")) else text + "."


def corrected(text):
    if CORRECTIONS.is_file():
        for row in CORRECTIONS.read_text(encoding="utf-8").splitlines():
            wrong, arrow, right = row.partition(" => ")
            if arrow and wrong.strip():
                text = text.replace(wrong.strip(), right.strip())
    return text


def build_sections(start, end="HEAD"):
    summaries = []
    buckets = {label: [] for label in LABELS}
    for subject, body in commits_between(start, end):
        match = SUBJECT.match(subject)
        found = [m for m in (LINE.match(row.strip()) for row in body.splitlines()) if m]
        for item in found:
            line = "- " + sentence(item.group("text"))
            if line not in buckets[item.group("label")]:
                buckets[item.group("label")].append(line)
        if not match:
            continue
        breaking = bool(match.group("bang")) or "BREAKING CHANGE" in body
        label = FALLBACK.get(match.group("type").lower(), "Changed" if breaking else None)
        if found:
            summaries.append(sentence(match.group("desc")))
        elif label:
            line = "- " + sentence(match.group("desc"))
            if line not in buckets[label]:
                buckets[label].append(line)
    parts = [" ".join(summaries)] if summaries else []
    parts += [f"### {label}\n" + "\n".join(rows) for label, rows in buckets.items() if rows]
    return "\n\n".join(parts)


def notes_for(version, start, end):
    override = OVERRIDES / f"{version}.md"
    if override.is_file():
        return override.read_text(encoding="utf-8").strip()
    return corrected(build_sections(start, end)) or NO_CHANGES


def rebuild_changelog(path, version, today):
    entries = []
    previous = ""
    for tag in release_tags():
        entries.append((tag[1:], tag_date(tag), notes_for(tag[1:], previous, tag)))
        previous = tag
    if version not in [entry[0] for entry in entries]:
        entries.append((version, today, notes_for(version, previous, "HEAD")))
    entries.reverse()
    body = "\n".join(f"## [{ver}] - {date}\n\n{notes}\n" for ver, date, notes in entries)
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(HEADER + "\n" + body)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", required=True, help="version without the leading v")
    parser.add_argument("--notes", required=True, help="file to write the release notes to")
    parser.add_argument("--changelog", help="CHANGELOG.md to rebuild from git tags")
    args = parser.parse_args()

    tags = [tag for tag in release_tags() if tag != f"v{args.version}"]
    with open(args.notes, "w", encoding="utf-8") as handle:
        handle.write(notes_for(args.version, tags[-1] if tags else "", "HEAD") + "\n")

    if args.changelog:
        rebuild_changelog(args.changelog, args.version, datetime.date.today().isoformat())
    return 0


if __name__ == "__main__":
    sys.exit(main())
