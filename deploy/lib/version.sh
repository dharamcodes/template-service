#!/usr/bin/env bash
# ==============================================================================
# Template Service - Semantic Version & SNAPSHOT Lifecycle Library
# Portable across macOS (BSD) and Linux (GNU).
# ==============================================================================

# shellcheck disable=SC2034
readonly TEMPLATE_SEMVER_REGEX='^([0-9]+)\.([0-9]+)\.([0-9]+)(-SNAPSHOT)?$'

version_parse() {
    local input="$1"
    if [[ ! "${input}" =~ ${TEMPLATE_SEMVER_REGEX} ]]; then
        return 1
    fi
    VER_MAJOR="${BASH_REMATCH[1]}"
    VER_MINOR="${BASH_REMATCH[2]}"
    VER_PATCH="${BASH_REMATCH[3]}"
    VER_BASE="${VER_MAJOR}.${VER_MINOR}.${VER_PATCH}"
    if [[ -n "${BASH_REMATCH[4]:-}" ]]; then
        VER_IS_SNAPSHOT="true"
    else
        VER_IS_SNAPSHOT="false"
    fi
    return 0
}

version_read_gradle() {
    local gradle_file="$1"
    if [[ ! -f "${gradle_file}" ]]; then
        echo "ERROR: build.gradle not found at '${gradle_file}'" >&2
        return 1
    fi
    local extracted
    extracted="$(awk '
        match($0, /^[[:space:]]*version[[:space:]]*=[[:space:]]*["\x27]([^"\x27]+)["\x27]/, m) {
            print m[1]; exit
        }
    ' "${gradle_file}" 2>/dev/null || true)"

    # Fallback for BSD awk (macOS) where 3-arg match() is unavailable
    if [[ -z "${extracted}" ]]; then
        extracted="$(sed -nE "s/^[[:space:]]*version[[:space:]]*=[[:space:]]*['\"]([^'\"]+)['\"].*/\1/p" "${gradle_file}" | head -n 1)"
    fi

    if [[ -z "${extracted}" ]]; then
        echo "ERROR: Could not parse project version from '${gradle_file}'" >&2
        return 1
    fi
    if ! version_parse "${extracted}"; then
        echo "ERROR: Version '${extracted}' in '${gradle_file}' is not valid SemVer (expected X.Y.Z or X.Y.Z-SNAPSHOT)" >&2
        return 1
    fi
    printf '%s\n' "${extracted}"
}

version_compute() {
    local current="$1"
    local profile="$2"       # dev | prod
    local bump="${3:-none}"  # none | patch | minor | major | custom
    local custom="${4:-}"

    if ! version_parse "${current}"; then
        echo "ERROR: Invalid current version '${current}'" >&2
        return 1
    fi

    local major="${VER_MAJOR}"
    local minor="${VER_MINOR}"
    local patch="${VER_PATCH}"

    case "${profile}" in
        dev)
            case "${bump}" in
                none)
                    printf '%s.%s.%s-SNAPSHOT\n' "${major}" "${minor}" "${patch}"
                    ;;
                patch)
                    printf '%s.%s.%s-SNAPSHOT\n' "${major}" "${minor}" "$((patch + 1))"
                    ;;
                minor)
                    printf '%s.%s.0-SNAPSHOT\n' "${major}" "$((minor + 1))"
                    ;;
                major)
                    printf '%s.0.0-SNAPSHOT\n' "$((major + 1))"
                    ;;
                custom)
                    if ! version_parse "${custom}"; then
                        echo "ERROR: Custom dev version '${custom}' must match X.Y.Z or X.Y.Z-SNAPSHOT" >&2
                        return 1
                    fi
                    printf '%s-SNAPSHOT\n' "${VER_BASE}"
                    ;;
                *)
                    echo "ERROR: Unsupported version bump '${bump}'" >&2
                    return 1
                    ;;
            esac
            ;;
        prod)
            case "${bump}" in
                none)
                    # Convert X.Y.Z-SNAPSHOT -> X.Y.Z (or preserve release X.Y.Z)
                    printf '%s.%s.%s\n' "${major}" "${minor}" "${patch}"
                    ;;
                patch)
                    printf '%s.%s.%s\n' "${major}" "${minor}" "$((patch + 1))"
                    ;;
                minor)
                    printf '%s.%s.0\n' "${major}" "$((minor + 1))"
                    ;;
                major)
                    printf '%s.0.0\n' "$((major + 1))"
                    ;;
                custom)
                    if ! version_parse "${custom}" || [[ "${VER_IS_SNAPSHOT}" == "true" ]]; then
                        echo "ERROR: Production version '${custom}' must be a release SemVer (X.Y.Z, no -SNAPSHOT)" >&2
                        return 1
                    fi
                    printf '%s\n' "${VER_BASE}"
                    ;;
                *)
                    echo "ERROR: Unsupported version bump '${bump}'" >&2
                    return 1
                    ;;
            esac
            ;;
        *)
            echo "ERROR: Unsupported profile '${profile}' (expected dev or prod)" >&2
            return 1
            ;;
    esac
}

