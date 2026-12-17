"""Print a one-screen summary of JUnit XML results under a directory (default: app/build/test-results)."""
import glob, sys, xml.etree.ElementTree as ET
root = sys.argv[1] if len(sys.argv) > 1 else "app/build/test-results"
total = failed = skipped = 0
for path in glob.glob(root + "/**/*.xml", recursive=True):
    for tc in ET.parse(path).getroot().iter("testcase"):
        total += 1
        if tc.find("skipped") is not None: skipped += 1
        for fl in list(tc.findall("failure")) + list(tc.findall("error")):
            failed += 1
            print("FAIL", tc.get("classname", "").split(".")[-1], tc.get("name"), "\n    ", (fl.get("message") or "")[:300])
print(f"{total} tests, {failed} failed, {skipped} skipped")
sys.exit(1 if not total or failed or skipped else 0)
