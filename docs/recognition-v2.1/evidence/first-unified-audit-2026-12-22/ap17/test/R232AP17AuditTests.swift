import XCTest

/// R173 · 统一测试 A-P17：演奏模式 / 实时校准。
/// 起点是恢复后的 51 本真实原谱基线，目标整本《爱的罗曼史》第 5 / 11 页。
/// 第三例只临时加入 R157 的 8 音 WAV 夹具与同源 MusicXML，测后由宿主恢复基线。
/// 本文件只做统一测试，不改产品源码；发现问题只登记。
final class R232AP17AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"
    private let fixtureBook = "C 大调音阶练习"
    private let fixtureWav = "R157_practice_scale.wav"
    private let savedTitle = "转谱：C 大调音阶练习"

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
    private func dump(_ tag: String, _ limit: Int = 500) {
        let lines = app.debugDescription.split(separator: "\n").filter { $0.contains("label:") || $0.contains("identifier:") }
        print("TREE-\(tag)-BEGIN")
        for line in lines.prefix(limit) { print(line) }
        print("TREE-\(tag)-END")
    }
    private func launch(env: [String: String] = [:]) {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launchEnvironment = env
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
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
    /// 书籍卡是曲名，原谱卡是「曲名, N 页」；不能用页数文本选到原谱。
    private func bookCard(_ title: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", title, ".*[0-9]+ 页.*")).firstMatch
    }
    private func openS03() {
        typeSearch(stem)
        let book = bookCard(stem)
        XCTAssertTrue(book.waitForExistence(timeout: 10), "S03 generated book card via search")
        book.tap(); settle(4)
    }
    private func ensureChrome() {
        if !any("工具").waitForExistence(timeout: 4) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome")
    }
    private func openTools() {
        ensureChrome()
        any("工具").tap(); settle(1)
    }
    private func tapExactButton(_ label: String) {
        let b = app.buttons[label]
        XCTAssertTrue(b.waitForExistence(timeout: 5), "button \(label)")
        b.tap(); settle(1)
    }
    private func rowNumber(_ label: String) -> Int? {
        guard let a = label.components(separatedBy: "第 ").last?.components(separatedBy: " / ").first else { return nil }
        return Int(a)
    }
    private func scrollPanelDown(by: Double = 0.45) {
        let a = app.coordinate(withNormalizedOffset: CGVector(dx: 0.88, dy: 0.82))
        let b = app.coordinate(withNormalizedOffset: CGVector(dx: 0.88, dy: 0.82 - by))
        a.press(forDuration: 0.08, thenDragTo: b, withVelocity: .slow, thenHoldForDuration: 0.2)
        settle(1)
    }
    private func tapAfterScrolling(_ element: XCUIElement, _ message: String) {
        for _ in 0..<12 {
            if element.exists && element.isHittable { element.tap(); return }
            scrollPanelDown()
        }
        XCTFail(message)
    }

    // MARK: - 12. 演奏模式：暂停、下一行、锁定、继续自动、退出与不持久

    func testAP17A_PerformanceEntryExitLockAndNoPersistence() {
        continueAfterFailure = false
        launch(); openS03(); ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").waitForExistence(timeout: 5), "start at page 5")
        openTools()
        XCTAssertTrue(any("演奏模式").waitForExistence(timeout: 5), "performance entry")
        any("演奏模式").tap(); settle(1)
        let status = containing(" / 81 行")
        XCTAssertTrue(status.waitForExistence(timeout: 8), "performance status line")
        XCTAssertTrue(status.label.contains("含反复"))
        XCTAssertTrue(status.label.contains("自动推进中"))
        shot("ap17-performance-entry")
        print("R232-AP17-PERF entry=\(status.label) exit=\(app.buttons["‹ 退出"].exists)")

        if app.buttons["暂停自动"].exists { app.buttons["暂停自动"].tap(); settle(1) }
        XCTAssertTrue(containing("自动已暂停").waitForExistence(timeout: 3), "pause gave paused state")
        let pausedLabel = status.label
        let startRow = rowNumber(pausedLabel) ?? 0
        XCTAssertGreaterThan(startRow, 0)
        sleep(2)
        XCTAssertEqual(status.label, pausedLabel, "paused row and state freeze over two seconds")
        shot("ap17-performance-paused")

        let next = app.buttons["下一行"]
        XCTAssertTrue(next.exists)
        next.tap(); settle(1)
        let afterNext = rowNumber(status.label) ?? 0
        XCTAssertEqual(afterNext, startRow + 1, "下一行 advances exactly one row")
        XCTAssertTrue(status.label.contains("自动已暂停"), "manual advance keeps auto paused")
        shot("ap17-performance-next-row-paused")

        let lockedRow = afterNext
        tapExactButton("锁定防误触")
        let unlock = any("已锁定 · 长按解锁")
        XCTAssertTrue(unlock.waitForExistence(timeout: 3), "lock affordance")
        XCTAssertFalse(app.buttons["下一行"].exists, "bottom controls hidden while locked")
        shot("ap17-performance-locked")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45)).tap(); settle(1)
        unlock.press(forDuration: 1.0); settle(1)
        XCTAssertTrue(app.buttons["下一行"].waitForExistence(timeout: 3), "long press unlocks controls")
        XCTAssertEqual(rowNumber(status.label) ?? -1, lockedRow, "tap on locked score does not advance the row")
        print("R232-AP17-PERF unlock row=\(status.label)")
        shot("ap17-performance-unlocked-same-row")

        XCTAssertTrue(app.buttons["继续自动"].waitForExistence(timeout: 3), "continue auto present after pause")
        app.buttons["继续自动"].tap(); settle(1)
        XCTAssertTrue(containing("自动推进中").waitForExistence(timeout: 3), "resumed auto")
        var advanced = false
        for _ in 0..<30 {
            if (rowNumber(status.label) ?? 0) > lockedRow { advanced = true; break }
            sleep(1)
        }
        XCTAssertTrue(advanced, "auto advances beyond the locked row; now \(status.label)")
        print("R232-AP17-PERF auto row=\(status.label)")
        shot("ap17-performance-auto-advanced")

        tapExactButton("‹ 退出")
        ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").waitForExistence(timeout: 5), "exit returns to the same reader page")
        shot("ap17-performance-exit-reader")

        openTools(); tapExactButton("演奏模式")
        XCTAssertTrue(containing("第 1 / 81 行").waitForExistence(timeout: 8), "re-entry resets to first row")
        shot("ap17-performance-reenter-row-1")
        tapExactButton("‹ 退出"); ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").exists)

        launch(); openS03(); ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").waitForExistence(timeout: 5), "kill/relaunch stays reader page 5")
        openTools(); tapExactButton("演奏模式")
        XCTAssertTrue(containing("第 1 / 81 行").waitForExistence(timeout: 8), "relaunch starts performance at row 1")
        shot("ap17-performance-relaunch-row-1")
        tapExactButton("‹ 退出"); ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").exists)
        print("R232-AP17-P17 PERFORMANCE DONE")
    }

    // MARK: - 13. 实时校准：范围、严格度偏好、无可用麦克风的真实失败

    private func openPractice() {
        openTools()
        let p = any("实时校准")
        XCTAssertTrue(p.waitForExistence(timeout: 5), "实时校准 entry")
        p.tap(); settle(2)
        XCTAssertTrue(any("未开始").waitForExistence(timeout: 6), "practice idle")
    }
    private func strictnessCard() -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "判定严格度")).firstMatch
    }
    private func pickStrictness(_ label: String) {
        let card = strictnessCard()
        XCTAssertTrue(card.waitForExistence(timeout: 3), "strictness summary card")
        card.tap(); settle(1)
        shot("ap17-practice-strictness-expanded-\(label)")
        print("R232-AP17-PRACTICE buttons expanded: \(app.buttons.allElementsBoundByIndex.map { $0.label }.filter { $0.contains("严格") || $0.contains("标准") || $0.contains("宽松") })")
        let b = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        let t = app.staticTexts[label].firstMatch
        if b.exists {
            b.tap()
        } else if t.exists {
            t.tap()
        } else {
            XCTFail("no option \(label)"); return
        }
        settle(1)
        XCTAssertTrue(card.label.contains(label), "summary shows \(label), got \(card.label)")
    }

    func testAP17B_PracticeStrictnessNoInputFailureAndReset() {
        continueAfterFailure = false
        launch(); openS03(); ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").waitForExistence(timeout: 5), "start page 5")
        openPractice()
        shot("ap17-practice-idle")
        XCTAssertTrue(containing("这一遍：从第 5 页起到曲末，802 个音").exists, "scope from current page")
        XCTAssertTrue(strictnessCard().label.contains("标准"), "baseline standard")
        print("R232-AP17-PRACTICE idle=\(strictnessCard().label)")

        pickStrictness("宽松")
        shot("ap17-practice-lenient-selected")
        XCTAssertTrue(any("未开始").exists, "choosing strictness does not start capture")
        tapExactButton("收起")
        ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").exists, "收起 back to same reader page")
        shot("ap17-practice-collapse-reader")

        openPractice()
        XCTAssertTrue(strictnessCard().label.contains("宽松"), "re-entry remembers lenient")
        tapExactButton("收起"); ensureChrome()

        launch(); openS03(); ensureChrome(); openPractice()
        XCTAssertTrue(strictnessCard().label.contains("宽松"), "relaunch remembers lenient")
        shot("ap17-practice-relaunch-lenient")
        pickStrictness("标准")
        XCTAssertTrue(strictnessCard().label.contains("标准"), "restored baseline standard")
        shot("ap17-practice-standard-restored")

        tapExactButton("开始校准")
        let err = any("没有听到声音")
        XCTAssertTrue(err.waitForExistence(timeout: 5), "plain no-audio state")
        XCTAssertTrue(containing("没有可用的麦克风输入。请检查系统的麦克风权限和音频输入后重试。").exists, "plain reason")
        XCTAssertTrue(app.buttons["重试"].exists, "retry present")
        XCTAssertFalse(any("正在听你弹").exists, "does not pretend to listen")
        XCTAssertFalse(any("本次结果").exists, "does not invent a report")
        shot("ap17-practice-no-audio-error")
        print("R232-AP17-PRACTICE error labels: \(labels("麦克风")) / \(labels("已判"))")

        tapExactButton("重试")
        XCTAssertTrue(any("没有听到声音").waitForExistence(timeout: 4), "retry remains honest")
        XCTAssertFalse(any("本次结果").exists)
        shot("ap17-practice-retry-still-no-audio")

        tapExactButton("收起")
        ensureChrome()
        XCTAssertTrue(any("第 5 / 11 页").exists, "error collapse returns to page 5")
        openPractice()
        XCTAssertTrue(any("未开始").exists, "re-entering after failure is a fresh idle session")
        XCTAssertTrue(strictnessCard().label.contains("标准"), "standard is still selected")
        tapExactButton("收起")
        print("R232-AP17-P17 PRACTICE DONE")
    }

    // MARK: - 14. WAV 夹具走完实时听音 → 只读报告 → 转谱完整保存 → 普通重开

    func testAP17C_FixtureRealtimeReportAndTranscriptionSave() {
        continueAfterFailure = false
        launch(env: ["GS_PRACTICE_AUDIO_FIXTURE": fixtureWav])
        typeSearch(fixtureBook)
        let book = bookCard(fixtureBook)
        XCTAssertTrue(book.waitForExistence(timeout: 10), "fixture score card visible in library")
        shot("ap17-fixture-library")
        book.tap(); settle(4)
        ensureChrome()
        XCTAssertTrue(containing(fixtureBook).waitForExistence(timeout: 15), "fixture score opened in reader")
        shot("ap17-fixture-reader")

        any("工具").tap(); settle(1)
        let entry = any("实时校准")
        XCTAssertTrue(entry.waitForExistence(timeout: 5), "practice entry")
        entry.tap(); settle(2)
        XCTAssertTrue(any("未开始").waitForExistence(timeout: 6), "practice idle")
        XCTAssertTrue(containing("这一遍：从第 1 页起到曲末，8 个音").waitForExistence(timeout: 5), "8-note scope")
        XCTAssertTrue(strictnessCard().label.contains("标准"), "standard baseline")
        shot("ap17-fixture-practice-idle")
        dump("r173-fixture-idle")

        let start = any("开始校准")
        XCTAssertTrue(start.waitForExistence(timeout: 4), "start button")
        start.tap()
        XCTAssertTrue(any("正在听你弹").waitForExistence(timeout: 5), "fixture capture is running")
        shot("ap17-fixture-listening")

        let judged8 = containing("已判 8 音")
        XCTAssertTrue(judged8.waitForExistence(timeout: 14), "eight fixture onsets judged: \(labels("已判"))")
        let liveCorrect = containing("对 8 · 错 0 · 漏 0")
        XCTAssertTrue(liveCorrect.waitForExistence(timeout: 3), "live counts are 8 correct / 0 wrong / 0 missed")
        XCTAssertTrue(containing("最新判定：第 8 音 · 正确").exists, "latest judged note is #8 correct")
        let liveSummary = labels("已判").joined(separator: " | ")
        print("R232-AP17-P17 LIVE judged=\(liveSummary) correct=\(labels("对 ")) last=\(labels("最新判定"))")
        shot("ap17-fixture-live-eight")

        let finish = app.buttons["结束并查看报告"]
        XCTAssertTrue(finish.exists, "finish button exists")
        tapAfterScrolling(finish, "finish button could not be tapped")
        XCTAssertTrue(any("本次结果").waitForExistence(timeout: 8), "report after finish")
        XCTAssertTrue(any("100%").exists, "report accuracy 100%")
        XCTAssertTrue(containing("对 8 · 错 0 · 漏 0").exists, "report counts")
        XCTAssertTrue(containing("本次 8 音 · 多弹 0 音 · 未判定 0 音").exists, "report totals")
        XCTAssertTrue(containing("按「标准」判定").exists, "report records strictness used")
        XCTAssertEqual(app.textFields.count, 0, "report is read-only: no editable field")
        XCTAssertEqual(app.textViews.count, 0, "report is read-only: no editable text view")
        print("R232-AP17-P17 REPORT accuracy=\(labels("100%")) counts=\(labels("本次 ")) measures=\(labels("音 · 对"))")
        shot("ap17-fixture-report")

        let save = app.buttons["保存为新乐谱"]
        XCTAssertTrue(save.waitForExistence(timeout: 4), "save transcription button exists")
        tapAfterScrolling(save, "save transcription button could not be tapped")
        let saved = containing("已保存到乐谱")
        XCTAssertTrue(saved.waitForExistence(timeout: 20), "transcription save receipt: \(labels("已保存")) \(labels("转谱")) \(labels("失败"))")
        XCTAssertTrue(containing("已保存到乐谱：\(savedTitle)（2 小节 / 8 个音）").exists, "full receipt with measure/note counts")
        XCTAssertTrue(containing("需要人工校对").exists, "draft review warning is visible")
        XCTAssertTrue(containing("拍速是按起音间隔估的").exists, "tempo estimate limitation is visible")
        print("R232-AP17-P17 SAVED receipt=\(labels("已保存"))")
        dump("r173-fixture-saved")
        shot("ap17-fixture-transcription-saved")

        // 收起侧栏并正常从看谱返回，新乐谱必须真在曲库里，而且能重新打开。
        any("收起").tap(); settle(1)
        ensureChrome()
        let back = app.buttons["返回"]
        XCTAssertTrue(back.waitForExistence(timeout: 5), "reader back")
        back.tap(); settle(2)
        typeSearch("转谱")
        let card = bookCard(savedTitle)
        XCTAssertTrue(card.waitForExistence(timeout: 10), "saved transcription card in library: \(labels("转谱"))")
        print("R232-AP17-P17 LIBRARY saved=\(card.label)")
        shot("ap17-fixture-library-transcription")

        card.tap(); settle(4)
        ensureChrome()
        let savedPage = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        XCTAssertTrue(savedPage.waitForExistence(timeout: 8), "saved transcription opens as reader")
        XCTAssertTrue(containing(savedTitle).exists, "saved transcription title in reader")
        print("R232-AP17-P17 SAVED READER page=\(savedPage.label)")
        shot("ap17-fixture-open-saved-reader")
        let savedBack = app.buttons["返回"]
        XCTAssertTrue(savedBack.waitForExistence(timeout: 5), "saved reader back")
        savedBack.tap(); settle(2)

        // 普通启动：不带 WAV 环境，仍能在曲库搜索到并重新打开落盘的新乐谱。
        launch()
        typeSearch("转谱")
        let cardAfter = bookCard(savedTitle)
        XCTAssertTrue(cardAfter.waitForExistence(timeout: 10), "saved transcription survives plain relaunch")
        shot("ap17-fixture-relaunch-library-saved")
        cardAfter.tap(); settle(4)
        ensureChrome()
        XCTAssertTrue(containing(savedTitle).waitForExistence(timeout: 10), "saved transcription reopens after relaunch")
        shot("ap17-fixture-relaunch-open-saved")
        print("R232-AP17-P17 DONE")
    }
}
