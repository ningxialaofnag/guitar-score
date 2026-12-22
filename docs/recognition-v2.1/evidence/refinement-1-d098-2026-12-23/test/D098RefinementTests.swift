import XCTest

/// 精修 #01 D-098：真实两页 r160-lagrima.pdf 从查看器新识别到校对、保存、重开。
/// 只走更新后的真实 App 界面；不传识别/保存专用启动参数，不改样本或阈值。
final class D098RefinementTests: XCTestCase {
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
        if app.buttons["清除搜索"].exists { app.buttons["清除搜索"].tap(); settle(1) }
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
    private func libraryCard(_ title: String) -> XCUIElement {
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", title, "页")).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 10), "original card \(title); labels=\(labels(title).prefix(10))")
        print("R098 card=\(card.label)")
        return card
    }
    private func waitLibrary(_ why: String) {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library visible \(why)")
        settle(1)
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    private func viewerPage() -> String {
        let m = app.descendants(matching: .any).matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / 2 页")).firstMatch
        return m.exists ? m.label : "(no viewer page)"
    }
    private func openOriginal(_ why: String) {
        search("r160-lagrima")
        let card = libraryCard("r160-lagrima")
        card.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 20), "original viewer \(why)")
        settle(2)
        if !any("识别").waitForExistence(timeout: 3) { showChrome() }
        XCTAssertTrue(app.buttons["识别"].exists, "viewer recognize \(why)")
    }
    private func selectViewerPage(_ page: Int, _ why: String) {
        let target = "第 \(page) / 2 页"
        let buttonLabel = page == 2 ? "下一页 ›" : "‹ 上一页"
        for _ in 0..<5 {
            if viewerPage() == target { return }
            if !app.buttons[buttonLabel].exists { showChrome() }
            XCTAssertTrue(app.buttons[buttonLabel].waitForExistence(timeout: 8),
                          "viewer page button \(buttonLabel) \(why); page=\(viewerPage()) labels=\(labels("页").prefix(8))")
            XCTAssertTrue(app.buttons[buttonLabel].isEnabled, "viewer page button enabled \(buttonLabel) \(why)")
            app.buttons[buttonLabel].tap(); settle(2)
        }
        XCTAssertEqual(viewerPage(), target, "viewer selected page \(why)")
    }
    private func startAndCaptureLocalDetector(_ shotName: String, _ why: String, timeout: Double = 40) -> String {
        app.buttons["开始识别"].tap()
        let detector = containing("本地检测器")
        let deadline = Date().addingTimeInterval(timeout)
        var captured = ""
        while Date() < deadline {
            if detector.exists {
                captured = labels("本地检测器").joined(separator: " || ")
                if !captured.isEmpty {
                    XCTAssertTrue(any("正在识别").exists, "new-recognition running heading \(why)")
                    XCTAssertFalse(any("识别失败").exists, "not failed while new detector progress is shown \(why)")
                    shot(shotName)
                    break
                }
            }
            if any("识别失败").exists { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        XCTAssertFalse(captured.isEmpty, "new local detector progress visible \(why); labels=\(labels("正在").prefix(10)) \(labels("识别").prefix(20))")
        XCTAssertTrue(captured.contains("新识别"), "progress is the new recognition path \(why)")
        print("R098 DETECTOR_PROGRESS \(why)=\(captured)")
        return captured
    }
    private func waitReady(_ timeout: Double, _ why: String) {
        let title = any("校对乐谱")
        let failed = any("识别失败")
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if title.exists { break }
            if failed.exists { break }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(title.exists, "proofreading ready \(why); labels=\(labels("识别").prefix(20)) \(labels("失败").prefix(8))")
        XCTAssertFalse(failed.exists, "recognition did not fail \(why)")
        settle(2)
        print("R098 READY \(why) texts=\(labels("确认").prefix(10)) buttons=\(buttons("").prefix(18))")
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
            if ack.exists && ack.isEnabled { ack.tap(); taps += 1; settle(0.3) }
            let next = app.buttons["下一处"].firstMatch
            if next.exists && next.isEnabled { next.tap(); settle(0.3) }
        }
        let remaining = unresolvedCount()
        print("R098 ACK initial=\(initial) taps=\(taps) remaining=\(remaining)")
        XCTAssertEqual(remaining, 0, "all issues acknowledged before saving")
        return taps
    }
    private func recognizePage(_ page: Int, tag: String) {
        selectViewerPage(page, "before recognize \(tag)")
        let pageBefore = viewerPage()
        shot("d098-\(tag)-01-original-page")
        app.buttons["识别"].tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40), "quality gate \(tag); labels=\(labels("识别").prefix(12))")
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 10), "start \(tag)")
        let gate = labels("这张").joined(separator: " | ")
        XCTAssertTrue(gate.contains("很清楚") || gate.contains("可能不够清楚"), "plain preflight verdict \(tag): \(gate)")
        shot("d098-\(tag)-02-preflight")
        let progress = startAndCaptureLocalDetector("d098-\(tag)-03-running", tag)
        waitReady(300, tag)
        XCTAssertTrue(containing("r160-lagrima.pdf").exists, "proofreading names original \(tag)")
        XCTAssertFalse(any("识别前检查").exists, "preflight left after recognition \(tag)")
        let issues = unresolvedCount()
        print("R098 \(tag) pageBefore=\(pageBefore) initialIssues=\(issues)")
        shot("d098-\(tag)-04-proofreading-ready")
        if issues > 0 { _ = acknowledgeAll() }
        shot("d098-\(tag)-05-acknowledged")
        _ = progress
    }
    private func tapSave(_ tag: String) {
        let save = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@ OR label BEGINSWITH %@", "保存到乐谱", "生成整本指法谱")).firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 10), "save control \(tag); buttons=\(buttons("保存").prefix(12))")
        XCTAssertTrue(save.isEnabled, "save enabled \(tag): \(save.label)")
        print("R098 \(tag) saveLabel=\(save.label)")
        shot("d098-\(tag)-06-save-ready")
        save.tap()
    }
    private func waitSaved(_ finalPage: Bool, _ tag: String) {
        let open = app.buttons["打开曲谱"]
        let cached = any("本页已保存")
        let failed = any("保存失败")
        let deadline = Date().addingTimeInterval(150)
        while Date() < deadline {
            if open.exists || (!finalPage && cached.exists) || failed.exists { break }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertFalse(failed.exists, "save did not fail \(tag); labels=\(labels("保存").prefix(12))")
        if finalPage {
            XCTAssertTrue(open.exists, "whole book open action \(tag); labels=\(labels("保存").prefix(12))")
            XCTAssertFalse(any("尚未保存").exists, "saved proofreading clean \(tag)")
        } else {
            XCTAssertTrue(cached.exists, "first page reports saved to page cache \(tag); labels=\(labels("保存").prefix(12))")
            XCTAssertFalse(any("尚未保存").exists, "saved first proofreading page clean \(tag)")
        }
        settle(1)
        shot("d098-\(tag)-07-saved")
        print("R098 \(tag) saved open=\(open.exists) cached=\(cached.exists)")
    }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 6) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome is visible; labels=\(labels("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }
    private func readerPageNow() -> String {
        ensureReaderChrome()
        let deadline = Date().addingTimeInterval(12)
        while Date() < deadline && pageText() == "(no page text)" { settle(0.5) }
        return pageText()
    }
    private func leaveReaderToLibrary() {
        ensureReaderChrome()
        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 8), "reader back; buttons=\(buttons("返回").prefix(8))")
        back.tap(); waitLibrary("after leaving reader")
    }
    private func assertCachedReady(_ why: String) {
        XCTAssertTrue(any("校对乐谱").waitForExistence(timeout: 15), "cached proofreading ready \(why); labels=\(labels("载入").prefix(8)) \(labels("识别").prefix(16))")
        XCTAssertFalse(any("识别前检查").exists, "cached page must not show quality gate \(why)")
        XCTAssertFalse(app.buttons["开始识别"].exists, "cached page must not offer start recognition \(why)")
        XCTAssertFalse(any("正在识别").exists, "cached page must not be running recognition \(why)")
        XCTAssertFalse(containing("本地检测器").exists, "cached readback must not show detector progress \(why)")
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 10), "saved page offers open score \(why)")
        XCTAssertFalse(any("尚未保存").exists, "cached readback is saved, not dirty \(why)")
        settle(1)
        shot("d098-\(why)-cached-proofreading")
    }

    func testD098LagrimaBothPagesRecognizeSaveAndReopen() {
        continueAfterFailure = false
        launch()

        // Page 2 from the real original viewer entry. Both pages are uncached in this simulator.
        openOriginal("page2 first")
        recognizePage(2, tag: "page2")
        tapSave("page2")
        waitSaved(false, "page2")
        app.buttons["返回乐谱"].tap()
        waitLibrary("after page2 save")

        // Page 1 from the same real viewer entry; after all page proofs exist, generate linked whole book.
        openOriginal("page1 second")
        recognizePage(1, tag: "page1")
        tapSave("page1")
        waitSaved(true, "page1")
        shot("d098-page1-08-all-proofs-saved-open-score")
        app.buttons["打开曲谱"].tap()
        let wholeBookPage = readerPageNow()
        print("R098 WHOLE_BOOK_READER_PAGE=\(wholeBookPage)")
        XCTAssertNotEqual(wholeBookPage, "(no page text)", "generated whole book opens in the real reader")
        shot("d098-page1-09-opened-whole-book")
        leaveReaderToLibrary()

        // Terminate and relaunch, then reopen the generated score from the library.
        launch()
        search("r160-lagrima")
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "r160-lagrima", " 页")).firstMatch
        XCTAssertTrue(generated.waitForExistence(timeout: 12), "generated score card after relaunch; labels=\(labels("r160-lagrima").prefix(12))")
        print("R098 REOPEN generated=\(generated.label)")
        shot("d098-reopen-01-library-generated-score")
        generated.tap()
        let firstRead = readerPageNow()
        XCTAssertNotEqual(firstRead, "(no page text)", "relaunched generated score opens in reader")
        shot("d098-reopen-02-reader")
        var seen = Set<String>([firstRead])
        for (i, dx) in [0.92, 0.15, 0.92].enumerated() {
            app.coordinate(withNormalizedOffset: CGVector(dx: dx, dy: 0.5)).tap(); settle(2)
            let p = readerPageNow()
            print("R098 REOPEN turn \(i) dx=\(dx) page=\(p)")
            if p != "(no page text)" { seen.insert(p) }
        }
        XCTAssertGreaterThanOrEqual(seen.count, 2, "reopened whole book shows both saved PDF pages; seen=\(seen)")
        shot("d098-reopen-03-second-page")
        leaveReaderToLibrary()

        // Both page proofs read back directly from the original viewer after restart.
        openOriginal("page1 cached readback")
        selectViewerPage(1, "cached page1")
        app.buttons["识别"].tap()
        assertCachedReady("page1")
        app.buttons["返回乐谱"].tap()
        waitLibrary("after page1 cached readback")

        openOriginal("page2 cached readback")
        selectViewerPage(2, "cached page2")
        app.buttons["识别"].tap()
        assertCachedReady("page2")
        app.buttons["返回乐谱"].tap()
        waitLibrary("after page2 cached readback")
        print("R098_D098_ACCEPTANCE_DONE")
    }
}
