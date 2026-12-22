import XCTest

/// 第一次统一审计 · A-P10：整本合成 → 打开 → 再校对。
/// M5 最终包、真实入口，只检查留证，不改产品源码。
final class R226AP10AuditTests: XCTestCase {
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
    private func buttonExact(_ label: String) -> XCUIElement { app.buttons[label].firstMatch }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(140).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(140).map { $0.label }
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func mark(_ line: String) {
        print("R226_MARKER_\(line)")
        FileHandle.standardOutput.write(Data(("R226_MARKER_\(line)\n").utf8))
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
        let p = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(p.waitForExistence(timeout: 6), "search placeholder")
        p.tap(); settle(0.4); app.typeText(text); settle(0.9)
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
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "AP10-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 5) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 8), "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(24).map { $0.label })")
        print("R226 picker fixture=\(target.label)")
        target.tap(); settle(2)
    }
    private func importOriginalViaFiles() {
        clearSearchIfAny()
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = containing("导入原谱")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "normal original import entry")
        entry.tap(); settle(2)
        waitForPicker(); selectFixture("AP10-three-pages")
        settle(2)
        XCTAssertFalse(containing("导入原乐谱失败").exists, "no original import failure banner")
    }
    private func originalCard(_ title: String) -> XCUIElement {
        clearSearchIfAny(); typeSearch(title)
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", title, "3 页")).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20), "original card; labels=\(labels(title).prefix(12))")
        return card
    }
    private func waitReady(_ timeout: Double) {
        let title = any("校对乐谱"); let failed = any("识别失败")
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if title.exists || failed.exists { break }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(title.exists, "proofreading ready; labels=\(labels("识别").prefix(20))")
        XCTAssertFalse(failed.exists, "recognition did not fail")
        settle(2)
    }
    private func showViewerChrome() {
        if !any("识别").waitForExistence(timeout: 5) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(app.buttons["识别"].firstMatch.waitForExistence(timeout: 10), "viewer recognition button; buttons=\(buttons("识别").prefix(8))")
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
    private func backToLibraryFromProofread() {
        XCTAssertTrue(buttonExact("返回乐谱").waitForExistence(timeout: 6), "proofread back")
        buttonExact("返回乐谱").tap(); settle(1.5)
        if !any("添加").waitForExistence(timeout: 5) {
            if app.buttons["返回"].firstMatch.exists { app.buttons["返回"].firstMatch.tap(); settle(1.5) }
            else if app.buttons["返回曲库"].firstMatch.exists { app.buttons["返回曲库"].firstMatch.tap(); settle(1.5) }
        }
        XCTAssertTrue(any("添加").waitForExistence(timeout: 12), "back at library")
    }
    private func openWholePDFQueue() {
        clearSearchIfAny()
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "recognition import menu")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF action")
        whole.tap(); settle(2)
        waitForPicker(); selectFixture("AP10-three-pages")
        XCTAssertTrue(containing("已加入后台识别队列").waitForExistence(timeout: 30), "enqueue notice")
    }
    private func summaryTexts() -> [String] {
        let prefixes = ["等待 ", "识别中 ", "已完成 ", "失败 ", "已取消 "]
        return app.staticTexts.allElementsBoundByIndex.map { $0.label }.filter { label in
            label.hasSuffix("页") && prefixes.contains { label.hasPrefix($0) }
        }
    }
    private func waitSummary(_ fragments: [String], timeout: Double) {
        let deadline = Date().addingTimeInterval(timeout)
        var current: [String] = []
        while Date() < deadline {
            current = summaryTexts()
            if current.contains(where: { s in fragments.allSatisfy { s.contains($0) } }) {
                print("R226 SUMMARY=\(current.first(where: { s in fragments.allSatisfy { s.contains($0) } })!)")
                return
            }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTFail("summary missing \(fragments); got=\(current)")
    }
    private func generatedScoreCard(_ title: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", title, " 页")).firstMatch
    }

    // A. 先从原谱查看器只识别保存第 1 页（页未齐）→ 仅「本页已保存」；
    // 再经整本队列完成 3 页合成 → 打开整本；从原谱读回第 1/3 页再改第一音并保存 →
    // 仍同一 mx-book id，不拆新卡；宿主在三个里程碑核对文件。
    func testAP10PartialSaveThenWholeBookMergeOpenAndReSaveSameBook() {
        continueAfterFailure = false
        launch()
        importOriginalViaFiles()
        let card = originalCard("AP10-three-pages")
        card.tap(); settle(2)
        showViewerChrome()
        XCTAssertTrue(any("第 1 / 3 页").waitForExistence(timeout: 15), "original viewer page 1/3; labels=\(labels("第 ").prefix(10))")
        shot("ap10-01-original-viewer-three-pages")
        buttonExact("识别").tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40), "preflight")
        XCTAssertTrue(containing("第 1/3 页").waitForExistence(timeout: 15), "preflight page 1/3; labels=\(labels("第 ").prefix(10))")
        shot("ap10-02-preflight-page1-of3")
        app.buttons["开始识别"].tap()
        waitReady(300)
        XCTAssertTrue(containing("第 1/3 页").exists, "proofreading page 1/3")
        XCTAssertTrue(containing("未发现谱面问题").waitForExistence(timeout: 15), "initial clean issue rail")
        shot("ap10-03-proofreading-page1-before-partial-save")
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 10), "save to page cache button")
        save.tap()
        let pageSaved = app.buttons["本页已保存"].firstMatch
        XCTAssertTrue(pageSaved.waitForExistence(timeout: 90), "partial book saves and only says page saved; buttons=\(buttons("保存").prefix(10))")
        XCTAssertFalse(pageSaved.isEnabled, "page-saved pill is not an open-book action")
        XCTAssertFalse(app.buttons["打开曲谱"].exists, "incomplete book does not pretend to be openable")
        print("R226 PARTIAL labels=\(labels("已保存").prefix(8)) buttons=\(buttons("保存").prefix(8))")
        shot("ap10-04-partial-page-saved-no-book")
        mark("PARTIAL_SAVED")
        Thread.sleep(forTimeInterval: 1.2)
        backToLibraryFromProofread()

        // Continue with the whole-book queue for the same original.
        openWholePDFQueue()
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 15), "queue bar")
        bar.tap(); settle(1.2)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "queue screen")
        if !summaryTexts().contains(where: { $0.contains("已完成 3 页") }) {
            waitSummary(["已完成 3 页"], timeout: 300)
        }
        let open = app.buttons["打开指法谱"].firstMatch
        XCTAssertTrue(open.waitForExistence(timeout: 120), "three pages merged; summary=\(summaryTexts())")
        XCTAssertTrue(containing("这本 3 页已合成一份整本指法谱").exists, "merged book message")
        print("R226 QUEUE_DONE summary=\(summaryTexts()) labels=\(labels("已生成").prefix(8))")
        shot("ap10-05-queue-three-pages-merged")
        mark("QUEUE_COMPLETE")
        Thread.sleep(forTimeInterval: 1.2)

        open.tap(); settle(3)
        ensureReaderChrome()
        let opened = pageText()
        print("R226 OPENED book page=\(opened) title=\(labels("AP10").prefix(8))")
        XCTAssertTrue(opened.contains("第 1 / 6 页") || opened.contains("第 1 / 3 页"), "merged book opens in reader: \(opened)")
        shot("ap10-06-merged-book-opened-reader")
        if app.buttons["返回"].firstMatch.exists { app.buttons["返回"].firstMatch.tap(); settle(2) }
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "reader back returns to library")

        // 再从原谱读回已保存的第 1/3 页，改第一音并再次保存。
        let again = originalCard("AP10-three-pages")
        again.press(forDuration: 1.4); settle(1.3)
        XCTAssertTrue(buttonExact("识别").waitForExistence(timeout: 6), "long-press recognition on cached three-page original")
        buttonExact("识别").tap()
        waitReady(60)
        XCTAssertTrue(containing("第 1/3 页").waitForExistence(timeout: 15), "reopened cached page 1/3")
        XCTAssertTrue(app.buttons["打开曲谱"].exists, "saved whole-book offers open before edit")
        XCTAssertFalse(containing("尚未保存").exists, "cached saved page not dirty")
        shot("ap10-07-reproofread-page1-from-saved-whole")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.2065, dy: 0.220)).tap(); settle(1.2)
        XCTAssertTrue(app.buttons["全音符"].waitForExistence(timeout: 5), "duration popup on cached proofread page")
        app.buttons["全音符"].tap(); settle(2.5)
        XCTAssertTrue(containing("1 处需要确认").waitForExistence(timeout: 10), "edit creates one issue")
        XCTAssertFalse(app.buttons["打开曲谱"].exists, "edit removes open-until-saved")
        XCTAssertTrue(buttonExact("确认保留").waitForExistence(timeout: 5), "confirm keep")
        buttonExact("确认保留").tap(); settle(1.2)
        XCTAssertTrue(containing("1 处已确认").waitForExistence(timeout: 8), "confirmed")
        XCTAssertTrue(app.buttons["保存到乐谱"].waitForExistence(timeout: 5), "save enabled after confirm")
        shot("ap10-08-reproofread-edit-ready-to-save")
        app.buttons["保存到乐谱"].tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 120), "re-save completed")
        XCTAssertFalse(containing("尚未保存").exists, "saved clean")
        shot("ap10-09-resaved-same-book-open")
        mark("AFTER_RESAVE")
        Thread.sleep(forTimeInterval: 1.2)

        app.buttons["打开曲谱"].tap(); settle(3)
        ensureReaderChrome()
        let after = pageText()
        print("R226 AFTER_RESAVE opened page=\(after)")
        XCTAssertTrue(after.contains("第 1 / 6 页") || after.contains("第 1 / 3 页"), "re-saved book opens reader")
        shot("ap10-10-resaved-book-opened-reader")
        if app.buttons["返回"].firstMatch.exists { app.buttons["返回"].firstMatch.tap(); settle(2) }
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "back to library after resave")
        clearSearchIfAny(); typeSearch("AP10-three-pages")
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "AP10-three-pages", " 页"))
            .allElementsBoundByIndex
        print("R226 LIBRARY_GENERATED count=\(generated.count) labels=\(generated.map { $0.label }) originals=\(buttons("3 页").prefix(5))")
        XCTAssertEqual(generated.count, 1, "re-save keeps one generated book card, no split")
        shot("ap10-11-library-single-generated-book-after-resave")
    }

    // B. 曲库已有整本卡后，宿主把整本文件移走；点击仍显示的卡应进白话加载失败卡（重试/返回曲库）。
    // 宿主在该卡出现后移走文件，测试看到失败卡后恢复文件，再点重试确认能回到可读看谱。
    func testAP10MissingWholeBookLoadFailureRetryAndBack() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch("AP10-three-pages")
        let card = generatedScoreCard("AP10-three-pages")
        XCTAssertTrue(card.waitForExistence(timeout: 15), "generated book card visible before removal")
        mark("REMOVE_BOOK")
        Thread.sleep(forTimeInterval: 2.0)
        card.tap(); settle(2)
        XCTAssertTrue(containing("这首谱暂时打不开").waitForExistence(timeout: 20), "plain load failure card; labels=\(labels("加载").prefix(8))")
        XCTAssertTrue(containing("加载失败：").exists, "failure card gives plain reason")
        XCTAssertTrue(app.buttons["重试"].exists, "retry button")
        XCTAssertTrue(app.buttons["返回曲库"].exists, "return library button")
        print("R226 LOAD_FAILURE labels=\(labels("加载失败").prefix(4)) buttons=\(buttons("返回").prefix(5))")
        shot("ap10-12-missing-book-load-failure-card")
        mark("RESTORE_BOOK")
        Thread.sleep(forTimeInterval: 2.5)
        app.buttons["重试"].tap(); settle(2)
        ensureReaderChrome()
        let page = pageText()
        print("R226 LOAD_RETRY page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "retry after book restored returns to readable book")
        shot("ap10-13-missing-book-retry-reader")
    }
}
