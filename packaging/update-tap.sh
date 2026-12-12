#!/usr/bin/env bash
# Copies the Homebrew formulas of packaging/homebrew into a checkout of the tap, with the url and sha256 of a release.
# Usage: packaging/update-tap.sh VERSION ARCHIVE_DIR TAP_DIR
#   VERSION      for example 1.0.1 (no leading v)
#   ARCHIVE_DIR  holds httpc-VERSION.tar and httpc-mcp-VERSION.tar as attached to the release
#   TAP_DIR      a checkout of the tap repository (its Formula/ folder is written)
# Run by the "homebrew-tap" job of .github/workflows/release.yml; also usable by hand.
set -euo pipefail

version=${1:?version}
archives=${2:?archive dir}
tap=${3:?tap dir}
here=$(cd "$(dirname "$0")" && pwd)

if ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "version must look like 1.2.3 (a pre-release is not published to the tap): $version" >&2
  exit 1
fi

sha256() {
  if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

mkdir -p "$tap/Formula"
for name in httpc httpc-mcp; do
  archive="$archives/$name-$version.tar"
  [ -f "$archive" ] || { echo "missing $archive" >&2; exit 1; }
  sum=$(sha256 "$archive")
  out="$tap/Formula/$name.rb"
  cp "$here/homebrew/$name.rb" "$out"
  sed -E -i.bak \
    -e "s#^( *url \"https://github.com/dan323/http-client/releases/download/)v[^/]+/$name-[^\"]+\"#\1v$version/$name-$version.tar\"#" \
    -e "s#^( *sha256 \")[0-9a-f]{64}\"#\1$sum\"#" \
    "$out"
  rm -f "$out.bak"
  grep -q "v$version/$name-$version.tar" "$out" || { echo "url not updated in $out" >&2; exit 1; }
  grep -q "sha256 \"$sum\"" "$out" || { echo "sha256 not updated in $out" >&2; exit 1; }
  echo "$name $version $sum"
done
