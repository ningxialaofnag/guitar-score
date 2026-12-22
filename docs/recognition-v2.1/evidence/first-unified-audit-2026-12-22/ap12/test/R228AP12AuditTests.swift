import XCTest

/// R228 · 第一次统一审计 A-P12：M5 最终包、全新 AP12 专用模拟器。只检查留证，不改产品源码。
/// 起点是 AP11 同一两份原创夹具：11 页《爱的罗曼史》停在第 5 / 11 页；6 页 AP10-three-pages。
/// 不写偏好，不做验收捷径；所有跳页、加删书签、滚动、删除均点真实界面。
final class R228AP12AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"
    private let otherStem = "AP10-three-pages"

    @discardableResult
    private func shot(_ name: String) -> Data {
        let snapshot = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: snapshot)
        a.name = name; a.lifetime = .keepAlways; add(a)
        return snapshot.pngRepresentation
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func dump(_ tag: String) {
        print("R228 TEXT \(tag)=\(app.staticTexts.allElementsBoundByIndex.prefix(80).map { $0.label.replacingOccurrences(of: "\n", with: " / ") }.filter { !$0.isEmpty }.joined(separator: " || "))")
        print("R228 BTN \(tag)=\(app.buttons.allElementsBoundByIndex.prefix(90).map { "\($0.label)[\($0.isEnabled ? "on" : "off")]" }.joined(separator: " || "))")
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
    /// 书籍卡是曲名（可能带作曲家）；原谱卡带「N 页」。不能用页数文本选到原谱。
    private func bookCard(_ title: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", title, ".*[0-9]+ 页.*")).firstMatch
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }
    private func waitPage(_ expected: String, _ why: String) {
        let deadline = Date().addingTimeInterval(7)
        while Date() < deadline {
            if pageText() == expected { return }
            settle(0.25)
        }
        XCTAssertEqual(pageText(), expected, why)
    }
    private func waitGone(_ element: XCUIElement, _ timeout: Double, _ why: String) {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if !element.exists { return }
            settle(0.3)
        }
        XCTAssertFalse(element.exists, why)
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    private func ensureChrome() {
        if !any("工具").waitForExistence(timeout: 4) { showChrome() }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 20), "reader chrome")
    }
    private func hideChrome() {
        if any("工具").exists { showChrome() }
        XCTAssertFalse(any("工具").waitForExistence(timeout: 2), "reader chrome hidden after center tap")
    }
    private func waitForReaderLoaded() {
        settle(2)
        let deadline = Date().addingTimeInterval(30)
        while Date() < deadline && any("正在排版…").exists { settle(0.4) }
        settle(1.5)
    }
    private func openBook(_ title: String, revealChrome: Bool = true) {
        clearSearchIfAny(); typeSearch(title)
        let card = bookCard(title)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "book card for \(title)")
        card.tap(); settle(4)
        waitForReaderLoaded()
        if revealChrome { ensureChrome() }
    }
    private func navigatorTop() -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签，第")).firstMatch
    }
    private func navigatorBottom(page: Int, count: Int) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "第 \(page) / \(count) 页，打开页码与书签")).firstMatch
    }
    /// <=10 页时底栏是页点；当前页点带「打开页码与书签」，其它页点直接跳页。
    private func bottomDot(page: Int, current: Bool, bookmarked: Bool) -> XCUIElement {
        var label = "第 \(page) 页"
        if current { label += "，当前页" }
        if bookmarked { label += "，有书签" }
        if current { label += "，打开页码与书签" }
        return app.buttons[label].firstMatch
    }
    private func closeNavigator() {
        let close = app.buttons["关闭"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 4), "navigator close button")
        close.tap(); settle(1)
    }
    private func expectNavigator(_ page: Int, _ count: Int, why: String) {
        XCTAssertTrue(any("页码与书签").waitForExistence(timeout: 5), "\(why): navigator title")
        XCTAssertTrue(containing("点一页跳过去；书签记在这首谱上，下次打开还在。").exists, "\(why): explanation")
        XCTAssertTrue(containing("当前第 \(page) / \(count) 页").waitForExistence(timeout: 5), "\(why): current page line")
    }
    private func jumpCell(_ page: Int) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 \(page) 页")).firstMatch
    }
    private func jump(to page: Int) {
        let cell = jumpCell(page)
        XCTAssertTrue(cell.waitForExistence(timeout: 5), "jump cell page \(page)")
        cell.tap(); settle(1.8)
    }
    private func removeBookmarkButton(_ page: Int) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "移除第 \(page) 页书签")).firstMatch
    }
    private func bookmarkRow(_ page: Int) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "第 \(page) 页，跳转")).firstMatch
    }
    private func revealChromeAfterJump() {
        if !any("工具").waitForExistence(timeout: 2) { showChrome() }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 10), "reader chrome after jump")
    }
    private func swipeScroll() {
        let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.82))
        let to = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.24))
        from.press(forDuration: 0.06, thenDragTo: to); settle(1.8)
    }

    // MARK: - A-P12 main: three entries, empty, jump, add/remove, GSB1/GSP1/GSRS1 relaunch

    func testAP12NavigatorBookmarksScrollAndRelaunch() {
        continueAfterFailure = false
        launch(); openBook(stem)
        waitPage("第 5 / 11 页", "seed baseline page 5")
        XCTAssertTrue(containing("9 个音暂时排不出指法").exists, "known D-096 notice on this book")
        shot("ap12-01-reader-page5-chrome")

        // 入口 1 顶栏页码：空态、说明、当前第 5 / 11 页、关闭回看谱。
        let top = navigatorTop()
        XCTAssertTrue(top.waitForExistence(timeout: 5), "top page label opens navigator")
        print("R228 NAV topLabel=\(top.label)")
        top.tap(); settle(1)
        expectNavigator(5, 11, why: "top page label")
        XCTAssertTrue(containing("还没有书签").waitForExistence(timeout: 5), "empty bookmark message")
        shot("ap12-02-navigator-empty-page5")
        dump("navigator-empty")
        closeNavigator()
        XCTAssertTrue(any("工具").waitForExistence(timeout: 5), "close navigator returns reader")
        waitPage("第 5 / 11 页", "close keeps page 5")

        // 面板内加当前页书签：即时回执、当前行、移除控件。
        navigatorTop().tap(); settle(1); expectNavigator(5, 11, why: "panel add page5")
        let addFromPanel = app.buttons["从书签清单给本页加书签"].firstMatch
        XCTAssertTrue(addFromPanel.waitForExistence(timeout: 5), "panel add current button")
        addFromPanel.tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 5 页").waitForExistence(timeout: 4), "bookmark 5 notice")
        XCTAssertTrue(removeBookmarkButton(5).waitForExistence(timeout: 5), "bookmark 5 row/remove")
        XCTAssertTrue(containing("第 5 页 · 当前").exists || any("第 5 页 · 当前").exists, "bookmark 5 marked current")
        shot("ap12-03-panel-added-page5-bookmark")

        // 点页格到第 3 页；面板关闭，读者仍是第 3 / 11 页；第 5 页书签保留。
        jump(to: 3); revealChromeAfterJump()
        waitPage("第 3 / 11 页", "jump cell page 3")
        shot("ap12-04-jumped-page3")
        let addTop = any("给本页加书签")
        XCTAssertTrue(addTop.waitForExistence(timeout: 5), "top bookmark add on page 3")
        addTop.tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 3 页").waitForExistence(timeout: 4), "bookmark 3 notice")
        XCTAssertTrue(any("取消本页书签").waitForExistence(timeout: 4), "top bookmark reflects page 3")
        shot("ap12-05-topbar-added-page3-bookmark")

        // 入口 3 工具 -> 页码与书签：第 3 页当前，第 3/5 页有书签，清单按页显示。
        any("工具").tap(); settle(1)
        let toolsPages = app.buttons["页码与书签"].firstMatch
        XCTAssertTrue(toolsPages.waitForExistence(timeout: 4), "tools entry 页码与书签")
        shot("ap12-06-tools-menu-with-pages-entry")
        toolsPages.tap(); settle(1)
        expectNavigator(3, 11, why: "tools entry")
        XCTAssertTrue(removeBookmarkButton(3).waitForExistence(timeout: 5), "bookmark 3 row")
        XCTAssertTrue(removeBookmarkButton(5).waitForExistence(timeout: 5), "bookmark 5 row")
        XCTAssertTrue(jumpCell(3).label.contains("当前页") && jumpCell(3).label.contains("有书签"), "current page 3 marked bookmarked")
        XCTAssertTrue(jumpCell(5).label.contains("有书签"), "page 5 marked bookmarked")
        shot("ap12-07-tools-navigator-two-bookmarks")
        dump("navigator-two-bookmarks")

        // 点页格第 8 页；打开面板加第 8 页书签；从清单移除第 3 页。
        jump(to: 8); revealChromeAfterJump()
        waitPage("第 8 / 11 页", "jump to page 8")
        shot("ap12-08-jumped-page8")
        navigatorTop().tap(); settle(1); expectNavigator(8, 11, why: "panel add page8")
        let add8 = app.buttons["从书签清单给本页加书签"].firstMatch
        XCTAssertTrue(add8.waitForExistence(timeout: 5), "panel add page8 button")
        add8.tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 8 页").waitForExistence(timeout: 4), "bookmark 8 notice")
        XCTAssertTrue(removeBookmarkButton(3).waitForExistence(timeout: 5), "bookmark 3 removable")
        removeBookmarkButton(3).tap(); settle(0.5)
        XCTAssertTrue(containing("已移除第 3 页书签").waitForExistence(timeout: 4), "remove bookmark 3 notice")
        XCTAssertFalse(removeBookmarkButton(3).exists, "bookmark 3 removed")
        XCTAssertTrue(removeBookmarkButton(5).exists && removeBookmarkButton(8).exists, "bookmarks 5 and 8 remain")
        shot("ap12-09-listed-bookmarks5-8-no3")
        closeNavigator()
        waitPage("第 8 / 11 页", "bookmark edits keep page 8")

        // 让书签回执消失后收起控件，滚第 8 页；杀进程普通重开，页面仍在第 8 页。
        settle(3.2)
        hideChrome()
        let beforeScroll = shot("ap12-10-hidden-page8-before-scroll")
        swipeScroll()
        let afterScroll = shot("ap12-11-hidden-page8-after-scroll")
        XCTAssertNotEqual(beforeScroll, afterScroll, "vertical drag on page 8 changes the page viewport")

        launch()
        clearSearchIfAny(); typeSearch(stem)
        let card = bookCard(stem)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "book card after kill relaunch")
        card.tap(); settle(4); waitForReaderLoaded()
        XCTAssertFalse(any("工具").exists, "chrome stays hidden by default after relaunch")
        shot("ap12-12-relaunch-page8-scroll-hidden")
        ensureChrome(); waitPage("第 8 / 11 页", "reading page 8 survives kill relaunch")
        shot("ap12-13-relaunch-page8-restored-chrome")

        // 重开后底栏页码 pill 仍打开同一清单，GSB1 2 条在，第 3 页不在。
        let bottom8 = navigatorBottom(page: 8, count: 11)
        XCTAssertTrue(bottom8.waitForExistence(timeout: 5), "bottom page pill after relaunch")
        print("R228 NAV bottomLabel=\(bottom8.label)")
        bottom8.tap(); settle(1); expectNavigator(8, 11, why: "relaunch bottom entry")
        XCTAssertTrue(removeBookmarkButton(5).waitForExistence(timeout: 5), "bookmark 5 survives relaunch")
        XCTAssertTrue(removeBookmarkButton(8).waitForExistence(timeout: 5), "bookmark 8 survives relaunch")
        XCTAssertFalse(removeBookmarkButton(3).exists, "removed bookmark 3 stays absent after relaunch")
        XCTAssertTrue(jumpCell(5).label.contains("有书签") && jumpCell(8).label.contains("有书签"), "GSB1 page cells mark 5 and 8")
        shot("ap12-14-relaunch-bookmarks5-8")

        // 从清单移除当前第 8 页书签；点书签行回第 5 页；移除最后一条 → 空态。
        removeBookmarkButton(8).tap(); settle(0.5)
        XCTAssertTrue(containing("已移除第 8 页书签").waitForExistence(timeout: 4), "remove page 8 notice")
        XCTAssertFalse(removeBookmarkButton(8).exists, "bookmark 8 removed")
        XCTAssertTrue(removeBookmarkButton(5).exists, "bookmark 5 remains after removing 8")
        shot("ap12-15-removed-page8-kept5")
        XCTAssertTrue(bookmarkRow(5).waitForExistence(timeout: 5), "bookmark row 5")
        bookmarkRow(5).tap(); settle(1.8); revealChromeAfterJump()
        waitPage("第 5 / 11 页", "bookmark row jumps to page 5")
        shot("ap12-16-bookmark-row-jump-page5")
        navigatorTop().tap(); settle(1); expectNavigator(5, 11, why: "panel remove last bookmark")
        XCTAssertTrue(removeBookmarkButton(5).waitForExistence(timeout: 5), "bookmark 5 row before removal")
        removeBookmarkButton(5).tap(); settle(0.5)
        XCTAssertTrue(containing("已移除第 5 页书签").waitForExistence(timeout: 4), "remove page 5 notice")
        XCTAssertTrue(containing("还没有书签").waitForExistence(timeout: 4), "empty state after removing last bookmark")
        shot("ap12-17-empty-after-remove-last")
        closeNavigator(); waitPage("第 5 / 11 页", "removal keeps page 5")

        // 顶栏返回曲库 → 再杀进程重开：续读第 5 页，书签仍空。
        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5), "reader top back")
        back.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back returns library")
        XCTAssertTrue(bookCard(stem).waitForExistence(timeout: 8), "library target card remains")
        shot("ap12-18-back-library-target-card")

        launch(); openBook(stem)
        waitPage("第 5 / 11 页", "removed state still resumes page 5")
        let topAfter = navigatorTop()
        XCTAssertTrue(topAfter.waitForExistence(timeout: 5), "top page label after second relaunch")
        topAfter.tap(); settle(1); expectNavigator(5, 11, why: "second relaunch panel")
        XCTAssertTrue(containing("还没有书签").waitForExistence(timeout: 4), "empty bookmark persists after relaunch")
        XCTAssertFalse(removeBookmarkButton(5).exists, "no bookmark row after removing last and relaunch")
        shot("ap12-19-relaunch-page5-empty-bookmarks")
        closeNavigator()
        XCTAssertTrue(app.buttons["返回"].firstMatch.waitForExistence(timeout: 5), "reader top back at end")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "final back to library")
        print("R228 AP12 MAIN DONE")
    }

    // MARK: - A-P12 bottom page dots (<=10), per-score isolation, row jump on 6-page book

    func testAP12BottomPageDotsAndPerScoreIsolation() {
        continueAfterFailure = false
        launch(); openBook(otherStem)
        waitPage("第 1 / 6 页", "six-page book starts page 1")
        let dot1 = bottomDot(page: 1, current: true, bookmarked: false)
        XCTAssertTrue(dot1.waitForExistence(timeout: 5), "current bottom dot opens navigator")
        for p in 2...6 { XCTAssertTrue(bottomDot(page: p, current: false, bookmarked: false).exists, "bottom dot page \(p)") }
        XCTAssertFalse(bottomDot(page: 7, current: false, bookmarked: false).exists, "no bottom dot past total 6")
        XCTAssertFalse(navigatorBottom(page: 1, count: 6).exists, "<=10 pages uses dots, not x/y pill")
        shot("ap12-20-six-page-dots")

        // 底栏页点直接跳页（不打开面板）。
        bottomDot(page: 3, current: false, bookmarked: false).tap(); settle(1.8)
        waitPage("第 3 / 6 页", "dot 3 jumps to page 3")
        XCTAssertTrue(any("工具").exists, "dots jump without modal navigator")
        shot("ap12-21-bottom-dot-page3")
        bottomDot(page: 4, current: false, bookmarked: false).tap(); settle(1.8)
        waitPage("第 4 / 6 页", "dot 4 jumps to page 4")

        // 顶栏加书签：底栏当前书签点用「有书签」标签显示。
        let add = any("给本页加书签")
        XCTAssertTrue(add.waitForExistence(timeout: 5), "top add bookmark page 4")
        add.tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 4 页").waitForExistence(timeout: 4), "bookmark page 4 notice")
        XCTAssertTrue(bottomDot(page: 4, current: true, bookmarked: true).waitForExistence(timeout: 5), "current bookmarked dot label")
        shot("ap12-22-bookmarked-dot4")
        settle(3.2)

        // 点非当前第 2 页：仍直接跳；第 4 页书签与底栏点标记保留。
        bottomDot(page: 2, current: false, bookmarked: false).tap(); settle(1.8)
        waitPage("第 2 / 6 页", "dot 2 jumps to page 2")
        XCTAssertTrue(bottomDot(page: 4, current: false, bookmarked: true).waitForExistence(timeout: 5), "bookmarked non-current dot 4")
        shot("ap12-23-dot2-bookmark-dot4-retained")

        // 当前页点打开面板：第 2 / 6 页，仅第 4 页书签。
        bottomDot(page: 2, current: true, bookmarked: false).tap(); settle(1)
        expectNavigator(2, 6, why: "current dot opens navigator")
        XCTAssertTrue(removeBookmarkButton(4).waitForExistence(timeout: 5), "bookmark 4 listed")
        XCTAssertFalse(removeBookmarkButton(2).exists, "page 2 not bookmarked")
        XCTAssertTrue(jumpCell(4).label.contains("有书签"), "page cell 4 marks bookmark")
        shot("ap12-24-current-dot-empty2-with-bookmark4")
        closeNavigator(); waitPage("第 2 / 6 页", "close dot navigator keeps page 2")

        // 顶栏入口打开，再从书签行跳回第 4 页。
        navigatorTop().tap(); settle(1); expectNavigator(2, 6, why: "top entry six pages")
        XCTAssertTrue(bookmarkRow(4).waitForExistence(timeout: 5), "bookmark row 4")
        bookmarkRow(4).tap(); settle(1.8); revealChromeAfterJump()
        waitPage("第 4 / 6 页", "bookmark row jumps to page 4")
        shot("ap12-25-bookmark-row-page4")

        // 返回曲库，另一本 11 页书没有继承第 4 页书签，仍是自身第 5 / 11 页。
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back from six-page book")
        openBook(stem)
        waitPage("第 5 / 11 页", "other book keeps own page 5")
        navigatorTop().tap(); settle(1); expectNavigator(5, 11, why: "other book isolation")
        XCTAssertTrue(containing("还没有书签").waitForExistence(timeout: 5), "other book has no inherited bookmarks")
        XCTAssertFalse(removeBookmarkButton(4).exists, "bookmark 4 did not leak into other book")
        shot("ap12-26-other-book-no-inherited-bookmark4")
        closeNavigator()

        // 再回 6 页书：第 4 / 6 页与第 4 页书签仍在。
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back from other book")
        openBook(otherStem)
        waitPage("第 4 / 6 页", "six-page book resumes page 4")
        XCTAssertTrue(bottomDot(page: 4, current: true, bookmarked: true).waitForExistence(timeout: 5), "bookmark 4 still present on return")
        shot("ap12-27-return-book-page4-bookmark-retained")
        print("R228 AP12 DOTS DONE")
    }

    // MARK: - A-P12 deletion purge: GSB1/GSP1/GSRS1 for deleted score, other score stays

    func testAP12DeleteScoreClearsReaderStateKeepsOther() {
        continueAfterFailure = false
        launch(); openBook(otherStem)
        waitPage("第 1 / 6 页", "target baseline page 1")

        // 目标：第 1 页书签、到第 3 页、页内滚动（GSB1/GSP1/GSRS1）。
        XCTAssertTrue(any("给本页加书签").waitForExistence(timeout: 5), "target add page 1 bookmark")
        any("给本页加书签").tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 1 页").waitForExistence(timeout: 4), "target bookmark1 notice")
        bottomDot(page: 3, current: false, bookmarked: false).tap(); settle(1.8)
        waitPage("第 3 / 6 页", "target jump page 3")
        settle(3.2); hideChrome()
        shot("ap12-30-target-page3-before-scroll")
        swipeScroll()
        let targetAfterScroll = shot("ap12-31-target-page3-after-scroll")
        showChrome(); waitPage("第 3 / 6 页", "target still page 3 after scroll")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back after target state setup")

        // 另一本：加第 5 页书签、滚第 5 页；删除目标不能动它。
        openBook(stem)
        waitPage("第 5 / 11 页", "other book baseline page 5")
        XCTAssertTrue(any("给本页加书签").waitForExistence(timeout: 5), "other add page 5 bookmark")
        any("给本页加书签").tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 5 页").waitForExistence(timeout: 4), "other bookmark5 notice")
        settle(3.2); hideChrome()
        shot("ap12-32-other-page5-before-scroll")
        swipeScroll()
        let otherAfterScroll = shot("ap12-33-other-page5-after-scroll")
        XCTAssertNotEqual(targetAfterScroll, otherAfterScroll)
        showChrome(); waitPage("第 5 / 11 页", "other page 5 after scroll")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back after other state setup")

        // 曲库搜索目标整本卡，长按删除并核对确认说明。
        clearSearchIfAny(); typeSearch(otherStem)
        let target = bookCard(otherStem)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "target score card before delete")
        shot("ap12-34-target-card-before-delete")
        target.press(forDuration: 0.9); settle(1)
        XCTAssertTrue(any("删除").waitForExistence(timeout: 5), "score long-press delete menu")
        app.buttons["删除"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("删除这首指法谱？").waitForExistence(timeout: 5), "score delete confirm")
        XCTAssertTrue(containing("及其批注").exists && containing("原谱不受影响").exists, "delete confirmation explains dependencies")
        shot("ap12-35-delete-confirm")
        let confirm = app.buttons["删除"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: 5), "confirm delete action")
        confirm.tap(); settle(2)
        waitGone(target, 20, "deleted score card leaves library")
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "still in library after delete")
        shot("ap12-36-after-delete-library")
        dump("after-delete-library")

        // 杀进程普通重开：删掉的整本不会回来；另一本续读/书签/滚动仍回原处。
        launch()
        clearSearchIfAny(); typeSearch(otherStem)
        XCTAssertFalse(bookCard(otherStem).waitForExistence(timeout: 4), "deleted score stays gone after relaunch")
        shot("ap12-37-relaunch-deleted-score-gone")

        openBook(stem, revealChrome: false)
        XCTAssertFalse(any("工具").exists, "other book chrome hidden after relaunch")
        shot("ap12-38-other-scroll-retained-hidden")
        ensureChrome(); waitPage("第 5 / 11 页", "other book page 5 survives target deletion and relaunch")
        navigatorTop().tap(); settle(1); expectNavigator(5, 11, why: "other book after target deletion")
        XCTAssertTrue(removeBookmarkButton(5).waitForExistence(timeout: 5), "other bookmark 5 retained")
        XCTAssertFalse(removeBookmarkButton(1).exists, "deleted target bookmark 1 not retained in other book")
        shot("ap12-39-other-bookmark-retained-after-target-delete")
        closeNavigator()
        print("R228 AP12 DELETE DONE")
    }
}
