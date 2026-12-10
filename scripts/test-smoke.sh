#!/usr/bin/env bash
set -euo pipefail

if (( $# > 1 )); then
  echo "Usage: $0 [path/to/tag-manager.deb]" >&2
  exit 2
fi

repo_root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
deb=${1-"$repo_root/target/tag-manager_1.0_all.deb"}
if [[ $deb != /* ]]; then
  deb="$PWD/$deb"
fi

if (( $# == 0 )) && [[ ! -f $deb ]]; then
  echo "Building local smoke package: $deb"
  (
    cd -- "$repo_root"
    npm ci
    npm run build
    npm run build-icons
    sbt Debian/packageBin
  )
fi

if [[ ! -f $deb ]]; then
  echo "Package file not found: $deb" >&2
  exit 2
fi

exec "$repo_root/smoke/run" "$deb"
