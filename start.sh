#!/bin/sh
cd "$(dirname "$0")" || exit 1

if ! java -version 2>&1 | grep -qE 'version "(2[5-9]|[3-9][0-9])'; then
    echo "SonaLink needs Java 25 or newer: https://adoptium.net" >&2
    exit 1
fi

exec java --sun-misc-unsafe-memory-access=allow -jar SonaLink.jar "$@"
