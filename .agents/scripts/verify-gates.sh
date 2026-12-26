#!/usr/bin/env bash
# Plug-and-play deterministic gate runner & Step 0 snapshot generator.
# Outputs compact <= 25-line summaries to minimize LLM token usage & boost accuracy.
# Compatible with macOS bash 3.2+ and Linux bash. Zero source mutations in --quick mode.

set -euo pipefail

MODE="quick"
DESIGN_DIR=""
DIFF_BASE="HEAD"
TEST_FILTER=""
SKIP_COVERAGE=false
SKIP_BRUNO=false
SKIP_DEPLOY=false
FORCE_RUN=false
REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
CACHE_DIR="${REPO_ROOT}/.agents/cache"
SNAPSHOT_FILE="${CACHE_DIR}/repo-snapshot.md"
REVIEW_PACKET_FILE="${CACHE_DIR}/review-packet.md"
LAST_VERIFIED_FILE="${CACHE_DIR}/last-verified.env"
GATES_ENV="${REPO_ROOT}/.agents/project-gates.env"

usage() {
    cat <<'EOF'
Usage: verify-gates.sh [--quick | --slice | --full | --release | --init-snapshot | --prepare-review] [--test-filter PATTERN] [--force] [--design-dir DIR] [--base REF] [--skip-coverage] [--skip-bruno] [--skip-deploy]
  --quick          Read-only hygiene, snapshot, JSON/dup-key, 3-way parity, diff-lint, agent config & gate YAML checks (default)
  --slice          --quick + stack formatter/test check (reuses .agents/cache/last-verified.env on unchanged tree)
  --test-filter    Run targeted test PATTERN in --slice mode (logs TestFilter.log, <= 15L stdout, preserves TEST_HASH)
  --prepare-review Write bounded .agents/cache/review-packet.md (<= 5L stdout) for Phase 3b delta review
  --full           --slice + full coverage gate (+ Bruno CI regression if configured)
  --release        End-of-flow runner (run-e2e-flow.sh): --full + local full-stack deploy + Bruno deploy + teardown
  --init-snapshot  Generate/refresh gitignored .agents/cache/repo-snapshot.md (<= 58 lines, with Exemplar Anchors)
  --force          Bypass .agents/cache/last-verified.env tree-hash step cache and run cold checks
  --design-dir     Validate gate_status YAML frontmatter, Mermaid HTML safety & soft doc line budgets in DIR
  --base           Git ref for diff-based security/hygiene scan or --prepare-review packet (default: HEAD)
  --skip-coverage  Skip coverage gate (when deselected by Borr at G0)
  --skip-bruno     Skip Bruno regression checks (when deselected by Borr at G0)
  --skip-deploy    Skip local full-stack deploy in --release mode (when deselected by Borr at G0)
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --quick) MODE="quick"; shift ;;
        --slice) MODE="slice"; shift ;;
        --full) MODE="full"; shift ;;
        --release) MODE="release"; shift ;;
        --init-snapshot) MODE="init-snapshot"; shift ;;
        --prepare-review) MODE="prepare-review"; shift ;;
        --test-filter)
            [[ $# -ge 2 && -n "${2:-}" ]] || { echo "ERROR: --test-filter requires PATTERN" >&2; exit 2; }
            TEST_FILTER="${2}"; shift 2 ;;
        --force) FORCE_RUN=true; shift ;;
        --design-dir)
            [[ $# -ge 2 ]] || { echo "ERROR: --design-dir requires DIR" >&2; exit 2; }
            DESIGN_DIR="${2:-}"; shift 2 ;;
        --base)
            [[ $# -ge 2 ]] || { echo "ERROR: --base requires REF" >&2; exit 2; }
            DIFF_BASE="${2:-HEAD}"; shift 2 ;;
        --skip-coverage) SKIP_COVERAGE=true; shift ;;
        --skip-bruno) SKIP_BRUNO=true; shift ;;
        --skip-deploy) SKIP_DEPLOY=true; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "ERROR: unknown argument: $1" >&2; usage >&2; exit 2 ;;
    esac
done

validate_test_filter() {
    [[ -z "${TEST_FILTER}" ]] && return 0
    if [[ "${MODE}" != "slice" ]]; then
        echo "ERROR: --test-filter is only valid with --slice (mode=${MODE})" >&2
        exit 2
    fi
    local filter_re='^[A-Za-z0-9_.*$#:-]+$'
    if ! [[ "${TEST_FILTER}" =~ ${filter_re} ]]; then
        echo "ERROR: invalid --test-filter pattern '${TEST_FILTER}'" >&2
        exit 2
    fi
}
validate_test_filter

cd "${REPO_ROOT}"

# Load optional per-project overrides (keeps script portable across repos)
if [[ -f "${GATES_ENV}" ]]; then
    # shellcheck disable=SC1090
    source "${GATES_ENV}"
fi

# Auto-detect JAVA_HOME for non-interactive shells (e.g., SDKMAN lazy-loaded in ~/.zshrc)
if [[ -z "${JAVA_HOME:-}" && -x "${HOME}/.sdkman/candidates/java/current/bin/java" ]]; then
    export JAVA_HOME="${HOME}/.sdkman/candidates/java/current"
    export PATH="${JAVA_HOME}/bin:${PATH}"
fi

