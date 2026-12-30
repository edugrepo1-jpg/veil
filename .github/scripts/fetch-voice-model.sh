#!/usr/bin/env bash
set -euo pipefail

model=vosk-model-small-pt-0.3
directory=source/installer/src/main/assets/voice
archive="$directory/$model.zip"
sha256=6e1ce909032e1afa7a88e68a3d628ecafff302bdf195befab308826c395e93b7
mkdir -p "$directory"
curl --fail --silent --show-error --location --retry 2 --connect-timeout 15 --max-time 180 \
    "https://alphacephei.com/vosk/models/$model.zip" -o "$archive"
printf '%s  %s\n' "$sha256" "$archive" | sha256sum --check
unzip -Z -1 "$archive" | awk -v root="$model/" '
    $0 == root "conf/model.conf" { conf = 1 }
    $0 == root "am/final.mdl" { acoustic = 1 }
    END { exit !conf || !acoustic }
'
