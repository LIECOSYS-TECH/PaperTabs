# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import pathlib
import subprocess
import sys

NOTES = pathlib.Path(".github/release-notes")
SEPARATOR = "\n---\n"


def gh(*args, **kwargs):
    return subprocess.run(["gh", *args], check=True, capture_output=True, text=True, **kwargs).stdout


def repaired(body, notes):
    body = body.replace("\r\n", "\n")
    if SEPARATOR not in body:
        return None
    return notes.strip() + "\n" + SEPARATOR + body.split(SEPARATOR, 1)[1].strip() + "\n"


def main():
    failed = False
    for path in sorted(NOTES.glob("*.md")):
        tag = f"v{path.stem}"
        try:
            body = gh("release", "view", tag, "--json", "body", "--jq", ".body")
            text = repaired(body, path.read_text(encoding="utf-8"))
            if text is None:
                print(f"::warning::The text of {tag} has no --- line, so it was left alone.")
            elif text.strip() == body.replace("\r\n", "\n").strip():
                print(f"{tag} is already right.")
            else:
                gh("release", "edit", tag, "--notes-file", "-", input=text)
                print(f"Repaired the text of {tag}.")
        except subprocess.CalledProcessError as error:
            failed = True
            print(f"::error::Could not repair {tag}: {error.stderr.strip()}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