detect_stack() {
    if [[ -f "build.gradle" || -f "build.gradle.kts" ]]; then echo "gradle"
    elif [[ -f "pom.xml" ]]; then echo "maven"
    elif [[ -f "package.json" ]]; then echo "node"
    elif [[ -f "pyproject.toml" || -f "requirements.txt" ]]; then echo "python"
    elif [[ -f "go.mod" ]]; then echo "go"
    else echo "unknown"
    fi
}

STACK="${GATE_STACK:-$(detect_stack)}"

manifest_hash() {
    python3 - <<'PY'
import glob, hashlib, os
candidates = [
    "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts",
    "gradle.properties", "pom.xml", "package.json", "pyproject.toml", "go.mod",
    "regression.sh", "src/main/resources/config/index-config.yml",
    "src/main/resources/config/springdoc-config.yml",
    "src/main/resources/messages/message.yml",
]
files = sorted(set(p for p in candidates if os.path.isfile(p)))
h = hashlib.sha256()
for p in files:
    h.update(p.encode("utf-8"))
    with open(p, "rb") as fh:
        h.update(fh.read())
print(h.hexdigest()[:16])
PY
}

generate_snapshot() {
    mkdir -p "${CACHE_DIR}"
    local head_sha m_hash
    head_sha="$(git rev-parse --short HEAD 2>/dev/null || echo 'no-git')"
    m_hash="$(manifest_hash)"
    python3 - "${STACK}" "${head_sha}" "${m_hash}" "${SNAPSHOT_FILE}" "${GATE_PROJECT_NAME:-}" <<'PY'
import datetime, glob, json, os, re, subprocess, sys

stack, head_sha, m_hash, out_path, override_name = sys.argv[1:6]
ts = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

def detect_project_name():
    if override_name:
        return override_name
    for sg in ("settings.gradle", "settings.gradle.kts"):
        if os.path.isfile(sg):
            m = re.search(r"rootProject\.name\s*=\s*[\"']([^\"']+)[\"']", open(sg, encoding="utf-8", errors="ignore").read())
            if m:
                return m.group(1)
    if os.path.isfile("package.json"):
        try:
            name = json.load(open("package.json", encoding="utf-8")).get("name")
            if name:
                return name
        except Exception:
            pass
    if os.path.isfile("pyproject.toml"):
        m = re.search(r'^\s*name\s*=\s*"([^"]+)"', open("pyproject.toml", encoding="utf-8", errors="ignore").read(), re.M)
        if m:
            return m.group(1)
    if os.path.isfile("go.mod"):
        m = re.search(r"^\s*module\s+(\S+)", open("go.mod", encoding="utf-8", errors="ignore").read(), re.M)
        if m:
            return m.group(1).rstrip("/").split("/")[-1]
    if os.path.isfile("pom.xml"):
        txt = re.sub(r"<parent>.*?</parent>", "", open("pom.xml", encoding="utf-8", errors="ignore").read(), flags=re.S)
        m = re.search(r"<artifactId>([^<]+)</artifactId>", txt)
        if m:
            return m.group(1).strip()
    return os.path.basename(os.getcwd())

project_name = detect_project_name()

def first_existing(*paths):
    for p in paths:
        if os.path.exists(p):
            return p
    return "none"

def find_matches(patterns, limit=6):
    found = []
    for pat in patterns:
        found.extend(sorted(glob.glob(pat, recursive=True)))
    seen = []
    for p in found:
        if p not in seen:
            seen.append(p)
    return seen[:limit]

# Package/module tree (shallow, capped)
pkg_roots = []
for root in ["src/main/java", "src/main/kotlin", "src", "app", "pkg", "cmd", "internal"]:
    if os.path.isdir(root):
        dirs = []
        for cur, subdirs, _ in os.walk(root):
            subdirs[:] = sorted(d for d in subdirs if not d.startswith(".") and d not in ("node_modules", "build", "dist", "target", "__pycache__"))
            depth = cur.replace(root, "").count(os.sep)
            if depth in (3, 4) or (root != "src/main/java" and depth == 1):
                rel = cur
                if len(rel) <= 72:
                    dirs.append(rel)
            if depth >= 5:
                subdirs[:] = []
        if dirs:
            pkg_roots = sorted(set(dirs))[:10]
            break

def exemplar_header(path):
    try:
        for raw in open(path, encoding="utf-8", errors="ignore"):
            s = raw.strip()
            if not s or s.startswith(("//", "/*", "*", "#", "package ", "import ")):
                continue
            if re.search(r"\b(class|record|interface|enum|def|func|type|struct)\b", s):
                return re.sub(r"\s*\{.*$", "", s).replace("`", "'")[:88].strip()
    except Exception:
        pass
    return ""

exemplar_specs = [
    ("controller", ["src/main/**/*Controller.*", "src/**/*controller*.*", "app/**/*router*.*", "cmd/**/*.go"]),
    ("service", ["src/main/**/*Service.*", "src/**/*service*.*", "internal/**/*service*.*"]),
    ("dto", ["src/main/**/dto/**/*.*", "src/main/**/model/**/*Request*.*", "src/main/**/model/**/*Response*.*", "src/**/*dto*.*", "src/**/*schema*.*"]),
    ("repo", ["src/main/**/*Repository.*", "src/main/**/*Dao.*", "src/**/*repo*.*"]),
    ("test", ["src/test/**/*Test.*", "src/test/**/*Tests.*", "tests/**/test_*.*", "**/*_test.go", "src/**/*.spec.*"]),
]
exemplars = []
for role, pats in exemplar_specs:
    hit = next((p for p in find_matches(pats, 4) if os.path.isfile(p)), "")
    if hit:
        hdr = exemplar_header(hit)
        exemplars.append(f"{role}: `{hit}`" + (f" (`{hdr}`)" if hdr else ""))

# Key governance facts discovered dynamically
error_files = find_matches(["src/main/**/ErrorType*", "src/main/**/*ExceptionAdvice*", "src/main/**/*ExceptionHandler*", "src/main/**/errors.*"], 4)
msg_files = find_matches(["src/**/messages/*.yml", "src/**/messages/*.yaml", "src/**/messages/*.properties"], 3)
index_files = find_matches(["src/**/*index-config*", "src/**/migrations/*", "prisma/schema.prisma", "alembic/**/*"], 4)
spec_files = find_matches(["src/main/resources/api-docs/*.json", "openapi*.json", "openapi*.yaml", "docs/openapi*.*"], 5)
test_bases = find_matches(["src/test/**/*BaseTest*", "src/test/**/*TestSetup*", "src/test/**/conftest.py"], 3)
bruno_dir = first_existing("bruno/regression-test", "bruno")
bruno_envs = find_matches(["bruno/environments/*.bru"], 3)
dirty = subprocess.check_output(["git", "-c", "color.ui=false", "status", "--short"], text=True).strip().splitlines() if os.path.isdir(".git") else []

cmds = {
    "gradle": (
        "./gradlew spotlessCheck --console=plain --quiet",
        "./gradlew test --console=plain --quiet",
        "./gradlew jacocoTestCoverageVerification --console=plain --quiet (>=95% if configured)",
    ),
    "maven": ("./mvnw checkstyle:check -q", "./mvnw test -q", "./mvnw verify -q"),
    "node": ("npm run lint --silent", "npm test --silent", "npm run test:coverage --silent"),
    "python": ("ruff check .", "pytest -q", "pytest --cov --cov-fail-under=95 -q"),
    "go": ("go vet ./...", "go test ./...", "go test -cover ./..."),
}.get(stack, ("n/a", "n/a", "n/a"))

# Check exact coverage floor if Gradle
cov_line = cmds[2]
if stack == "gradle" and os.path.isfile("build.gradle"):
    txt = open("build.gradle", encoding="utf-8", errors="ignore").read()
    m = re.search(r"minimum\s*=\s*([0-9.]+)", txt)
    if m:
        cov_line = f"./gradlew jacocoTestCoverageVerification --console=plain --quiet (min={float(m.group(1))*100:.0f}%)"

bruno_cmd = "./regression.sh ci" if os.path.isfile("regression.sh") else ("bru run" if bruno_dir != "none" else "n/a")
ci_workflows = find_matches([".github/workflows/*.yml", ".github/workflows/*.yaml"], 6)

lines = [
    "---",
    f"project: {project_name}",
    f"generated_at: {ts}",
    f"head_sha: {head_sha}",
    f"manifest_hash: {m_hash}",
    f"stack: {stack}",
    "---",
    f"# Repo Context Snapshot: `{project_name}` (Cached Step 0 — Do Not Re-Discover While Fresh)",
    f"- **Format**: `{cmds[0]}`",
    f"- **Test**: `{cmds[1]}`",
    f"- **Coverage**: `{cov_line}`",
    f"- **Bruno / E2E**: `{bruno_cmd}` | Dir: `{bruno_dir}` | Env: `{', '.join(bruno_envs) or 'none'}`",
    f"- **Error Files**: `{', '.join(error_files) or 'none'}`",
    f"- **Messages**: `{', '.join(msg_files) or 'none'}`",
    f"- **Indexes / Migrations**: `{', '.join(index_files) or 'none'}`",
    f"- **API Specs**: `{', '.join(spec_files) or 'none'}`",
    f"- **Test Harness**: `{', '.join(test_bases) or 'none'}`",
    f"- **CI Workflows**: `{', '.join(ci_workflows) or 'none'}`",
    f"- **Dirty Files at Snapshot**: `{', '.join(d.strip() for d in dirty[:8]) or 'clean'}`",
]
if exemplars:
    lines.append("- **Exemplar Anchors**:")
    for ex in exemplars:
        lines.append(f"  - {ex}")
else:
    lines.append("- **Exemplar Anchors**: `none`")
lines.append("- **Source Packages (capped)**:")
for p in pkg_roots:
    lines.append(f"  - `{p}`")

lines = [
    re.sub(r"^\t+", lambda m: "    " * len(m.group(0)), ln.rstrip(" \t\r"))
    for ln in "\n".join(lines).splitlines()[:58]
]
with open(out_path, "w", encoding="utf-8") as out:
    out.write("\n".join(lines) + "\n")
print(f"SNAPSHOT OK: {out_path} ({len(lines)} lines, head={head_sha}, hash={m_hash})")
PY
}

