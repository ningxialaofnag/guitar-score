import XCTest

/// R229 · 第一次统一审计 A-P13：M5 同一最终包、全新 AP13 专用模拟器，只检查留证、不改产品源码。
/// 起点沿用 AP12 原创种子：《爱的罗曼史》第 5 / 11 页，基线 `GSF1` 一条 `R n1-26-1 i`；
/// 全部进入、选择、拖动、弹框、撤销/重做、固定、保存与重开均经真实界面点击/按压。
final class R229AP13AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"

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
    private func openBook() {
        // 搜索「爱的罗曼史」，排除带「N 页」的原谱卡，进入同一张 11 页整本卡。
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        if placeholder.waitForExistence(timeout: 4) {
            placeholder.tap(); settle(0.5)
            app.typeText(stem); settle(0.8)
            if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        } else if app.buttons["清除搜索"].exists {
            app.buttons["清除搜索"].tap(); settle(1)
            placeholder.tap(); settle(0.5)
            app.typeText(stem); settle(0.8)
            if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        }
        let book = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", stem, ".*[0-9]+ 页.*")).firstMatch
        XCTAssertTrue(book.waitForExistence(timeout: 10), "S03 generated book card via search")
        book.tap(); settle(4)
    }
    private func ensureChrome() {
        if !any("工具").waitForExistence(timeout: 4) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }
    private func openEditor() {
        ensureChrome()
        any("工具").tap(); settle(1)
        let edit = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "指法编辑")).firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: 8), "工具里的指法编辑")
        edit.tap(); settle(2)
        XCTAssertTrue(any("改指法").waitForExistence(timeout: 90), "指法编辑底栏")
        settle(2)
        XCTAssertTrue(containing("还有 9 个音暂时没有指法；这些音要先到「校对」里处理，其余音现在仍可改。").waitForExistence(timeout: 20),
                      "进入编辑时明确告知 9 个跳过音暂不可改、其余可改；tree=\(app.debugDescription)")
    }
}

extension R229AP13AuditTests {
    func testAP13ExploreEditorPage5() {
        continueAfterFailure = true
        launch()
        openBook(); ensureChrome()
        print("R229 start page=\(pageText())")
        shot("ap13-explore-01-reader-page5")
        openEditor()
        shot("ap13-explore-02-editor-page5")
        print("R229 app frame = \(app.frame)")
        for w in app.windows.allElementsBoundByIndex { print("R229 window frame=\(w.frame) id=\(w.identifier)") }
        for e in app.staticTexts.allElementsBoundByIndex {
            let l = e.label
            if l.contains("小节") || l.contains("位置") || l.contains("拖动") || l.contains("按住谱") || l.contains("已保存") || l.contains("改指法") || l.contains("这个音") || l.contains("没有别的") || l.contains("完成") {
                print("R229 TEXT >>> [\(e.frame.minX),\(e.frame.minY),\(e.frame.width),\(e.frame.height)] \(l)")
            }
        }
        for e in app.buttons.allElementsBoundByIndex.prefix(80) {
            print("R229 BTN >>> [\(e.frame.minX),\(e.frame.minY),\(e.frame.width),\(e.frame.height)] \(e.label) selected=\(e.isSelected)")
        }
        print("R229 TREE-BEGIN")
        print(app.debugDescription)
        print("R229 TREE-END")
    }
}

