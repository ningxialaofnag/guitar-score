import XCTest

/// AP20 · 统一测试 19 · A-P20 第一段（当前 release / 51 本真实原谱基线）。
/// 重验 R150 的曲库搜索、筛选、排序、视图、最近打开、两种信息改名 / 校验 / 恢复。
final class AP20UnifiedAP20LibraryTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let baseScore = "爱的罗曼史, 未知作曲家"
    private let baseOriginal = "爱的罗曼史, 3 页"
    private let renamedScore = "爱的罗曼史（改）, 泰雷加"
    private let renamedOriginal = "我的罗曼史原谱, 3 页"
    private let firstTitleCard = "阿尔罕布拉宫的回忆, 未知作曲家"

    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launch(_ args: [String] = ["--skip-guide"]) {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = args
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "launch foreground")
        settle(2)
    }
    private func relaunch(_ what: String) {
        app.terminate(); sleep(1)
        app.launchArguments = ["--skip-guide"]; app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "relaunch foreground: \(what)")
        settle(2)
    }
    private func typeSearch(_ text: String) {
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 6), "library search field")
        field.tap(); settle(0.5)
        if !app.keyboards.firstMatch.waitForExistence(timeout: 2) {
            field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(0.8)
        }
        XCTAssertTrue(app.keyboards.firstMatch.exists, "search field has keyboard focus")
        app.typeText(text); settle(1.0)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.7) }
    }
    private func clearSearch() {
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.4) }
        let clear = app.buttons["清除搜索"]
        XCTAssertTrue(clear.waitForExistence(timeout: 4), "清除搜索")
        clear.tap(); settle(1)
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 4), "search cleared")
    }
    private func option(_ prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix + ",")).firstMatch
    }
    private func chooseSort(_ value: String) {
        let current = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "排序（当前：")).firstMatch
        XCTAssertTrue(current.waitForExistence(timeout: 5), "sort button")
        current.tap(); settle(1)
        let choice = option(value)
        XCTAssertTrue(choice.waitForExistence(timeout: 4), "sort option \(value)")
        choice.tap(); settle(1)
    }
    private func chooseView(_ value: String) {
        let current = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "显示方式（当前：")).firstMatch
        XCTAssertTrue(current.waitForExistence(timeout: 5), "view button")
        current.tap(); settle(1)
        let choice = option(value)
        XCTAssertTrue(choice.waitForExistence(timeout: 4), "view option \(value)")
        choice.tap(); settle(1)
    }
    private func openScoreAndBack(_ label: String) {
        // 当前 51 本库：搜索后目标卡才在上方；进入读谱再按返回。
        typeSearch("爱的罗曼史")
        let card = app.buttons[label]
        XCTAssertTrue(card.waitForExistence(timeout: 6), "score card to open: \(label)")
        card.tap(); settle(4)
        if !app.buttons["返回"].waitForExistence(timeout: 4) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(app.buttons["返回"].waitForExistence(timeout: 4), "reader back")
        app.buttons["返回"].tap(); settle(2)
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "排序（当前：")).firstMatch.waitForExistence(timeout: 5), "back to library")
    }
    private func longPress(_ label: String) {
        let card = app.buttons[label]
        XCTAssertTrue(card.waitForExistence(timeout: 8), "card for long press: \(label)")
        card.press(forDuration: 0.9); settle(1)
    }
    private func field(_ label: String) -> XCUIElement {
        let e = app.textViews[label]
        XCTAssertTrue(e.waitForExistence(timeout: 4), "text view \(label)")
        return e
    }
    private func cardY(_ label: String) -> CGFloat {
        let e = app.buttons[label]
        XCTAssertTrue(e.exists, "card exists for order: \(label)")
        return e.frame.minY
    }
    private func comesBefore(_ a: String, _ b: String) -> Bool {
        let fa = app.buttons[a].frame
        let fb = app.buttons[b].frame
        if abs(fa.minY - fb.minY) > 4 { return fa.minY < fb.minY }
        return fa.minX < fb.minX
    }

    // a）搜索命中、清除、无结果、三筛选、三排序、双视图、最近打开及杀进程重开。
    func testAP20P20a_SearchFilterSortViewRecent() {
        continueAfterFailure = false
        launch()
        XCTAssertTrue(app.buttons["排序（当前：标题）"].waitForExistence(timeout: 8), "start sorted by title")
        XCTAssertTrue(app.buttons["显示方式（当前：网格）"].waitForExistence(timeout: 4), "start grid")
        XCTAssertTrue(app.buttons["全部"].isSelected, "start filter all")
        XCTAssertTrue(app.buttons[firstTitleCard].waitForExistence(timeout: 6), "51-book title order top")
        shot("ap20-p20a-01-library-start")

        typeSearch("罗曼")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 6), "search title keeps score")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 4), "search title keeps original")
        XCTAssertFalse(app.buttons[firstTitleCard].exists, "search title hides unrelated score")
        shot("ap20-p20a-02-search-title-hit")
        clearSearch()
        XCTAssertTrue(app.buttons[firstTitleCard].waitForExistence(timeout: 6), "clear search restores unstripped library")
        shot("ap20-p20a-03-search-cleared")

        typeSearch("zzzz")
        XCTAssertTrue(any("没有找到「zzzz」").waitForExistence(timeout: 5), "no-result hint")
        XCTAssertFalse(app.buttons[baseScore].exists, "no result hides score")
        XCTAssertFalse(app.buttons[baseOriginal].exists, "no result hides original")
        shot("ap20-p20a-04-search-no-result")
        clearSearch()

        app.buttons["原谱"].tap(); settle(1)
        XCTAssertTrue(app.buttons["原谱"].isSelected, "原谱 filter selected")
        typeSearch("罗曼")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 6), "原谱 filter shows original")
        XCTAssertFalse(app.buttons[baseScore].exists, "原谱 filter hides scores")
        shot("ap20-p20a-05-filter-originals-hit")
        clearSearch()
        typeSearch("zzzz")
        XCTAssertTrue(any("没有找到「zzzz」").waitForExistence(timeout: 5), "no-result hint in original filter")
        shot("ap20-p20a-06-filter-originals-no-result")
        clearSearch()

        app.buttons["指法谱"].tap(); settle(1)
        XCTAssertTrue(app.buttons["指法谱"].isSelected, "指法谱 filter selected")
        typeSearch("罗曼")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 6), "指法谱 filter shows score")
        XCTAssertFalse(app.buttons[baseOriginal].exists, "指法谱 filter hides original")
        shot("ap20-p20a-07-filter-fingered-hit")
        clearSearch()
        app.buttons["全部"].tap(); settle(1)
        XCTAssertTrue(app.buttons["全部"].isSelected, "全部 selected again")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 5), "all filter restores score cards")

        // 排序菜单三选项：标题已选、作曲家与最近打开都在。
        app.buttons["排序（当前：标题）"].tap(); settle(1)
        XCTAssertTrue(option("标题").isSelected, "标题 option selected")
        XCTAssertTrue(option("最近打开").exists, "最近打开 option exists")
        XCTAssertTrue(option("作曲家").exists, "作曲家 option exists")
        shot("ap20-p20a-08-sort-menu-title-selected")
        option("作曲家").tap(); settle(1)
        XCTAssertTrue(app.buttons["排序（当前：作曲家）"].exists, "composer sort label")
        shot("ap20-p20a-09-composer-sort")
        relaunch("composer sort persists")
        XCTAssertTrue(app.buttons["排序（当前：作曲家）"].waitForExistence(timeout: 6), "composer sort persisted label")
        shot("ap20-p20a-10-composer-sort-after-relaunch")
        chooseSort("标题")

        // 视图：网格→列表。列表行宽 >500pt，重开仍是列表；再切回网格重开确认。
        app.buttons["显示方式（当前：网格）"].tap(); settle(1)
        XCTAssertTrue(option("网格").isSelected, "grid option selected")
        XCTAssertTrue(option("列表").exists, "list option exists")
        shot("ap20-p20a-11-view-menu-grid-selected")
        option("列表").tap(); settle(1)
        XCTAssertTrue(app.buttons["显示方式（当前：列表）"].exists, "list label")
        XCTAssertGreaterThan(app.buttons[firstTitleCard].frame.width, 500, "list row spans library width")
        shot("ap20-p20a-12-list-view")
        relaunch("list view persists")
        XCTAssertTrue(app.buttons["显示方式（当前：列表）"].waitForExistence(timeout: 6), "list view persisted label")
        XCTAssertGreaterThan(app.buttons[firstTitleCard].frame.width, 500, "persisted list row wide")
        shot("ap20-p20a-13-list-after-relaunch")
        chooseView("网格")
        XCTAssertTrue(app.buttons["显示方式（当前：网格）"].exists, "grid label after switch")
        XCTAssertLessThan(app.buttons[firstTitleCard].frame.width, 500, "grid card is narrow")
        relaunch("grid view persists")
        XCTAssertTrue(app.buttons["显示方式（当前：网格）"].waitForExistence(timeout: 6), "grid view persisted label")
        XCTAssertLessThan(app.buttons[firstTitleCard].frame.width, 500, "persisted grid card narrow")
        shot("ap20-p20a-14-grid-after-relaunch")

        // 最近打开：打开目标指法谱返回，最近排序把目标排第一；杀重开保持。
        openScoreAndBack(baseScore)
        if app.buttons["清除搜索"].exists { clearSearch() }
        chooseSort("最近打开")
        XCTAssertTrue(app.buttons["排序（当前：最近打开）"].exists, "recent label")
        print("AP20 order recent targetFrame=\(app.buttons[baseScore].frame) firstTitleFrame=\(app.buttons[firstTitleCard].frame)")
        XCTAssertTrue(comesBefore(baseScore, firstTitleCard), "recent sort puts last opened before the title-first card")
        shot("ap20-p20a-15-recent-sort-after-open")
        relaunch("recent sort persists")
        XCTAssertTrue(app.buttons["排序（当前：最近打开）"].waitForExistence(timeout: 6), "recent label after relaunch")
        XCTAssertTrue(comesBefore(baseScore, firstTitleCard), "recent order after relaunch")
        shot("ap20-p20a-16-recent-sort-after-relaunch")
        chooseSort("标题")
        XCTAssertTrue(app.buttons["全部"].isSelected, "all filter at handoff")
        shot("ap20-p20a-17-library-restored-for-info")
    }

    // b）曲名 / 作曲家改名、空名校验、新值搜索、作曲家排序真重排、恢复原信息；
    //    原谱改名、取消、改回和跨重启持久化。
    func testAP20P20b_ScoreInfoRenameComposerSortResetAndOriginalRename() {
        continueAfterFailure = false
        launch()
        XCTAssertTrue(app.buttons["排序（当前：标题）"].waitForExistence(timeout: 8), "handoff sort")
        XCTAssertTrue(app.buttons["显示方式（当前：网格）"].waitForExistence(timeout: 4), "handoff view")
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 6), "search reaches baseline score")

        // 指法谱信息：先取消，库不动；再空名被拦。
        longPress(baseScore)
        XCTAssertTrue(app.buttons["乐谱信息…"].exists, "score menu has info")
        shot("ap20-p20b-01-score-longpress-menu")
        app.buttons["乐谱信息…"].tap(); settle(1)
        XCTAssertTrue(any("乐谱信息").waitForExistence(timeout: 4), "score info dialog")
        XCTAssertTrue(containing("曲名和作曲家只改变曲库里的显示，不会改动谱面。").exists, "score info helper")
        XCTAssertEqual(field("曲名输入").value as? String, "爱的罗曼史", "prefill title")
        XCTAssertEqual(field("作曲家输入").value as? String, "未知作曲家", "prefill composer")
        shot("ap20-p20b-02-score-info-initial")
        app.buttons["取消"].tap(); settle(1)
        XCTAssertTrue(app.buttons[baseScore].exists, "cancel keeps score unchanged")
        XCTAssertFalse(containing("已更新《").exists, "cancel gives no saved notice")

        longPress(baseScore); app.buttons["乐谱信息…"].tap(); settle(1)
        app.buttons["清除曲名"].tap(); settle(0.5)
        app.buttons["保存"].tap(); settle(1)
        XCTAssertTrue(any("请填写曲名").waitForExistence(timeout: 4), "empty score title blocked")
        XCTAssertTrue(any("乐谱信息").exists, "still in score info dialog after error")
        shot("ap20-p20b-03-score-info-empty-title-error")
        field("曲名输入").tap(); settle(0.4); app.typeText("爱的罗曼史（改）"); settle(0.6)
        app.buttons["清除作曲家"].tap(); settle(0.5)
        field("作曲家输入").tap(); settle(0.4); app.typeText("泰雷加"); settle(0.8)
        shot("ap20-p20b-04-score-info-filled")
        app.buttons["保存"].tap(); settle(2)
        XCTAssertTrue(containing("已更新《爱的罗曼史（改）》的乐谱信息").waitForExistence(timeout: 5), "score info saved notice")
        if app.buttons["清除搜索"].exists { clearSearch() }
        XCTAssertTrue(app.buttons[renamedScore].waitForExistence(timeout: 6), "renamed score card exists")
        XCTAssertFalse(app.buttons[baseScore].exists, "old score card gone after rename")
        shot("ap20-p20b-05-score-info-saved")
        relaunch("score metadata persists")
        XCTAssertTrue(app.buttons[renamedScore].waitForExistence(timeout: 8), "renamed score persists")
        shot("ap20-p20b-06-score-info-persisted")

        // 新作曲家和新曲名都能搜到。
        typeSearch("泰雷加")
        XCTAssertTrue(app.buttons[renamedScore].waitForExistence(timeout: 5), "renamed composer search hit")
        XCTAssertFalse(app.buttons[firstTitleCard].exists, "composer search hides unrelated")
        shot("ap20-p20b-07-search-renamed-composer-hit")
        clearSearch()
        typeSearch("罗曼史（改）")
        XCTAssertTrue(app.buttons[renamedScore].waitForExistence(timeout: 5), "renamed title search hit")
        XCTAssertFalse(app.buttons[baseOriginal].exists, "renamed title search hides original")
        shot("ap20-p20b-08-search-renamed-title-hit")
        clearSearch()

        // 作曲家排序必须真的重排：新作曲家“泰”在其余“未”之前，目标排到标题排序首卡之前。
        chooseSort("作曲家")
        XCTAssertTrue(app.buttons["排序（当前：作曲家）"].exists, "composer sort label")
        print("AP20 order composer renamedFrame=\(app.buttons[renamedScore].frame) firstTitleFrame=\(app.buttons[firstTitleCard].frame)")
        XCTAssertTrue(comesBefore(renamedScore, firstTitleCard), "composer sort really moves renamed score before unknown-composer cards")
        shot("ap20-p20b-09-composer-sort-really-reordered")
        relaunch("composer reorder persists")
        XCTAssertTrue(app.buttons["排序（当前：作曲家）"].waitForExistence(timeout: 6), "composer sort persisted")
        XCTAssertTrue(comesBefore(renamedScore, firstTitleCard), "composer reorder persists after relaunch")
        shot("ap20-p20b-10-composer-sort-persisted")
        chooseSort("标题")

        // 恢复原信息，卡片与搜索回到原值，重开仍恢复。
        typeSearch("爱的罗曼史（改）")
        XCTAssertTrue(app.buttons[renamedScore].waitForExistence(timeout: 5), "renamed score before reset")
        longPress(renamedScore); app.buttons["乐谱信息…"].tap(); settle(1)
        XCTAssertTrue(app.buttons["恢复原信息"].waitForExistence(timeout: 4), "reset original metadata available")
        shot("ap20-p20b-11-score-info-reset-available")
        app.buttons["恢复原信息"].tap(); settle(2)
        XCTAssertTrue(containing("已恢复原曲名和作曲家").waitForExistence(timeout: 5), "reset metadata notice")
        if app.buttons["清除搜索"].exists { clearSearch() }
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 6), "original score card restored")
        XCTAssertFalse(app.buttons[renamedScore].exists, "renamed card gone after reset")
        shot("ap20-p20b-12-score-info-reset")
        relaunch("metadata reset persists")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 8), "base score persists after reset")
        XCTAssertFalse(app.buttons[renamedScore].exists, "renamed name gone after reset relaunch")

        // 原谱信息：空名被拦，改名后卡片 / 重开仍在。
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 5), "original card before rename")
        longPress(baseOriginal)
        XCTAssertTrue(app.buttons["原谱信息…"].exists, "original menu has info")
        shot("ap20-p20b-13-original-longpress-menu")
        app.buttons["原谱信息…"].tap(); settle(1)
        XCTAssertTrue(any("原谱信息").waitForExistence(timeout: 4), "original info dialog")
        XCTAssertTrue(containing("名称只用于曲库、曲目单和导出文件名，不会改动原谱内容。").exists, "original info helper")
        XCTAssertEqual(field("曲名输入").value as? String, "爱的罗曼史", "prefill original name")
        app.buttons["清除曲名"].tap(); settle(0.5)
        app.buttons["保存"].tap(); settle(1)
        XCTAssertTrue(any("请填写曲名").waitForExistence(timeout: 4), "empty original name blocked")
        XCTAssertTrue(any("原谱信息").exists, "still in original info dialog")
        shot("ap20-p20b-14-original-info-empty-title-error")
        field("曲名输入").tap(); settle(0.4); app.typeText("我的罗曼史原谱"); settle(0.8)
        shot("ap20-p20b-15-original-info-filled")
        app.buttons["保存"].tap(); settle(2)
        XCTAssertTrue(containing("已重命名为「我的罗曼史原谱」").waitForExistence(timeout: 5), "original renamed notice")
        if app.buttons["清除搜索"].exists { clearSearch() }
        typeSearch("我的罗曼史原谱")
        XCTAssertTrue(app.buttons[renamedOriginal].waitForExistence(timeout: 6), "renamed original card exists")
        XCTAssertFalse(app.buttons[baseOriginal].exists, "old original name gone after rename")
        shot("ap20-p20b-16-original-renamed")
        relaunch("original rename persists")
        typeSearch("我的罗曼史原谱")
        XCTAssertTrue(app.buttons[renamedOriginal].waitForExistence(timeout: 6), "renamed original persists")
        shot("ap20-p20b-17-original-renamed-persisted")

        // 改了输入再取消：名字不变。再改回原名，重开确认。
        longPress(renamedOriginal); app.buttons["原谱信息…"].tap(); settle(1)
        field("曲名输入").tap(); settle(0.4); app.typeText("临时"); settle(0.6)
        app.buttons["取消"].tap(); settle(1)
        XCTAssertTrue(app.buttons[renamedOriginal].exists, "cancel original edit keeps renamed name")
        XCTAssertFalse(app.buttons["我的罗曼史原谱临时, 3 页"].exists, "cancel did not apply temporary suffix")
        shot("ap20-p20b-18-original-cancel-keeps-name")
        longPress(renamedOriginal); app.buttons["原谱信息…"].tap(); settle(1)
        app.buttons["清除曲名"].tap(); settle(0.4)
        field("曲名输入").tap(); settle(0.4); app.typeText("爱的罗曼史"); settle(0.8)
        app.buttons["保存"].tap(); settle(2)
        XCTAssertTrue(containing("已重命名为「爱的罗曼史」").waitForExistence(timeout: 5), "original renamed back")
        if app.buttons["清除搜索"].exists { clearSearch() }
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 6), "original name restored")
        XCTAssertFalse(app.buttons[renamedOriginal].exists, "renamed original gone after restore")
        shot("ap20-p20b-19-original-name-restored")
        relaunch("original name restored persists")
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseScore].exists, "restored score after relaunch")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "restored original after relaunch")
        shot("ap20-p20b-20-original-restored-persisted")
    }
}
