#!/usr/bin/env bash
# Builds dist/chrome and dist/firefox (unpacked) plus a zip of each, ready for the stores.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf dist && mkdir -p dist
for target in chrome firefox; do
  mkdir -p "dist/$target"
  cp -r src/* "dist/$target/"
  cp "manifest.$target.json" "dist/$target/manifest.json"
  (cd "dist/$target" && python3 -m zipfile -c "../strava-heatmap-for-josm-$target.zip" *)
done
echo "Built: $(ls dist/*.zip | tr '\n' ' ')"
