#!/usr/bin/env bash
# scripts/check-contract-version.sh — the release's major.minor must be the
# pinned API contract's, and only a major bump may remove a public symbol.
#
# Usage: scripts/check-contract-version.sh X.Y.Z   (or vX.Y.Z, or a prerelease)
#
# The SDK shares its major.minor with the Poli Page API, so a release X.Y.z
# must pass the API contract X.Y. This reads the contract commit pinned in
# api-contract.pin (never its `vX.Y.Z` label; every workflow reads that
# file), lists the contract repository's tags, and fails unless
# that commit carries a stable tag vX.Y.Z with the release's major.minor.
# Patch numbers are free.
#
# Then, unless the version is a major bump over the last release below it (a
# minor bump while on 0.x), it builds the SDK and fails if a public symbol of
# that release's jar is gone (RemovedSymbols.java, under src/test/java).
#
# Run by the Release workflow's verify job, and by hand before tagging.
# API_CONTRACT_REMOTE overrides the contract repository (to try the script
# against a local one). SDK_REPOSITORY overrides the Maven repository the
# last release is read from, and SDK_CLASSPATH the build: the SDK's classes
# and dependencies, in place of running Maven.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REMOTE="${API_CONTRACT_REMOTE:-https://github.com/poli-page/api-contract.git}"
REPOSITORY="${SDK_REPOSITORY:-https://repo1.maven.org/maven2}"

fail() { echo "check-contract-version: $1" >&2; exit 1; }

[ "$#" -eq 1 ] || fail "usage: $(basename "$0") X.Y.Z"
version="${1#v}"
if ! [[ "$version" =~ ^(([0-9]+)\.([0-9]+)\.[0-9]+)(-[A-Za-z0-9.-]+)?$ ]]; then
    fail "release version '$1' is not X.Y.Z"
fi
core="${BASH_REMATCH[1]}"
major="${BASH_REMATCH[2]}"
minor="${BASH_REMATCH[3]}"
release_minor="$major.$minor"

# The first line of api-contract.pin: "<40-hex commit> vX.Y.Z", read by every workflow that runs the contract.
contract_sha="$(sed -n '1s/^\([0-9a-f]\{40\}\) v[0-9][0-9A-Za-z.-]*$/\1/p' "$REPO_ROOT/api-contract.pin" 2>/dev/null || true)"
[ -n "$contract_sha" ] || fail "api-contract.pin: the first line must be '<40-hex commit> vX.Y.Z'"

tags="$(git ls-remote --tags "$REMOTE")" || fail "cannot list the tags of $REMOTE"

# An annotated tag is listed twice: its own object, then `^{}` with the commit
# it points at. A lightweight tag is listed once, with its commit.
stable_tags="$(
    awk -v sha="$contract_sha" '$1 == sha { ref = $2; sub(/^refs\/tags\//, "", ref); sub(/\^\{\}$/, "", ref); print ref }' <<<"$tags" \
        | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sort -u -V || true
)"
short_sha="${contract_sha:0:8}"
if [ -z "$stable_tags" ]; then
    fail "release v$version needs the API contract v$release_minor.x, but the pinned contract commit $short_sha has no stable vX.Y.Z tag: pin a released contract"
fi

check_public_symbols() {
    local metadata last classpath removed
    metadata="$(curl -fsSL --retry 3 "$REPOSITORY/page/poli/sdk/maven-metadata.xml")" \
        || fail "cannot list the releases at $REPOSITORY"
    # The highest stable release below this version's X.Y.Z.
    last="$(
        { sed -n 's:.*<version>\([0-9]*\.[0-9]*\.[0-9]*\)</version>.*:\1:p' <<<"$metadata"; echo "$core"; } \
            | sort -u -V | awk -v core="$core" '$0 == core { print previous; exit } { previous = $0 }'
    )"
    if [ -z "$last" ]; then
        echo "No release below v$version: no public symbol to compare"
        return 0
    fi
    # While on 0.x, the minor is the major: see MIGRATION.md.
    [[ "$last" =~ ^([0-9]+)\.([0-9]+)\. ]]
    if [ "$major" -gt "${BASH_REMATCH[1]}" ] || { [ "$major" -eq 0 ] && [ "$minor" -gt "${BASH_REMATCH[2]}" ]; }; then
        echo "v$version is a major bump over v$last: public symbols may be removed"
        return 0
    fi

    scratch="$(mktemp -d)"
    trap 'rm -f "$scratch/released.jar" "$scratch/classpath"; rmdir "$scratch"' EXIT
    curl -fsSL --retry 3 -o "$scratch/released.jar" "$REPOSITORY/page/poli/sdk/$last/sdk-$last.jar" \
        || fail "cannot download the v$last jar from $REPOSITORY"
    classpath="${SDK_CLASSPATH:-}"
    if [ -z "$classpath" ]; then
        (cd "$REPO_ROOT" && ./mvnw -B -q compile dependency:build-classpath -Dmdep.outputFile="$scratch/classpath") \
            || fail "cannot build the SDK"
        classpath="$REPO_ROOT/target/classes:$(cat "$scratch/classpath")"
    fi
    removed="$(java -cp "$classpath" "$REPO_ROOT/src/test/java/page/poli/sdk/release/RemovedSymbols.java" "$scratch/released.jar")" \
        || fail "cannot compare the public symbols with v$last"
    if [ -n "$removed" ]; then
        echo "$removed" >&2
        fail "release v$version removes public symbols of v$last (listed above): keep them, or release a major version (a minor while on 0.x)"
    fi
    echo "Every public symbol of v$last is still there"
}

while IFS= read -r tag; do
    if [[ "$tag" =~ ^v([0-9]+)\.([0-9]+)\. ]] && [ "${BASH_REMATCH[1]}.${BASH_REMATCH[2]}" = "$release_minor" ]; then
        echo "API contract $tag ($short_sha) matches release v$version"
        check_public_symbols
        exit 0
    fi
done <<<"$stable_tags"

pinned="$(tr '\n' ' ' <<<"$stable_tags" | sed 's/ $//')"
# The newest of the commit's tags, which may carry two (an unchanged contract).
[[ "$(tail -n 1 <<<"$stable_tags")" =~ ^v([0-9]+)\.([0-9]+)\. ]]
fail "release v$version and the pinned API contract $pinned ($short_sha) differ in major.minor: pin the contract v$release_minor.x, or release v${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.x"
