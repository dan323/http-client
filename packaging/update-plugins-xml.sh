#!/usr/bin/env bash
# Writes updatePlugins.xml, the file that makes the IntelliJ plugin update itself from a custom plugin repository.
# Usage: packaging/update-plugins-xml.sh VERSION PLUGIN_ZIP REPOSITORY OUT_FILE
#   VERSION      for example 1.0.1 (no leading v; a suffix such as 1.1.0-rc1 is allowed)
#   PLUGIN_ZIP   the plugin zip as attached to the release (http-client-intellij-plugin-VERSION.zip)
#   REPOSITORY   the GitHub repository, for example dan323/http-client
#   OUT_FILE     where to write the XML
# The IDE reads the file at https://github.com/REPOSITORY/releases/latest/download/updatePlugins.xml, which GitHub
# redirects to the file attached to the latest final release, so a pre-release is never offered.
# Run by the "cli-and-plugin" job of .github/workflows/release.yml; also usable by hand.
set -euo pipefail

version=${1:?version}
zip=${2:?plugin zip}
repo=${3:?repository}
out=${4:?output file}

if ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
  echo "version must look like 1.2.3: $version" >&2
  exit 1
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
unzip -q "$zip" -d "$work"
# Several jars match (one holds only the searchable options): use the one that has the descriptor.
descriptor=""
for jar in "$work"/*/lib/intellij-plugin-*.jar; do
  if descriptor=$(unzip -p "$jar" META-INF/plugin.xml 2>/dev/null); then break; fi
done

# The IDE range comes from the plugin descriptor the build wrote, so the two cannot drift apart.
id=$(printf '%s' "$descriptor" | sed -nE 's#.*<id>([^<]+)</id>.*#\1#p' | head -n1)
name=$(printf '%s' "$descriptor" | sed -nE 's#.*<name>([^<]+)</name>.*#\1#p' | head -n1)
since=$(printf '%s' "$descriptor" | sed -nE 's#.*since-build="([^"]+)".*#\1#p' | head -n1)
until=$(printf '%s' "$descriptor" | sed -nE 's#.*until-build="([^"]+)".*#\1#p' | head -n1)
if [ -z "$id" ] || [ -z "$name" ] || [ -z "$since" ]; then
  echo "could not read id, name and since-build from the plugin descriptor in $zip" >&2
  exit 1
fi
range="since-build=\"$since\""
if [ -n "$until" ]; then range="$range until-build=\"$until\""; fi

cat > "$out" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<plugins>
  <plugin id="$id" url="https://github.com/$repo/releases/download/v$version/http-client-intellij-plugin-$version.zip" version="$version">
    <idea-version $range/>
    <name>$name</name>
    <description>Run requests from .http files in any IntelliJ-based IDE. Not affiliated with JetBrains.</description>
  </plugin>
</plugins>
XML
