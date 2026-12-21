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
url="https://github.com/$GITHUB_REPOSITORY/releases/latest/download/TerminalWidget.apk"
digest=$(gh api "$repo/releases/tags/$tag" --jq '.assets[] | select(.name == "TerminalWidget.apk") | .digest')
for attempt in {1..10}; do
  if curl --fail --silent --show-error --location --max-time 60 "$url" -o downloaded.apk &&
     [[ "sha256:$(sha256sum downloaded.apk | cut -d' ' -f1)" == "$digest" ]]; then
    echo "[$tag · TerminalWidget.apk]($url)" | tee -a "$GITHUB_STEP_SUMMARY"
    exit 0
  fi
  sleep 6
done
echo "::error::Latest APK could not be verified"
exit 1
