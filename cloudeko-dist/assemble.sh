#!/bin/sh
# Assembles a platform's distribution folder in target/cloudeko-<PLATFORM>/, and its archive next to it. The folder
# has the launchers, services.yaml, the native binary target/cloudeko that mvn -Pnative package built, and the
# cloudeko-supervisor, cloudeko-artifacts, and cloudeko-kms binaries from their release archives, at the versions in
# the root pom.xml.
#
#   cloudeko-dist/assemble.sh linux-x64        (or linux-arm64, windows-x64)
set -eu

platform="${1:-}"
case "$platform" in
  linux-x64|linux-arm64) extension=""; archive_type=tar.gz ;;
  windows-x64) extension=".exe"; archive_type=zip ;;
  *) echo "The platform '$platform' is not linux-x64, linux-arm64, or windows-x64." >&2; exit 2 ;;
esac

module="$(cd "$(dirname "$0")" && pwd -P)"
binary="$module/target/cloudeko$extension"
[ -f "$binary" ] || { echo "$binary does not exist. Build it with mvn -Pnative package -pl cloudeko-dist -am." >&2; exit 1; }

folder="$module/target/cloudeko-$platform"
downloads="$module/target/downloads-$platform"
rm -rf "$folder" "$downloads"
mkdir -p "$folder/bin" "$downloads"
cp "$module/src/distribution/cloudeko" "$module/src/distribution/cloudeko.ps1" "$module/src/distribution/services.yaml" \
  "$folder/"
cp "$binary" "$folder/bin/"

for service in supervisor artifacts kms; do
  version="$(sed -n "s|.*<cloudeko-$service.version>\(.*\)</cloudeko-$service.version>.*|\1|p" "$module/../pom.xml")"
  [ -n "$version" ] || { echo "The root pom.xml has no cloudeko-$service.version property." >&2; exit 1; }
  name="cloudeko-$service-$platform.$archive_type"
  mkdir "$downloads/$service"
  curl -fsSL -o "$downloads/$name" \
    "https://github.com/Cloudeko/cloudeko-$service/releases/download/v$version/$name"
  if [ "$archive_type" = zip ]; then
    unzip -q "$downloads/$name" -d "$downloads/$service"
  else
    tar -xzf "$downloads/$name" -C "$downloads/$service"
  fi
  cp "$downloads/$service/cloudeko-$service$extension" "$folder/bin/"
done
rm -rf "$downloads"

if [ "$archive_type" = zip ]; then
  (cd "$module/target" && rm -f "cloudeko-$platform.zip" && 7z a -bd "cloudeko-$platform.zip" "cloudeko-$platform" > /dev/null)
else
  tar -czf "$module/target/cloudeko-$platform.tar.gz" -C "$module/target" "cloudeko-$platform"
fi
echo "Assembled $folder and its archive."
