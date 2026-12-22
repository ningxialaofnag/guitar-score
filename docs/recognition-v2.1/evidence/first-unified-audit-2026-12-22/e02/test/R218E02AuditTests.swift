import XCTest

/// 第一次统一审计 · E-02：识别导入 → 相册 / 相机。
/// 只走 M5 封存最终包的真实界面；不改产品源码，除 --skip-guide 外不传识别/保存参数。
final class R218E02AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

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
            .allElementsBoundByIndex.prefix(60).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(60).map { $0.label }
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }

    private func launch() {
        app.terminate(); Thread.sleep(forTimeInterval: 1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(6))")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists {
            app.buttons["清除搜索"].tap(); settle(1)
        }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 5), "library search placeholder")
    }
    private func search(_ text: String) {
        clearSearchIfAny()
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.exists, "search placeholder")
        placeholder.tap(); settle(0.5)
        app.typeText(text); settle(1)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func openRecognitionImport() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "add menu recognition import; buttons=\(buttons("").prefix(25))")
        print("R218 recognition import entry=\(entry.label)")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        XCTAssertTrue(containing("选一张谱面照片或 PDF").waitForExistence(timeout: 6), "recognition import subtitle")
    }
    private func albumTile() -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "从相册选一张拍摄好的谱面照片")).firstMatch
    }
    private func cameraTile() -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "当场拍一张谱面照片")).firstMatch
    }
    private func waitForQualityGate() {
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40), "preflight heading; labels=\(labels("识别").prefix(12))")
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 10), "preflight start recognition button")
        XCTAssertTrue(containing("相册照片").waitForExistence(timeout: 10), "preflight names the album photo; texts=\(labels("相册").prefix(10))")
        let summary = labels("这张").joined(separator: " | ") + " || " + labels("没有找到").joined(separator: " | ")
        print("R218 QG=\(summary)")
        XCTAssertTrue(summary.contains("这张谱面看起来很清楚") || summary.contains("这张照片可能不够清楚"), "plain preflight verdict")
    }
    private func startAndCaptureLocalDetector(_ shotName: String) -> String {
        app.buttons["开始识别"].tap()
        let detector = containing("本地检测器")
        let deadline = Date().addingTimeInterval(60)
        var captured = ""
        while Date() < deadline {
            if detector.exists {
                captured = labels("本地检测器").joined(separator: " || ")
                if !captured.isEmpty {
                    XCTAssertTrue(any("正在识别").exists, "running heading while new detector progresses")
                    XCTAssertFalse(any("识别失败").exists, "not failed while new detector progress is visible")
                    shot(shotName)
                    break
                }
            }
            if any("识别失败").exists { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        XCTAssertFalse(captured.isEmpty, "new local detector progress visible; labels=\(labels("正在").prefix(10)) \(labels("识别").prefix(20))")
        XCTAssertTrue(captured.contains("新识别"), "progress is the new recognition path")
        print("R218 DETECTOR_PROGRESS=\(captured)")
        return captured
    }
    private func waitReady(_ timeout: Double) {
        let title = any("校对乐谱")
        let failed = any("识别失败")
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if title.exists { break }
            if failed.exists { break }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(title.exists, "proofreading ready; labels=\(labels("识别").prefix(20)) \(labels("失败").prefix(8))")
        XCTAssertFalse(failed.exists, "recognition did not fail")
        settle(2)
        print("R218 READY texts=\(labels("确认").prefix(10)) buttons=\(buttons("").prefix(24))")
        print("R218 READY_MESSAGES=\(labels("谱面").prefix(10)) \(labels("无指法").prefix(10))")
    }
    private func unresolvedCount() -> Int {
        let el = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "^[0-9]+ 处需要确认$")).firstMatch
        if !el.exists { return 0 }
        return Int(el.label.components(separatedBy: " ").first ?? "") ?? -1
    }
    private func acknowledgeAll() -> Int {
        var taps = 0
        let initial = unresolvedCount()
        for _ in 0..<160 {
            if unresolvedCount() == 0 { break }
            let ack = app.buttons["确认保留"].firstMatch
            if ack.exists && ack.isEnabled {
                ack.tap(); taps += 1; settle(0.3)
            }
            let next = app.buttons["下一处"].firstMatch
            if next.exists && next.isEnabled { next.tap(); settle(0.3) }
        }
        let remaining = unresolvedCount()
        print("R218 ACK initial=\(initial) taps=\(taps) remaining=\(remaining) confirmed=\(labels("已确认").prefix(6))")
        XCTAssertEqual(remaining, 0, "all initial issues acknowledged before saving")
        return taps
    }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 10) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome visible; labels=\(labels("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }

    // 相机权限未决定：系统提示 → 不允许 → 白话回退提示；再次点相机不重复弹窗。
    func testE02CameraDeniedShowsPlainMessage() {
        continueAfterFailure = false
        launch()
        shot("e02-camera-00-library-empty")
        openRecognitionImport()
        let camera = cameraTile()
        XCTAssertTrue(camera.waitForExistence(timeout: 6), "camera tile; labels=\(labels("相机").prefix(8))")
        XCTAssertTrue(any("相册").exists && any("文件").exists, "three sources present")
        camera.tap(); settle(2)
        let alert = springboard.alerts.firstMatch
        XCTAssertTrue(alert.waitForExistence(timeout: 10), "system camera permission alert; app alerts=\(app.alerts.count)")
        let texts = alert.staticTexts.allElementsBoundByIndex.map { $0.label }
        let buttons = alert.buttons.allElementsBoundByIndex.map { $0.label }
        print("R218 CAMERA_PROMPT texts=\(texts) buttons=\(buttons)")
        XCTAssertTrue(texts.contains { $0.contains("想访问相机") }, "camera permission usage title")
        XCTAssertTrue(texts.contains { $0.contains("用于拍摄谱面页并识别成乐谱。照片只在本机处理，不上传。") }, "camera usage purpose")
        XCTAssertTrue(buttons.contains("不允许") && buttons.contains("允许"), "camera permission choices")
        shot("e02-camera-01-permission-usage-prompt")
        alert.buttons["不允许"].tap(); settle(2)
        let denied = containing("相机不可用：相机权限被拒绝")
        XCTAssertTrue(denied.waitForExistence(timeout: 10), "denied camera shows plain recovery; labels=\(labels("相机").prefix(12))")
        print("R218 CAMERA_DENIED_MESSAGE=\(denied.label)")
        XCTAssertTrue(denied.label.contains("设置 → 隐私与安全性 → 相机"))
        XCTAssertTrue(denied.label.contains("改用相册/文件导入"))
        XCTAssertTrue(any("识别导入").exists, "still on recognition import sources")
        shot("e02-camera-02-denied-plain-recovery")
        camera.tap(); settle(2)
        XCTAssertFalse(springboard.alerts.firstMatch.exists, "denied permission does not reprompt")
        XCTAssertTrue(containing("相机不可用：相机权限被拒绝").waitForExistence(timeout: 5), "same recovery remains after retry")
        shot("e02-camera-03-second-tap-still-denied-no-prompt")
        print("R218 CAMERA_DENIED_DONE")
    }

    // 宿主把相机权限重置后：系统提示允许 → 进入系统相机（模拟器无取景）→ 快门不产图 → 关闭回来源页。
    func testE02CameraGrantedOpensSystemCameraAndCloseReturns() {
        continueAfterFailure = false
        launch()
        openRecognitionImport()
        let camera = cameraTile()
        XCTAssertTrue(camera.waitForExistence(timeout: 6), "camera tile")
        camera.tap(); settle(2)
        let alert = springboard.alerts.firstMatch
        XCTAssertTrue(alert.waitForExistence(timeout: 10), "freshly reset camera permission asks again")
        print("R218 CAMERA_PROMPT_AGAIN texts=\(alert.staticTexts.allElementsBoundByIndex.map { $0.label })")
        alert.buttons["允许"].tap(); settle(3)
        let shutter = app.buttons["拍照"].firstMatch
        XCTAssertTrue(shutter.waitForExistence(timeout: 15), "system camera shutter; buttons=\(buttons("").prefix(30)) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(20).map { $0.label })")
        print("R218 CAMERA_UI_BUTTONS=\(buttons("").prefix(30))")
        shot("e02-camera-04-authorized-system-camera-no-feed")
        let beforeShutter = XCUIScreen.main.screenshot().pngRepresentation
        shutter.tap(); settle(3)
        let afterShutter = XCUIScreen.main.screenshot().pngRepresentation
        print("R218 CAMERA_SHUTTER_IDENTICAL=\(beforeShutter == afterShutter)")
        XCTAssertTrue(app.buttons["拍照"].exists, "still in camera UI after shutter (simulator has no camera feed)")
        XCTAssertFalse(any("识别前检查").exists, "shutter did not produce a page on simulator without camera feed")
        XCTAssertEqual(beforeShutter, afterShutter, "simulator camera UI unchanged after shutter")
        shot("e02-camera-05-after-shutter-no-photo")
        let close = app.buttons["关闭"].firstMatch
        if close.exists {
            print("R218 closing camera via 关闭")
            close.tap()
        } else {
            let cancel = app.buttons["取消"].firstMatch
            XCTAssertTrue(cancel.exists, "camera close/cancel; buttons=\(buttons("").prefix(30))")
            print("R218 closing camera via 取消")
            cancel.tap()
        }
        settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 10), "back at recognition import after camera close")
        XCTAssertFalse(any("识别前检查").exists, "camera close leaves no picked page")
        XCTAssertFalse(containing("失败").exists, "camera close is cancellation, not failure")
        shot("e02-camera-06-closed-back-at-sources")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back at library")
        print("R218 CAMERA_GRANTED_DONE")
    }

    // 正路：空曲库 → 添加 → 识别导入 → 相册 → 系统照片选择器点这张真实页 →
    // 识别前检查 → 开始 → 新识别本地检测器进度 → 校对 → 保存 → 打开。
    func testE02AlbumRecognitionCheckStartProgressProofreadSaveAndOpen() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        shot("e02-01-library-empty")
        openRecognitionImport()
        shot("e02-03-recognition-import-sources")
        XCTAssertTrue(any("从「文件」里选一张图片或 PDF").exists, "file hint visible")
        XCTAssertTrue(any("从相册选一张拍摄好的谱面照片").exists, "album hint visible")
        XCTAssertTrue(any("当场拍一张谱面照片").exists, "camera hint visible")
        let tile = albumTile()
        XCTAssertTrue(tile.waitForExistence(timeout: 6), "album tile")
        print("R218 album tile=\(tile.label)")
        tile.tap(); settle(3)
        XCTAssertTrue(app.staticTexts["照片"].firstMatch.waitForExistence(timeout: 15), "system Photos picker opened")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "搜索你的图库")).firstMatch.exists,
                      "system Photos picker search placeholder")
        shot("e02-04-system-photo-picker-real-page")
        // iPad Pro 13-inch / iOS 26.5 portrait: the seeded real page is the first thumbnail,
        // at about (464, 661) points in a 1032 x 1376 pt window. Single-selection PHPicker
        // dismisses itself after tapping that thumbnail.
        app.coordinate(withNormalizedOffset: CGVector(dx: 464.0 / 1032.0, dy: 661.0 / 1376.0)).tap()
        settle(3)
        waitForQualityGate()
        shot("e02-05-preflight-album-photo")
        let progress = startAndCaptureLocalDetector("e02-06-running-new-detector")
        XCTAssertTrue(progress.contains("本地检测器"), "visible new local detector progress")
        waitReady(300)
        XCTAssertTrue(containing("相册照片").exists, "proofreading names the source as 相册照片")
        shot("e02-07-proofreading-ready")
        let initialIssues = unresolvedCount()
        print("R218 initial issue count=\(initialIssues) labels=\(labels("处需要确认").prefix(6))")
        _ = acknowledgeAll()
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 8), "save ready after acknowledgements; buttons=\(buttons("保存").prefix(10))")
        XCTAssertTrue(save.isEnabled, "save enabled after acknowledgements")
        shot("e02-08-all-issues-acknowledged")
        save.tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 90), "saved album recognition offers open score")
        XCTAssertFalse(any("尚未保存").exists, "saved proofreading is clean")
        shot("e02-09-saved-open-score")
        print("R218_MARKER_AFTER_SAVE")
        app.buttons["打开曲谱"].tap()
        ensureReaderChrome()
        let page = pageText()
        print("R218 reader after save page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "saved album score opens in the real reader")
        shot("e02-10-opened-saved-score-after-save")
        print("R218_MARKER_AFTER_OPEN")
    }

    // 终止上一段进程后普通启动，从曲库搜索并打开刚保存的识别谱。
    func testE02SavedAlbumScoreReopensAfterTerminate() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        search("识别乐谱")
        let all = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别乐谱"))
            .allElementsBoundByIndex.prefix(20).map { $0.label }
        print("R218 library after restart matches=\(all)")
        let scoreCard = app.buttons.matching(
            NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "识别乐谱", " 页")
        ).firstMatch
        XCTAssertTrue(scoreCard.waitForExistence(timeout: 12), "saved generated score card after restart; labels=\(labels("识别乐谱").prefix(12))")
        print("R218 reopened card=\(scoreCard.label)")
        shot("e02-11-library-saved-score-after-restart")
        scoreCard.tap()
        ensureReaderChrome()
        let page = pageText()
        print("R218 reader after restart page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "saved album score opens after terminate and ordinary relaunch")
        shot("e02-12-reopened-saved-score-after-restart")
        print("R218_MARKER_AFTER_RESTART_REOPEN")
    }
}
