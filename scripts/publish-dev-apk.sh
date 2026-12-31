#!/usr/bin/env bash
# Puts the DEV APK on GitHub Releases, so one link always gives the newest APK:
#   https://github.com/<owner>/<repo>/releases/latest/download/RideBooking.apk
#   https://github.com/<owner>/<repo>/releases/latest/download/latest.json   (version, build, link, SHA-256)
# The backend reads latest.json (Super Admin settings app.release_feed.*), so nobody types these values per build.
#
# Usage: publish-dev-apk.sh <apk file> <version> <build number> <commit>
# Needs: gh with GH_TOKEN (contents: write), jq, GITHUB_REPOSITORY. Optional: RELEASE_NOTES (shown to app users).
set -euo pipefail

apk="$1"; version="$2"; build="$3"; commit="$4"
repo="${GITHUB_REPOSITORY:?}"
notes="${RELEASE_NOTES:-}"
base="https://github.com/$repo/releases/latest/download"
tag="dev-build-$build"

[ -s "$apk" ] || { echo "::error::APK not found: $apk"; exit 1; }
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "::error::Wrong version: $version"; exit 1; }
[[ "$build" =~ ^[0-9]+$ ]] || { echo "::error::Wrong build number: $build"; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp "$apk" "$work/RideBooking.apk"
sha=$(sha256sum "$work/RideBooking.apk" | awk '{print $1}')
jq -n --arg version "$version" --argjson build "$build" --arg url "$base/RideBooking.apk" --arg sha "$sha" --arg notes "$notes" \
  '{version: $version, build: $build, apkUrl: $url, sha256: $sha, releaseNotes: $notes}' > "$work/latest.json"
{
  echo "DEV testing app, version $version, build $build."
  if [ -n "$notes" ]; then printf '\n%s\n' "$notes"; fi
  printf '\nSHA-256: `%s`\n' "$sha"
} > "$work/body.md"

# A re-run of an older build must not become "latest" again.
newest=$(gh api "repos/$repo/releases?per_page=100" --jq '.[] | select(.draft | not) | .tag_name' |
  sed -n 's/^dev-build-\([0-9][0-9]*\)$/\1/p' | sort -n | tail -1)
latest=true
if [ -n "$newest" ] && [ "$newest" -gt "$build" ]; then
  latest=false
  echo "::warning::Build $newest is already published, so build $build is not marked as the newest"
fi

if gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
  # Same run started again: replace its files.
  gh release upload "$tag" "$work/RideBooking.apk" "$work/latest.json" --clobber --repo "$repo"
  gh release edit "$tag" --draft=false --latest="$latest" --notes-file "$work/body.md" --repo "$repo"
else
  # gh uploads the files to a draft and publishes it last, so the link never points to a half-uploaded APK.
  gh release create "$tag" "$work/RideBooking.apk" "$work/latest.json" --repo "$repo" --target "$commit" \
    --title "RideBooking DEV $version (build $build)" --notes-file "$work/body.md" --latest="$latest"
fi

{
  echo "## APK published"
  echo "Permanent link (always the newest APK): $base/RideBooking.apk"
  echo ""
  echo "Nothing to set per build when **app.release_feed.enabled** is true in Admin > System Configuration (APP)."
  echo ""
  echo "| Setting (only when the feed is off) | Value |"
  echo "|---|---|"
  echo "| app.latest_version | \`$version\` |"
  echo "| app.latest_build | \`$build\` |"
  echo "| app.apk_url (never changes) | \`$base/RideBooking.apk\` |"
  echo "| app.apk_sha256 | \`$sha\` |"
  echo "| app.min_build (optional, force update) | \`$build\` |"
} | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
