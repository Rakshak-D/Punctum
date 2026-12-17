#!/usr/bin/env python3
"""Fails unless every instrumented test in the sources ran and passed.

    python tools/check-instrumented.py [results-dir] [sources-dir]

Gradle's exit status is not enough: when instrumentation itself crashes, AGP can report BUILD SUCCESSFUL and
write a single failed pseudo-test. So count what should have run, and compare.
"""
import glob, pathlib, re, sys, xml.etree.ElementTree as ET

results = sys.argv[1] if len(sys.argv) > 1 else "app/build/outputs/androidTest-results/connected"
sources = sys.argv[2] if len(sys.argv) > 2 else "app/src/androidTest"
expected = sum(len(re.findall(r"@Test\b", p.read_text(encoding="utf-8"))) for p in pathlib.Path(sources).rglob("*.kt"))

names = set()
for source in pathlib.Path(sources).rglob("*.kt"):
    body = source.read_text(encoding="utf-8")
    for method in re.findall(r"@Test\s+fun\s+(\w+)", body):
        names.add((source.stem, method))
actual = []
tests = failed = errors = skipped = 0
for path in glob.glob(results + "/**/TEST-*.xml", recursive=True):
    r = ET.parse(path).getroot()
    for case in r.iter("testcase"):
        actual.append((case.get("classname", "").split(".")[-1], case.get("name")))
        if any(case.find(tag) is not None for tag in ("failure", "error", "skipped")):
            sys.exit(f"unsuccessful test: {actual[-1]}")
    tests += int(r.get("tests", 0)); failed += int(r.get("failures", 0))
    errors += int(r.get("errors", 0)); skipped += int(r.get("skipped", 0))

print(f"instrumented: {tests} tests of {expected} expected, {failed} failed, {errors} errors, {skipped} skipped")
if len(names) != expected or len(actual) != expected or names != set(actual):
    sys.exit(f"test identity mismatch. Missing {names - set(actual)}, unexpected {set(actual) - names}")
if expected == 0 or tests != expected or failed or errors or skipped:
    sys.exit("instrumented tests did not all run and pass")