version_next_dev_snapshot() {
    local release_version="$1"
    if ! version_parse "${release_version}"; then
        echo "ERROR: Invalid release version '${release_version}'" >&2
        return 1
    fi
    printf '%s.%s.%s-SNAPSHOT\n' "${VER_MAJOR}" "${VER_MINOR}" "$((VER_PATCH + 1))"
}

version_write_gradle() {
    local gradle_file="$1"
    local new_version="$2"
    local dry_run="${3:-false}"

    if ! version_parse "${new_version}"; then
        echo "ERROR: Refusing to write invalid SemVer '${new_version}' to '${gradle_file}'" >&2
        return 1
    fi

    local current_version
    current_version="$(version_read_gradle "${gradle_file}")"
    if [[ "${current_version}" == "${new_version}" ]]; then
        return 0
    fi

    if [[ "${dry_run}" == "true" ]]; then
        log_info "[DRY-RUN] Would update ${gradle_file}: version '${current_version}' -> '${new_version}'"
        return 0
    fi

    local tmp_file
    tmp_file="$(mktemp "${gradle_file}.tmp.XXXXXX")"
    awk -v new_ver="${new_version}" '
        !replaced && /^[[:space:]]*version[[:space:]]*=[[:space:]]*["\x27][^"\x27]+["\x27]/ {
            sub(/["\x27][^"\x27]+["\x27]/, "\x27" new_ver "\x27")
            replaced = 1
        }
        { print }
        END {
            if (!replaced) {
                exit 2
            }
        }
    ' "${gradle_file}" > "${tmp_file}" || {
        rm -f "${tmp_file}"
        echo "ERROR: Failed to update version line in '${gradle_file}'" >&2
        return 1
    }

    mv "${tmp_file}" "${gradle_file}"

    local verified
    verified="$(version_read_gradle "${gradle_file}")"
    if [[ "${verified}" != "${new_version}" ]]; then
        echo "ERROR: Post-write verification failed: expected '${new_version}', found '${verified}'" >&2
        return 1
    fi
    log_success "Updated build.gradle version: ${current_version} -> ${new_version}"
}

version_prompt_dev_selection() {
    local current="$1"
    version_parse "${current}" || return 1

    local keep_ver patch_ver minor_ver major_ver
    keep_ver="$(version_compute "${current}" dev none)"
    patch_ver="$(version_compute "${current}" dev patch)"
    minor_ver="$(version_compute "${current}" dev minor)"
    major_ver="$(version_compute "${current}" dev major)"

    printf '\n' >&2
    printf 'Current build.gradle version: %s\n' "${current}" >&2
    printf 'Dev SNAPSHOT version options:\n' >&2
    printf '  [1] Keep current SNAPSHOT  -> %s (default, no version bump)\n' "${keep_ver}" >&2
    printf '  [2] Bump patch SNAPSHOT    -> %s\n' "${patch_ver}" >&2
    printf '  [3] Bump minor SNAPSHOT    -> %s\n' "${minor_ver}" >&2
    printf '  [4] Bump major SNAPSHOT    -> %s\n' "${major_ver}" >&2
    printf '  [5] Custom SNAPSHOT (X.Y.Z-SNAPSHOT)\n' >&2
    printf 'Select option [1]: ' >&2

    local choice=""
    read -r choice || choice="1"
    case "${choice:-1}" in
        1|k|K|keep)
            printf '%s\n' "${keep_ver}"
            ;;
        2|p|P|patch)
            printf '%s\n' "${patch_ver}"
            ;;
        3|m|minor)
            printf '%s\n' "${minor_ver}"
            ;;
        4|M|major)
            printf '%s\n' "${major_ver}"
            ;;
        5|c|C|custom)
            printf 'Enter custom version (e.g. 1.2.0 or 1.2.0-SNAPSHOT): ' >&2
            local custom_input=""
            read -r custom_input || return 1
            version_compute "${current}" dev custom "${custom_input}"
            ;;
        *)
            echo "ERROR: Invalid selection '${choice}'" >&2
            return 1
            ;;
    esac
}
