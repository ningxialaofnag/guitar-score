#!/bin/bash
set -uo pipefail
UD=$(cat /private/tmp/ap20-udid)
P=/private/tmp/ipad-uitest-ap20
DD=/private/tmp/gs-first-audit-ap20-derived
APP="/Users/kevin/看谱软件/guitar-score/ios/build/GuitarScore-debug.app"
PROV=$(cat /private/tmp/ap20-provider.txt)
XCB=/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild
BASE=/private/tmp/r202-start
EV=/Users/kevin/看谱软件/guitar-score/docs/recognition-v2.1/evidence/first-unified-audit-2026-12-22/ap20
LOG=/private/tmp/ap20-run.log
exec > >(tee "$LOG") 2>&1
echo "=== AP20 START $(date '+%Y-%m-%d %H:%M:%S') ==="
rm -rf /private/tmp/ap20-export-evidence; mkdir -p /private/tmp/ap20-export-evidence
rm -f /private/tmp/ap20-exported.gsbk

fresh_empty() {
  xcrun simctl terminate "$UD" com.guitarscore.app >/dev/null 2>&1 || true
  xcrun simctl uninstall "$UD" com.guitarscore.app >/dev/null 2>&1 || true
  xcrun simctl install "$UD" "$APP" || exit 71
  local d
  d=$(xcrun simctl get_app_container "$UD" com.guitarscore.app data) || return 1
  printf '%s\n' "$d" > /private/tmp/ap20-container.txt
  echo "FRESH_EMPTY installed at $(date '+%H:%M:%S') data=$d"
}
snapshot() {
  local tag=$1 d
  d=$(xcrun simctl get_app_container "$UD" com.guitarscore.app data) || return 1
  cp "$d/Library/Preferences/com.guitarscore.app.plist" "/private/tmp/ap20-after-$tag.plist" 2>/dev/null || true
  diff -qr "$BASE/Documents" "$d/Documents" > "/private/tmp/ap20-diff-$tag.txt" 2>&1 || true
  echo "AP20_DIFF_LINES_$tag=$(wc -l < "/private/tmp/ap20-diff-$tag.txt" | tr -d ' ')"
  echo "AP20_COUNTS_$tag=$(find "$d/Documents" -type f 2>/dev/null | wc -l | tr -d ' ')/$(find "$d/Documents/Originals" -maxdepth 1 -name '*.pdf' 2>/dev/null | wc -l | tr -d ' ')/$(find "$d/Documents/Library" -type f 2>/dev/null | wc -l | tr -d ' ')"
  echo "AP20_PREF_SHA_$tag=$(shasum -a 256 "$d/Library/Preferences/com.guitarscore.app.plist" 2>/dev/null | cut -d' ' -f1)"
}
reset_baseline() {
  bash "$P/reset_seed.sh" > /private/tmp/ap20-reset-last.log 2>&1 || { echo RESET_FAILED; tail -30 /private/tmp/ap20-reset-last.log; exit 90; }
  echo "RESET_BASELINE $(date '+%H:%M:%S') $(tail -2 /private/tmp/ap20-reset-last.log | tr '\n' ' ')"
}
run_test() {
  local tag=$1 cm=$2 t0 t1 rc
  echo "=== AP20 RUN $tag $(date '+%H:%M:%S') ==="
  t0=$(date +%s)
  "$XCB" test-without-building -project "$P/IPadUITestAP20.xcodeproj" -scheme AP20UITests \
    -destination "id=$UD" -derivedDataPath "$DD" -parallel-testing-enabled NO \
    -resultBundlePath "$P/result-ap20-$tag.xcresult" \
    "-only-testing:AP20UITests/$cm" > "$P/ap20-$tag.log" 2>&1
  rc=$?
  t1=$(date +%s)
  echo "AP20_RC_$tag=$rc AP20_WALL_$tag=$((t1-t0)) $(date '+%H:%M:%S')"
  if [ "$rc" -ne 0 ]; then
    echo "===== FAILURE TAIL $tag ====="; tail -120 "$P/ap20-$tag.log"; exit "$rc"
  fi
  grep -E 'Executed [0-9]+ test|TEST SUCCEEDED' "$P/ap20-$tag.log" | tail -3
  sleep 2
  xcrun simctl terminate "$UD" com.guitarscore.app >/dev/null 2>&1 || true
  snapshot "$tag"
  cp "$P/ap20-$tag.log" "$EV/logs/"
}

if [ "${SKIP_A:-0}" != "1" ]; then
  reset_baseline
  run_test a 'AP20UnifiedAP20LibraryTests/testAP20P20a_SearchFilterSortViewRecent'
fi
if [ "${SKIP_AB:-0}" != "1" ]; then
  reset_baseline
  run_test b 'AP20UnifiedAP20LibraryTests/testAP20P20b_ScoreInfoRenameComposerSortResetAndOriginalRename'
fi

