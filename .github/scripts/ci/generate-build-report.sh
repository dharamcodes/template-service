#!/usr/bin/env bash
#
# Generates a consolidated build and test summary report.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

log_info "=== Generating CI/CD Build Report ==="

REPORT_FILE="${PROJECT_ROOT}/build/ci-summary.md"
mkdir -p "${PROJECT_ROOT}/build"

{
    echo "# CI/CD Execution Summary"
    echo ""
    echo "- **Timestamp**: $(date -u '+%Y-%m-%d %H:%M:%S UTC')"
    echo "- **Git Commit**: $(git rev-parse --short HEAD 2>/dev/null || echo 'Unknown')"
    echo "- **Branch / Ref**: ${GITHUB_REF_NAME:-$(git branch --show-current 2>/dev/null || echo 'Local')}"
    echo ""
    echo "## Quality & Test Status"
} > "${REPORT_FILE}"

JACOCO_XML="${PROJECT_ROOT}/build/reports/jacoco/test/jacocoTestReport.xml"
if [[ -f "${JACOCO_XML}" ]]; then
    log_info "Parsing JaCoCo coverage metrics..."
    while IFS= read -r line; do
        if [[ "${line}" =~ type=\"([^\"]+)\"[[:space:]]+missed=\"([0-9]+)\"[[:space:]]+covered=\"([0-9]+)\" ]]; then
            ctype="${BASH_REMATCH[1]}"
            missed="${BASH_REMATCH[2]}"
            covered="${BASH_REMATCH[3]}"
            total=$((missed + covered))
            if (( total > 0 )); then
                pct=$(( (covered * 10000) / total ))
                pct_dec=$(( pct % 100 ))
                pct_int=$(( pct / 100 ))
                printf -- "- **%s Coverage**: %d.%02d%% (%d/%d)\n" "${ctype}" "${pct_int}" "${pct_dec}" "${covered}" "${total}" >> "${REPORT_FILE}"
            fi
        fi
    done < <(grep '<counter type=' "${JACOCO_XML}" | tail -n 6)
else
    echo "- JaCoCo report: Not generated" >> "${REPORT_FILE}"
fi

BUILD_LIBS="${PROJECT_ROOT}/build/libs"
if [[ -d "${BUILD_LIBS}" ]]; then
    {
        echo ""
        echo "## Artifacts"
        echo ""
        echo "| File | Size |"
        echo "| --- | --- |"
    } >> "${REPORT_FILE}"

    find "${BUILD_LIBS}" -name "*.jar" | while read -r jar; do
        bname=$(basename "${jar}")
        bsize=$(du -h "${jar}" | cut -f1)
        echo "| \`${bname}\` | ${bsize} |" >> "${REPORT_FILE}"
    done
fi

METRICS_FILE="${PROJECT_ROOT}/build/ci-metrics.json"

if command -v python3 >/dev/null 2>&1; then
    log_info "Parsing test suite and Bruno regression metrics into ${METRICS_FILE}..."
    python3 - << 'EOF'
import os, glob, json, xml.etree.ElementTree as ET

unit_total = 0
unit_passed = 0
unit_failed = 0
unit_skipped = 0

integ_total = 0
integ_passed = 0
integ_failed = 0
integ_skipped = 0

for f in glob.glob("build/test-results/test/TEST-*.xml"):
    try:
        tree = ET.parse(f)
        root = tree.getroot()
        tests = int(root.attrib.get("tests", 0))
        failures = int(root.attrib.get("failures", 0)) + int(root.attrib.get("errors", 0))
        skipped = int(root.attrib.get("skipped", 0))
        passed = tests - failures - skipped
        name = root.attrib.get("name", "")
        if "Integration" in name or "OpenApi" in name:
            integ_total += tests
            integ_passed += passed
            integ_failed += failures
            integ_skipped += skipped
        else:
            unit_total += tests
            unit_passed += passed
            unit_failed += failures
            unit_skipped += skipped
    except Exception:
        pass

bruno_total = 0
bruno_passed = 0
bruno_failed = 0
bruno_requests = 0
bruno_status = "Pending"
bruno_requests_str = "-"
bruno_tests_str = "-"
bruno_assertions_str = "-"
bruno_duration_str = "-"

bruno_out = "build/reports/bruno/bruno-output.txt"
if os.path.exists(bruno_out):
    try:
        with open(bruno_out, "r") as f:
            for line in f:
                if "Status" in line and ("PASS" in line or "FAIL" in line):
                    bruno_status = "Passed" if "PASS" in line else "Failed"
                elif "Requests" in line:
                    parts = [p.strip() for p in line.split("│") if p.strip()]
                    if len(parts) >= 2:
                        bruno_requests_str = parts[1]
                elif "Tests" in line:
                    parts = [p.strip() for p in line.split("│") if p.strip()]
                    if len(parts) >= 2:
                        bruno_tests_str = parts[1]
                elif "Assertions" in line:
                    parts = [p.strip() for p in line.split("│") if p.strip()]
                    if len(parts) >= 2:
                        bruno_assertions_str = parts[1]
                elif "Duration" in line:
                    parts = [p.strip() for p in line.split("│") if p.strip()]
                    if len(parts) >= 2:
                        bruno_duration_str = f"{parts[1]} ms"
    except Exception:
        pass

bruno_xml = "build/reports/bruno/bruno-junit.xml"
if os.path.exists(bruno_xml):
    try:
        tree = ET.parse(bruno_xml)
        root = tree.getroot()
        ts_list = root.findall("testsuite")
        bruno_requests = len(ts_list)
        f_count = 0
        total_time = 0.0
        for ts in ts_list:
            t = int(ts.attrib.get("tests", 0))
            f = int(ts.attrib.get("failures", 0)) + int(ts.attrib.get("errors", 0))
            s = int(ts.attrib.get("skipped", 0))
            time_val = float(ts.attrib.get("time", 0.0))
            total_time += time_val
            f_count += f
            bruno_total += t
            bruno_failed += f
            bruno_passed += (t - f - s)
        
        if bruno_status == "Pending" and bruno_requests > 0:
            bruno_status = "Passed" if bruno_failed == 0 else "Failed"
        if bruno_duration_str == "-" and total_time > 0:
            bruno_duration_str = f"{int(total_time * 1000)} ms"
        if bruno_requests > 0:
            bruno_requests_str = f"{bruno_requests} ({bruno_requests - f_count} Passed)" if f_count == 0 else f"{bruno_requests} ({f_count} Failed)"
    except Exception:
        pass

jacoco_metrics = {}
jacoco_xml = "build/reports/jacoco/test/jacocoTestReport.xml"
if os.path.exists(jacoco_xml):
    try:
        tree = ET.parse(jacoco_xml)
        root = tree.getroot()
        for counter in root.findall("counter"):
            ctype = counter.attrib.get("type", "")
            missed = int(counter.attrib.get("missed", 0))
            covered = int(counter.attrib.get("covered", 0))
            tot = missed + covered
            pct = (covered / tot * 100) if tot > 0 else 0
            jacoco_metrics[ctype] = {
                "percentage": f"{pct:.2f}%",
                "covered": covered,
                "total": tot
            }
    except Exception:
        pass

metrics = {
    "unit_tests": {
        "total": unit_total,
        "passed": unit_passed,
        "failed": unit_failed,
        "skipped": unit_skipped,
        "status": "Passed" if unit_failed == 0 and unit_total > 0 else ("Pending" if unit_total == 0 else "Failed")
    },
    "integration_tests": {
        "total": integ_total,
        "passed": integ_passed,
        "failed": integ_failed,
        "skipped": integ_skipped,
        "status": "Passed" if integ_failed == 0 and integ_total > 0 else ("Pending" if integ_total == 0 else "Failed")
    },
    "total_tests": {
        "total": unit_total + integ_total,
        "passed": unit_passed + integ_passed,
        "failed": unit_failed + integ_failed,
        "skipped": unit_skipped + integ_skipped,
        "status": "Passed" if (unit_failed + integ_failed) == 0 and (unit_total + integ_total) > 0 else "Failed"
    },
    "bruno_tests": {
        "requests": bruno_requests_str if bruno_requests_str != "-" else f"{bruno_requests} ({bruno_passed} Passed)",
        "tests": bruno_tests_str,
        "assertions": bruno_assertions_str,
        "duration": bruno_duration_str,
        "failed": bruno_failed,
        "status": bruno_status
    },
    "jacoco": jacoco_metrics
}

os.makedirs("build", exist_ok=True)
with open("build/ci-metrics.json", "w") as out:
    json.dump(metrics, out, indent=2)
EOF
fi

cat "${REPORT_FILE}"

if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
    cat "${REPORT_FILE}" >> "${GITHUB_STEP_SUMMARY}"
    log_info "Published report to GitHub Actions Step Summary."
fi

log_success "Build report generated at: ${REPORT_FILE}"
