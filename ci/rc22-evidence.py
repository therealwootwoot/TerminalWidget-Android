"""Require complete test reports and screen captures before RC22 upgrade testing."""
import hashlib
from pathlib import Path
import xml.etree.ElementTree as ET


def require(condition, message):
    if not condition:
        raise SystemExit(message)


for folder, minimum, suites in [
    ("core/build/test-results/test", 89, {"PortfolioTest", "RiskTest", "PlansKestTest",
                                         "IbkrTest", "DesktopSyncTest", "BookingsTest"}),
    ("app/build/test-results/testDebugUnitTest", 37, {"PortfolioRecoveryTest", "ScreensTest"}),
]:
    reports = [ET.parse(p).getroot() for p in Path(folder).glob("TEST-*.xml")]
    names = {r.attrib["name"].split(".")[-1] for r in reports}
    require(suites <= names, f"Missing suites in {folder}: {suites - names}")
    count = sum(int(r.attrib["tests"]) for r in reports)
    require(count >= minimum, f"Only {count} tests reported in {folder}")
    for report in reports:
        require(all(int(report.attrib[k]) == 0 for k in ("skipped", "errors", "failures")),
                f"Incomplete suite {report.attrib['name']}")
    print(f"{folder} passed {count} tests")

issues = ET.parse("app/build/reports/lint-results-debug.xml").getroot()
require(not any(i.get("severity") in {"Error", "Fatal"} for i in issues), "Lint errors")
screens = Path("app/build/screens")
hashes = {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(screens.glob("*.png"))}
require(len(hashes) >= 27 and len(set(hashes.values())) == len(hashes), "Missing or duplicate captures")
(screens / "screen-hashes.txt").write_text("".join(f"{h}  {n}\n" for n, h in hashes.items()))
