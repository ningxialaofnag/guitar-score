import XCTest

/// D-053 R145 final-app whole-book entry check.  This drives only the installed
/// candidate App through the real local UI and sends work to the separately
/// rebuilt local recognition host.  No product shortcut flags are passed except
/// the standard first-run guide skip.
final class D053R145WholeBookTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let title = "彝族舞曲（杨雪霏版）"
    private let shortTitle = "彝族舞曲"
    private let totalPages = 15
    private let host = "http://127.0.0.1:18945"

    private func mark(_ line: String) {
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
    private func marker(_ name: String, _ extra: String = "") {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
        mark("D053R145 SHOT \(name) \(extra)")
    }
    private func now() -> Double { Date().timeIntervalSince1970 }
    private func settle(_ seconds: Double = 1) { Thread.sleep(forTimeInterval: seconds) }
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
    private func button(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchEnvironment["GUITAR_SCORE_RECOGNITION_HOST"] = host
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(8))")
        mark("D053R145 LAUNCHED host=\(host) at=\(now())")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists { app.buttons["清除搜索"].tap(); settle(1) }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 6), "empty search placeholder")
    }
    private func typeSearch(_ text: String) {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder before typing")
        placeholder.tap(); settle(0.5)
        app.typeText(text); settle(1)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    private func ensureViewerChrome() {
        if app.buttons["更多"].waitForExistence(timeout: 1.5) { return }
        showChrome()
        if !app.buttons["更多"].waitForExistence(timeout: 8) { showChrome() }
        XCTAssertTrue(app.buttons["更多"].waitForExistence(timeout: 8),
                      "viewer 更多 after ensure; labels=\(labels("第").prefix(14)) buttons=\(buttons("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no-page)"
    }
    private func waitPage(_ expected: String, _ timeout: Double = 20) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if pageText() == expected { return true }
            if !app.buttons["更多"].exists { showChrome() }
            Thread.sleep(forTimeInterval: 0.4)
        }
        return false
    }
    private func selectViewerPage(_ page: Int) {
        let target = "第 \(page) / \(totalPages) 页"
        for _ in 0..<(totalPages + 4) {
            if pageText() == target { return }
            if !app.buttons["更多"].exists { showChrome() }
            let cur = pageText()
            guard let n = Int(cur.replacingOccurrences(of: "第 ", with: "").replacingOccurrences(of: " 页", with: "").components(separatedBy: " / ").first ?? ""), n >= 1 else {
                settle(0.6); continue
            }
            let label = n < page ? "下一页 ›" : "‹ 上一页"
            XCTAssertTrue(app.buttons[label].waitForExistence(timeout: 5), "page nav \(label) at \(cur)")
            app.buttons[label].tap(); settle(1.4)
        }
        XCTAssertEqual(pageText(), target, "selected viewer page")
    }
    private func waitForPicker() {
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 12), "system file picker cancel")
        let deadline = Date().addingTimeInterval(10)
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
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "AP06-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 4) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 6),
                      "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(24).map { $0.label })")
        mark("D053R145 PICK \(target.label)")
        target.tap()
    }
    private func importOriginalFixture(_ fragment: String, pageText: String) {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add before import")
        any("添加").tap(); settle(1)
        let entry = containing("导入原谱")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "import original entry")
        entry.tap(); settle(2)
        waitForPicker()
        selectFixture(fragment)
        settle(2)
        typeSearch(fragment)
        let imported = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        XCTAssertTrue(imported.waitForExistence(timeout: 30),
                      "imported card \(fragment); labels=\(labels(fragment).prefix(8))")
        XCTAssertTrue(imported.label.contains(pageText), "imported card \(imported.label) includes \(pageText)")
        XCTAssertFalse(containing("导入原乐谱失败").exists, "no import failure banner")
        mark("D053R145 IMPORTED \(imported.label)")
    }
    private func card(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func openOriginal(_ where_: String) {
        clearSearchIfAny()
        typeSearch(shortTitle)
        let c = card(shortTitle)
        XCTAssertTrue(c.waitForExistence(timeout: 10), "original card before open \(where_); labels=\(labels(shortTitle).prefix(10))")
        c.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer \(where_)")
        settle(2.2)
        ensureViewerChrome()
    }
    private func unresolvedCount() -> Int {
        let el = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "^[0-9]+ 处需要确认$")).firstMatch
        if !el.exists { return 0 }
        return Int(el.label.components(separatedBy: " ").first ?? "") ?? -1
    }
    private func acknowledgeAll() -> Int {
        var taps = 0
        let initial = unresolvedCount()
        for _ in 0..<400 {
            if unresolvedCount() == 0 { break }
            let ack = app.buttons["确认保留"].firstMatch
            if ack.exists && ack.isEnabled { ack.tap(); taps += 1; settle(0.25) }
            let next = app.buttons["下一处"].firstMatch
            if next.exists && next.isEnabled { next.tap(); settle(0.25) }
        }
        let remaining = unresolvedCount()
        mark("D053R145 ACK initial=\(initial) taps=\(taps) remaining=\(remaining)")
        XCTAssertEqual(remaining, 0, "all initial issues acknowledged before saving")
        return taps
    }
    private func saveAndWait(_ page: Int, _ expectOpen: Bool) {
        let save = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@ OR label BEGINSWITH %@", "保存到乐谱", "生成整本指法谱")).firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 10), "save control page \(page); buttons=\(buttons("保存").prefix(12))")
        XCTAssertTrue(save.isEnabled, "save enabled page \(page): \(save.label)")
        let t0 = now()
        mark("D053R145 SAVE_TAP page=\(page) at=\(t0) label=\(save.label)")
        save.tap()
        let open = app.buttons["打开曲谱"]
        let cached = any("本页已保存")
        let failed = any("保存失败")
        let deadline = Date().addingTimeInterval(180)
        while Date() < deadline {
            if open.exists || (!expectOpen && cached.exists) || failed.exists { break }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTAssertFalse(failed.exists, "save did not fail page \(page); labels=\(labels("保存").prefix(12))")
        if expectOpen {
            XCTAssertTrue(open.exists, "whole book open action page \(page); labels=\(labels("保存").prefix(12))")
        } else {
            XCTAssertTrue(cached.exists, "page cache saved marker page \(page); labels=\(labels("保存").prefix(12))")
        }
        XCTAssertFalse(any("尚未保存").exists, "saved proofreading clean page \(page)")
        mark("D053R145 SAVED page=\(page) at=\(now()) elapsed=\(String(format: "%.3f", now()-t0)) open=\(open.exists) cached=\(cached.exists)")
    }
    private func recognizePage(_ page: Int) {
        selectViewerPage(page)
        ensureViewerChrome()
        XCTAssertEqual(pageText(), "第 \(page) / \(totalPages) 页", "viewer target page \(page)")
        marker("r145-page\(page)-01-original")
        let tTap = now()
        app.buttons["识别"].tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 60), "preflight page \(page); labels=\(labels("识别").prefix(12))")
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 12), "start button page \(page)")
        let gate = labels("这张").joined(separator: " | ")
        mark("D053R145 PREFLIGHT page=\(page) at=\(now()) gate=\(gate)")
        marker("r145-page\(page)-02-preflight")
        let t0 = now()
        app.buttons["开始识别"].tap()
        var sawDetector = false
        var lastProgress = ""
        let progressDeadline = Date().addingTimeInterval(20)
        while Date() < progressDeadline {
            if containing("本地检测器").exists {
                let p = labels("本地检测器").joined(separator: " || ")
                if !p.isEmpty { sawDetector = true; lastProgress = p; break }
            }
            if any("识别失败").exists || any("校对乐谱").exists { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        mark("D053R145 DETECTOR page=\(page) saw=\(sawDetector) progress=\(lastProgress)")
        let deadline = Date().addingTimeInterval(300)
        while Date() < deadline && !any("校对乐谱").exists && !any("识别失败").exists {
            Thread.sleep(forTimeInterval: 0.28)
        }
        let tReady = now()
        let ready = any("校对乐谱").exists
        let failed = any("识别失败").exists
        if !ready {
            mark("D053R145 FAIL page=\(page) ready=\(ready) failure=\(failed) labels=\(labels("识别").prefix(30)) running=\(labels("正在").prefix(10))")
        }
        XCTAssertTrue(ready, "proofreading ready page \(page); labels=\(labels("识别").prefix(20)) \(labels("失败").prefix(8))")
        XCTAssertFalse(failed, "recognition did not fail page \(page)")
        settle(1.2)
        let issues = unresolvedCount()
        marker("r145-page\(page)-03-ready", "issues=\(issues)")
        mark("D053R145 READY page=\(page) tap=\(tTap) start=\(t0) ready=\(tReady) detector_to_ready=\(String(format: "%.3f", tReady-t0)) tap_to_ready=\(String(format: "%.3f", tReady-tTap)) issues=\(issues)")
        if issues > 0 { _ = acknowledgeAll() }
        saveAndWait(page, page == totalPages)
        marker("r145-page\(page)-04-saved")
        if page == totalPages {
            let open = app.buttons["打开曲谱"]
            XCTAssertTrue(open.waitForExistence(timeout: 10), "open linked whole book after final page")
            open.tap()
            settle(4)
            let p = readerPage()
            mark("D053R145 WHOLE_BOOK_OPENED pageText=\(p)")
            marker("r145-whole-book-opened", "pageText=\(p)")
            XCTAssertTrue(p.contains(" / "), "generated whole book enters real reader")
            let back = app.buttons["返回"].firstMatch
            if !back.exists { showChrome() }
            XCTAssertTrue(back.waitForExistence(timeout: 10), "reader back")
            back.tap(); settle(2)
            XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library after reader")
            clearSearchIfAny(); typeSearch(shortTitle)
            let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", shortTitle, " 页")).firstMatch
            XCTAssertTrue(generated.waitForExistence(timeout: 12), "generated score card; labels=\(labels(shortTitle).prefix(20))")
            mark("D053R145 GENERATED_CARD \(generated.label)")
            marker("r145-page15-05-library-generated")
        } else {
            let back = app.buttons["返回乐谱"].firstMatch
            XCTAssertTrue(back.waitForExistence(timeout: 8), "return to library page \(page)")
            back.tap(); settle(1.5)
            XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library after page \(page)")
        }
    }
    private func readerPage() -> String {
        if !any("工具").waitForExistence(timeout: 6) { showChrome() }
        if !any("工具").waitForExistence(timeout: 8) { showChrome() }
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }

    func testD053R145OriginalFifteenPageBookThroughFinalApp() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        marker("r145-00-library-before")
        importOriginalFixture(shortTitle, pageText: "15 页")
        marker("r145-00-imported")
        openOriginal("before page1 recognition")
        selectViewerPage(1)
        for page in 1...totalPages { recognizePage(page) }

        // Generated score persists across a process restart and still opens in the real reader.
        launch()
        clearSearchIfAny()
        typeSearch(shortTitle)
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", shortTitle, " 页")).firstMatch
        XCTAssertTrue(generated.waitForExistence(timeout: 12), "generated score after relaunch; labels=\(labels(shortTitle).prefix(20))")
        marker("r145-reopen-generated-card")
        generated.tap()
        let p = readerPage()
        mark("D053R145 REOPENED_READER pageText=\(p)")
        marker("r145-whole-book-reopened", "pageText=\(p)")
        XCTAssertTrue(p.contains(" / "), "reopened whole book enters reader")
        mark("D053R145 COMPLETED end=\(now())")
    }
}