if [[ "${MODE}" == "init-snapshot" ]]; then
    generate_snapshot
    exit 0
fi

CURR_HEAD="$(git rev-parse --short HEAD 2>/dev/null || echo 'no-git')"
CURR_HASH="$(manifest_hash)"
FAILS=0

run_quick_checks() {
    python3 - "${STACK}" "${CURR_HEAD}" "${CURR_HASH}" "${SNAPSHOT_FILE}" "${DESIGN_DIR}" "${DIFF_BASE}" <<'PY'
import glob, json, os, re, subprocess, sys, xml.etree.ElementTree as ET

stack, curr_head, curr_hash, snap_path, design_dir, diff_base = sys.argv[1:7]
results = []
fails = 0

def add(name, status, detail):
    global fails
    if status == "FAIL":
        fails += 1
    results.append((name, status, detail))

# 1. Hygiene & Dirty Env Check
dirty_lines = subprocess.check_output(["git", "-c", "color.ui=false", "status", "--short"], text=True).splitlines()
dirty_env = [l for l in dirty_lines if "bruno/environments/" in l and l.endswith(".bru")]
if dirty_env:
    add("Hygiene", "FAIL", f"tracked Bruno env modified: {', '.join(dirty_env)}")
else:
    dirty_summary = f"{len(dirty_lines)} dirty ({', '.join(l.strip() for l in dirty_lines[:4])})" if dirty_lines else "clean"
    add("Hygiene", "PASS", f"Bruno envs clean; tree: {dirty_summary}")

# 2. Snapshot Freshness
if not os.path.isfile(snap_path):
    add("Snapshot", "WARN", "missing; run --init-snapshot")
else:
    stxt = open(snap_path, encoding="utf-8").read()
    m_hash = re.search(r"^manifest_hash:\s*(\S+)", stxt, re.M)
    m_head = re.search(r"^head_sha:\s*(\S+)", stxt, re.M)
    if m_hash and m_hash.group(1) == curr_hash:
        add("Snapshot", "PASS", f"fresh (hash={curr_hash}, snap_head={m_head.group(1) if m_head else '?'})")
    else:
        add("Snapshot", "WARN", f"STALE (snap={m_hash.group(1) if m_hash else '?'} != curr={curr_hash}); refresh")

# 3. API Spec JSON Syntax + Duplicate Keys
spec_files = sorted(glob.glob("src/main/resources/api-docs/*.json"))
if not spec_files:
    spec_files = sorted(glob.glob("openapi*.json"))
if not spec_files:
    add("APISpecs", "SKIP", "no JSON OpenAPI specs found")
else:
    dup_errs, parse_errs, total_paths = [], [], 0
    def check_dups(pairs):
        seen, out = set(), {}
        for k, v in pairs:
            if k in seen:
                dup_errs.append(k)
            seen.add(k)
            out[k] = v
        return out
    for sf in spec_files:
        try:
            doc = json.load(open(sf, encoding="utf-8"), object_pairs_hook=check_dups)
            if os.path.basename(sf) == "openapi.json":
                total_paths = len(doc.get("paths", {}))
        except Exception as exc:
            parse_errs.append(f"{sf}: {exc}")
    if parse_errs or dup_errs:
        add("APISpecs", "FAIL", f"parse_err={parse_errs} dup_keys={dup_errs[:5]}")
    else:
        add("APISpecs", "PASS", f"{len(spec_files)} JSON valid, 0 dup keys, openapi paths={total_paths}")

# 4. 3-Way Route Parity (Spring @*Mapping <-> OpenAPI <-> Bruno)
unified_spec = "src/main/resources/api-docs/openapi.json"
if stack == "gradle" and os.path.isfile(unified_spec) and os.path.isdir("src/main/java"):
    spec_paths = set()
    doc = json.load(open(unified_spec, encoding="utf-8"))
    for p, methods in doc.get("paths", {}).items():
        for m in methods:
            if m.lower() in ("get", "post", "put", "patch", "delete"):
                spec_paths.add((m.upper(), re.sub(r"\{[^}]+\}", "{x}", p)))

    ctrl_routes = set()
    for cf in glob.glob("src/main/java/**/*Controller.java", recursive=True):
        txt = open(cf, encoding="utf-8", errors="ignore").read()
        bm = re.search(r'@RequestMapping\(\s*(?:value\s*=\s*|path\s*=\s*)?"([^"]+)"', txt)
        base = bm.group(1).rstrip("/") if bm else ""
        for mm in re.finditer(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(\s*(?:value\s*=\s*|path\s*=\s*)?"([^"]*)"[^)]*\))?', txt):
            verb = mm.group(1).upper()
            sub = (mm.group(2) or "").strip()
            full = (base + ("/" + sub.lstrip("/") if sub else "")) or "/"
            ctrl_routes.add((verb, re.sub(r"\{[^}]+\}", "{x}", full)))

    bruno_refs = set()
    for bf in glob.glob("bruno/regression-test/**/*.bru", recursive=True):
        btxt = open(bf, encoding="utf-8", errors="ignore").read()
        m_req = re.search(r'\n(get|post|put|patch|delete)\s*\{\s*\n\s*url:\s*(\S+)', btxt, re.I)
        if m_req:
            verb = m_req.group(1).upper()
            url = re.sub(r"^https?://[^/]+|^\{\{[^}]+\}\}", "", m_req.group(2))
            url = url.split("?")[0]
            url = re.sub(r"\{\{[^}]+\}\}", "{x}", url)
            if url.startswith("/api/"):
                bruno_refs.add((verb, url))

    missing_spec = sorted(ctrl_routes - spec_paths)
    missing_ctrl = sorted((v, p) for v, p in spec_paths if p.startswith("/api/") and (v, p) not in ctrl_routes)
    if missing_spec or missing_ctrl:
        add("Parity", "FAIL", f"ctrl_only={missing_spec[:3]} spec_only={missing_ctrl[:3]}")
    else:
        add("Parity", "PASS", f"ctrl={len(ctrl_routes)} == api_spec={len([p for _,p in spec_paths if p.startswith('/api/')])}; bruno_api_reqs={len(bruno_refs)}")
else:
    add("Parity", "SKIP", "not a Spring+openapi.json layout")

# 5. Diff-Based Security & Clean Code Regex Scan (added lines only)
try:
    diff = subprocess.check_output(["git", "-c", "color.ui=false", "diff", "--no-color", diff_base, "--unified=0"], text=True, stderr=subprocess.DEVNULL)
except Exception:
    diff = ""
added = [line[1:] for line in diff.splitlines() if line.startswith("+") and not line.startswith("+++")]
hazards = []
patterns = [
    ("Thread.sleep", r"\bThread\.sleep\s*\("),
    ("field @Autowired", r"^\s*@Autowired\b"),
    ("bru.setEnvVar", r"\bbru\.setEnvVar\s*\("),
    ("wildcard import", r"^\s*import\s+[\w.]+\.\*\s*;"),
    ("secret literal", r'(?i)(password|secret|api_?key|jwt_?secret)\s*[:=]\s*["\'][^"\']{8,}["\']'),
]
for label, pat in patterns:
    hits = sum(1 for ln in added if re.search(pat, ln))
    if hits:
        hazards.append(f"{label}({hits})")
if hazards:
    add("DiffLint", "WARN", f"added lines flagged: {', '.join(hazards)}")
else:
    add("DiffLint", "PASS", f"0 hazards across {len(added)} added lines")

# 6. Existing JaCoCo XML check (zero re-run in --quick)
jacoco_xml = "build/reports/jacoco/test/jacocoTestReport.xml"
if os.path.isfile(jacoco_xml):
    root = ET.parse(jacoco_xml).getroot()
    line_c = next((c for c in root.findall("counter") if c.attrib.get("type") == "LINE"), None)
    if line_c is not None:
        cov = int(line_c.attrib["covered"])
        mis = int(line_c.attrib["missed"])
        pct = 100.0 * cov / (cov + mis) if (cov + mis) else 0.0
        st = "PASS" if pct >= 95.0 else "FAIL"
        add("CoverageXML", st, f"line={pct:.2f}% ({cov}/{cov+mis})")
    else:
        add("CoverageXML", "SKIP", "no LINE counter")
else:
    add("CoverageXML", "SKIP", "not generated yet")

# 7. Design Gate Frontmatter, Mermaid HTML & Soft Line-Budget Check
if design_dir and os.path.isdir(design_dir):
    bad_html, pending, over_budget = [], [], []
    exec_tier = "M"
    elog = os.path.join(design_dir, "execution-log.md")
    if os.path.isfile(elog):
        etm = re.search(r"^tier:\s*([SML])\b", open(elog, encoding="utf-8", errors="ignore").read(), re.M)
        if etm:
            exec_tier = etm.group(1)
    for mf in sorted(glob.glob(os.path.join(design_dir, "*.md"))):
        bname = os.path.basename(mf)
        txt = open(mf, encoding="utf-8").read()
        gm = re.search(r"^gate_status:\s*(\S+)", txt, re.M)
        if gm and gm.group(1) != "APPROVED":
            pending.append(f"{bname}={gm.group(1)}")
        dtm = re.search(r"^tier:\s*([SML])\b", txt, re.M)
        doc_tier = dtm.group(1) if dtm else exec_tier
        caps = {
            "hld.md": 45 if doc_tier == "M" else 95,
            "lld.md": 110,
            "contract-ledger.md": 85,
            "development-plan.md": 55,
        }
        line_cnt = len(txt.splitlines())
        if bname in caps and line_cnt > caps[bname]:
            over_budget.append(f"{bname}={line_cnt}L>{caps[bname]}L")
        for block in re.findall(r"```mermaid(.*?)```", txt, re.S):
            if re.search(r"</?(br|b|i|div|span|p)\b", block, re.I):
                bad_html.append(bname)
    note = f"pending={', '.join(pending)}" if pending else "all APPROVED"
    if bad_html:
        add("DesignDocs", "FAIL", f"raw HTML in Mermaid: {', '.join(sorted(set(bad_html)))}")
    elif over_budget:
        add("DesignDocs", "WARN", f"soft line cap exceeded ({', '.join(over_budget)}); {note}")
    else:
        add("DesignDocs", "PASS", f"Mermaid & line caps clean; {note}")
else:
    add("DesignDocs", "SKIP", "no --design-dir passed")

# 8. Modular Agent & Skill Config Integrity
agent_issues = []
skills_cfg = ".agents/skills.json"
skill_files = set(glob.glob(".agents/skills/*/SKILL.md"))
if os.path.isfile(skills_cfg):
    try:
        cfg = json.load(open(skills_cfg, encoding="utf-8"))
        for ent in cfg.get("entries", []):
            ep = ent.get("path", "")
            if not os.path.isdir(ep):
                agent_issues.append(f"missing skill dir {ep}")
            else:
                skill_files.update(glob.glob(os.path.join(ep, "*", "SKILL.md")))
    except Exception as exc:
        agent_issues.append(f"skills.json: {exc}")
for sm in sorted(skill_files):
    stxt = open(sm, encoding="utf-8").read()
    if not (re.search(r"^name:\s*\S+", stxt, re.M) and re.search(r"^description:", stxt, re.M)):
        agent_issues.append(f"bad frontmatter {sm}")
    for rel in re.findall(r"\]\((\.\./[^)#]+)\)", stxt):
        target = os.path.normpath(os.path.join(os.path.dirname(sm), rel))
        if not os.path.exists(target):
            agent_issues.append(f"broken link in {sm}: {rel}")
for af in sorted(glob.glob(".agents/agents/*.md")):
    atxt = open(af, encoding="utf-8").read()
    for ref in re.findall(r"\.agents/skills/[A-Za-z0-9_./-]+SKILL\.md", atxt):
        if not os.path.isfile(ref):
            agent_issues.append(f"broken ref in {os.path.basename(af)}: {ref}")
if agent_issues:
    add("AgentConfig", "FAIL", "; ".join(agent_issues[:4]))
else:
    add("AgentConfig", "PASS", f"skills.json valid; {len(skill_files)} modular skills; all refs & links ok")

print(f"=== verify-gates ({stack} @ {curr_head}) ===")
for name, status, detail in results:
    print(f"[{status:4s}] {name:12s} | {detail}")
sys.exit(1 if fails else 0)
PY
}

