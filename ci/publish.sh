#!/usr/bin/env bash
set -euo pipefail
if ! [[ "$VERSION" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]; then
  echo "Only stable X.Y.Z versions are published."
  exit 0
fi
tag="v$VERSION"
repo="repos/$GITHUB_REPOSITORY"
latest=$(gh api --paginate "$repo/releases?per_page=100" --jq '.[] | select(.draft == false and .prerelease == false) | .tag_name' |
  sed -nE 's/^v([0-9]+\.[0-9]+\.[0-9]+)$/\1/p' | sort -V | tail -1)
if [[ -n "$latest" && "$(printf '%s\n' "$latest" "$VERSION" | sort -V | tail -1)" != "$VERSION" ]]; then
  echo "Skipping older version $VERSION"
  exit 0
fi
if [[ "$latest" != "$VERSION" ]]; then
  # An existing tag must point at the commit that passed the checks.
  if gh api "$repo/git/ref/tags/$tag" --silent 2>/dev/null; then
    [[ "$(gh api "$repo/commits/$tag" --jq .sha)" == "$GITHUB_SHA" ]]
  fi
  args=(--generate-notes)
  if [[ -s "release-notes/$VERSION.md" ]]; then args=(--notes-file "release-notes/$VERSION.md"); fi
  gh release create "$tag" TerminalWidget.apk --target "$GITHUB_SHA" --latest \
    --title "TerminalWidget für Android $VERSION" "${args[@]}"
fi
base="https://github.com/$GITHUB_REPOSITORY/releases"
url="$base/download/$tag/TerminalWidget.apk"
digest=$(gh api "$repo/releases/tags/$tag" --jq '.assets[] | select(.name == "TerminalWidget.apk") | .digest')
if [[ "$latest" != "$VERSION" ]]; then
  [[ "sha256:$(sha256sum TerminalWidget.apk | cut -d' ' -f1)" == "$digest" ]]
fi
for attempt in {1..10}; do
  if curl --fail --silent --show-error --location --max-time 60 "$url" -o downloaded.apk &&
     [[ "sha256:$(sha256sum downloaded.apk | cut -d' ' -f1)" == "$digest" ]] &&
     curl --fail --silent --show-error --location --max-time 60 "$base/latest/download/TerminalWidget.apk" -o latest.apk &&
     cmp -s downloaded.apk latest.apk; then
    echo "[$tag · TerminalWidget.apk]($url)" | tee -a "$GITHUB_STEP_SUMMARY"
    exit 0
  fi
  sleep 6
done
echo "::error::Versioned and latest APK downloads could not be verified"
exit 1