extension R229AP13AuditTests {
    /// 第 51 小节第一个音（2 弦 7 品）的替代按法会与同和弦冲突；第 51 小节
    /// 第 6 个音 3 弦 11 品 → 上拖一格到 1 弦 2 品是可行换位（JVM 探针已核对）。
    /// 谱面铺满屏宽 1032 pt、按宽倍率约 0.9913、页槽顶 y≈91.48：
    /// (182.585, 113.62) 逻辑坐标 → 屏幕 (181.23, 204.11) pt。
    private func page5DragNote() -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: 181.23 / 1032.0, dy: 204.11 / 1376.0))
    }
    /// 同一个和弦上方的 A4（2 弦 10 品，左手有 ⓵/⓶/⓷ 三种可行手指）。
    private func page5LeftFingerNote() -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: 181.23 / 1032.0, dy: 194.32 / 1376.0))
    }
    /// 进入编辑时默认选中的第 51 小节首音（2 弦 7 品）。
    private func page5DefaultNote() -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: 120.70 / 1032.0, dy: 204.11 / 1376.0))
    }
    /// 同一拍上方的 D#4（3 弦 8 品，只有一种弦品位置；左手有 ⓶/⓷ 两个手指）。
    private func page5SinglePositionNote() -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: 120.70 / 1032.0, dy: 213.91 / 1376.0))
    }
    private func selectDragCandidate() {
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").waitForExistence(timeout: 8),
                      "点第 51 小节第 6 个音应选中 3 弦 11 品；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("第 51 小节 · 第 349 个音 · F#4").exists, "选中的应是第 349 个音")
    }
    private func dragCandidateUpOneSlot() {
        let start = page5DragNote()
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 181.23 / 1032.0, dy: (204.11 - 32.0) / 1376.0))
        start.press(forDuration: 0.25, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.35)
        settle(2)
    }

    func testAP13A_DragUndoRedoSaveRelaunch() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "基线续读页")
        openEditor()
        XCTAssertTrue(containing("已保存 2 处修改").waitForExistence(timeout: 15), "基线 GSF1 的已保存状态")
        XCTAssertFalse(app.buttons["保存指法"].isEnabled, "未改动前不保存")
        shot("ap13-a01-editor-baseline")

        selectDragCandidate()
        shot("ap13-a02-selected-3x11")
        dragCandidateUpOneSlot()
        XCTAssertTrue(containing("1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p").waitForExistence(timeout: 12),
                      "上拖一格应换成 1 弦 2 品；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("已换成这个按法").exists, "松手提交应给白话回执")
        XCTAssertTrue(containing("有未保存的指法修改").exists, "拖动变更应标未保存")
        XCTAssertTrue(app.buttons["保存指法"].isEnabled, "有改动后保存可用")
        shot("ap13-a03-dragged-to-1x2")

        let undo = app.buttons["撤销"].firstMatch
        XCTAssertTrue(undo.isEnabled, "拖动后撤销可用"); undo.tap(); settle(2)
        XCTAssertTrue(containing("已撤销上一次改动").waitForExistence(timeout: 8), "撤销回执")
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").waitForExistence(timeout: 8),
                      "撤销应回 3 弦 11 品；tree=\(app.debugDescription)")
        XCTAssertTrue(app.buttons["重做"].isEnabled, "撤销后重做可用")
        shot("ap13-a04-undo-back-3x11")

        app.buttons["重做"].tap(); settle(2)
        XCTAssertTrue(containing("已重做上一次改动").waitForExistence(timeout: 8), "重做回执")
        XCTAssertTrue(containing("1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p").waitForExistence(timeout: 8),
                      "重做应回 1 弦 2 品；tree=\(app.debugDescription)")
        shot("ap13-a05-redone-to-1x2")

        let save = app.buttons["保存指法"].firstMatch
        XCTAssertTrue(save.isEnabled, "重做后仍待保存"); save.tap(); settle(2)
        XCTAssertTrue(containing("已保存：重开这首谱仍会用你的指法").waitForExistence(timeout: 12),
                      "保存回执；tree=\(app.debugDescription)")
        XCTAssertFalse(save.isEnabled, "保存后无未保存改动")
        XCTAssertTrue(containing("已保存 4 处修改").exists, "新增这一处后共 4 处")
        shot("ap13-a06-saved")
        app.buttons["完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 12), "已保存时完成直接回读谱")

        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("已保存 4 处修改").waitForExistence(timeout: 20), "重开后保存数")
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(containing("1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p").waitForExistence(timeout: 8),
                      "重开后仍为保存的 1 弦 2 品；tree=\(app.debugDescription)")
        shot("ap13-a07-relaunched-1x2-persisted")
    }

    func testAP13B_LockUndoLeavesAndSaveBranches() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("已保存 2 处修改").waitForExistence(timeout: 15), "基线 GSF1 的已保存状态")
        selectDragCandidate()

        let lock = app.buttons["固定这个音"].firstMatch
        XCTAssertTrue(lock.waitForExistence(timeout: 8), "选中音后应有固定这个音")
        lock.tap(); settle(1)
        XCTAssertTrue(containing("已固定：之后再改别的音，这一处不变").waitForExistence(timeout: 8),
                      "固定回执；tree=\(app.debugDescription)")
        XCTAssertTrue(app.buttons["已固定"].exists, "按钮切为已固定")
        XCTAssertTrue(containing("有未保存的指法修改").exists, "固定后标未保存")
        shot("ap13-b01-locked-dirty")

        app.buttons["撤销"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("已撤销上一次改动").waitForExistence(timeout: 8), "撤销固定")
        XCTAssertTrue(app.buttons["固定这个音"].waitForExistence(timeout: 8), "撤销只恢复是否固定")
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").exists, "撤销固定不动指法本身")
        shot("ap13-b02-undo-fixed-state")
        app.buttons["重做"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("已重做上一次改动").waitForExistence(timeout: 8), "重做固定")
        XCTAssertTrue(app.buttons["已固定"].waitForExistence(timeout: 8), "重做回到已固定")
        shot("ap13-b03-redo-locked")

        app.buttons["完成"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("指法修改还没保存").waitForExistence(timeout: 8), "完成要有未保存确认")
        XCTAssertTrue(app.buttons["继续编辑"].exists, "完成确认有继续编辑")
        XCTAssertTrue(app.buttons["保存并完成"].exists, "完成确认有保存并完成")
        XCTAssertFalse(app.buttons["不保存并返回"].exists, "完成确认不提供丢弃")
        shot("ap13-b04-finish-dialog")
        app.buttons["继续编辑"].firstMatch.tap(); settle(1)
        XCTAssertFalse(any("指法修改还没保存").exists, "继续编辑关掉确认")
        XCTAssertTrue(app.buttons["已固定"].exists, "继续编辑保留已固定")
        XCTAssertTrue(containing("已撤销上一次改动").exists || containing("有未保存的指法修改").exists,
                      "继续编辑保留未保存状态")

        app.buttons["完成"].firstMatch.tap(); settle(1)
        XCTAssertTrue(app.buttons["保存并完成"].waitForExistence(timeout: 8), "第二次完成确认")
        app.buttons["保存并完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "保存并完成回看谱")
        XCTAssertFalse(any("改指法").exists, "已离开指法编辑")

        launch()
        openBook(); ensureChrome()
        openEditor()
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(app.buttons["已固定"].waitForExistence(timeout: 12),
                      "重开后固定仍在；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").exists, "固定没有改弦品")
        shot("ap13-b05-relaunch-locked-persisted")

        app.buttons["已固定"].firstMatch.tap(); settle(1)
        XCTAssertTrue(containing("已取消固定：之后再改别的音，这一处可能跟着变").waitForExistence(timeout: 8),
                      "取消固定回执")
        XCTAssertTrue(app.buttons["固定这个音"].exists, "按钮回固定这个音")
        shot("ap13-b06-unlocked-dirty")

        app.buttons["返回"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("指法修改还没保存").waitForExistence(timeout: 8), "返回要有未保存确认")
        XCTAssertTrue(app.buttons["继续编辑"].exists, "返回确认有继续编辑")
        XCTAssertTrue(app.buttons["不保存并返回"].exists, "返回确认有不保存并返回")
        XCTAssertTrue(app.buttons["保存并返回"].exists, "返回确认有保存并返回")
        shot("ap13-b07-back-dialog")
        app.buttons["继续编辑"].firstMatch.tap(); settle(1)
        XCTAssertFalse(any("指法修改还没保存").exists, "继续编辑留在编辑")
        XCTAssertTrue(app.buttons["固定这个音"].exists, "取消固定仍在内存")
        shot("ap13-b08-continue-keeps-unlock")

        app.buttons["返回"].firstMatch.tap(); settle(1)
        XCTAssertTrue(app.buttons["不保存并返回"].waitForExistence(timeout: 8), "再次返回确认")
        app.buttons["不保存并返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "不保存并返回回曲库")

        openBook(); ensureChrome(); openEditor()
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(app.buttons["已固定"].waitForExistence(timeout: 12),
                      "不保存的取消固定丢了，重开仍是上次保存的已固定；tree=\(app.debugDescription)")
        shot("ap13-b09-discard-kept-saved-lock")

        app.buttons["已固定"].firstMatch.tap(); settle(1)
        XCTAssertTrue(app.buttons["固定这个音"].waitForExistence(timeout: 8), "再次取消固定")
        app.buttons["返回"].firstMatch.tap(); settle(1)
        XCTAssertTrue(app.buttons["保存并返回"].waitForExistence(timeout: 8), "保存并返回确认")
        app.buttons["保存并返回"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "保存并返回回曲库")

        openBook(); ensureChrome(); openEditor()
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(app.buttons["固定这个音"].waitForExistence(timeout: 12),
                      "保存并返回后重开是未固定；tree=\(app.debugDescription)")
        XCTAssertFalse(app.buttons["已固定"].exists, "保存的取消固定生效")
        shot("ap13-b10-saved-unlock-persisted")
        app.buttons["完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 12), "无未保存时完成直接回读谱")
        XCTAssertFalse(any("指法修改还没保存").exists, "无未保存不再拦截")
        shot("ap13-b11-finished-unlocked-reader")
    }

    func testAP13C_ResetToAutoCancelThenConfirm() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("已保存 2 处修改").waitForExistence(timeout: 15), "基线 GSF1 的已保存状态")
        selectDragCandidate()
        let reset = app.buttons["恢复自动指法…"].firstMatch
        XCTAssertTrue(reset.waitForExistence(timeout: 8), "有已保存修改时应出现重置入口")
        reset.tap(); settle(1)
        XCTAssertTrue(any("恢复自动指法？").waitForExistence(timeout: 8), "重置确认标题")
        XCTAssertTrue(containing("会清掉这首谱保存的 2 处指法修改，恢复成软件自动选出的按法。之后仍可以重新改。").exists,
                      "重置确认要写清将清掉什么、之后还能改")
        shot("ap13-c01-reset-dialog")
        app.buttons["取消"].firstMatch.tap(); settle(1)
        XCTAssertFalse(any("恢复自动指法？").exists, "取消关掉重置确认")
        XCTAssertTrue(containing("已保存 2 处修改").exists, "取消不动已保存的指法")
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").exists, "取消不动当前按法")

        reset.tap(); settle(1)
        XCTAssertTrue(app.buttons["恢复自动指法"].waitForExistence(timeout: 8), "再次确认重置")
        app.buttons["恢复自动指法"].firstMatch.tap(); settle(3)
        XCTAssertTrue(containing("已恢复自动指法，重开这首谱仍会用软件选的按法").waitForExistence(timeout: 20),
                      "重置完成回执；tree=\(app.debugDescription)")
        XCTAssertFalse(containing("已保存 2 处修改").exists, "重置后已保存计数消失")
        XCTAssertFalse(app.buttons["恢复自动指法…"].exists, "重置后不再有可恢复的已保存改动")
        XCTAssertFalse(app.buttons["保存指法"].isEnabled, "重置后无待保存改动")
        XCTAssertFalse(app.buttons["撤销"].isEnabled, "重置后历史清空，撤销禁用")
        XCTAssertFalse(app.buttons["重做"].isEnabled, "重置后重做禁用")
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").exists, "重置仍保持可编辑音")
        shot("ap13-c02-reset-confirmed-auto")
        app.buttons["完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 12), "无未保存时完成直接回读谱")

        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("改指法").waitForExistence(timeout: 30), "重开进指法编辑")
        page5DragNote().tap(); settle(1)
        XCTAssertTrue(containing("3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p").waitForExistence(timeout: 8),
                      "重开仍是自动指法")
        XCTAssertFalse(containing("已保存 2 处修改").exists, "重开后自动指法不写已保存")
        XCTAssertFalse(app.buttons["保存指法"].isEnabled, "重开后仍无未保存改动")
        XCTAssertFalse(app.buttons["恢复自动指法…"].exists, "重开后重置入口消失")
        XCTAssertTrue(app.buttons["固定这个音"].exists, "重置后仍可重新改")
        shot("ap13-c03-relaunch-auto-persisted")
    }

    func testAP13D_ConflictMessageAndLeftFingerPopup() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m").waitForExistence(timeout: 15),
                      "进入编辑默认选中第 51 小节首音")

        let start = page5DefaultNote()
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 120.70 / 1032.0, dy: (204.11 - 32.0) / 1376.0))
        start.press(forDuration: 0.25, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.35)
        settle(2)
        XCTAssertTrue(containing("这个按法和同一拍的其他音冲突，换一个试试。").waitForExistence(timeout: 10),
                      "不可行的拖动要给白话冲突原因；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m").exists, "被拒的拖动不改谱")
        XCTAssertFalse(app.buttons["保存指法"].isEnabled, "被拒的拖动不产生未保存修改")
        shot("ap13-d01-conflict-message")

        page5LeftFingerNote().tap(); settle(1)
        XCTAssertTrue(containing("第 51 小节 · 第 350 个音 · A4").waitForExistence(timeout: 8),
                      "点上方 A4 选中第 350 个音；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("2 弦 10 品 · 左手 ⓷ · 第 8 把位 · 右手 i").exists, "A4 当前左手 ⓷")
        let left = app.buttons["左手 ⓷"].firstMatch
        XCTAssertTrue(left.waitForExistence(timeout: 8), "当前按法有多种左手手指，应有左手弹框入口")
        left.tap(); settle(1)
        XCTAssertTrue(containing("这个位置的左手手指").waitForExistence(timeout: 8), "左手小弹框")
        XCTAssertTrue(app.buttons["⓵"].exists && app.buttons["⓶"].exists && app.buttons["⓷"].exists,
                      "左手弹框只列同位置的可行手指")
        shot("ap13-d02-left-finger-popup")
        app.buttons["⓶"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("2 弦 10 品 · 左手 ⓶ · 第 9 把位 · 右手 i").waitForExistence(timeout: 10),
                      "点 ⓶ 后仍是 2 弦 10 品、只换左手手指；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("已换成这个按法。").exists, "换左手手指回执")
        XCTAssertTrue(containing("有未保存的指法修改").exists, "换左手手指标未保存")
        shot("ap13-d03-left-finger-2-applied")

        app.buttons["保存指法"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("已保存：重开这首谱仍会用你的指法").waitForExistence(timeout: 12), "保存左手选择")
        XCTAssertTrue(containing("已保存 4 处修改").exists, "加上该音后共 4 处")
        app.buttons["完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 12), "完成回读谱")

        launch()
        openBook(); ensureChrome()
        openEditor()
        page5LeftFingerNote().tap(); settle(1)
        XCTAssertTrue(containing("2 弦 10 品 · 左手 ⓶ · 第 9 把位 · 右手 i").waitForExistence(timeout: 10),
                      "重开后左手 ⓶ 仍生效")
        XCTAssertTrue(app.buttons["左手 ⓶"].exists, "重开后底栏左手入口写 ⓶")
        shot("ap13-d04-relaunch-left-finger-2-persisted")
    }

    func testAP13E_NoOtherPositionMessage() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        openEditor()
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m").waitForExistence(timeout: 15),
                      "进入编辑默认选中第 51 小节首音")
        page5SinglePositionNote().tap(); settle(2)
        XCTAssertTrue(containing("第 51 小节 · 第 345 个音 · D#4").waitForExistence(timeout: 8),
                      "点上方 D#4 选中第 345 个音；tree=\(app.debugDescription)")
        XCTAssertTrue(containing("3 弦 8 品 · 左手 ⓶ · 第 7 把位 · 右手 i").exists, "D#4 当前 3 弦 8 品")
        XCTAssertTrue(containing("这个音没有别的按法位置；选别的音再拖").waitForExistence(timeout: 8),
                      "没有可选弦品位置要说明白话；tree=\(app.debugDescription)")
        XCTAssertFalse(containing("按住谱上的音符或六线谱数字").exists, "不能再提示可以拖换位置")
        XCTAssertTrue(app.buttons["左手 ⓶"].exists, "同一位置仍可换左手手指")
        XCTAssertFalse(app.buttons["保存指法"].isEnabled, "只是选中旧音不改谱")
        shot("ap13-e01-no-other-position-message")
    }
}
