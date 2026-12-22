#!/bin/bash
# Reset only the dedicated AP12 simulator's App data/preferences from the AP11 seed.
# Usage: reset_seed.sh
set -euo pipefail
UDID="$(cat /private/tmp/ap12-udid)"
SEED="/private/tmp/ipad-uitest-ap12/seed"
APP="/Users/kevin/看谱软件/guitar-score/ios/build/GuitarScore-debug.app"
DATA="$(xcrun simctl get_app_container "$UDID" com.guitarscore.app data)"
xcrun simctl terminate "$UDID" com.guitarscore.app >/dev/null 2>&1 || true
xcrun simctl shutdown "$UDID" || true
for i in $(seq 1 40); do
  if xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'; then break; fi
  sleep 0.5
done
xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'
# Documents: replace the full payload while preserving directory permissions.
find "$DATA/Documents" -mindepth 1 -maxdepth 1 -exec rm -rf {} +
cp -R "$SEED/Documents/." "$DATA/Documents/"
mkdir -p "$DATA/Library/Preferences"
cp "$SEED/com.guitarscore.app.plist" "$DATA/Library/Preferences/com.guitarscore.app.plist"
xcrun simctl boot "$UDID"
xcrun simctl bootstatus "$UDID" -b >/dev/null
echo "RESET data=$DATA"
