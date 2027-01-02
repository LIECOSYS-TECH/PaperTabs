#!/usr/bin/env python3
# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import argparse
import json
import re
import subprocess
import sys

SHA_TAIL = re.compile(r"-[0-9a-f]{40}(?:[0-9a-f]{24})?$")


def group_of(key):
    return SHA_TAIL.sub("", key)


def plan(caches, default_ref):
    newest = {}
    for c in caches:
        k = (c["ref"], group_of(c["key"]))
        best = newest.get(k)
        if best is None or (c["created_at"], c["id"]) > (best["created_at"], best["id"]):
            newest[k] = c
    on_default = {g for (ref, g) in newest if ref == default_ref}
    keep = {}
    for (ref, g), c in newest.items():
        if ref != default_ref and g in on_default:
            continue
        keep[c["id"]] = c
    return [c for c in caches if c["id"] not in keep]


def gh(*args):
    return subprocess.run(["gh", *args], check=True, capture_output=True, text=True).stdout


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True)
    ap.add_argument("--default-ref", required=True)
    ap.add_argument("--from-json")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()
    if a.from_json:
        with open(a.from_json) as f:
            caches = json.load(f)
    else:
        out = gh("api", "--paginate", f"repos/{a.repo}/actions/caches?per_page=100", "--jq", ".actions_caches[]")
        caches = [json.loads(line) for line in out.splitlines() if line.strip()]
    doomed = plan(caches, a.default_ref)
    freed = sum(c.get("size_in_bytes", 0) for c in doomed)
    kept = len(caches) - len(doomed)
    print(f"{len(caches)} caches, keeping {kept}, deleting {len(doomed)} ({freed / 1048576:.0f} MiB)")
    failed = 0
    for c in doomed:
        print(f"delete {c['id']} {c['ref']} {c['key']}")
        if a.dry_run:
            continue
        try:
            gh("api", "-X", "DELETE", f"repos/{a.repo}/actions/caches/{c['id']}")
        except subprocess.CalledProcessError as e:
            failed += 1
            print(f"::warning::Could not delete cache {c['id']}: {e.stderr.strip()}")
    if failed:
        print(f"{failed} deletions failed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
