#!/bin/bash
# Supplemental A-P15 no-event-page fixture: restore the real 51-book baseline
# (/private/tmp/r202-start) into the dedicated AP15 simulator. Read-only source.
set -euo pipefail
UDID="$(cat /private/tmp/ap15-udid)"
SEED="/private/tmp/ipad-uitest-ap15/seed-F"
DATA="$(xcrun simctl get_app_container "$UDID" com.guitarscore.app data)"
xcrun simctl terminate "$UDID" com.guitarscore.app >/dev/null 2>&1 || true
xcrun simctl shutdown "$UDID" || true
for i in $(seq 1 40); do
  if xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'; then break; fi
  sleep 0.5
done
xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'
find "$DATA/Documents" -mindepth 1 -maxdepth 1 -exec rm -rf {} +
cp -cR "$SEED/Documents/." "$DATA/Documents/"
mkdir -p "$DATA/Library/Preferences"
cp "$SEED/com.guitarscore.app.plist" "$DATA/Library/Preferences/com.guitarscore.app.plist"
xcrun simctl boot "$UDID"
xcrun simctl bootstatus "$UDID" -b >/dev/null
echo "RESET-F data=$DATA"
