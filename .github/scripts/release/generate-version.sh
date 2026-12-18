#!/usr/bin/env bash
#
# Validates and extracts semantic version details from git tags.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/../../.." && pwd)"

# Extract project version from build.gradle
GRADLE_VERSION=""
BUILD_GRADLE="${PROJECT_ROOT}/build.gradle"
if [[ -f "${BUILD_GRADLE}" ]]; then
    GRADLE_VERSION=$(sed -nE "s/^[[:space:]]*version[[:space:]]*=[[:space:]]*['\"]([^'\"]+)['\"].*/\1/p" "${BUILD_GRADLE}" | head -n 1)
fi

TAG_INPUT="${1:-}"
if [[ -z "${TAG_INPUT}" ]]; then
    TAG_INPUT="${GITHUB_REF_NAME:-}"
fi

# Semantic version regex: v?X.Y.Z(-prerelease)?
SEMVER_REGEX="^v?([0-9]+)\.([0-9]+)\.([0-9]+)(-[a-zA-Z0-9.]+)?$"

if [[ -n "${GRADLE_VERSION}" && ! "${GRADLE_VERSION}" =~ ${SEMVER_REGEX} ]]; then
    echo "ERROR: build.gradle version '${GRADLE_VERSION}' is not valid semver." >&2
    exit 1
fi

if [[ -z "${TAG_INPUT}" || ! "${TAG_INPUT}" =~ ${SEMVER_REGEX} ]]; then
    echo "ERROR: Invalid or missing semantic version tag '${TAG_INPUT}'." >&2
    echo "Tag must follow standard semver format: vMAJOR.MINOR.PATCH (e.g. v1.0.0, v2.1.3-rc1)" >&2
    exit 1
fi

if [[ "${TAG_INPUT}" == *-SNAPSHOT* || "${GRADLE_VERSION}" == *-SNAPSHOT* ]]; then
    echo "ERROR: Refusing to publish an official release for a SNAPSHOT version (tag='${TAG_INPUT}', gradle='${GRADLE_VERSION}')." >&2
    exit 1
fi

MAJOR="${BASH_REMATCH[1]}"
MINOR="${BASH_REMATCH[2]}"
PATCH="${BASH_REMATCH[3]}"
RAW_VERSION="${TAG_INPUT#v}"

echo "TAG=${TAG_INPUT}"
echo "VERSION=${RAW_VERSION}"
echo "GRADLE_VERSION=${GRADLE_VERSION}"
echo "MAJOR=${MAJOR}"
echo "MINOR=${MINOR}"
echo "PATCH=${PATCH}"
echo "MAJOR_MINOR=${MAJOR}.${MINOR}"

if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
    {
        echo "tag=${TAG_INPUT}"
        echo "version=${RAW_VERSION}"
        echo "gradle_version=${GRADLE_VERSION}"
        echo "major=${MAJOR}"
        echo "minor=${MINOR}"
        echo "patch=${PATCH}"
        echo "major_minor=${MAJOR}.${MINOR}"
    } >> "${GITHUB_OUTPUT}"
fi
