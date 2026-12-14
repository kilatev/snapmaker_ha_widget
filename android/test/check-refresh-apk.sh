#!/usr/bin/env bash
# Usage: check-refresh-apk.sh BUILD_TOOLS_DIR APK
set -euo pipefail
bt=$1; apk=$2
manifest=$("$bt/aapt2" dump xmltree "$apk" --file AndroidManifest.xml)
grep -q 'android.permission.ACCESS_NETWORK_STATE' <<<"$manifest"
grep -q 'android.permission.FOREGROUND_SERVICE_DATA_SYNC' <<<"$manifest"
grep -q 'ManualRefresh' <<<"$manifest"
grep -q 'MY_PACKAGE_REPLACED' <<<"$manifest"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unzip -p "$apk" classes.dex >"$tmp/classes.dex"
"$bt/dexdump" -d "$tmp/classes.dex" >"$tmp/disassembly"
grep -q 'PendingIntent;.getForegroundService' "$tmp/disassembly"
grep -q 'ManualRefresh;.startForeground' "$tmp/disassembly"
grep -q 'ManualRefresh;.stopForeground' "$tmp/disassembly"
echo "Verified APK: foreground manual refresh and permission for periodic network jobs"
