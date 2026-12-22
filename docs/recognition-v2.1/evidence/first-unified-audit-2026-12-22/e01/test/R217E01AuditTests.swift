import XCTest

/// 第一次统一审计 · E-01：识别导入 → 文件 → 真实谱页 → 检查 → 开始 → 新识别进度 → 校对 → 保存 → 重开。
/// 只走最终包的真实界面；不改产品源码，不传识别/保存专用启动参数。
final class R217E01AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")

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
            .allElementsBoundByIndex.prefix(50).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(50).map { $0.label }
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
    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 15), "system file picker cancel")
        let deadline = Date().addingTimeInterval(15)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "system file picker shows rows")
    }
    private func selectFixture(_ fragment: String) {
        let target = app.cells.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            for name in ["我的iPad", "我的 iPad", "浏览"] {
                let entry = app.staticTexts[name].firstMatch
                if entry.waitForExistence(timeout: 1.2) && entry.isHittable {
                    entry.tap(); settle(1.3)
                    if target.exists { break }
                }
            }
        }
        if !target.waitForExistence(timeout: 2) {
            let folder = app.cells.matching(
                NSPredicate(format: "identifier BEGINSWITH %@ OR label CONTAINS %@", "吉他谱务,", "吉他谱务")
            ).firstMatch
            if folder.waitForExistence(timeout: 5) { folder.tap(); settle(2) }
        }
        if !target.exists {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "R160-import-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 5) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 8), "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(30).map { $0.label }) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(45).map { $0.label })")
        print("R217 picker fixture=\(target.label)")
        shot("e01-04-system-file-picker-real-page")
        target.tap(); settle(2)
    }
    private func openRecognitionImport() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        shot("e01-02-add-menu")
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "add menu recognition import; buttons=\(buttons("").prefix(25))")
        XCTAssertTrue(entry.label.contains("文件") && entry.label.contains("相册") && entry.label.contains("相机"),
                      "add menu names all three recognition sources: \(entry.label)")
        print("R217 recognition import entry=\(entry.label)")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        XCTAssertTrue(containing("选一张谱面照片或 PDF").waitForExistence(timeout: 6), "recognition import subtitle")
        XCTAssertTrue(any("从「文件」里选一张图片或 PDF").exists, "file source hint visible")
        XCTAssertTrue(any("从相册选一张拍摄好的谱面照片").exists, "album source hint visible")
        XCTAssertTrue(any("当场拍一张谱面照片").exists, "camera source hint visible")
        print("R217 sources=\(labels("从").prefix(8))")
        shot("e01-03-recognition-import-sources")
    }
    private func chooseFileSource() {
        let tile = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "从「文件」里选一张图片或 PDF")).firstMatch
        if tile.waitForExistence(timeout: 3) {
            print("R217 file tile=\(tile.label)")
            tile.tap()
        } else {
            let text = app.staticTexts["文件"].firstMatch
            XCTAssertTrue(text.waitForExistence(timeout: 5), "file source tile; buttons=\(app.buttons.allElementsBoundByIndex.prefix(20).map { $0.label })")
            text.tap()
        }
        settle(2)
        waitForPicker()
        selectFixture("e01-fullpage")
    }
    private func waitQualityGate() -> String {
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40), "preflight heading; labels=\(labels("识别").prefix(12))")
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 10), "preflight start recognition button")
        XCTAssertTrue(containing("e01-fullpage").waitForExistence(timeout: 10), "preflight names the selected file")
        let summary = labels("这张").joined(separator: " | ") + " || " + labels("没有找到").joined(separator: " | ")
        print("R217 QG=\(summary)")
        return summary
    }
    private func startAndCaptureLocalDetector(_ shotName: String) -> String {
        app.buttons["开始识别"].tap()
        let detector = containing("本地检测器")
        let deadline = Date().addingTimeInterval(40)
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
        print("R217 DETECTOR_PROGRESS=\(captured)")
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
        print("R217 READY texts=\(labels("确认").prefix(10)) buttons=\(buttons("").prefix(18))")
        print("R217 READY_MESSAGES=\(labels("谱面").prefix(10)) \(labels("无指法").prefix(10))")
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
        print("R217 ACK initial=\(initial) taps=\(taps) remaining=\(remaining) confirmed=\(labels("已确认").prefix(6))")
        XCTAssertEqual(remaining, 0, "all initial issues acknowledged before saving")
        return taps
    }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 10) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome is visible; labels=\(labels("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }

    // 第一段：从曲库空库开始，走完识别导入→文件→检查→开始→进度→校对→保存→立即打开。
    func testE01FileRecognitionCheckStartProgressProofreadSaveAndOpen() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        shot("e01-01-library-empty")
        openRecognitionImport()
        chooseFileSource()

        let summary = waitQualityGate()
        XCTAssertTrue(summary.contains("这张谱面看起来很清楚") || summary.contains("这张照片可能不够清楚"), "plain preflight verdict")
        shot("e01-05-preflight-real-page")

        let progress = startAndCaptureLocalDetector("e01-06-running-new-detector")
        XCTAssertTrue(progress.contains("本地检测器"), "visible new local detector progress")
        waitReady(300)
        XCTAssertTrue(containing("e01-fullpage.png").exists, "proofreading names the selected file")
        shot("e01-07-proofreading-ready")
        let initialIssues = unresolvedCount()
        print("R217 initial issue count=\(initialIssues) labels=\(labels("处需要确认").prefix(6))")
        _ = acknowledgeAll()
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 8), "save ready after acknowledgements; buttons=\(buttons("保存").prefix(10))")
        XCTAssertTrue(save.isEnabled, "save enabled after acknowledgements")
        shot("e01-08-all-issues-acknowledged")
        save.tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 90), "saved single recognition import offers open score")
        XCTAssertFalse(any("尚未保存").exists, "saved proofreading is clean")
        shot("e01-09-saved-open-score")
        print("R217_MARKER_AFTER_SAVE")
        app.buttons["打开曲谱"].tap()
        ensureReaderChrome()
        let page = pageText()
        print("R217 reader after save page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "saved score opens in the real reader")
        shot("e01-10-opened-saved-score-after-save")
        print("R217_MARKER_AFTER_OPEN")
    }

    // 第二段：终止上一段进程后普通启动，从曲库重新找到已保存的五线谱/指法谱并打开。
    func testE01SavedScoreReopensAfterTerminate() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        search("e01-fullpage")
        let all = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "e01-fullpage"))
            .allElementsBoundByIndex.prefix(12).map { $0.label }
        print("R217 library after restart matches=\(all)")
        let scoreCard = app.buttons.matching(
            NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "e01-fullpage", " 页")
        ).firstMatch
        XCTAssertTrue(scoreCard.waitForExistence(timeout: 12), "saved generated score card after restart; labels=\(labels("e01-fullpage").prefix(12))")
        print("R217 reopened card=\(scoreCard.label)")
        shot("e01-11-library-saved-score-after-restart")
        scoreCard.tap()
        ensureReaderChrome()
        let page = pageText()
        print("R217 reader after restart page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "saved score opens after terminate and ordinary relaunch")
        shot("e01-12-reopened-saved-score-after-restart")
        print("R217_MARKER_AFTER_RESTART_REOPEN")
    }
}
