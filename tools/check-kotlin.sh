#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later

set -euo pipefail
cd "$(dirname "$0")/.."

version=1.23.8
sha=3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245
cache=${XDG_CACHE_HOME:-"$HOME/.cache"}/time-to-go
jar="detekt-cli-$version-all.jar"
url="https://repo.maven.apache.org/maven2/io/gitlab/arturbosch/detekt/detekt-cli/$version/$jar"

function verify_detekt() {
    if command -v sha256sum >/dev/null; then
        printf '%s  %s\n' "$sha" "$1" | sha256sum --check
    else
        printf '%s  %s\n' "$sha" "$1" | shasum -a 256 --check
    fi
}

if [[ ! -f "$cache/$jar" ]]; then
    mkdir -p "$cache"
    tmp=$(mktemp "$cache/detekt.XXXXXXXX")
    trap 'rm -f -- "$tmp"' EXIT
    curl --fail --silent --show-error --retry 3 "$url" --output "$tmp"
    verify_detekt "$tmp"
    mv -- "$tmp" "$cache/$jar"
fi
verify_detekt "$cache/$jar"
java -jar "$cache/$jar" --input app/src --jvm-target 17 \
    --build-upon-default-config --config detekt.yml --base-path "$PWD"
