#!/usr/bin/env python3

# Licensed to the Apache Software Foundation (ASF) under one or more
# contributor license agreements.  See the NOTICE file distributed with
# this work for additional information regarding copyright ownership.
# The ASF licenses this file to You under the Apache License, Version 2.0
# (the "License"); you may not use this file except in compliance with
# the License.  You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# Prints a test summary from the plain JUnit reports in output/build/logs:
# failed suites, every skipped test grouped by its reason (taken from the
# @Ignore / Assume statement in the test source), and per-connector totals.
# antTest.sh sends the Ant output to ant-test.log, so without this the job
# log carries no test counts.

import collections
import glob
import os
import re
import sys

LOGS = sys.argv[1] if len(sys.argv) > 1 else "output/build/logs"

SUITE_RE = re.compile(r"^Testsuite: (\S+)")
COUNT_RE = re.compile(
    r"^Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)")
CASE_RE = re.compile(r"^Testcase: (\S+)")
SKIP_RE = re.compile(r"^\s*SKIPPED(?::\s*(.*))?$")


def source_reason(suite, method):
    path = os.path.join("test", *suite.split(".")) + ".java"
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", errors="replace") as f:
        src = f.read()
    m = re.search(r"@Ignore(?:\(\s*\"([^\"]*)\"\s*\))?(?:[ \t]*//[ \t]*([^\n]*))?"
                  r"\s*(?:@\w+(?:\([^)]*\))?\s*)*"
                  r"public\s+void\s+" + re.escape(method) + r"\s*\(", src)
    if m:
        why = m.group(1) or (m.group(2) or "").strip()
        return "@Ignore in upstream test source" + (": " + why if why else "")
    if re.search(r"^@Ignore", src, re.M) and \
            re.search(r"@Ignore[^\n]*\n(?:@[^\n]*\n)*public\s+(?:abstract\s+)?class", src):
        return "@Ignore on class in upstream test source"
    m = re.search(r"public\s+void\s+" + re.escape(method) + r"\s*\([^)]*\)[^{]*\{(.*?)\n    \}",
                  src, re.S)
    body = m.group(1) if m else ""
    for text in (body, src):
        a = re.search(r"Assume\.(assume\w+)\(([^;]*)\);", text)
        if a:
            return "Assume.%s(%s)" % (a.group(1), " ".join(a.group(2).split())[:110])
    return None


def main():
    totals = collections.defaultdict(lambda: [0, 0, 0, 0, 0])
    failed_suites = []
    skips = collections.defaultdict(list)
    for report in sorted(glob.glob(os.path.join(LOGS, "TEST-*.txt"))):
        conn = report.rsplit(".", 2)[-2] if report.count(".") >= 2 else "?"
        suite = None
        case = None
        with open(report, encoding="utf-8", errors="replace") as f:
            lines = f.read().splitlines()
        for i, line in enumerate(lines):
            m = SUITE_RE.match(line)
            if m:
                suite = m.group(1)
                continue
            m = COUNT_RE.match(line)
            if m and suite:
                run, fail, err, skip = map(int, m.groups())
                t = totals[conn]
                t[0] += 1
                t[1] += run
                t[2] += fail
                t[3] += err
                t[4] += skip
                if fail or err:
                    failed_suites.append("%s [%s] failures=%d errors=%d"
                                         % (suite, conn, fail, err))
                continue
            m = CASE_RE.match(line)
            if m:
                case = m.group(1)
                continue
            m = SKIP_RE.match(line)
            if m and suite and case:
                msg = (m.group(1) or "").strip()
                if not msg and i + 1 < len(lines) and lines[i + 1].startswith("\t") \
                        and not CASE_RE.match(lines[i + 1]):
                    msg = lines[i + 1].strip()
                reason = source_reason(suite, case.split("[")[0]) \
                    or (msg and "assumption: " + msg[:120]) \
                    or "skipped by JUnit (no reason in report)"
                skips[reason].append("%s.%s[%s]" % (suite.rsplit(".", 1)[-1], case, conn))
                case = None

    if failed_suites:
        print("FAILED SUITES:")
        for s in failed_suites:
            print("  " + s)
    print("SKIPPED TESTS BY REASON:")
    for reason, tests in sorted(skips.items()):
        print("SKIP-REASON (%d) %s: %s" % (len(tests), reason, ", ".join(sorted(tests))))
    grand = [0, 0, 0, 0, 0]
    for conn, t in sorted(totals.items()):
        passed = t[1] - t[2] - t[3] - t[4]
        print("TOTAL [%s] suites=%d tests=%d passed=%d failures=%d errors=%d skipped=%d"
              % (conn, t[0], t[1], passed, t[2], t[3], t[4]))
        grand = [a + b for a, b in zip(grand, t)]
    print("TOTAL [all] suites=%d tests=%d passed=%d failures=%d errors=%d skipped=%d"
          % (grand[0], grand[1], grand[1] - grand[2] - grand[3] - grand[4],
             grand[2], grand[3], grand[4]))


if __name__ == "__main__":
    main()
