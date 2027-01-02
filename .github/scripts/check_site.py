# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import json
import sys
import time
import urllib.request

URL = "https://papertabs.liecosys.xyz/latest.json"
WAIT = 300
PAUSE = 15


def fetch():
    request = urllib.request.Request(URL, headers={"User-Agent": "liecosys-build", "Cache-Control": "no-cache"})
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.loads(response.read())


def main():
    with open(sys.argv[1], encoding="utf-8") as handle:
        expected = json.load(handle)
    end = time.monotonic() + WAIT
    seen = problem = None
    while True:
        try:
            seen = fetch()
            if seen.get("versionName") == expected["versionName"]:
                break
        except (OSError, ValueError) as error:
            problem = error
        if time.monotonic() > end:
            if seen is None:
                print(f"::warning::The site could not be reached from here, so check it yourself: {URL} ({problem})")
                return 0
            print(f"::error::The site still shows {seen.get('versionName')} instead of {expected['versionName']}: {URL}")
            return 1
        time.sleep(PAUSE)
    if seen.get("changelog") != expected["changelog"]:
        print(f"::error::The site shows {expected['versionName']} with a different changelog than this release: {URL}")
        return 1
    print(f"The site shows {expected['versionName']} with the right changelog.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
