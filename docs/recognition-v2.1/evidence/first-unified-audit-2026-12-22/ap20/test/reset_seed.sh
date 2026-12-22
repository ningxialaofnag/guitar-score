#!/bin/bash
# Reset the dedicated AP20 simulator from the sealed 51-book baseline.
set -euo pipefail
UDID="$(cat /private/tmp/ap20-udid)"
SEED="/private/tmp/r202-start"
DATA="$(cat /private/tmp/ap20-container.txt)"
test -d "$SEED/Documents/Library"
test -s "$SEED/com.guitarscore.app.plist"
case "$DATA" in
  *"/Devices/$UDID/"*) ;;
  *) echo "unexpected data container: $DATA" >&2; exit 1;;
esac
xcrun simctl terminate "$UDID" com.guitarscore.app >/dev/null 2>&1 || true
xcrun simctl shutdown "$UDID" >/dev/null 2>&1 || true
for i in $(seq 1 60); do
  if xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'; then break; fi
  sleep 0.5
done
xcrun simctl list devices | grep "$UDID" | grep -q '(Shutdown)'
chmod -R u+w "$DATA/Documents" 2>/dev/null || true
rm -rf "$DATA/Documents"
cp -R "$SEED/Documents" "$DATA/Documents"
chmod -R u+w "$DATA/Documents"
mkdir -p "$DATA/Library/Preferences"
cp "$SEED/com.guitarscore.app.plist" "$DATA/Library/Preferences/com.guitarscore.app.plist"
chmod u+w "$DATA/Library/Preferences/com.guitarscore.app.plist"
xcrun simctl boot "$UDID"
xcrun simctl bootstatus "$UDID" -b >/dev/null
xcrun simctl ui "$UDID" appearance light
echo "RESET data=$DATA docs=$(find "$DATA/Documents" -type f | wc -l | tr -d ' ') pdf=$(find "$DATA/Documents/Originals" -maxdepth 1 -name '*.pdf' | wc -l | tr -d ' ') rqp=$(find "$DATA/Documents/Library" -maxdepth 1 -name 'rqp-*' | wc -l | tr -d ' ') books=$(find "$DATA/Documents/Library" -maxdepth 1 -name 'mx-book-*' | wc -l | tr -d ' ') library=$(find "$DATA/Documents/Library" -type f | wc -l | tr -d ' ')"
shasum -a 256 "$DATA/Library/Preferences/com.guitarscore.app.plist" "$SEED/com.guitarscore.app.plist"