compute_worktree_hash() {
    python3 - "${REPO_ROOT}" "${CACHE_DIR}" <<'PY'
import hashlib, os, subprocess, sys
repo_root, cache_dir = sys.argv[1], os.path.realpath(sys.argv[2])
def git_bytes(*args):
    r = subprocess.run(["git", "-c", "color.ui=false", *args], cwd=repo_root, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    return r.stdout if r.returncode == 0 else b""
head = git_bytes("rev-parse", "HEAD").strip() or b"no-git"
diff = git_bytes("diff", "--no-ext-diff", "--binary", "HEAD") if head != b"no-git" else b""
h = hashlib.sha256(b"HEAD:" + head + b"\0DIFF:" + diff + b"\0UNTRACKED:")
for raw in sorted(p for p in git_bytes("ls-files", "--others", "--exclude-standard", "-z").split(b"\0") if p):
    rel = raw.decode("utf-8", "surrogateescape")
    full = os.path.join(repo_root, rel)
    real = os.path.realpath(full)
    if rel == ".agents/cache" or rel.startswith(".agents/cache/") or real == cache_dir or real.startswith(cache_dir + os.sep):
        continue
    data = os.readlink(full).encode("utf-8", "surrogateescape") if os.path.islink(full) else (open(full, "rb").read() if os.path.isfile(full) else b"")
    h.update(raw + b"\0" + str(len(data)).encode("ascii") + b"\0" + data)
print(h.hexdigest())
PY
}

read_cached_hash() {
    local key="${1:-}" line val=""
    [[ -f "${LAST_VERIFIED_FILE}" && -n "${key}" ]] || return 0
    while IFS= read -r line || [[ -n "${line}" ]]; do
        case "${line}" in
            "${key}="*) val="${line#*=}"; val="${val%$'\r'}" ;;
        esac
    done < "${LAST_VERIFIED_FILE}"
    printf '%s' "${val}"
}

