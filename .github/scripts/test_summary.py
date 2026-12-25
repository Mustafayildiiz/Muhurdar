"""Writes the results of a test job as Markdown for the GitHub job summary.

usage: test_summary.py <title> <report directory pattern> [<jacoco.csv>]
"""

import csv
import glob
import sys
import xml.etree.ElementTree as ElementTree

PACKAGE = "com.muhurdar.service"


def results(pattern):
    suites = [ElementTree.parse(f).getroot() for f in sorted(glob.glob(f"{pattern}/TEST-*.xml"))]
    totals = {
        key: sum(int(suite.get(key, 0)) for suite in suites)
        for key in ("tests", "failures", "errors", "skipped")
    }
    failed = [
        f"{case.get('classname').rsplit('.', 1)[-1]}.{case.get('name')}"
        for suite in suites
        for case in suite.iter("testcase")
        if case.find("failure") is not None or case.find("error") is not None
    ]
    return totals, failed


def coverage(path, kind):
    with open(path, encoding="utf-8") as file:
        rows = [row for row in csv.DictReader(file) if row["PACKAGE"] == PACKAGE]
    covered = sum(int(row[f"{kind}_COVERED"]) for row in rows)
    missed = sum(int(row[f"{kind}_MISSED"]) for row in rows)
    return f"{100 * covered / (covered + missed):.1f} %"


def main():
    title, pattern, *jacoco = sys.argv[1:]
    totals, failed = results(pattern)
    print(f"### {title}\n")
    if not totals["tests"]:
        print("No test has run.")
        return
    print("| Tests | Failures | Errors | Skipped |\n|---|---|---|---|")
    print(f"| {totals['tests']} | {totals['failures']} | {totals['errors']} | {totals['skipped']} |")
    if failed:
        print("\nFailed:\n")
        print("\n".join(f"- `{name}`" for name in failed))
    for path in jacoco:
        if glob.glob(path):
            print(f"\nCoverage of `{PACKAGE}` (at least 80 %): "
                  f"{coverage(path, 'LINE')} lines, {coverage(path, 'BRANCH')} branches")


if __name__ == "__main__":
    main()