reset_baseline
run_test c 'AP20UnifiedAP20TransferTests/testAP20P20c_ExportMusicXmlCancelSaveReplace'
if [ -f "$PROV/爱的罗曼史.musicxml" ]; then cp "$PROV/爱的罗曼史.musicxml" "/private/tmp/ap20-export-evidence/爱的罗曼史.musicxml"; fi
run_test d 'AP20UnifiedAP20TransferTests/testAP20P20d_ExportOriginalPdfCancelSaveReplace'
if [ -f "$PROV/爱的罗曼史.pdf" ]; then cp "$PROV/爱的罗曼史.pdf" "/private/tmp/ap20-export-evidence/爱的罗曼史.pdf"; fi
run_test e 'AP20UnifiedAP20TransferTests/testAP20P20e_DeleteScoreConfirmCancelThenActualCleanup'
cp "/private/tmp/ap20-after-e.plist" /private/tmp/ap20-after-e-copy.plist
run_test f 'AP20UnifiedAP20TransferTests/testAP20P20f_DeleteOriginalCleanupAndLibraryNoGhost'
for ext in musicxml pdf; do
  src="/private/tmp/ap20-export-evidence/爱的罗曼史.$ext"
  if [ -f "$src" ]; then echo "EXPORT_KEPT $ext $(stat -f %z "$src") $(shasum -a 256 "$src" | cut -d' ' -f1)"; else echo "EXPORT_MISSING $ext"; fi
done
python3 /private/tmp/ap20-clean-files.py "$PROV"

reset_baseline
run_test g 'AP20UnifiedAP20BackupTests/testAP20P20g_SeedBookmarkAndAnnotationThroughUI'
run_test h 'AP20UnifiedAP20BackupTests/testAP20P20h_ExportBackupCancelAndSave'
echo "FILES_AFTER_H:"; ls -la "$PROV" | sed -n '1,24p'
backup=$(find "$PROV" -maxdepth 1 -type f -name 'guitar-score-backup*.gsbk' | head -1)
if [ -z "$backup" ]; then echo BACKUP_NOT_FOUND; exit 91; fi
mv "$backup" /private/tmp/ap20-exported.gsbk
echo "BACKUP_MOVED $(basename "$backup") $(stat -f %z /private/tmp/ap20-exported.gsbk) $(shasum -a 256 /private/tmp/ap20-exported.gsbk | cut -d' ' -f1)"
run_test i 'AP20UnifiedAP20BackupTests/testAP20P20i_CancelBackupAloneLeavesNoFile'

fresh_empty
cp /private/tmp/r176-invalid.gsbk "$PROV/ap20-invalid.gsbk"
run_test j 'AP20UnifiedAP20BackupTests/testAP20P20j_FreshRestoreCancelAndInvalidBackup'
rm -f "$PROV/ap20-invalid.gsbk"
cp /private/tmp/ap20-exported.gsbk "$PROV/guitar-score-backup.gsbk"
run_test k 'AP20UnifiedAP20BackupTests/testAP20P20k_RestoreValidBackupFreshInstall'
d=$(xcrun simctl get_app_container "$UD" com.guitarscore.app data)
python3 /private/tmp/ap20-check-backup.py /private/tmp/ap20-exported.gsbk "$d/Documents" > /private/tmp/ap20-backup-check-after-k.log 2>&1
cat /private/tmp/ap20-backup-check-after-k.log
run_test l 'AP20UnifiedAP20BackupTests/testAP20P20l_RestoredReaderBookmarkInkAndFingering'
run_test m 'AP20UnifiedAP20BackupTests/testAP20P20m_RestoredProofreadingPageIsReadBack'

fresh_empty
rm -f "$PROV/guitar-score-backup.gsbk"
cp /private/tmp/r176-partial.gsbk "$PROV/ap20-partial.gsbk"
run_test n 'AP20UnifiedAP20BackupTests/testAP20P20n_PartialBackupReportsBadItem'

fresh_empty
rm -f "$PROV/ap20-partial.gsbk"
cp /private/tmp/ap20-exported.gsbk "$PROV/guitar-score-backup.gsbk"
run_test o 'AP20UnifiedAP20BackupTests/testAP20P20o_MergeRestoreKeepsLocalExtraBookmark'
echo "PLIST_AFTER_O_KEY_FIELDS:"; plutil -p /private/tmp/ap20-after-o.plist | grep -E 'GSB1|GSF1|annotation.ink|annotation.penWidth' || true

python3 /private/tmp/ap20-clean-files.py "$PROV" > /private/tmp/ap20-final-files-clean.log 2>&1
cat /private/tmp/ap20-final-files-clean.log
reset_baseline
d=$(xcrun simctl get_app_container "$UD" com.guitarscore.app data)
diff -qr "$BASE/Documents" "$d/Documents" > /private/tmp/ap20-final-diff.txt 2>&1 || true
echo "AP20_FINAL_DIFF_LINES=$(wc -l < /private/tmp/ap20-final-diff.txt | tr -d ' ')"
echo "AP20_FINAL_COUNTS=$(find "$d/Documents" -type f | wc -l | tr -d ' ')/$(find "$d/Documents/Originals" -maxdepth 1 -name '*.pdf' | wc -l | tr -d ' ')/$(find "$d/Documents/Library" -type f | wc -l | tr -d ' ')"
echo "AP20_FINAL_PREF_SHA=$(shasum -a 256 "$d/Library/Preferences/com.guitarscore.app.plist" | cut -d' ' -f1)"
stat -f '%Lp %N' "$d/Documents" "$d/Documents/Originals" "$d/Documents/Library" "$d/Documents/Annotations" 2>/dev/null
echo "AP20_FINAL_PROV_ROOT=$(find "$PROV" -maxdepth 1 -type f | wc -l | tr -d ' ') TRASH=$(find "$PROV/.Trash" -maxdepth 1 -type f 2>/dev/null | wc -l | tr -d ' ')"
echo "=== AP20 FINISH $(date '+%Y-%m-%d %H:%M:%S') ==="