write_cached_hash() {
    local target_key="${1:-}" target_hash="${2:-}"
    local fmt_h test_h cov_h bruno_h tmp_file="${LAST_VERIFIED_FILE}.tmp.$$"
    mkdir -p "${CACHE_DIR}"
    fmt_h="$(read_cached_hash "FORMAT_HASH")"
    test_h="$(read_cached_hash "TEST_HASH")"
    cov_h="$(read_cached_hash "COVERAGE_HASH")"
    bruno_h="$(read_cached_hash "BRUNO_CI_HASH")"
    case "${target_key}" in
        FORMAT_HASH) fmt_h="${target_hash}" ;;
        TEST_HASH) test_h="${target_hash}" ;;
        COVERAGE_HASH) cov_h="${target_hash}" ;;
        BRUNO_CI_HASH) bruno_h="${target_hash}" ;;
        *) return 0 ;;
    esac
    {
        if [[ -n "${fmt_h}" ]]; then printf 'FORMAT_HASH=%s\n' "${fmt_h}"; fi
        if [[ -n "${test_h}" ]]; then printf 'TEST_HASH=%s\n' "${test_h}"; fi
        if [[ -n "${cov_h}" ]]; then printf 'COVERAGE_HASH=%s\n' "${cov_h}"; fi
        if [[ -n "${bruno_h}" ]]; then printf 'BRUNO_CI_HASH=%s\n' "${bruno_h}"; fi
        printf 'UPDATED_AT=%s\n' "$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
    } > "${tmp_file}"
    mv -f "${tmp_file}" "${LAST_VERIFIED_FILE}"
}

