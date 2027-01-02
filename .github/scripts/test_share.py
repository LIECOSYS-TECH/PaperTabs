# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import pathlib
import re
import sys

TESTS = pathlib.Path("app/src/test/java")
TEST = re.compile(r"@Test\b")
CLASS = re.compile(r"^((?:\w+ )*)class (\w+)", re.M)


def classes():
    for path in TESTS.rglob("*.kt"):
        text = path.read_text(encoding="utf-8")
        package = re.search(r"^package (\S+)", text, re.M).group(1)
        found = [(start.start(), start.group(1), start.group(2)) for start in CLASS.finditer(text)]
        runs = [name for _, words, name in found if "abstract" not in words and name.endswith("Test")]
        for tested in TEST.finditer(text):
            owner = [item for item in found if item[0] < tested.start()][-1:]
            if not runs or not owner or ("abstract" not in owner[0][1] and owner[0][2] not in runs):
                sys.exit(f"::error::Test classes must have a name that ends with Test: {path}")
        for name in runs:
            yield len(TEST.findall(text)), f"{package}.{name}"


def main():
    share, shares = int(sys.argv[1]), int(sys.argv[2])
    ordered = sorted(classes(), key=lambda item: (-item[0], item[1]))
    parts = [[] for _ in range(shares)]
    sizes = [0] * shares
    for tests, name in ordered:
        smallest = sizes.index(min(sizes))
        sizes[smallest] += tests
        parts[smallest].append(name)
    mine = parts[share - 1]
    if not mine:
        sys.exit("::error::This share has no tests.")
    for name in mine:
        print(f"--tests={name}")


if __name__ == "__main__":
    main()
