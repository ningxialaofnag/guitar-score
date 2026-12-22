import XCTest

/// R227 · 第一次统一审计 A-P11：M5 最终包、全新 AP11 专用模拟器。只检查留证，不改产品源码。
/// 起点是恢复后的 51 本真实原谱基线，目标整本 `mx-book-cae87de2864ec2ba`
/// 《爱的罗曼史》第 5 / 11 页，默认按宽、演奏默认标注、半页关。
/// 本文件只做统一测试，不改产品源码；发现问题只登记。
final class R227AP11AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"
    private let other = "AP10-three-pages"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func button(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func dump(_ tag: String) {
        print("R227 TEXT \(tag)=\(app.staticTexts.allElementsBoundByIndex.prefix(80).map { $0.label.replacingOccurrences(of: "\n", with: " / ") }.filter { !$0.isEmpty }.joined(separator: " || "))")
        print("R227 BTN \(tag)=\(app.buttons.allElementsBoundByIndex.prefix(70).map { "\($0.label)[\($0.isEnabled ? "on" : "off")\($0.isSelected ? ",sel" : "")]" }.joined(separator: " || "))")
    }
    private func mark(_ name: String) {
        print("R227 MARKER \(name)")
        fflush(stdout)
    }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add entry")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists {
            app.buttons["清除搜索"].tap(); settle(1)
        }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 5), "empty search placeholder")
    }
    private func typeSearch(_ text: String) {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder before typing")
        placeholder.tap(); settle(0.5)
        app.typeText(text); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    /// 书籍卡是曲名，原谱卡是「曲名, N 页」；不能用页数文本选到原谱。
    private func bookCard(_ title: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", title, ".*[0-9]+ 页.*")).firstMatch
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }
    private func waitPage(_ expected: String, _ why: String) {
        let deadline = Date().addingTimeInterval(6)
        while Date() < deadline {
            if pageText() == expected { return }
            settle(0.25)
        }
        XCTAssertEqual(pageText(), expected, why)
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.0)
    }
    private func ensureChrome() {
        if !any("工具").waitForExistence(timeout: 4) { showChrome() }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 20), "reader chrome")
    }
    private func hideChrome() {
        showChrome()
        XCTAssertFalse(any("工具").waitForExistence(timeout: 2), "reader chrome hidden after center tap")
    }
    private func waitForReaderLoaded() {
        settle(2)
        let deadline = Date().addingTimeInterval(30)
        while Date() < deadline && any("正在排版…").exists { settle(0.4) }
        settle(1.5)
    }
    private func closeDisplayOptions() {
        app.buttons["完成"].firstMatch.tap(); settle(1)
    }
    private func openDisplayOptions() {
        any("工具").tap(); settle(1)
        XCTAssertTrue(any("显示选项").waitForExistence(timeout: 5), "display options entry")
        any("显示选项").tap(); settle(1)
        XCTAssertTrue(any("只影响看谱，不会改动乐谱。").waitForExistence(timeout: 5), "display options panel")
    }
    private func tapAt(_ dx: CGFloat, _ dy: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: dx, dy: dy)).tap(); settle(1.4)
    }
    private func swipeFrom(_ from: CGVector, to: CGVector) {
        let a = app.coordinate(withNormalizedOffset: from)
        let b = app.coordinate(withNormalizedOffset: to)
        a.press(forDuration: 0.06, thenDragTo: b); settle(1.8)
    }

    // MARK: - A-P11 main: hidden chrome, page scroll, turns, keyboard, page reopen

    func testAP11ReaderTurnScrollAndRestore() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch(stem)
        print("R227 LIB buttons=\(app.buttons.allElementsBoundByIndex.prefix(30).map { $0.label })")
        let card = bookCard(stem)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "target whole-book card in search")
        card.tap(); settle(4)
        waitForReaderLoaded()
        XCTAssertTrue(containing("个音暂时排不出指法").exists, "target book has loaded its page")
        XCTAssertFalse(any("工具").exists, "reader chrome is hidden by default after open")
        shot("ap11-ap11-01-open-chrome-hidden-page5")
        dump("open-hidden")

        // 页内滚动：默认按宽、无工具栏时纵向拖，页内滚动位置应变化并写入按曲×页偏好。
        let beforeScroll = XCUIScreen.main.screenshot().pngRepresentation
        swipeFrom(CGVector(dx: 0.5, dy: 0.82), to: CGVector(dx: 0.5, dy: 0.24))
        settle(1.8)
        let afterScroll = XCUIScreen.main.screenshot().pngRepresentation
        print("R227 SCROLL screenshot-bytes-changed=\(beforeScroll != afterScroll)")
        print("R227 SCROLL before=\(beforeScroll.count) after=\(afterScroll.count)")
        XCTAssertNotEqual(beforeScroll, afterScroll, "vertical drag scrolls the page")
        shot("ap11-ap11-02-page5-scrolled-down")

        // 杀进程普通重开：同页同滚动位置读回，且工具栏仍默认隐藏。
        launch()
        clearSearchIfAny(); typeSearch(stem)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "book card after relaunch")
        card.tap(); settle(4)
        waitForReaderLoaded()
        XCTAssertFalse(any("工具").exists, "chrome hidden after relaunch")
        shot("ap11-ap11-03-relaunch-page5-scroll-restored")
        dump("relaunch-scroll")

        // 轻点中间开合工具栏；开时看到真实页码。
        showChrome()
        XCTAssertTrue(any("工具").waitForExistence(timeout: 20), "center tap reveals chrome")
        waitPage("第 5 / 11 页", "page 5 restored")
        shot("ap11-ap11-04-chrome-shown-page5")
        hideChrome()
        shot("ap11-ap11-05-chrome-hidden-again")
        showChrome()
        XCTAssertTrue(any("工具").waitForExistence(timeout: 5), "chrome shown again")
        waitPage("第 5 / 11 页", "still page 5 after chrome toggles")

        // 翻页手势：边缘点按 / 左右三分之一 / 横向轻扫 / 键盘 PageDown PageUp。
        tapAt(0.97, 0.72); waitPage("第 6 / 11 页", "right edge tap goes next")
        shot("ap11-ap11-06-right-edge-page6")
        tapAt(0.03, 0.72); waitPage("第 5 / 11 页", "left edge tap goes previous")
        tapAt(0.72, 0.72); waitPage("第 6 / 11 页", "right third tap goes next")
        tapAt(0.28, 0.72); waitPage("第 5 / 11 页", "left third tap goes previous")

        swipeFrom(CGVector(dx: 0.80, dy: 0.54), to: CGVector(dx: 0.20, dy: 0.54))
        print("R227 SWIPE left page=\(pageText())")
        waitPage("第 6 / 11 页", "leftward swipe goes next")
        shot("ap11-ap11-07-swipe-next-page6")
        swipeFrom(CGVector(dx: 0.20, dy: 0.54), to: CGVector(dx: 0.80, dy: 0.54))
        print("R227 SWIPE right page=\(pageText())")
        waitPage("第 5 / 11 页", "rightward swipe goes previous")

        // R20 已实测：Simulator 的 XCUITest 不把 PageUp/PageDown 常量投递给 UIKit
        // pressesBegan；方向键和空格才走同一条宿主→PedalBridge→PerformanceKeyHub。
        app.typeKey(.rightArrow, modifierFlags: []); settle(1.5)
        print("R227 KEY RightArrow page=\(pageText())")
        waitPage("第 6 / 11 页", "RightArrow goes next")
        shot("ap11-ap11-08-keyboard-right-arrow-page6")
        app.typeKey(.leftArrow, modifierFlags: []); settle(1.5)
        print("R227 KEY LeftArrow page=\(pageText())")
        waitPage("第 5 / 11 页", "LeftArrow goes previous")

        // 阅读页恢复：翻到第 7 页后杀进程普通重开。
        tapAt(0.72, 0.72); waitPage("第 6 / 11 页", "next to 6")
        tapAt(0.72, 0.72); waitPage("第 7 / 11 页", "next to 7")
        shot("ap11-ap11-09-page7-before-relaunch")
        launch()
        clearSearchIfAny(); typeSearch(stem)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "book card after page relaunch")
        card.tap(); settle(4)
        waitForReaderLoaded()
        XCTAssertFalse(any("工具").exists, "chrome hidden after page relaunch")
        showChrome()
        XCTAssertTrue(any("工具").waitForExistence(timeout: 20), "chrome after page relaunch")
        waitPage("第 7 / 11 页", "reading page 7 survives relaunch")
        shot("ap11-ap11-10-relaunch-page7-restored")

        // 顶栏「返回」回曲库（仍在搜索态，能再看到目标卡）。
        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5), "reader top-bar back")
        back.tap(); settle(1.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back returns to library")
        XCTAssertFalse(any("工具").exists, "reader chrome gone after back")
        XCTAssertTrue(card.waitForExistence(timeout: 8), "library still shows the book card after back")
        shot("ap11-ap11-11-reader-back-to-library")
        print("R227 AP11 MAIN DONE page=\(pageText())")
    }

    // MARK: - A-P11 display options: per-score zoom, annotation level, half-page

    private func zoomLabel() -> String {
        let e = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "当前缩放 ")).firstMatch
        return e.exists ? e.label : "(no zoom label)"
    }
    private func zoomPercent() -> Int {
        return Int(zoomLabel().filter { $0.isNumber }) ?? -1
    }
    private func zoomButton(_ prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }
    private func annotationSummary(_ prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }
    private func halfSwitch() -> XCUIElement {
        app.switches.matching(NSPredicate(format: "label BEGINSWITH %@", "半页翻页")).firstMatch
    }
    private func openBookFromLibrary(_ title: String) {
        clearSearchIfAny(); typeSearch(title)
        let card = bookCard(title)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "book card for \(title)")
        card.tap(); settle(4)
        waitForReaderLoaded()
    }
    private func readerBackToLibrary(sourceTitle: String) {
        ensureChrome()
        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5), "reader back")
        back.tap(); settle(1.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "library after back from \(sourceTitle)")
    }

    func testAP11ZoomDisplayAndPerScorePersist() {
        continueAfterFailure = false
        launch(); clearSearchIfAny(); typeSearch(stem)
        let target = bookCard(stem)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "target book card")
        target.tap(); settle(4); waitForReaderLoaded()
        shot("ap11-ap11-20-reader-default-hidden")
        ensureChrome()
        waitPage("第 5 / 11 页", "baseline page 5")
        shot("ap11-ap11-21-reader-fitwidth")
        openDisplayOptions()
        print("R227 ZOOM initial=\(zoomLabel()) wide=\(zoomButton("按宽").label) sel=\(zoomButton("按宽").isSelected)")
        XCTAssertTrue(zoomButton("按宽").label.contains("已选") && zoomButton("按宽").isSelected, "fit-width default")
        let initialPercent = zoomPercent()
        shot("ap11-ap11-22-display-options-default")

        zoomButton("100%").tap(); settle(1)
        print("R227 ZOOM after100=\(zoomLabel()) label=\(zoomButton("100%").label) sel=\(zoomButton("100%").isSelected)")
        XCTAssertTrue(zoomButton("100%").label.contains("已选") && zoomButton("100%").isSelected, "100% selected")
        XCTAssertEqual(zoomPercent(), 100, "displayed zoom is 100%")
        shot("ap11-ap11-23-zoom-100-selected")
        closeDisplayOptions()
        waitPage("第 5 / 11 页", "zoom does not change page")
        shot("ap11-ap11-24-reader-100")

        // 按曲缩放：另一首没有记录的书仍是按宽，不继承这本书的 100%。
        readerBackToLibrary(sourceTitle: stem)
        openBookFromLibrary(other)
        XCTAssertFalse(any("工具").exists, "other book opens with chrome hidden")
        ensureChrome()
        shot("ap11-ap11-25-other-book-reader")
        openDisplayOptions()
        print("R227 ZOOM other=\(zoomLabel()) wide=\(zoomButton("按宽").label) sel=\(zoomButton("按宽").isSelected)")
        XCTAssertTrue(zoomButton("按宽").label.contains("已选") && zoomButton("按宽").isSelected, "other book keeps default fit-width")
        XCTAssertNotEqual(zoomPercent(), 100, "target's 100% is per-score, not global")
        shot("ap11-ap11-26-other-book-fitwidth")
        closeDisplayOptions()
        readerBackToLibrary(sourceTitle: other)

        // 回目标曲：100% 仍在；加一次号进入自定义 125%，重开后仍保留。
        openBookFromLibrary(stem)
        XCTAssertFalse(any("工具").exists, "target reopens hidden")
        ensureChrome()
        waitPage("第 5 / 11 页", "target page 5 after cross-book travel")
        openDisplayOptions()
        print("R227 ZOOM return=\(zoomLabel()) label=\(zoomButton("100%").label) sel=\(zoomButton("100%").isSelected)")
        XCTAssertTrue(zoomButton("100%").label.contains("已选") && zoomButton("100%").isSelected, "per-score 100% survives other book")
        shot("ap11-ap11-27-target-100-still-selected")
        let beforePlus = zoomPercent()
        app.buttons["＋"].tap(); settle(1)
        let afterPlus = zoomPercent()
        print("R227 ZOOM plus \(beforePlus) -> \(afterPlus) label=\(zoomLabel())")
        XCTAssertGreaterThan(afterPlus, beforePlus, "plus raises zoom")
        for prefix in ["整页", "按宽", "100%"] {
            let b = zoomButton(prefix)
            XCTAssertFalse(b.label.contains("已选"), "custom zoom clears selected label for \(prefix)")
            XCTAssertFalse(b.isSelected, "custom zoom clears selected state for \(prefix)")
        }
        XCTAssertTrue(containing("已用加减号手动缩放；可以选回上面三种模式，或继续微调。").exists, "custom zoom hint")
        shot("ap11-ap11-28-zoom-custom-plus")

        // 谱面标注五档全列；选「仅六线谱」立即改摘要和谱面。
        let summary = annotationSummary("演奏默认")
        XCTAssertTrue(summary.waitForExistence(timeout: 5), "default annotation summary")
        summary.tap(); settle(1)
        XCTAssertTrue(any("谱面标注").waitForExistence(timeout: 5), "annotation page")
        for name in ["全部标注", "演奏默认", "极简", "仅五线谱", "仅六线谱"] {
            XCTAssertTrue(containing(name).exists, "annotation option \(name)")
        }
        shot("ap11-ap11-29-annotation-five-options")
        let tabOnly = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "仅六线谱")).firstMatch
        XCTAssertTrue(tabOnly.waitForExistence(timeout: 4), "tab-only annotation button")
        tabOnly.tap(); settle(1.5)
        let summary2 = annotationSummary("仅六线谱")
        XCTAssertTrue(summary2.waitForExistence(timeout: 5), "summary says tab only")
        XCTAssertTrue(summary2.label.contains("只显示六线谱与品位数字"), "tab-only explanation")
        shot("ap11-ap11-30-tab-only-selected")
        closeDisplayOptions()
        // 隐藏工具栏看真实谱面，随后杀进程重开。
        hideChrome()
        shot("ap11-ap11-31-reader-tab-only")
        launch(); clearSearchIfAny(); typeSearch(stem)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "target book after annotation relaunch")
        target.tap(); settle(4); waitForReaderLoaded()
        XCTAssertFalse(any("工具").exists, "chrome hidden after annotation relaunch")
        shot("ap11-ap11-32-relaunch-tab-only-hidden")
        ensureChrome(); openDisplayOptions()
        print("R227 ANNOT afterReload=\(annotationSummary("仅六线谱").exists ? annotationSummary("仅六线谱").label : "(missing)") zoom=\(zoomLabel())")
        XCTAssertTrue(annotationSummary("仅六线谱").exists, "tab-only annotation survives relaunch")
        let afterReload = zoomPercent()
        print("R227 ZOOM afterReload=\(afterReload) (plus was \(afterPlus))")
        XCTAssertEqual(afterReload, afterPlus, "custom zoom survives relaunch")
        shot("ap11-ap11-33-relaunch-tab-only-and-custom")
        // 回演奏默认，再看半页开关。
        annotationSummary("仅六线谱").tap(); settle(1)
        let perf = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "演奏默认")).firstMatch
        XCTAssertTrue(perf.waitForExistence(timeout: 5), "performance annotation option")
        perf.tap(); settle(1.5)
        XCTAssertTrue(annotationSummary("演奏默认").waitForExistence(timeout: 5), "annotation back to performance")

        let sw0 = halfSwitch()
        XCTAssertTrue(sw0.waitForExistence(timeout: 5), "half page switch")
        print("R227 HALF initial=\(String(describing: sw0.value))")
        XCTAssertEqual(String(describing: sw0.value ?? ""), "0", "half page starts off")
        sw0.tap(); settle(1)
        let sw1 = halfSwitch()
        print("R227 HALF on=\(String(describing: sw1.value)) label=\(sw1.label)")
        XCTAssertEqual(String(describing: sw1.value ?? ""), "1", "half page on")
        XCTAssertTrue(sw1.label.contains("已开"), "half page label on")
        XCTAssertTrue(containing("半页时按整页适配，缩放暂不可用").exists, "half-page explains zoom unavailable")
        XCTAssertFalse(zoomButton("按宽").isEnabled, "zoom disabled half page on")
        XCTAssertFalse(zoomButton("整页").isEnabled)
        XCTAssertFalse(zoomButton("100%").isEnabled)
        shot("ap11-ap11-34-half-page-on-zoom-disabled")
        closeDisplayOptions()
        ensureChrome(); waitPage("第 5 / 11 页", "half page starts from full page 5")
        shot("ap11-ap11-35-half-page-full-start")
        tapAt(0.5, 0.5)
        XCTAssertFalse(any("工具").waitForExistence(timeout: 2), "chrome hidden for half-page turn")
        tapAt(0.93, 0.72)
        ensureChrome()
        XCTAssertTrue(containing("第 5–6 / 11 页 · 半页翻页").exists, "first half turn shows 5-6 half pages")
        shot("ap11-ap11-36-half-page-5-6")
        tapAt(0.93, 0.72) // after ensureChrome page got reassembled? tap from visible chrome still works
        waitPage("第 6 / 11 页", "second half turn reaches page 6")
        shot("ap11-ap11-37-half-page-page6")
        tapAt(0.07, 0.72); ensureChrome()
        XCTAssertTrue(containing("第 5–6 / 11 页 · 半页翻页").exists, "back half turn shows 5-6")
        tapAt(0.07, 0.72); waitPage("第 5 / 11 页", "two backward turns return page 5")
        // 杀进程：半页偏好保留，当前半页状态回到锚点整页。
        launch(); clearSearchIfAny(); typeSearch(stem)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "target after half relaunch")
        target.tap(); settle(4); waitForReaderLoaded(); ensureChrome()
        waitPage("第 5 / 11 页", "half-turn state session-only, anchor page 5")
        openDisplayOptions()
        print("R227 HALF afterReload=\(String(describing: halfSwitch().value)) label=\(halfSwitch().label)")
        XCTAssertEqual(String(describing: halfSwitch().value ?? ""), "1", "half-page preference survives relaunch")
        shot("ap11-ap11-38-relaunch-half-page-still-on")
        halfSwitch().tap(); settle(1)
        XCTAssertEqual(String(describing: halfSwitch().value ?? ""), "0", "half-page off")
        XCTAssertTrue(zoomButton("按宽").isEnabled, "zoom re-enabled after half page off")
        shot("ap11-ap11-39-half-page-off-zoom-reenabled")
        closeDisplayOptions(); waitPage("第 5 / 11 页", "back to page 5 after half off")
        shot("ap11-ap11-40-final-state")
        print("R227 AP11 DISPLAY DONE zoom=\(zoomLabel())")
    }

    // MARK: - A-P11 reader load failure: retry while broken, recover, and return to library

    // 宿主监看 xcodebuild stdout marker：先把已核验的 AP10 整本临时换成坏字节，
    // 看到坏字节重试仍失败；恢复后同页重试可读。再用返回曲库离开失败卡。
    func testAP11MissingBookLoadFailureRetryAndBack() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch("AP10-three-pages")
        let card = bookCard("AP10-three-pages")
        XCTAssertTrue(card.waitForExistence(timeout: 12), "generated whole-book card before corruption")
        print("R227 FAILURE card=\(card.label)")
        shot("ap11-ap11-50-library-before-corruption")
        mark("CORRUPT_BOOK"); settle(2.5)
        card.tap(); settle(2)
        XCTAssertTrue(any("这首谱暂时打不开").waitForExistence(timeout: 20), "corrupt book shows plain failure card")
        XCTAssertTrue(containing("加载失败：").exists, "failure card explains in plain language")
        XCTAssertTrue(app.buttons["重试"].exists, "failure card retry button")
        XCTAssertTrue(app.buttons["返回曲库"].exists, "failure card back-to-library button")
        let failureText = app.staticTexts.allElementsBoundByIndex.prefix(40).map { $0.label }.joined(separator: " || ")
        print("R227 FAILURE text=\(failureText)")
        XCTAssertFalse(failureText.contains("Traceback") || failureText.contains("parse failed"), "no internal traceback/parser code")
        shot("ap11-ap11-51-corrupt-book-failure-card")

        app.buttons["重试"].tap(); settle(2)
        XCTAssertTrue(any("这首谱暂时打不开").waitForExistence(timeout: 20), "retry while still corrupt stays on failure card")
        XCTAssertTrue(app.buttons["重试"].exists && app.buttons["返回曲库"].exists, "buttons remain after failed retry")
        shot("ap11-ap11-52-retry-still-corrupt")

        mark("RESTORE_BOOK"); settle(2.5)
        app.buttons["重试"].tap(); settle(4)
        waitForReaderLoaded()
        ensureChrome()
        waitPage("第 1 / 6 页", "restored book retry opens reader page 1/6")
        shot("ap11-ap11-53-restored-book-retry-reader")
        app.buttons["返回"].tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 12), "reader returns to library after recovery")

        clearSearchIfAny()
        typeSearch("AP10-three-pages")
        let cardAgain = bookCard("AP10-three-pages")
        XCTAssertTrue(cardAgain.waitForExistence(timeout: 12), "whole-book card still present for return branch")
        mark("CORRUPT_BOOK_AGAIN"); settle(2.5)
        cardAgain.tap(); settle(2)
        XCTAssertTrue(any("这首谱暂时打不开").waitForExistence(timeout: 20), "second corrupt open shows failure card")
        shot("ap11-ap11-54-failure-before-return")
        app.buttons["返回曲库"].tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 12), "failure card 返回曲库 returns to library")
        XCTAssertFalse(any("这首谱暂时打不开").exists, "failure card dismissed after return")
        shot("ap11-ap11-55-failure-return-to-library")
        mark("RESTORE_BOOK_AGAIN"); settle(2.5)
        print("R227 AP11 FAILURE DONE")
    }
}