if [[ "${MODE}" == "prepare-review" ]]; then
    mkdir -p "${CACHE_DIR}"
    QUICK_RC=0
    QUICK_OUT="$(run_quick_checks 2>&1)" || QUICK_RC=$?
    python3 - "${REVIEW_PACKET_FILE}" "${CURR_HEAD}" "${DIFF_BASE}" "${DESIGN_DIR}" "${CACHE_DIR}" "${QUICK_OUT}" <<'PY'
import datetime, os, re, subprocess, sys

out_path, curr_head, diff_base, design_dir, cache_dir, quick_out = sys.argv[1:7]
real_cache = os.path.realpath(cache_dir)
ts = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
lock_names = {"package-lock.json", "yarn.lock", "pnpm-lock.yaml", "poetry.lock", "Cargo.lock", "go.sum", "gradle.lockfile"}
bin_exts = {".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".pdf", ".jar", ".class", ".zip", ".gz", ".tar"}

def is_excluded(rel):
    rel = rel.strip().lstrip("./")
    if not rel or rel == ".agents/cache" or rel.startswith(".agents/cache/"):
        return True
    full_real = os.path.realpath(rel)
    if full_real == real_cache or full_real.startswith(real_cache + os.sep):
        return True
    base = os.path.basename(rel)
    if base in lock_names or base.endswith((".lock", "-lock.json", "-lock.yaml")):
        return True
    return os.path.splitext(base.lower())[1] in bin_exts

def git_text(*args):
    r = subprocess.run(["git", "-c", "color.ui=false", *args], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, errors="replace")
    return r.stdout if r.returncode == 0 else ""

status_raw = [ln for ln in git_text("status", "--short").splitlines() if ln.strip()]
status_kept = [ln for ln in status_raw if not is_excluded(ln[3:].split(" -> ")[-1])]
stat_out = git_text("diff", "--no-color", "--stat", diff_base).strip()

diff_chunks = []
curr_chunk, keep_chunk = [], False
for ln in git_text("diff", "--no-color", "--unified=3", diff_base).splitlines():
    if ln.startswith("diff --git "):
        if curr_chunk and keep_chunk:
            diff_chunks.extend(curr_chunk)
        curr_chunk = [ln]
        m = re.match(r"^diff --git a/(.+?) b/(.+)$", ln)
        keep_chunk = bool(m and not is_excluded(m.group(2)))
    elif curr_chunk:
        curr_chunk.append(ln)
if curr_chunk and keep_chunk:
    diff_chunks.extend(curr_chunk)

untracked_raw = subprocess.run(["git", "ls-files", "--others", "--exclude-standard", "-z"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL).stdout
for raw in sorted(p for p in untracked_raw.split(b"\0") if p):
    rel = raw.decode("utf-8", "replace")
    if is_excluded(rel) or not os.path.isfile(rel):
        continue
    data = open(rel, "rb").read()
    if b"\0" in data[:4096]:
        continue
    u_lines = data.decode("utf-8", "replace").splitlines()
    diff_chunks.extend([f"diff --git a/{rel} b/{rel}", "new file (untracked)", "--- /dev/null", f"+++ b/{rel}", f"@@ -0,0 +1,{len(u_lines)} @@"])
    diff_chunks.extend(f"+{u}" for u in u_lines)

total_diff = len(diff_chunks)
shown_diff = diff_chunks[:600]
diff_status = "EMPTY_DIFF" if total_diff == 0 else ("TRUNCATED" if total_diff > 600 else "COMPLETE")

pkt = [
    "---",
    f"generated_at: {ts}",
    f"head_sha: {curr_head}",
    f"diff_base: {diff_base}",
    f"design_dir: {design_dir or 'none'}",
    f"diff_status: {diff_status}",
    f"diff_lines: {len(shown_diff)}/{total_diff}",
    "---",
    f"# Phase 3b Review Packet (`{diff_base}` -> working tree @ `{curr_head}`)",
    "",
    "## 1. Quick Gates Summary",
    "```text",
    quick_out.strip(),
    "```",
    "",
    f"## 2. Dirty & Untracked Files ({len(status_kept)})",
    "```text",
    "\n".join(status_kept) if status_kept else "clean",
    "```",
    "",
    "## 3. Diff Stat",
    "```text",
    stat_out if stat_out else "(no tracked diff against base)",
    "```",
    "",
    f"## 4. Filtered Unified Diff (`DIFF_STATUS: {diff_status}`)",
]
if total_diff == 0:
    pkt.append("`DIFF_STATUS: EMPTY_DIFF` — zero tracked or untracked source/governance deltas.")
else:
    pkt.append("```diff")
    pkt.extend(shown_diff)
    pkt.append("```")
    if total_diff > 600:
        pkt.append(f"`[TRUNCATED at 600 of {total_diff} diff lines — read_file line-ranges on demand]`")

norm_lines = [
    re.sub(r"^\t+", lambda m: "    " * len(m.group(0)), ln.rstrip(" \t\r"))
    for ln in "\n".join(pkt).splitlines()
]
content = "\n".join(norm_lines) + "\n"
with open(out_path, "w", encoding="utf-8") as fh:
    fh.write(content)
pkt_lines = content.count("\n")
print(f"REVIEW PACKET OK: {out_path} ({pkt_lines} lines, diff={len(shown_diff)}/{total_diff}, status={diff_status})")
PY
    if [[ "${QUICK_RC}" -ne 0 ]]; then
        echo "WARN: review packet written with failing quick gates (exit=${QUICK_RC})"
        exit "${QUICK_RC}"
    fi
    exit 0
fi

if [[ "${MODE}" == "release" ]]; then
    E2E_ARGS=(--base "${DIFF_BASE}")
    if [[ "${FORCE_RUN}" == "true" ]]; then E2E_ARGS+=(--force); fi
    if [[ -n "${DESIGN_DIR}" ]]; then E2E_ARGS+=(--design-dir "${DESIGN_DIR}"); fi
    if [[ "${SKIP_COVERAGE}" == "true" ]]; then E2E_ARGS+=(--skip-coverage); fi
    if [[ "${SKIP_BRUNO}" == "true" ]]; then E2E_ARGS+=(--skip-bruno); fi
    if [[ "${SKIP_DEPLOY}" == "true" ]]; then E2E_ARGS+=(--skip-deploy); fi
    exec "${REPO_ROOT}/.agents/scripts/run-e2e-flow.sh" "${E2E_ARGS[@]}"
fi

run_quick_checks || FAILS=$((FAILS + 1))

if [[ "${MODE}" == "slice" || "${MODE}" == "full" ]]; then
    FMT_CMD="${GATE_FORMAT_CMD:-}"
    TEST_CMD="${GATE_TEST_CMD:-}"
    COV_CMD="${GATE_COVERAGE_CMD:-}"
    BRUNO_CMD="${GATE_BRUNO_CMD:-}"

    case "${STACK}" in
        gradle)
            : "${FMT_CMD:=./gradlew spotlessCheck --console=plain --quiet}"
            : "${TEST_CMD:=./gradlew test --console=plain --quiet}"
            : "${COV_CMD:=./gradlew jacocoTestCoverageVerification --console=plain --quiet}"
            ;;
        maven)
            : "${FMT_CMD:=./mvnw checkstyle:check -q}"
            : "${TEST_CMD:=./mvnw test -q}"
            : "${COV_CMD:=./mvnw verify -q}"
            ;;
        node)
            : "${FMT_CMD:=npm run lint --silent}"
            : "${TEST_CMD:=npm test --silent}"
            : "${COV_CMD:=npm run test:coverage --silent}"
            ;;
        python)
            : "${FMT_CMD:=ruff check .}"
            : "${TEST_CMD:=pytest -q}"
            : "${COV_CMD:=pytest --cov --cov-fail-under=95 -q}"
            ;;
        go)
            : "${FMT_CMD:=go vet ./...}"
            : "${TEST_CMD:=go test ./...}"
            : "${COV_CMD:=go test -cover ./...}"
            ;;
    esac
    if [[ -z "${BRUNO_CMD}" && -f "regression.sh" ]]; then
        BRUNO_CMD="./regression.sh ci"
    fi

    WORKTREE_HASH="$(compute_worktree_hash)"

    run_step() {
        local label="$1" cmd="$2" cache_key="${3:-}" log_file="${CACHE_DIR}/${1}.log"
        mkdir -p "${CACHE_DIR}"
        if [[ -z "${cmd}" ]]; then
            printf '[SKIP] %-12s | not configured\n' "${label}"
            return 0
        fi
        if [[ "${FORCE_RUN}" == "false" && -n "${cache_key}" && "$(read_cached_hash "${cache_key}")" == "${WORKTREE_HASH}" ]]; then
            printf '[PASS] %-12s | cached (unchanged tree %s)\n' "${label}" "${WORKTREE_HASH:0:8}"
            return 0
        fi
        if eval "${cmd}" >"${log_file}" 2>&1; then
            local tail_info
            tail_info="$(tail -n 1 "${log_file}" 2>/dev/null | cut -c1-100 || true)"
            if [[ -n "${cache_key}" ]]; then
                WORKTREE_HASH="$(compute_worktree_hash)"
                write_cached_hash "${cache_key}" "${WORKTREE_HASH}"
            fi
            printf '[PASS] %-12s | %s\n' "${label}" "${tail_info:-ok}"
            return 0
        fi
        printf '[FAIL] %-12s | see %s (last 5 lines below)\n' "${label}" "${log_file}"
        tail -n 5 "${log_file}"
        FAILS=$((FAILS + 1))
    }

    run_filtered_test() {
        local log_file="${CACHE_DIR}/TestFilter.log" tail_info=""
        local -a cmd=()
        mkdir -p "${CACHE_DIR}"
        case "${STACK}" in
            gradle) cmd=(./gradlew test --tests "${TEST_FILTER}" --console=plain --quiet) ;;
            maven)  cmd=(./mvnw test "-Dtest=${TEST_FILTER}" -q) ;;
            node)   cmd=(npm test --silent -- "${TEST_FILTER}") ;;
            python) cmd=(pytest -q -k "${TEST_FILTER}") ;;
            go)     cmd=(go test -run "${TEST_FILTER}" ./...) ;;
            *) printf '[SKIP] %-12s | unsupported stack (%s)\n' "TestFilter" "${STACK}"; return 0 ;;
        esac
        if "${cmd[@]}" >"${log_file}" 2>&1; then
            tail_info="$(tail -n 1 "${log_file}" 2>/dev/null | cut -c1-80 || true)"
            printf '[PASS] %-12s | filter=%s (%s) [TEST_HASH preserved]\n' "TestFilter" "${TEST_FILTER}" "${tail_info:-ok}"
            return 0
        fi
        printf '[FAIL] %-12s | filter=%s; see %s\n' "TestFilter" "${TEST_FILTER}" "${log_file}"
        tail -n 3 "${log_file}"
        FAILS=$((FAILS + 1))
    }

    run_step "Format" "${FMT_CMD}" "FORMAT_HASH"
    if [[ -n "${TEST_FILTER}" ]]; then
        run_filtered_test
    else
        run_step "Test" "${TEST_CMD}" "TEST_HASH"
    fi
    if [[ "${MODE}" == "full" ]]; then
        if [[ "${SKIP_COVERAGE}" == "true" ]]; then
            printf '[SKIP] %-12s | --skip-coverage set\n' "Coverage"
        else
            run_step "Coverage" "${COV_CMD}" "COVERAGE_HASH"
        fi
        if [[ "${SKIP_BRUNO}" == "true" ]]; then
            printf '[SKIP] %-12s | --skip-bruno set\n' "Bruno"
        else
            run_step "Bruno" "${BRUNO_CMD}" "BRUNO_CI_HASH"
        fi
    fi
fi

if [[ "${FAILS}" -gt 0 ]]; then
    echo "RESULT: FAIL (${FAILS} gate failure(s))"
    exit 1
fi
echo "RESULT: PASS"
