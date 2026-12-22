import XCTest

/// 第一次统一审计 · A-P04：扫描原谱（拍照 / 相册）。
/// 只走 M5 封存最终包和真实系统界面；不改产品源码、不直接写 App 的 Originals。
final class R220AP04AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private let scannedCard = "扫描原谱 1"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(40).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(40).map { $0.label }
    }
    private func reviewButton(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }

    private func launch() {
        app.terminate(); Thread.sleep(forTimeInterval: 1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(8))")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists { app.buttons["清除搜索"].tap(); settle(1) }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 6), "empty search placeholder")
    }
    private func typeSearch(_ text: String) {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder before typing")
        placeholder.tap(); settle(0.5)
        app.typeText(text); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func openScanSourceChooser() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let scan = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "扫描原谱")).firstMatch
        XCTAssertTrue(scan.waitForExistence(timeout: 6), "scan entry; buttons=\(buttons("扫描原谱"))")
        print("R220 AP04 scan entry=\(scan.label)")
        scan.tap(); settle(1)
        XCTAssertTrue(containing("选一种照片来源").waitForExistence(timeout: 6), "scan source chooser")
        XCTAssertTrue(any("拍照").exists && any("从相册选照片").exists, "both scan sources shown")
    }
    private func openPhotoPicker() {
        let pick = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "从相册选照片")).firstMatch
        XCTAssertTrue(pick.waitForExistence(timeout: 6), "photo library source; buttons=\(buttons("拍照"))")
        pick.tap(); settle(3)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 15), "system photo picker confirm")
        XCTAssertTrue(app.buttons["取消"].firstMatch.exists, "system photo picker cancel")
    }
    private func tapPhoto(x: Double) {
        // iPad Pro 13-inch portrait: first picker row is D C B A, at y≈661 pt of 1376 pt.
        app.coordinate(withNormalizedOffset: CGVector(dx: x / 1032.0, dy: 661.0 / 1376.0)).tap()
        settle(0.7)
    }
    private func reviewCount(_ n: Int, timeout: Double = 8) {
        XCTAssertTrue(containing("共 \(n) 张").waitForExistence(timeout: timeout),
                      "review page count \(n); labels=\(labels("共 ").prefix(8))")
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    private func leaveViewerAndWaitForLibrary(_ where_: String) {
        XCTAssertTrue(app.buttons["返回"].waitForExistence(timeout: 6), "viewer back before \(where_)")
        app.buttons["返回"].tap()
        let deadline = Date().addingTimeInterval(4)
        while Date() < deadline && containing("原谱页面").exists { Thread.sleep(forTimeInterval: 0.25) }
        if containing("原谱页面").exists {
            print("R220 AP04 FIRST_BACK_TAP_DID_NOT_DISMISS \(where_)")
            if !app.buttons["返回"].exists { showChrome() }
            app.buttons["返回"].tap()
            let retry = Date().addingTimeInterval(4)
            while Date() < retry && containing("原谱页面").exists { Thread.sleep(forTimeInterval: 0.25) }
        }
        XCTAssertFalse(containing("原谱页面").exists, "viewer dismissed after back \(where_)")
        settle(1)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 6), "library visible after leaving viewer \(where_)")
    }
    private func expectPageIndicator(_ label: String, timeout: Double = 8) {
        XCTAssertTrue(app.buttons[label].waitForExistence(timeout: timeout),
                      "page indicator \(label); buttons=\(buttons("第 ").prefix(12))")
    }

    // 宿主状态：相机权限未决定、空库。走权限用途提示→不允许→白话回退→再次点不重复弹窗；
    // 相册不选就取消；选两张到确认页→移除到 0 张（不能保存）→撤销→取消回曲库，不留原谱。
    func testAP04CameraDeniedThenAlbumPickerAndReviewCancelLeaveNoOriginal() {
        continueAfterFailure = false
        launch()
        shot("ap04-01-library-empty")
        XCTAssertFalse(containing(scannedCard).exists, "no scanned original at baseline")

        openScanSourceChooser()
        shot("ap04-02-scan-sources")
        let camera = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "拍照")).firstMatch
        XCTAssertTrue(camera.waitForExistence(timeout: 6), "camera source")
        camera.tap(); settle(2)
        let alert = springboard.alerts.firstMatch
        XCTAssertTrue(alert.waitForExistence(timeout: 10), "system camera permission alert; app alerts=\(app.alerts.count)")
        let texts = alert.staticTexts.allElementsBoundByIndex.map { $0.label }
        let alertButtons = alert.buttons.allElementsBoundByIndex.map { $0.label }
        print("R220 CAMERA_PROMPT texts=\(texts) buttons=\(alertButtons)")
        XCTAssertTrue(texts.contains { $0.contains("想访问相机") }, "camera permission usage title")
        XCTAssertTrue(texts.contains { $0.contains("用于拍摄谱面页并识别成乐谱。照片只在本机处理，不上传。") },
                      "camera usage purpose")
        XCTAssertTrue(alertButtons.contains("不允许") && alertButtons.contains("允许"), "camera permission choices")
        shot("ap04-03-camera-permission-prompt")
        alert.buttons["不允许"].tap(); settle(2)

        let denied = containing("扫描不可用：没有可用的相机。请改用「从相册选照片」。")
        XCTAssertTrue(denied.waitForExistence(timeout: 10),
                      "denied scan camera gives plain recovery; labels=\(labels("扫描").prefix(12))")
        XCTAssertTrue(any("添加").exists, "back at library with plain recovery")
        XCTAssertFalse(containing("确认扫描页序").exists, "denied camera creates no draft")
        shot("ap04-04-camera-denied-plain-recovery")

        openScanSourceChooser()
        shot("ap04-05-scan-sources-again")
        camera.tap(); settle(2)
        XCTAssertFalse(springboard.alerts.firstMatch.exists, "denied permission is not prompted again")
        XCTAssertTrue(denied.waitForExistence(timeout: 8), "same plain recovery remains after retry")
        shot("ap04-06-second-camera-tap-still-denied")

        // 相册：不选就取消。
        openScanSourceChooser()
        openPhotoPicker()
        XCTAssertTrue(containing("选择最多20张照片").exists || containing("选择最多 20 张照片").exists,
                      "picker shows 20-photo limit")
        shot("ap04-07-photo-picker-before-cancel")
        XCTAssertTrue(app.buttons["取消"].firstMatch.exists, "picker cancel")
        app.buttons["取消"].firstMatch.tap(); settle(2.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back at library after picker cancel")
        XCTAssertFalse(containing("确认扫描页序").exists, "picker cancel leaves no review draft")
        XCTAssertFalse(containing("原谱页面").exists, "picker cancel opens no viewer")
        shot("ap04-08-after-picker-cancel")

        // 选 A、D 到确认页；移除第二张剩单张；最后一张仍可移除；0 张不能保存。
        openScanSourceChooser()
        openPhotoPicker()
        tapPhoto(x: 737.0) // A
        tapPhoto(x: 464.0) // D
        XCTAssertTrue(app.buttons["完成"].isEnabled, "two photos selected")
        shot("ap04-09-picker-two-selected")
        app.buttons["完成"].tap(); settle(2.5)
        reviewCount(2)
        XCTAssertTrue(containing("这里从 1 开始就是原谱的页序").exists, "scan review visible")
        shot("ap04-10-review-two-photos")
        let removeSecond = reviewButton("第 2 页，移除")
        XCTAssertTrue(removeSecond.exists, "remove second page before single")
        removeSecond.tap(); settle(1.2)
        reviewCount(1)
        let singleRemove = reviewButton("第 1 页，移除")
        XCTAssertTrue(singleRemove.exists && singleRemove.isEnabled, "single remaining photo can still be removed")
        XCTAssertTrue(reviewButton("撤销刚才的移除").isEnabled, "undo available after removing to one")
        shot("ap04-11-single-page-remove-enabled")

        singleRemove.tap(); settle(1.2)
        reviewCount(0)
        XCTAssertTrue(app.staticTexts["已移除全部照片"].waitForExistence(timeout: 6), "empty review heading")
        XCTAssertTrue(containing("没有待保存的照片，不会生成原谱。").exists, "empty review explains no original")
        XCTAssertFalse(reviewButton("保存为原谱").isEnabled, "empty review cannot save")
        XCTAssertTrue(reviewButton("撤销刚才的移除").isEnabled, "undo enabled in empty review")
        shot("ap04-12-empty-review-no-save")
        reviewButton("撤销刚才的移除").tap(); settle(1.2)
        reviewCount(1)
        XCTAssertTrue(containing("第 1 页照片预览").waitForExistence(timeout: 8), "undo restores last photo")
        shot("ap04-13-undo-restores-last-photo")

        let cancelReview = app.buttons.matching(NSPredicate(format: "label == %@", "取消")).firstMatch
        XCTAssertTrue(cancelReview.exists && cancelReview.isEnabled, "review cancel")
        cancelReview.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back at library after review cancel")
        XCTAssertFalse(containing("这里从 1 开始就是原谱的页序").exists, "review draft gone after cancel")
        clearSearchIfAny()
        typeSearch("扫描原谱")
        XCTAssertFalse(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", scannedCard)).firstMatch.exists,
                       "cancel leaves no scanned original card")
        shot("ap04-14-after-review-cancel-no-original")
        print("R220 AP04 CANCEL_FLOW_DONE")
    }

    // 宿主已授予相机权限：直接进系统相机（模拟器没有取景）→ 快门不产图 → 关闭回曲库，无草稿。
    func testAP04CameraGrantedOpensSystemCameraCloseLeavesNoDraft() {
        continueAfterFailure = false
        launch()
        XCTAssertFalse(containing(scannedCard).exists, "no scanned original before granted camera")
        openScanSourceChooser()
        let camera = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "拍照")).firstMatch
        XCTAssertTrue(camera.waitForExistence(timeout: 6), "camera source")
        camera.tap(); settle(3)
        XCTAssertFalse(springboard.alerts.firstMatch.exists, "already granted, no permission prompt")
        let shutter = app.buttons["拍照"].firstMatch
        XCTAssertTrue(shutter.waitForExistence(timeout: 15),
                      "system camera shutter; buttons=\(buttons("").prefix(25)) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(18).map { $0.label })")
        let close = app.buttons["关闭"].firstMatch
        XCTAssertTrue(close.exists, "system camera close")
        shot("ap04-15-authorized-system-camera-no-feed")
        let beforeShutter = XCUScreenPNG()
        shutter.tap(); settle(3)
        let afterShutter = XCUScreenPNG()
        XCTAssertTrue(app.buttons["拍照"].exists, "still in camera after shutter (simulator has no feed)")
        XCTAssertFalse(containing("确认扫描页序").exists, "simulator shutter produces no review draft")
        XCTAssertFalse(containing("原谱页面").exists, "simulator shutter produces no saved original")
        XCTAssertEqual(beforeShutter, afterShutter, "simulator camera UI unchanged after shutter")
        shot("ap04-16-camera-after-shutter-no-photo")
        close.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back at library after closing camera")
        XCTAssertFalse(containing("确认扫描页序").exists, "closing camera leaves no draft")
        shot("ap04-17-after-closing-camera-library")
        print("R220 AP04 CAMERA_GRANTED_DONE")
    }
    private func XCUScreenPNG() -> Data { XCUIScreen.main.screenshot().pngRepresentation }

    // 正路：系统相册按 A→C→B→D 选 4 张 → 确认页 B 前移、C 右转、D 移除→撤销→再移除 →
    // 保存为 3 页原谱 → 查看器第 1/3、2/3、3/3 → 返回曲库有 3 页卡 → 杀进程重开仍能打开并记住第 3 页。
    func testAP04PhotoLibraryScanReorderRotateRemoveSaveAndRelaunch() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        XCTAssertFalse(containing(scannedCard).exists, "fresh start has no scanned original")

        openScanSourceChooser()
        shot("ap04-20-scan-sources")
        openPhotoPicker()
        XCTAssertTrue(containing("选择最多20张照片").exists || containing("选择最多 20 张照片").exists,
                      "picker shows 20-photo limit")
        shot("ap04-21-picker-before-selection")
        // 第一行从左到右是 D,C,B,A；按 A → C → B → D 点选（蓝色序号见截图）。
        tapPhoto(x: 737.0) // A
        tapPhoto(x: 555.0) // C
        tapPhoto(x: 646.0) // B
        tapPhoto(x: 464.0) // D
        XCTAssertTrue(app.buttons["完成"].isEnabled, "confirm enabled with 4 selected")
        shot("ap04-22-picker-four-selected-order-acbd")
        print("R220 AP04 selected buttons=\(buttons("张照片").prefix(8)) labels=\(labels("4张照片").prefix(8))")
        app.buttons["完成"].tap(); settle(2.5)
        reviewCount(4)
        shot("ap04-23-review-four-acbd")

        let move = reviewButton("第 3 页，前移")
        XCTAssertTrue(move.waitForExistence(timeout: 6), "move B before C; buttons=\(buttons("前移").prefix(10))")
        move.tap(); settle(1.2)
        shot("ap04-24-after-moving-B-to-page2")
        reviewCount(4)

        let rotate = reviewButton("第 3 页，向右转")
        XCTAssertTrue(rotate.waitForExistence(timeout: 6), "rotate C on page 3")
        rotate.tap(); settle(1.2)
        XCTAssertTrue(containing("已右转 90°").waitForExistence(timeout: 6),
                      "rotation label visible; labels=\(labels("90°").prefix(6))")
        print("R220 AP04 ROTATED_PREVIEW=\(labels("第 3 页照片预览").prefix(3))")
        shot("ap04-25-after-rotating-C-on-page3")

        let removeD = reviewButton("第 4 页，移除")
        XCTAssertTrue(removeD.waitForExistence(timeout: 6), "remove D")
        removeD.tap(); settle(1.2)
        reviewCount(3)
        XCTAssertTrue(reviewButton("撤销刚才的移除").isEnabled, "undo remove after D")
        shot("ap04-26-after-removing-D-three-pages")

        reviewButton("撤销刚才的移除").tap(); settle(1.2)
        reviewCount(4)
        XCTAssertTrue(containing("第 4 页照片预览").waitForExistence(timeout: 6), "D restored as page 4")
        shot("ap04-27-after-undo-remove-four-pages-again")
        XCTAssertTrue(reviewButton("第 4 页，移除").waitForExistence(timeout: 6))
        reviewButton("第 4 页，移除").tap(); settle(1.2)
        reviewCount(3)
        XCTAssertTrue(containing("将按以上 3 页顺序保存为一份原谱").waitForExistence(timeout: 6),
                      "save summary is 3 pages")
        shot("ap04-28-review-ready-to-save-three-pages")

        let save = reviewButton("保存为原谱")
        XCTAssertTrue(save.exists && save.isEnabled, "save original enabled")
        save.tap(); settle(1)
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 60),
                      "scanned original viewer root; labels=\(labels("扫描").prefix(8))")
        settle(2.5)
        if !app.buttons["下一页 ›"].waitForExistence(timeout: 2) { showChrome() }
        XCTAssertTrue(app.buttons["下一页 ›"].waitForExistence(timeout: 8), "viewer chrome after scan")
        expectPageIndicator("第 1 / 3 页")
        XCTAssertTrue(app.staticTexts["扫描原谱 1.pdf"].exists, "scanned original viewer title: \(labels("扫描原谱").prefix(8))")
        shot("ap04-29-saved-opened-page1-A")

        app.buttons["下一页 ›"].tap(); settle(1.8)
        expectPageIndicator("第 2 / 3 页")
        shot("ap04-30-saved-page2-B")
        app.buttons["下一页 ›"].tap(); settle(1.8)
        expectPageIndicator("第 3 / 3 页")
        shot("ap04-31-saved-page3-C-rotated-upright")

        leaveViewerAndWaitForLibrary("after-save")
        clearSearchIfAny()
        typeSearch("扫描原谱")
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", scannedCard)).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 15), "scanned original card; labels=\(labels(scannedCard).prefix(10))")
        print("R220 AP04 card=\(card.label)")
        XCTAssertTrue(card.label.contains("3 页"), "scanned card shows 3 pages: \(card.label)")
        shot("ap04-32-library-scanned-original-card")

        app.terminate(); Thread.sleep(forTimeInterval: 1)
        launch()
        clearSearchIfAny()
        typeSearch("扫描原谱")
        let after = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", scannedCard)).firstMatch
        XCTAssertTrue(after.waitForExistence(timeout: 15), "scanned original card after relaunch")
        shot("ap04-33-relaunch-library-card")
        after.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 20), "scanned original reopens after relaunch")
        settle(2.5)
        if !app.buttons["下一页 ›"].exists { showChrome() }
        XCTAssertTrue(app.buttons["下一页 ›"].waitForExistence(timeout: 8), "viewer chrome after relaunch")
        expectPageIndicator("第 3 / 3 页")
        shot("ap04-34-relaunch-opened-page3-C")
        print("R220 AP04 MAIN_DONE")
    }
}
