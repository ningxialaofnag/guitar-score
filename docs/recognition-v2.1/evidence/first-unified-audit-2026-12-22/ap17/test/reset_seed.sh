#!/bin/bash
# Reset the dedicated AP17 simulator from the sealed 51-book baseline.
# RESET_MIC=1 resets microphone permission; GRANT_MIC=1 grants it.
set -euo pipefail
UDID="$(cat /private/tmp/ap17-udid)"
SEED="/private/tmp/r202-start"
DATA="$(cat /private/tmp/ap17-container.txt)"
test -d "$SEED/Documents/Library"
test -s "$SEED/com.guitarscore.app.plist"
case "$DATA" in
  *"/Devices/$UDID/"*) ;;
  *) echo "unexpected data container: $DATA" >&2; exit 1;;
esac
xcrun simctl terminate "$UDID" com.guitarscore.app >/dev/null 2>&1 || true
xcrun simctl shutdown "$UDID" || true
for i in $(seq 1 60); do
  if xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'; then break; fi
  sleep 0.5
done
xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'
rm -rf "$DATA/Documents"
cp -R "$SEED/Documents" "$DATA/Documents"
mkdir -p "$DATA/Library/Preferences"
cp "$SEED/com.guitarscore.app.plist" "$DATA/Library/Preferences/com.guitarscore.app.plist"
xcrun simctl boot "$UDID"
xcrun simctl bootstatus "$UDID" -b >/dev/null
if [ "${RESET_MIC:-0}" = "1" ]; then
  xcrun simctl privacy "$UDID" reset microphone com.guitarscore.app || true
fi
if [ "${GRANT_MIC:-0}" = "1" ]; then
  xcrun simctl privacy "$UDID" grant microphone com.guitarscore.app || true
fi
echo "RESET data=$DATA docs=$(find "$DATA/Documents" -type f | wc -l | tr -d ' ') books=$(find "$DATA/Documents/Library" -maxdepth 1 -name 'mx-book-*' | wc -l | tr -d ' ') rqp=$(find "$DATA/Documents/Library" -maxdepth 1 -name 'rqp-*' | wc -l | tr -d ' ')"
shasum -a 256 "$DATA/Library/Preferences/com.guitarscore.app.plist" "$SEED/com.guitarscore.app.plist"
