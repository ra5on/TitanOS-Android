#!/usr/bin/env bash
# Rebuild the Android assets from an immutable TitanOS checkout.
set -euo pipefail
repo=$(realpath "$1")
cd "$(dirname "$0")"
rev=${KYCE_TITAN_REV:-v1.89.0}
out=$(realpath ../../feature-agent/src/main/assets/agent183)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git -C "$repo" archive "$rev" web/src web/static/kyce web/package.json web/package-lock.json LICENSE.md THIRD_PARTY_LICENSES | tar -x -C "$tmp"
cp *.mjs *.ts index.html "$tmp/web"
cd "$tmp/web"
if test -d "$repo/web/node_modules" && cmp -s package-lock.json "$repo/web/package-lock.json"; then
    ln -s "$repo/web/node_modules" node_modules
else
    npm ci --ignore-scripts
fi
node_modules/.bin/vite build
cp dist/agent.* index.html ../LICENSE.md ../THIRD_PARTY_LICENSES "$out/"
cp -r static/kyce "$out/"
