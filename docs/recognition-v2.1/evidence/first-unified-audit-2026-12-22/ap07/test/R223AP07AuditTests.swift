import XCTest

/// 第一次统一审计 · A-P07 识别前检查 → 开始识别 / 取消 / 重试。
/// 只走 M5 封存的最终包；不改产品源码。输入由系统 Files 选择器真实点选。
final class R223AP07AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")

    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(80).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).allElementsBoundByIndex
            .prefix(80).map { $0.label }
    }
    private func button(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func mark(_ line: String) {
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(8))")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists { app.buttons["清除搜索"].tap(); settle(1) }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 6), "empty search placeholder")
    }
    private func typeSearch(_ text: String) {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder")
        placeholder.tap(); settle(0.4)
        app.typeText(text); settle(0.9)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.7) }
    }
    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 12), "system file picker cancel")
        let deadline = Date().addingTimeInterval(12)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "system file picker rows")
    }
    private func selectFixture(_ fragment: String) {
        let target = app.cells.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            let myIPad = app.staticTexts["我的iPad"].firstMatch
            if myIPad.waitForExistence(timeout: 3) { myIPad.tap(); settle(1) }
        }
        if !target.waitForExistence(timeout: 2) {
            let folder = app.cells.matching(NSPredicate(format: "identifier BEGINSWITH %@", "吉他谱务,")).firstMatch
            if folder.waitForExistence(timeout: 5) { folder.tap(); settle(2) }
        }
        if !target.waitForExistence(timeout: 2) {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "AP07-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 4) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 6),
                      "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(24).map { $0.label })")
        print("R223 AP07 picker fixture=\(target.label)")
        target.tap(); settle(2)
    }
    private func openAddMenu() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add before menu")
        any("添加").tap(); settle(1)
    }
    private func importOriginalViaFiles(_ fragment: String) {
        clearSearchIfAny()
        openAddMenu()
        let entry = containing("导入原谱")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "normal original import entry")
        entry.tap(); settle(2)
        waitForPicker()
        let pickerName = fragment.replacingOccurrences(of: ".pdf", with: "").replacingOccurrences(of: ".png", with: "")
        selectFixture(pickerName)
        settle(2)
        XCTAssertFalse(containing("导入原乐谱失败").exists, "no original import failure banner")
        print("R223 AP07 imported original=\(fragment); visible=\(labels(fragment).prefix(8))")
    }
    private func originalCard(_ title: String) -> XCUIElement {
        clearSearchIfAny()
        typeSearch(title)
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", title)).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20),
                      "original card \(title); labels=\(labels(title).prefix(8))")
        return card
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    private func openRecognitionImport() {
        clearSearchIfAny()
        openAddMenu()
        let entry = button("识别导入")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "add menu recognition import; buttons=\(buttons("识别").prefix(10))")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        XCTAssertTrue(containing("选一张谱面照片或 PDF").waitForExistence(timeout: 6), "recognition import subtitle")
    }
    private func tapFileRecognitionSource() {
        let tile = button("从「文件」里选一张图片或 PDF")
        if tile.waitForExistence(timeout: 3) {
            tile.tap()
        } else {
            let text = app.staticTexts["文件"].firstMatch
            XCTAssertTrue(text.waitForExistence(timeout: 5),
                          "file source tile; buttons=\(buttons("").prefix(20))")
            text.tap()
        }
        settle(2)
        waitForPicker()
    }
    private func exactStaticTexts(_ label: String) -> [XCUIElement] {
        app.staticTexts.matching(NSPredicate(format: "label == %@", label)).allElementsBoundByIndex
    }
    private func waitExactStaticText(_ label: String, minCount: Int = 1, timeout: Double) -> [XCUIElement] {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            let matches = exactStaticTexts(label)
            if matches.count >= minCount { return matches }
            Thread.sleep(forTimeInterval: 0.08)
        }
        return []
    }
    private func assertTopTitle(_ label: String, timeout: Double = 20,
                                file: StaticString = #filePath, line: UInt = #line) -> [XCUIElement] {
        let matches = waitExactStaticText(label, timeout: timeout)
        XCTAssertFalse(matches.isEmpty,
                       "top title \(label); matching=\(labels("识别").prefix(20)); buttons=\(buttons("").prefix(20))",
                       file: file, line: line)
        XCTAssertTrue(matches.contains { $0.frame.minY < 250 },
                      "\(label) is the top heading, frames=\(matches.map { "\($0.frame)" })",
                      file: file, line: line)
        return matches
    }
    private func waitQualityGate(_ page: String? = nil, timeout: Double = 40) -> String {
        _ = assertTopTitle("识别前检查", timeout: timeout)
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 10), "quality gate start button")
        if let page = page {
            XCTAssertTrue(containing(page).waitForExistence(timeout: 25),
                          "quality gate \(page); labels=\(labels("第 ").prefix(12))")
        }
        let summary = labels("这张").joined(separator: " | ") + " || " + labels("没有找到").joined(separator: " | ")
        print("R223 AP07 QG page=\(page ?? "-") summary=\(summary)")
        return summary
    }
    private func internalMarkersInVisibleTree() -> [String] {
        let markers = ["Traceback", "traceback", "INFERENCE_FAILED", "HTTP 422", "/Users/", "p000-s", "worker", "Exception"]
        var hits: [String] = []
        for marker in markers {
            let found = labels(marker)
            if !found.isEmpty { hits.append(contentsOf: found.prefix(3)) }
        }
        return hits
    }

    // Setup: import both real score fixtures through the system file picker.
    func test00SeedOriginals() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        shot("ap07-01-library-empty")
        importOriginalViaFiles("r160-lagrima.pdf")
        originalCard("r160-lagrima")
        shot("ap07-02-imported-real-pdf-card")
        importOriginalViaFiles("ap06-proof-pdf.pdf")
        originalCard("ap06-proof-pdf")
        shot("ap07-03-two-imported-originals")
        app.terminate()
        mark("R223 AP07 SEED DONE")
    }

    // A. Long-press original → preflight page 1 → next page 2 → return; no recognition run.
    func testAP07LongPressPreflightPageSwitchReturnNoWrite() {
        continueAfterFailure = false
        launch()
        let card = originalCard("r160-lagrima")
        print("R223 AP07 A imported card=\(card.label)")
        card.press(forDuration: 1.4); settle(1.3)
        XCTAssertTrue(button("识别").waitForExistence(timeout: 6),
                      "long-press menu recognition; buttons=\(buttons("").prefix(25))")
        XCTAssertTrue(button("导出").exists, "long-press menu is present")
        shot("ap07-04-longpress-original-menu")
        button("识别").tap()

        let summary = waitQualityGate("第 1/2 页")
        XCTAssertTrue(summary.contains("这张谱面看起来很清楚") || summary.contains("这张照片可能不够清楚"),
                      "preflight gives one plain verdict: \(summary)")
        XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "preflight is not proofreading")
        shot("ap07-05-longpress-preflight-page1")

        let next = app.buttons["下一页"].firstMatch
        XCTAssertTrue(next.waitForExistence(timeout: 6), "preflight next page button")
        next.tap()
        XCTAssertTrue(containing("第 2/2 页").waitForExistence(timeout: 35),
                      "preflight switches to page 2/2 before recognition; labels=\(labels("第 ").prefix(12))")
        _ = assertTopTitle("识别前检查", timeout: 10)
        XCTAssertTrue(app.buttons["开始识别"].exists, "start still offered on page 2/2")
        shot("ap07-06-preflight-page2-after-switch")

        app.buttons["返回乐谱"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "return from preflight to library")
        XCTAssertFalse(any("识别前检查").exists, "preflight dismissed")
        XCTAssertFalse(any("正在识别").exists, "recognition did not start before return")
        XCTAssertFalse(any("校对乐谱").exists, "no proofreading after return")
        shot("ap07-07-after-return-from-preflight")
        app.terminate()
        mark("R223 AP07 A DONE")
    }

    // B. Viewer "识别" → preflight → start → top title 正在识别 → cancel during run.
    func testAP07ViewerStartThenCancelDuringRecognition() {
        continueAfterFailure = false
        launch()
        let card = originalCard("ap06-proof-pdf")
        card.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer opens")
        if !app.buttons["识别"].waitForExistence(timeout: 2) { showChrome() }
        XCTAssertTrue(app.buttons["识别"].waitForExistence(timeout: 8),
                      "viewer recognition entry; buttons=\(buttons("").prefix(30))")
        shot("ap07-08-original-viewer-with-recognize")

        app.buttons["识别"].tap()
        // 单页识别前检查只显示文件名，不显示「第 1/1 页」。
        let summary = waitQualityGate()
        XCTAssertTrue(summary.contains("这张谱面看起来很清楚") || summary.contains("这张照片可能不够清楚"),
                      "viewer entry reaches plain preflight: \(summary)")
        XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "viewer preflight is not proofreading")
        shot("ap07-09-viewer-preflight")

        app.buttons["开始识别"].tap()
        let runTop = assertTopTitle("正在识别", timeout: 12)
        XCTAssertTrue(any("正在识别…").waitForExistence(timeout: 3), "body says 正在识别…")
        XCTAssertTrue(app.buttons["取消"].exists, "running state has cancel")
        XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "running is not titled 校对乐谱")
        print("R223 AP07 B RUNNING top=\(runTop.map { "\($0.frame)" }) progress=\(labels("正在").prefix(8))")
        shot("ap07-10-recognition-running-top-title")

        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.exists, "cancel button exists while running")
        cancel.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 12), "cancel returns to library")
        XCTAssertFalse(any("识别前检查").exists, "preflight gone after cancel")
        XCTAssertFalse(any("校对乐谱").exists, "no proofreading after cancel")
        XCTAssertFalse(any("识别失败").exists, "cancel is not shown as failure")
        shot("ap07-11-after-cancel-library")
        app.terminate()
        mark("R223 AP07 B DONE")
    }

    // C. Recognition import → quality warning → start → failure → retry → failure → back.
    func testAP07WarningStartFailureRetryAndBack() {
        continueAfterFailure = true
        launch()
        openRecognitionImport()
        tapFileRecognitionSource()
        selectFixture("r191-no-staff")

        _ = waitQualityGate(nil, timeout: 40)
        XCTAssertTrue(containing("这张照片可能不够清楚").waitForExistence(timeout: 8), "plain quality warning")
        XCTAssertTrue(containing("没有找到五线谱").exists, "warning names no-staff problem")
        XCTAssertTrue(containing("仍然可以开始识别").exists, "warning allows start")
        XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "warning gate is not proofreading")
        shot("ap07-12-no-staff-quality-warning")

        app.buttons["开始识别"].tap()
        // 新本地检测器对无谱线页会很快自然失败；能观察到运行态就留一张，不能则直接看失败态。
        let startedRunning = waitExactStaticText("正在识别", timeout: 1.0)
        if !startedRunning.isEmpty {
            print("R223 AP07 C STARTED RUNNING titles=\(startedRunning.map { "\($0.frame)" }) progress=\(labels("正在").prefix(8))")
            XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "warning-start running is not proofreading")
            shot("ap07-13-warning-start-running")
        }

        let failed = waitExactStaticText("识别失败", minCount: 2, timeout: 120)
        XCTAssertGreaterThanOrEqual(failed.count, 2,
                                    "top title + failed panel heading; labels=\(labels("识别失败").prefix(8))")
        XCTAssertTrue(failed.contains { $0.frame.minY < 250 }, "failed heading at top: \(failed.map { $0.frame })")
        XCTAssertTrue(failed.contains { $0.frame.midY > 300 }, "failed panel heading in card: \(failed.map { $0.frame })")
        XCTAssertTrue(app.buttons["重试"].exists, "failure offers retry")
        XCTAssertTrue(app.buttons["返回乐谱"].exists, "failure offers back")
        XCTAssertTrue(exactStaticTexts("校对乐谱").isEmpty, "failed screen is not proofreading")
        let failureMarkers = internalMarkersInVisibleTree()
        print("R223 AP07 C FAILED markers=\(failureMarkers) labels=\(labels("识别失败").prefix(8)) extra=\(labels("没有找到").prefix(6))")
        XCTAssertTrue(failureMarkers.isEmpty, "failure must not expose internal markers: \(failureMarkers)")
        shot("ap07-14-recognition-failed")

        let retry = app.buttons["重试"].firstMatch
        XCTAssertTrue(retry.exists, "retry button before tap")
        retry.tap()
        let retryRunning = waitExactStaticText("正在识别", timeout: 1.0)
        print("R223 AP07 C RETRY RUNNING observed=\(!retryRunning.isEmpty) titles=\(retryRunning.map { "\($0.frame)" })")
        XCTAssertFalse(retryRunning.isEmpty, "retry shows 正在识别 before its second failure")
        if !retryRunning.isEmpty { shot("ap07-15-retry-running") }

        let failedAgain = waitExactStaticText("识别失败", minCount: 2, timeout: 120)
        XCTAssertGreaterThanOrEqual(failedAgain.count, 2, "retry ends in same clear failed state")
        XCTAssertTrue(app.buttons["重试"].exists, "after retry failure, retry still available")
        XCTAssertTrue(app.buttons["返回乐谱"].firstMatch.exists, "after retry failure, back still available")
        let failureAgainMarkers = internalMarkersInVisibleTree()
        print("R223 AP07 C RETRY FAILED markers=\(failureAgainMarkers) extra=\(labels("没有找到").prefix(6))")
        XCTAssertTrue(failureAgainMarkers.isEmpty, "retry failure must not expose internal markers: \(failureAgainMarkers)")
        shot("ap07-16-retry-failed")

        app.buttons["返回乐谱"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "failure back returns to library")
        XCTAssertFalse(any("识别失败").exists, "failure state is gone")
        XCTAssertFalse(any("校对乐谱").exists, "no stale proofreading screen")
        shot("ap07-17-after-failure-back-library")
        app.terminate()
        mark("R223 AP07 C DONE")
    }

    // D. Recognition import whole PDF → queue starts → kill process; host checks GSQP1.
    func testAP07WholePDFStartsQueueAndPersistsPending() {
        continueAfterFailure = false
        launch()
        openRecognitionImport()
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF recognition action")
        whole.tap(); settle(2)
        waitForPicker()
        selectFixture("three-pages-omr-page")

        let queued = containing("已加入后台识别队列")
        XCTAssertTrue(queued.waitForExistence(timeout: 25),
                      "enqueue notice; labels=\(labels("已加入").prefix(5))")
        print("R223 AP07 D QUEUE NOTICE=\(queued.label)")
        shot("ap07-18-whole-pdf-queued")
        let queueEntry = containing("查看队列")
        XCTAssertTrue(queueEntry.waitForExistence(timeout: 10), "queue bar shown")
        queueEntry.tap(); settle(1.3)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "queue screen")
        // 新识别每页约几十秒；XCTest 查询期间首张可能已结束。只要求队列仍在推进，随后立刻硬终止。
        let queueRows = labels("第 ").joined(separator: " | ")
        XCTAssertTrue(containing("第 1/3 页").waitForExistence(timeout: 5), "queue row 1")
        XCTAssertTrue(containing("第 2/3 页").exists, "queue row 2")
        XCTAssertTrue(containing("第 3/3 页").exists, "queue row 3")
        let runningLabels = labels("识别中")
        let waitingLabels = labels("等待")
        print("R223 AP07 D QUEUE rows=\(queueRows) running=\(runningLabels) waiting=\(waitingLabels)")
        XCTAssertTrue(!runningLabels.isEmpty || !waitingLabels.isEmpty,
                      "queue still has active/waiting work before hard terminate; labels=\(labels("页").prefix(20))")
        shot("ap07-19-queue-screen-just-after-start")
        mark("R223 AP07 D QUEUED")
        Thread.sleep(forTimeInterval: 0.4)
        app.terminate()
        mark("R223 AP07 D TERMINATED")
    }
}
