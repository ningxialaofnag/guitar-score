import XCTest

/// 第一次统一审计 A-P18 曲目单（沿用 R174 的操作步骤和断言）。
/// 当前 51 本真实原谱基线的目标卡要先搜「爱的罗曼史」；两段用例按 a → b 连续执行，
/// b 接 a 落盘的曲目单。本文件只做统一测试，不改产品源码；发现问题只登记。
final class R233AP18AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let scoreCard = "爱的罗曼史, 未知作曲家"
    private let originalCard = "爱的罗曼史, 3 页"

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
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(40).map { $0.label }
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launch() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        settle(2)
    }
    private func typeSearch(_ text: String) {
        if app.buttons["清除搜索"].exists {
            app.buttons["清除搜索"].tap(); settle(1)
        }
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 6), "library search field")
        field.tap(); settle(0.6)
        if !app.keyboards.firstMatch.waitForExistence(timeout: 2) {
            field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(0.8)
        }
        XCTAssertTrue(app.keyboards.firstMatch.exists, "search field has keyboard focus")
        app.typeText(text); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func showTargets() {
        if app.buttons[scoreCard].exists && app.buttons[originalCard].exists { return }
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[scoreCard].waitForExistence(timeout: 10), "score card in search result: \(labels("爱的罗曼史").prefix(12))")
        XCTAssertTrue(app.buttons[originalCard].waitForExistence(timeout: 10), "original card in search result")
    }
    private func showOriginal() {
        if app.buttons[originalCard].exists { return }
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[originalCard].waitForExistence(timeout: 10), "original card in search result")
    }
    private func openSetlists() {
        let entry = app.buttons["曲目单"]
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "library top bar 曲目单")
        entry.tap(); settle(1)
        XCTAssertTrue(app.buttons["返回曲库"].waitForExistence(timeout: 4), "setlist home")
    }
    private func card(_ prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }
    private func openWeekend() {
        let weekend = card("周末演出")
        XCTAssertTrue(weekend.waitForExistence(timeout: 4), "周末演出 card")
        weekend.tap(); settle(1)
        XCTAssertTrue(app.buttons["返回曲目单"].waitForExistence(timeout: 4), "weekend detail")
    }
    private func memberRows() -> [String] {
        app.buttons.allElementsBoundByIndex
            .filter { $0.label.contains("爱的罗曼史") && $0.label.hasPrefix("1,") || $0.label.contains("爱的罗曼史") && $0.label.hasPrefix("2,") }
            .sorted { $0.frame.minY < $1.frame.minY }.map { $0.label }
    }
    private func typeIntoField(_ text: String) {
        let field = app.textViews["曲目单名称输入"]
        XCTAssertTrue(field.waitForExistence(timeout: 4), "setlist name field")
        field.tap(); settle(0.4)
        field.typeText(text); settle(0.5)
    }
    /// 「添加曲谱」弹窗在 51 本基线上是一长列；R149 时曲库只有这一本，改成滚动到可见再点。
    private func scrollAddDialogUp() {
        // 整个应用坐标拖拽会把这个 Compose 对话框当点外关闭；探针证实 app.swipeUp()
        // 沿全屏 ScrollView 滚动，目标在第 5 次后可见且可点。
        app.swipeUp()
        settle(1.0)
    }
    private func smallScrollAddDialogUp() {
        // 目标行落在弹窗最下沿时 isHittable 也不错，但点它不生效；在弹窗可见区里
        // 往上小拖一段，让它到安全位置（探针 3：960 pt → 778 pt）再点。
        let a = app.coordinate(withNormalizedOffset: CGVector(dx: 0.50, dy: 0.70))
        let b = app.coordinate(withNormalizedOffset: CGVector(dx: 0.50, dy: 0.58))
        a.press(forDuration: 0.08, thenDragTo: b, withVelocity: .slow, thenHoldForDuration: 0.2)
        settle(1.0)
    }
    private func tapAfterScrollingInAddDialog(_ element: XCUIElement, _ message: String) {
        var slowedAfterFling = false
        for _ in 0..<30 {
            if element.exists && element.isHittable {
                let frame = element.frame
                print("R174-P18b scroll target visible: \(frame)")
                // app.swipeUp() 带惯性；即使读数已在屏内，紧接着的 tap 也可能只被当作
                // 停止滚动。可见后先用慢拖停稳一次，再重新读取实际位置与点击。
                if frame.maxY > 900 || !slowedAfterFling {
                    slowedAfterFling = true
                    smallScrollAddDialogUp()
                    continue
                }
                element.tap(); return
            }
            scrollAddDialogUp()
        }
        XCTFail(message + "; visible buttons: \(app.buttons.allElementsBoundByIndex.prefix(20).map { $0.label })")
    }
    private func longPressScoreThenAdd() {
        showTargets()
        let score = app.buttons[scoreCard]
        XCTAssertTrue(score.waitForExistence(timeout: 6), "score card")
        score.press(forDuration: 0.9); settle(1)
        shot("r174-p18-longpress-score-menu")
        let add = app.buttons["加入曲目单…"]
        XCTAssertTrue(add.waitForExistence(timeout: 4), "score long-press add entry")
        add.tap(); settle(1)
        XCTAssertTrue(any("加入曲目单").waitForExistence(timeout: 4), "add-to-setlist dialog")
    }
    private func longPressOriginalThenAdd() {
        showTargets()
        let original = app.buttons[originalCard]
        XCTAssertTrue(original.waitForExistence(timeout: 6), "original card")
        original.press(forDuration: 0.9); settle(1)
        shot("r174-p18-longpress-original-menu")
        let add = app.buttons["加入曲目单…"]
        XCTAssertTrue(add.waitForExistence(timeout: 4), "original long-press add entry")
        add.tap(); settle(1)
        XCTAssertTrue(any("加入曲目单").waitForExistence(timeout: 4), "original add-to-setlist dialog")
    }
    private func deleteItem(_ cardLabel: String, scoreDelete: Bool) {
        // 先删指法谱后，曲库只剩原谱；不能再用「两张卡都在」的 showTargets。
        if scoreDelete { showTargets() } else { showOriginal() }
        let item = app.buttons[cardLabel]
        XCTAssertTrue(item.waitForExistence(timeout: 5), "library card before delete")
        item.press(forDuration: 0.9); settle(1)
        let del = app.buttons["删除"]
        XCTAssertTrue(del.waitForExistence(timeout: 4), "delete menu item")
        del.tap(); settle(1)
        let title = scoreDelete ? "删除这首指法谱？" : "删除这份原谱？"
        XCTAssertTrue(any(title).waitForExistence(timeout: 4), title)
        shot(scoreDelete ? "r174-p18-delete-score-confirm" : "r174-p18-delete-original-confirm")
        if scoreDelete {
            XCTAssertTrue(containing("及其批注；原谱不受影响。").exists, "score delete says original kept")
        } else {
            XCTAssertTrue(containing("已生成的指法谱保留").exists, "original delete says generated score kept")
        }
        let confirm = app.buttons["删除"]
        XCTAssertTrue(confirm.waitForExistence(timeout: 4), "confirm delete")
        confirm.tap()
        // 删除涉及谱稿和缓存落盘；画面可能先更新、无障碍树稍后才撤下旧卡。
        // 用有界等待验证“最终消失”，不在固定 3 秒瞬间把尚未完成收尾当作残留。
        let goneStart = Date()
        while app.buttons[cardLabel].exists && Date().timeIntervalSince(goneStart) < 15 {
            Thread.sleep(forTimeInterval: 0.25)
        }
        print("AP18 delete \(cardLabel) gone after \(String(format: "%.2f", Date().timeIntervalSince(goneStart)))s")
        XCTAssertFalse(app.buttons[cardLabel].exists, "deleted card gone from library within 15s")
        settle(0.5)
    }

    // a）入口、空态、两种长按入口、同名区分、从曲库加入已有曲目单、详情计数、
    //    原谱 / 指法谱各自打开再回到曲目单、调序、杀进程重开仍按新顺序。
    func testAP18A_CreateLongPressOpenReorderPersist() {
        continueAfterFailure = false
        launch()
        showTargets()
        shot("r174-p18-01-library-start")

        openSetlists()
        XCTAssertTrue(any("还没有曲目单").waitForExistence(timeout: 4), "global empty setlist state")
        XCTAssertTrue(containing("把手头要练或要演出的曲子排成一单").exists, "empty-setlist helper copy")
        shot("r174-p18-02-empty-setlists")

        // 首页新建空单 → 详情空态 → 详情返回首页 → 首页返回曲库。
        XCTAssertTrue(app.buttons["新建曲目单"].waitForExistence(timeout: 4), "new empty setlist from global empty")
        app.buttons["新建曲目单"].tap(); settle(1)
        typeIntoField("空单检查")
        let create = app.buttons["创建"]
        XCTAssertTrue(create.waitForExistence(timeout: 4), "create button")
        create.tap(); settle(1)
        XCTAssertTrue(any("这一单还没有曲谱").waitForExistence(timeout: 4), "empty detail copy")
        XCTAssertTrue(containing("点上面的「添加曲谱」").exists, "empty detail tells how to add")
        shot("r174-p18-03-empty-detail")
        app.buttons["返回曲目单"].tap(); settle(1)
        XCTAssertTrue(app.buttons["返回曲库"].waitForExistence(timeout: 4), "detail back to home")
        shot("r174-p18-04-home-after-empty-detail-back")
        app.buttons["返回曲库"].tap(); settle(1)
        XCTAssertTrue(app.buttons["曲目单"].waitForExistence(timeout: 4), "home back to library")
        shot("r174-p18-05-library-returned")

        // 长按指法谱 → 加入曲目单… → 新建「晨间练习」：空名先报错，修正后建单并加入。
        longPressScoreThenAdd()
        XCTAssertTrue(containing("把《爱的罗曼史》排进一张曲目单").exists, "score is the target")
        XCTAssertTrue(app.buttons["关闭"].exists, "empty-name dialog can close")
        shot("r174-p18-06-add-dialog-existing-empty-list")
        app.buttons["新建曲目单"].tap(); settle(1)
        let createJoin = app.buttons["创建并加入"]
        XCTAssertTrue(createJoin.waitForExistence(timeout: 4), "create and add")
        createJoin.tap(); settle(1)
        XCTAssertTrue(any("请填写名称").waitForExistence(timeout: 3), "empty name blocked")
        shot("r174-p18-07-empty-name-error")
        typeIntoField("晨间练习")
        shot("r174-p18-08-score-new-name")
        createJoin.tap(); settle(2)
        XCTAssertTrue(containing("已新建「晨间练习」并加入《爱的罗曼史》").waitForExistence(timeout: 5), "score created-list notice")
        shot("r174-p18-09-score-created-notice")

        // 长按原谱 → 新建同名「晨间练习」被拒；改名「周末演出」后成功。
        longPressOriginalThenAdd()
        XCTAssertTrue(containing("把《爱的罗曼史》排进一张曲目单").exists, "original is the target")
        shot("r174-p18-10-original-add-dialog")
        app.buttons["新建曲目单"].tap(); settle(1)
        typeIntoField("晨间练习")
        createJoin.tap(); settle(1)
        XCTAssertTrue(any("已经有同名的曲目单").waitForExistence(timeout: 3), "duplicate setlist name blocked")
        shot("r174-p18-11-duplicate-name-error")
        let clear = app.buttons["清除名称"]
        XCTAssertTrue(clear.waitForExistence(timeout: 3), "clear duplicate name")
        clear.tap(); settle(0.5)
        typeIntoField("周末演出")
        shot("r174-p18-12-distinct-name")
        createJoin.tap(); settle(2)
        XCTAssertTrue(containing("已新建「周末演出」并加入《爱的罗曼史》").waitForExistence(timeout: 5), "original created-list notice")
        shot("r174-p18-13-original-created-notice")

        // 再次长按指法谱，走「加入已有曲目单」把同一本谱加入「周末演出」；两首按加入先后排。
        longPressScoreThenAdd()
        let choice = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "加入「周末演出」")).firstMatch
        XCTAssertTrue(choice.waitForExistence(timeout: 4), "existing setlist choice")
        print("R174-P18a dialog choice labels: \(app.buttons.allElementsBoundByIndex.prefix(35).map { $0.label })")
        shot("r174-p18-14-add-to-existing-choice")
        choice.tap(); settle(2)
        XCTAssertTrue(containing("已加入「周末演出」").waitForExistence(timeout: 5), "add-existing notice")
        shot("r174-p18-15-added-existing-notice")

        openSetlists()
        let morning = card("晨间练习")
        let empty = card("空单检查")
        let weekend = card("周末演出")
        XCTAssertTrue(morning.waitForExistence(timeout: 4), "晨间练习 home card")
        XCTAssertTrue(empty.label.contains("还没有曲谱"), "empty list still shows no-score copy: \(empty.label)")
        XCTAssertTrue(morning.label.contains("1 首"), "晨间练习 has one score: \(morning.label)")
        XCTAssertTrue(weekend.label.contains("2 首"), "周末演出 has original+score: \(weekend.label)")
        shot("r174-p18-16-home-three-lists-counts")

        openWeekend()
        let initial = memberRows()
        print("R174-P18a initial member rows: \(initial)")
        XCTAssertEqual(initial.count, 2, "two mixed member rows: \(initial)")
        XCTAssertTrue(initial[0].contains("原谱 · 3 页"), "original added first")
        XCTAssertTrue(initial[1].contains("未知作曲家"), "score added second")
        shot("r174-p18-17-mixed-detail")

        // 从曲目单打开原谱：先是阅读画面，点中间唤出控件，「返回」回这张单。
        let originalRow = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "原谱 · 3 页")).firstMatch
        XCTAssertTrue(originalRow.waitForExistence(timeout: 4), "original member row")
        originalRow.tap(); settle(3)
        XCTAssertTrue(any("原谱页面").waitForExistence(timeout: 5), "original viewer opened from setlist")
        shot("r174-p18-18-original-opened-from-detail")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        shot("r174-p18-19-original-reader-chrome")
        let originalBack = app.buttons["返回"]
        XCTAssertTrue(originalBack.waitForExistence(timeout: 4), "original viewer 返回")
        originalBack.tap(); settle(1)
        XCTAssertTrue(app.buttons["返回曲目单"].waitForExistence(timeout: 4), "back to setlist detail after original")
        XCTAssertEqual(memberRows(), initial, "back keeps the same two member rows")
        shot("r174-p18-20-detail-after-original-back")

        // 从同一张单打开指法谱，回第 5 / 11 页；顶栏「返回」回这张单。
        let scoreRow = app.buttons.matching(NSPredicate(format: "label == %@", "2, 爱的罗曼史, 未知作曲家")).firstMatch
        XCTAssertTrue(scoreRow.waitForExistence(timeout: 4), "score member row")
        scoreRow.tap(); settle(4)
        if !any("工具").waitForExistence(timeout: 4) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(any("第 5 / 11 页").waitForExistence(timeout: 8), "score reader page 5")
        XCTAssertTrue(app.buttons["返回"].exists, "reader top back")
        shot("r174-p18-21-score-reader-from-detail")
        app.buttons["返回"].tap(); settle(1)
        XCTAssertTrue(app.buttons["返回曲目单"].waitForExistence(timeout: 4), "back to setlist detail after score")
        XCTAssertEqual(memberRows(), initial, "back keeps the same two member rows")
        shot("r174-p18-22-detail-after-score-back")

        // 详情「调整顺序」：把第 1 行原谱下移一位；完成以后指法谱在前、原谱在后。
        app.buttons["调整顺序"].tap(); settle(1)
        shot("r174-p18-23-edit-order")
        let downs = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "下移《爱的罗曼史》"))
            .allElementsBoundByIndex.sorted { $0.frame.minY < $1.frame.minY }
        XCTAssertEqual(downs.count, 2, "two member rows show up/down controls")
        XCTAssertTrue(downs[0].isEnabled, "first row can move down")
        XCTAssertFalse(downs[1].isEnabled, "last row cannot move down")
        downs[0].tap(); settle(1)
        shot("r174-p18-24-after-first-row-moved-down")
        app.buttons["完成"].tap(); settle(1)
        let reordered = memberRows()
        print("R174-P18a reordered rows: \(reordered)")
        XCTAssertEqual(reordered.count, 2)
        XCTAssertTrue(reordered[0].contains("未知作曲家"), "score is first after down-move")
        XCTAssertTrue(reordered[1].contains("原谱 · 3 页"), "original is second after down-move")
        shot("r174-p18-25-reordered-detail")

        // 杀进程重开：列表数量与调序结果都还在，重进这张单顺序仍与刚才相同。
        app.terminate(); sleep(1); launch()
        openSetlists()
        let morning2 = card("晨间练习")
        let weekend2 = card("周末演出")
        XCTAssertTrue(morning2.waitForExistence(timeout: 5), "relaunch setlist home loaded")
        XCTAssertTrue(weekend2.waitForExistence(timeout: 5), "relaunch weekend card exists")
        XCTAssertTrue(morning2.label.contains("1 首"), "relaunch keeps 晨间练习 count")
        XCTAssertTrue(weekend2.label.contains("2 首"), "relaunch keeps 周末演出 count")
        shot("r174-p18-26-home-after-relaunch")
        openWeekend()
        XCTAssertEqual(memberRows(), reordered, "relaunch keeps reordered members")
        shot("r174-p18-27-reordered-detail-after-relaunch")
        print("R174-P18a DONE")
    }

    // b）移除后可再加、追加顺序、再重开仍是；删指法谱清掉在各单里的成员但保留原谱；
    //    再删原谱清掉剩下的成员；空单提示与重开仍为空。
    func testAP18B_RemoveReaddAndDeletionCleanup() {
        continueAfterFailure = false
        launch()
        openSetlists()
        openWeekend()
        let before = memberRows()
        print("R174-P18b start rows: \(before)")
        XCTAssertEqual(before.count, 2, "state from part a")
        XCTAssertTrue(before[0].contains("未知作曲家"), "part a reorder persisted into b")

        // 调整顺序 → 移除第一行（指法谱）；只剩原谱；完成。
        app.buttons["调整顺序"].tap(); settle(1)
        let removes = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "移除《爱的罗曼史》"))
            .allElementsBoundByIndex.sorted { $0.frame.minY < $1.frame.minY }
        XCTAssertEqual(removes.count, 2, "edit mode exposes remove for both rows")
        removes[0].tap(); settle(1)
        shot("r174-p18-28-edit-after-remove-score")
        XCTAssertTrue(app.staticTexts["原谱 · 3 页"].exists, "original remains after removing score from setlist")
        XCTAssertFalse(app.staticTexts["未知作曲家"].exists, "score row removed from setlist")
        XCTAssertTrue(app.staticTexts["1 首"].exists, "count becomes one after removal")
        app.buttons["完成"].tap(); settle(1)
        let afterRemove = memberRows()
        print("R174-P18b after remove: \(afterRemove)")
        XCTAssertEqual(afterRemove.count, 1)
        XCTAssertTrue(afterRemove[0].contains("原谱 · 3 页"), "only original remains")
        shot("r174-p18-29-detail-one-original-after-remove")

        // 添加曲谱对话框：已被移出的指法谱可再次添加；原谱显示已添加。关闭后已追加在末尾。
        app.buttons["添加曲谱"].tap(); settle(1)
        shot("r174-p18-30-add-dialog-after-remove")
        let addScore = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "添加《爱的罗曼史》")).firstMatch
        XCTAssertTrue(addScore.waitForExistence(timeout: 4), "removed score can be re-added")
        print("R174-P18b add dialog buttons: \(app.buttons.allElementsBoundByIndex.prefix(35).map { $0.label })")
        tapAfterScrollingInAddDialog(addScore, "removed score can be scrolled into view and tapped")
        settle(1)
        XCTAssertTrue(app.staticTexts["2 首"].waitForExistence(timeout: 3), "re-add updates hidden count")
        shot("r174-p18-31-add-dialog-after-readd")
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 4), "add dialog 完成")
        app.buttons["完成"].tap(); settle(1)
        let afterReadd = memberRows()
        print("R174-P18b after readd: \(afterReadd)")
        XCTAssertEqual(afterReadd.count, 2)
        XCTAssertTrue(afterReadd[0].contains("原谱 · 3 页"), "original remains first")
        XCTAssertTrue(afterReadd[1].contains("未知作曲家"), "re-added score is appended")
        shot("r174-p18-32-after-readd-detail")

        app.terminate(); sleep(1); launch(); openSetlists(); openWeekend()
        XCTAssertEqual(memberRows(), afterReadd, "re-added member and appended order survive relaunch")
        shot("r174-p18-33-readd-order-after-relaunch")

        // 回到曲库删掉指法谱：删前说明原谱不受影响；各单里它被清掉，原谱留在曲库和原单。
        app.buttons["返回曲目单"].tap(); settle(1)
        app.buttons["返回曲库"].tap(); settle(1)
        deleteItem(scoreCard, scoreDelete: true)
        shot("r174-p18-34-library-after-score-deleted")
        XCTAssertFalse(app.buttons[scoreCard].exists, "score gone from library")
        XCTAssertTrue(app.buttons[originalCard].waitForExistence(timeout: 5), "original still in library after score delete")
        openSetlists()
        let morningAfterScoreDelete = card("晨间练习")
        let weekendAfterScoreDelete = card("周末演出")
        XCTAssertTrue(morningAfterScoreDelete.label.contains("还没有曲谱"), "晨间练习 now empty after score deleted: \(morningAfterScoreDelete.label)")
        XCTAssertTrue(weekendAfterScoreDelete.label.contains("1 首"), "周末演出 left only the original: \(weekendAfterScoreDelete.label)")
        shot("r174-p18-35-home-after-score-deleted")
        openWeekend()
        let originalSurvived = memberRows()
        print("R174-P18b after library score delete: \(originalSurvived)")
        XCTAssertEqual(originalSurvived.count, 1)
        XCTAssertTrue(originalSurvived[0].contains("原谱 · 3 页"), "score deletion prunes that member but keeps original")
        shot("r174-p18-36-weekend-original-survives-score-delete")
        app.buttons["返回曲目单"].tap(); settle(1)
        app.buttons["返回曲库"].tap(); settle(1)

        // 再删原谱：删前说明已生成的指法谱保留；曲目单里剩下的原谱成员也被清掉，全空并跨重开。
        deleteItem(originalCard, scoreDelete: false)
        shot("r174-p18-37-library-after-original-deleted")
        XCTAssertFalse(app.buttons[originalCard].exists, "original gone from library")
        openSetlists()
        let weekendAfterBoth = card("周末演出")
        XCTAssertTrue(weekendAfterBoth.waitForExistence(timeout: 5), "setlist home loaded after both deletions")
        XCTAssertTrue(weekendAfterBoth.label.contains("还没有曲谱"), "周末演出 empty after both members deleted: \(weekendAfterBoth.label)")
        XCTAssertTrue(card("晨间练习").label.contains("还没有曲谱"), "other list still empty")
        shot("r174-p18-38-home-after-both-deleted")
        openWeekend()
        XCTAssertTrue(any("这一单还没有曲谱").waitForExistence(timeout: 4), "empty detail after members deleted")
        shot("r174-p18-39-weekend-empty-after-both-deleted")

        app.terminate(); sleep(1); launch(); openSetlists()
        let weekendRelaunch = card("周末演出")
        XCTAssertTrue(weekendRelaunch.waitForExistence(timeout: 5), "relaunch setlist home loaded after deletions")
        XCTAssertTrue(weekendRelaunch.label.contains("还没有曲谱"), "deletion cleanup persists after relaunch: \(weekendRelaunch.label)")
        XCTAssertTrue(card("晨间练习").label.contains("还没有曲谱"), "score-list stays empty after relaunch")
        shot("r174-p18-40-home-after-deletion-relaunch")
        print("R174-P18b DONE")
    }
}
