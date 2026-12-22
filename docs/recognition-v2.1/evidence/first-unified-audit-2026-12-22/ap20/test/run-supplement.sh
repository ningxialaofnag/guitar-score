#!/bin/bash
set -uo pipefail
UD=$(cat /private/tmp/ap20-udid)
P=/private/tmp/ipad-uitest-ap20
DD=/private/tmp/gs-first-audit-ap20-derived
XCB=/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild
run() {
  local tag=$1 cm=$2 t0 t1 rc
  bash "$P/reset_seed.sh" > "/private/tmp/ap20-reset-$tag.log" 2>&1 || { echo RESET_FAILED_$tag; return 90; }
  echo "=== AP20 SUPPLEMENT RUN $tag $(date '+%H:%M:%S') ==="
  t0=$(date +%s)
  "$XCB" test-without-building -project "$P/IPadUITestAP20.xcodeproj" -scheme AP20UITests \
    -destination "id=$UD" -derivedDataPath "$DD" -parallel-testing-enabled NO \
    -resultBundlePath "$P/result-ap20-$tag.xcresult" \
    "-only-testing:AP20UITests/$cm" > "$P/ap20-$tag.log" 2>&1
  rc=$?
  t1=$(date +%s)
  echo "AP20_SUPPLEMENT_RC_$tag=$rc AP20_SUPPLEMENT_WALL_$tag=$((t1-t0)) $(date '+%H:%M:%S')"
  grep -E 'D104 |Executed [0-9]+ test|TEST SUCCEEDED|TEST EXECUTE FAILED' "$P/ap20-$tag.log" | tail -40
  return "$rc"
}
run diag 'AP20UnifiedAP20StartupDiagnosisTests/testAP20D104_ListColdStartTransientEmpty'
rc_diag=$?
run a-waited 'AP20UnifiedAP20LibraryTests/testAP20P20a_SearchFilterSortViewRecent'
rc_a=$?
run b-waited 'AP20UnifiedAP20LibraryTests/testAP20P20b_ScoreInfoRenameComposerSortResetAndOriginalRename'
rc_b=$?
bash "$P/reset_seed.sh" > /private/tmp/ap20-reset-supp-final.log 2>&1
echo "AP20_SUPPLEMENT_SUMMARY diag=$rc_diag a_waited=$rc_a b_waited=$rc_b $(date '+%Y-%m-%d %H:%M:%S')"
exit $((rc_diag || rc_a || rc_b))
