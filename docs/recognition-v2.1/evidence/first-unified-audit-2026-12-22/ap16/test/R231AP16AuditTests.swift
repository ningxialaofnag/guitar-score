import XCTest

final class R231AP16AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"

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
    private func button(prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func dump(_ tag: String, _ limit: Int = 500) {
        let lines = app.debugDescription.split(separator: "\n").filter { $0.contains("label:") || $0.contains("identifier:") }
        print("TREE-\(tag)-BEGIN")
        for line in lines.prefix(limit) { print(line) }
        print("TREE-\(tag)-END")
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).allElementsBoundByIndex.prefix(30).map { $0.label }
    }
    private func launch() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        settle(2)
    }
    private func openBook() {
        let clear = app.buttons["清除搜索"]
        if clear.waitForExistence(timeout: 1.5) {
            clear.tap(); settle(1)
        }
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5), "library search field")
        field.tap(); settle(0.6)
        if !app.keyboards.firstMatch.waitForExistence(timeout: 2) {
            field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(0.8)
        }
        XCTAssertTrue(app.keyboards.firstMatch.exists, "search field has keyboard focus")
        app.typeText(stem); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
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
    private func springboardAlert() -> XCUIElement {
        return XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch
    }
    private func preview(_ tag: String) {
        print("R231-\(tag) alerts=\(app.alerts.count) sb=\(springboardAlert().exists)")
        for l in labels("麦克风").prefix(15) { print("R231-\(tag) miclabel=[\(l)]") }
        for l in labels("正在听").prefix(8) { print("R231-\(tag) runlabel=[\(l)]") }
        for l in labels("重试").prefix(8) { print("R231-\(tag) retrylabel=[\(l)]") }
        for l in labels("参考音高").prefix(8) { print("R231-\(tag) reflabel=[\(l)]") }
    }
    private func exactButton(_ label: String) -> XCUIElement {
        return app.buttons.matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func bigNumber(_ value: String) -> XCUIElement {
        return app.staticTexts.matching(NSPredicate(format: "label == %@", value)).firstMatch
    }
    private func metToolRow() -> XCUIElement {
        return app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "节拍器")).firstMatch
    }
    private func hasRunning() -> Bool {
        return app.buttons.matching(NSPredicate(format: "label == %@", "节拍器，正在响")).firstMatch.exists
    }
    private func currentBpm(timeout: TimeInterval = 3) -> Int? {
        let q = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "^[0-9]+$"))
        let deadline = Date().addingTimeInterval(timeout)
        repeat {
            let vals = q.allElementsBoundByIndex.filter { $0.exists && $0.frame.height >= 40 }
            if let e = vals.first {
                print("R231-BPM-VISIBLE label=\(e.label) frame=\(e.frame)")
                return Int(e.label)
            }
            usleep(120_000)
        } while Date() < deadline
        return nil
    }
    private func assertNoInternalText(_ tag: String) {
        XCTAssertFalse(containing("Traceback").exists, "\(tag): no Python traceback exposed")
        XCTAssertFalse(containing("INFERENCE_FAILED").exists, "\(tag): no detector internal code exposed")
        XCTAssertFalse(containing("Exception").exists, "\(tag): no internal exception class exposed")
    }

    func testAP16A_TunerDeniedThenRetryCloseReaderEntry() {
        continueAfterFailure = false
        launch()
        XCTAssertTrue(app.buttons["调音器"].waitForExistence(timeout: 6), "library tuner entry")
        app.buttons["调音器"].tap()
        let alert = springboardAlert()
        XCTAssertTrue(alert.waitForExistence(timeout: 6), "iOS microphone permission alert")
        shot("ap16-a01-mic-permission-alert")
        let alertText = alert.staticTexts.allElementsBoundByIndex.map { $0.label }.joined(separator: " | ")
        print("R231-AP16-A permission alert label=[\(alert.label)] text=[\(alertText)] buttons=\(alert.buttons.allElementsBoundByIndex.map { $0.label })")
        XCTAssertTrue(alertText.contains("麦克风"), "permission purpose names microphone")
        assertNoInternalText("A-alert")
        alert.buttons["不允许"].tap(); settle(2)
        shot("ap16-a02-denied-state")
        preview("AP16-A-DENIED")
        XCTAssertTrue(containing("麦克风权限被拒绝").waitForExistence(timeout: 6), "denial must explain the way out")
        XCTAssertTrue(containing("设置").exists)
        XCTAssertTrue(containing("吉他谱务").exists)
        XCTAssertTrue(containing("麦克风").exists)
        XCTAssertFalse(any("正在听").exists)
        let retry = any("重试")
        XCTAssertTrue(retry.waitForExistence(timeout: 3), "retry control")
        retry.tap(); settle(2)
        print("R231-AP16-A after retry alerts=\(app.alerts.count) sb=\(springboardAlert().exists)")
        preview("AP16-A-RETRY")
        shot("ap16-a03-after-retry")
        XCTAssertEqual(app.alerts.count, 0)
        XCTAssertFalse(springboardAlert().exists, "retry must not repeatedly prompt")
        XCTAssertTrue(containing("麦克风权限被拒绝").waitForExistence(timeout: 2) || containing("无法打开麦克风").waitForExistence(timeout: 5), "retry still explains unavailable mic")
        assertNoInternalText("A-retry")
        XCTAssertTrue(app.buttons["关闭"].waitForExistence(timeout: 3))
        app.buttons["关闭"].tap(); settle(1)
        XCTAssertTrue(app.buttons["调音器"].waitForExistence(timeout: 4), "back on library")
        app.buttons["调音器"].tap(); settle(2)
        preview("AP16-A-REOPEN-DENIED")
        shot("ap16-a04-reopen-denied")
        XCTAssertFalse(springboardAlert().exists, "reopen must not prompt again after denial")
        XCTAssertTrue(containing("麦克风权限被拒绝").waitForExistence(timeout: 2) || containing("无法打开麦克风").waitForExistence(timeout: 5))
        assertNoInternalText("A-reopen")
        app.buttons["关闭"].tap(); settle(1)
        openBook(); ensureChrome()
        any("工具").tap(); settle(1)
        let tuner = app.buttons.matching(NSPredicate(format: "label == %@", "调音器")).firstMatch
        XCTAssertTrue(tuner.waitForExistence(timeout: 4), "reader tools tuner row")
        tuner.tap(); settle(2)
        preview("AP16-A-READER-DENIED")
        shot("ap16-a05-reader-denied")
        XCTAssertFalse(springboardAlert().exists, "reader entry also stays denied without re-prompt")
        XCTAssertTrue(containing("麦克风权限被拒绝").waitForExistence(timeout: 2) || containing("无法打开麦克风").waitForExistence(timeout: 5))
        assertNoInternalText("A-reader")
        app.buttons["关闭"].tap(); settle(1)
        print("R231-AP16-A DONE")
    }

    func testAP16B_TunerAllowedHonestStateSixStringsLockAndReferencePersists() {
        continueAfterFailure = false
        launch()
        XCTAssertTrue(app.buttons["调音器"].waitForExistence(timeout: 6))
        app.buttons["调音器"].tap()
        let alert = springboardAlert()
        XCTAssertTrue(alert.waitForExistence(timeout: 6), "iOS microphone permission alert before allow")
        alert.buttons["允许"].tap(); settle(3)
        shot("ap16-b01-allowed-state")
        preview("AP16-B-ALLOWED")
        let listening = containing("正在听").waitForExistence(timeout: 8)
        print("R231-AP16-B allowed listening=\(listening)")
        XCTAssertTrue(listening || containing("麦克风不可用").exists, "must reach a real listening/error state")
        if !listening {
            XCTAssertTrue(containing("没有可用的麦克风输入").waitForExistence(timeout: 4), "allowed-but-no-input explains the real state")
            XCTAssertFalse(containing("正在听你弹").exists)
        }
        for label in ["第 1 弦 E4", "第 2 弦 B3", "第 3 弦 G3", "第 4 弦 D3", "第 5 弦 A2", "第 6 弦 E2"] {
            XCTAssertTrue(button(prefix: label).waitForExistence(timeout: 4), "tuner six-string cell \(label)")
        }
        print("R231-AP16-B six string labels=\(labels("弦"))")
        XCTAssertTrue(containing("440 Hz").waitForExistence(timeout: 4), "default A4 440")
        XCTAssertTrue(containing("参考音高 A4").exists)
        shot("ap16-b02-six-strings-440")

        let g3 = button(prefix: "第 3 弦 G3")
        XCTAssertTrue(g3.exists, "third string target")
        g3.tap(); settle(1)
        XCTAssertTrue(containing("已锁定 3 弦").waitForExistence(timeout: 4), "manual string lock feedback")
        shot("ap16-b03-locked-third-string")

        let plus = button(prefix: "参考音高提高 1 Hz")
        XCTAssertTrue(plus.waitForExistence(timeout: 3), "A4 +1 control")
        plus.tap(); settle(1)
        XCTAssertTrue(containing("441 Hz").waitForExistence(timeout: 4), "reference readback 441")
        shot("ap16-b04-reference-441-lock3")
        print("R231-AP16-B ref labels=\(labels("441")) / lock=\(labels("已锁定"))")
        XCTAssertTrue(app.buttons["关闭"].waitForExistence(timeout: 3))
        app.buttons["关闭"].tap(); settle(2)

        XCTAssertTrue(app.buttons["调音器"].waitForExistence(timeout: 4))
        app.terminate(); settle(1); launch()
        XCTAssertFalse(springboardAlert().exists, "already allowed permission does not prompt after relaunch")
        app.buttons["调音器"].tap(); settle(3)
        let relaunchLabels = labels("441")
        print("R231-AP16-B relaunched labels=\(relaunchLabels) / lock=\(labels("已锁定"))")
        XCTAssertTrue(containing("441 Hz").waitForExistence(timeout: 5), "A4 441 persisted across relaunch")
        XCTAssertTrue(containing("已锁定 3 弦").waitForExistence(timeout: 4), "locked string persisted across relaunch")
        shot("ap16-b05-relaunch-reference-441-lock3")
        let restore = button(prefix: "恢复参考音高 440 Hz")
        XCTAssertTrue(restore.waitForExistence(timeout: 3), "restore A4 440 control")
        restore.tap(); settle(1)
        XCTAssertTrue(containing("440 Hz").waitForExistence(timeout: 3), "restore 440")
        let auto = any("自动选弦")
        XCTAssertTrue(auto.waitForExistence(timeout: 3), "return to automatic string selection")
        auto.tap(); settle(1)
        XCTAssertTrue(containing("点左侧弦名可手动锁定").waitForExistence(timeout: 3), "auto selection restored")
        shot("ap16-b06-restored-440-auto")
        XCTAssertTrue(app.buttons["关闭"].exists)
        app.buttons["关闭"].tap(); settle(1)
        print("R231-AP16-B DONE")
    }

    func testAP16C_MetronomeControlsTapTempoAndRelaunchPersistence() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        any("工具").tap(); settle(1)
        let row = metToolRow()
        XCTAssertTrue(row.waitForExistence(timeout: 4), "reader tools metronome row")
        row.tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 5), "S03 baseline 96 BPM")
        XCTAssertTrue(exactButton("3").waitForExistence(timeout: 3), "beats selectors")
        XCTAssertTrue(exactButton("3").isSelected, "baseline beats 3 selected")
        XCTAssertTrue(containing("曲谱标注：3/4").exists, "S03 own score marking context")
        print("R231-AP16-C initial labels=\(labels("节拍")) / score=\(labels("曲谱标注"))")
        dump("ap16-c-initial", 260)
        shot("ap16-c01-initial-96-3")

        let plus = exactButton("+")
        let minus = exactButton("−")
        XCTAssertTrue(plus.waitForExistence(timeout: 3), "BPM +1 control")
        XCTAssertTrue(minus.waitForExistence(timeout: 3), "BPM -1 control")
        plus.tap(); settle(1)
        XCTAssertTrue(bigNumber("97").waitForExistence(timeout: 4), "+1 changes 96 to 97")
        shot("ap16-c02-bpm-plus-97")
        minus.tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "-1 changes 97 back to 96")

        let tapTempo = any("Tap 测速")
        XCTAssertTrue(tapTempo.waitForExistence(timeout: 3), "Tap tempo control")
        tapTempo.tap(); Thread.sleep(forTimeInterval: 0.35)
        tapTempo.tap(); Thread.sleep(forTimeInterval: 0.35)
        tapTempo.tap(); settle(1)
        let tapped = currentBpm(timeout: 4)
        print("R231-AP16-C tapped bpm=\(String(describing: tapped)) labels=\(labels("BPM"))")
        XCTAssertNotNil(tapped, "Tap tempo produces a visible BPM")
        XCTAssertTrue((20...300).contains(tapped!), "Tap tempo stays inside range")
        XCTAssertNotEqual(tapped, 96, "Tap tempo actually updates the stale-clock-bug-protected readout")
        shot("ap16-c03-tap-tempo-updated")

        exactButton("96").tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "back to 96 before custom settings")
        exactButton("84").tap(); settle(0.7)
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 4), "changed to 84")
        exactButton("3").tap(); settle(0.6)
        XCTAssertTrue(exactButton("3").isSelected, "beats 3 selected")
        exactButton("八分").tap(); settle(0.6)
        XCTAssertTrue(exactButton("八分").isSelected, "eighth subdivision selected")
        XCTAssertTrue(exactButton("首拍重音开").waitForExistence(timeout: 3))
        exactButton("首拍重音开").tap(); settle(0.6)
        XCTAssertTrue(exactButton("首拍重音关").waitForExistence(timeout: 3), "accent toggle switched off")
        shot("ap16-c04-custom-84-3-eighth-no-accent")

        let start = exactButton("开始")
        XCTAssertTrue(start.exists, "start control")
        start.tap(); settle(2)
        shot("ap16-c05-running-from-reader")
        XCTAssertTrue(hasRunning() || containing("正在响").waitForExistence(timeout: 4), "running marker visible after start")
        print("R231-AP16-C after start hasRunning=\(hasRunning()) labels=\(labels("正在响"))")
        let topRunning = app.buttons.matching(NSPredicate(format: "label == %@", "节拍器，正在响")).firstMatch
        if topRunning.waitForExistence(timeout: 3) {
            topRunning.tap()
        } else {
            metToolRow().tap()
        }
        settle(1)
        XCTAssertTrue(exactButton("停止").waitForExistence(timeout: 4), "reopened running panel offers stop")
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 4), "reopened shows 84 while running")
        XCTAssertTrue(any("运行中").waitForExistence(timeout: 3), "running status shown in panel")
        shot("ap16-c06-running-panel-84")
        plus.tap(); settle(1)
        XCTAssertTrue(bigNumber("85").waitForExistence(timeout: 4), "BPM can be changed while running")
        shot("ap16-c07-running-changed-to-85")
        XCTAssertTrue(exactButton("停止").waitForExistence(timeout: 3), "still running after live speed change")
        exactButton("停止").tap(); settle(1)
        XCTAssertTrue(exactButton("开始").waitForExistence(timeout: 4), "stop returns to start")
        shot("ap16-c08-stopped")
        exactButton("关闭").tap(); settle(2)

        app.terminate(); settle(1); launch()
        openBook(); ensureChrome(); any("工具").tap(); settle(1); metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("85").waitForExistence(timeout: 5), "live-changed 85 persisted for S03 across relaunch")
        XCTAssertTrue(exactButton("3").isSelected, "beats 3 persisted")
        XCTAssertTrue(exactButton("八分").isSelected, "eighth persisted")
        XCTAssertTrue(exactButton("首拍重音关").waitForExistence(timeout: 3), "accent off persisted")
        shot("ap16-c09-relaunch-85-3-eighth-noaccent")

        exactButton("96").tap(); settle(0.7)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "restore baseline 96")
        exactButton("3").tap(); settle(0.5)
        exactButton("四分").tap(); settle(0.5)
        XCTAssertTrue(exactButton("四分").isSelected, "quarter subdivision restored")
        XCTAssertTrue(exactButton("首拍重音关").waitForExistence(timeout: 3))
        exactButton("首拍重音关").tap(); settle(0.6)
        XCTAssertTrue(exactButton("首拍重音开").waitForExistence(timeout: 3), "accent restored on")
        shot("ap16-c10-restored-baseline")
        exactButton("关闭").tap(); settle(2)
        print("R231-AP16-C DONE")
    }

    func testAP16D_MetronomeLibraryStartReaderStopTunerStopsAndPerScoreMemory() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome(); any("工具").tap(); settle(1); metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 5), "S03 baseline 96 BPM before global start")
        XCTAssertTrue(exactButton("3").isSelected, "S03 baseline 3 beats")
        print("R231-AP16-D S03 own baseline labels=\(labels("节拍")) / \(labels("曲谱标注"))")
        XCTAssertTrue(containing("曲谱标注：3/4").exists)
        shot("ap16-d01-s03-own-96-3")
        exactButton("关闭").tap(); settle(1)
        ensureChrome(); app.buttons["返回"].tap(); settle(2)

        XCTAssertTrue(exactButton("节拍器").waitForExistence(timeout: 6), "library metronome entry")
        exactButton("节拍器").tap(); settle(1)
        XCTAssertTrue(exactButton("开始").waitForExistence(timeout: 5), "metronome panel open")
        print("R231-AP16-D library opening has scoreContext=\(containing("节拍器设置单独保存").exists) labels=\(labels("节拍"))")
        exactButton("72").tap(); settle(0.5)
        exactButton("4").tap(); settle(0.5)
        XCTAssertTrue(bigNumber("72").waitForExistence(timeout: 4), "BPM readback 72")
        XCTAssertTrue(exactButton("4").isSelected, "4 beats selected")
        shot("ap16-d02-library-72-4")
        exactButton("开始").tap(); settle(2)
        XCTAssertTrue(hasRunning(), "start closes panel and library icon says running")
        shot("ap16-d03-library-running")

        openBook(); ensureChrome()
        any("工具").tap(); settle(1)
        XCTAssertTrue(containing("正在响").waitForExistence(timeout: 4), "reader tools reflects library-started running metronome")
        shot("ap16-d04-reader-tools-running")
        let row = metToolRow(); XCTAssertTrue(row.waitForExistence(timeout: 3))
        row.tap(); settle(1)
        XCTAssertTrue(exactButton("停止").waitForExistence(timeout: 4), "running panel offers stop")
        XCTAssertTrue(bigNumber("72").waitForExistence(timeout: 4), "running panel retains 72")
        XCTAssertTrue(exactButton("4").isSelected, "running panel retains 4 beats")
        print("R231-AP16-D running inside reader labels=\(labels("节拍"))")
        shot("ap16-d05-reader-running-panel-72-4")
        exactButton("关闭").tap(); settle(1)
        ensureChrome(); XCTAssertTrue(app.buttons["返回"].exists, "reader top back")
        app.buttons["返回"].tap(); settle(2)
        XCTAssertTrue(hasRunning(), "library entry still highlighted after back while sounding")
        shot("ap16-d06-library-return-still-running")

        openBook(); ensureChrome(); any("工具").tap(); settle(1)
        XCTAssertTrue(containing("正在响").waitForExistence(timeout: 4))
        metToolRow().tap(); settle(1)
        exactButton("停止").tap(); settle(1)
        XCTAssertTrue(exactButton("开始").waitForExistence(timeout: 4), "stop returns to start")
        shot("ap16-d07-stopped-in-reader")
        exactButton("关闭").tap(); settle(1)
        ensureChrome(); any("工具").tap(); settle(1)
        XCTAssertFalse(containing("正在响").exists, "stopped: tool row running marker gone")
        shot("ap16-d08-reader-tools-after-stop")

        metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "S03 own 96 BPM baseline restored when stopped")
        XCTAssertTrue(exactButton("3").isSelected, "S03 own 3 beats baseline")
        shot("ap16-d09-s03-own-96-3-again")
        exactButton("开始").tap(); settle(2)
        XCTAssertTrue(containing("正在响").waitForExistence(timeout: 4) || hasRunning(), "S03 own 96/3 actually running")
        shot("ap16-d10-s03-own-running-before-tuner")
        ensureChrome()
        any("工具").tap(); settle(1)
        let tunerRow = app.buttons.matching(NSPredicate(format: "label == %@", "调音器")).firstMatch
        XCTAssertTrue(tunerRow.waitForExistence(timeout: 4), "reader tools tuner row while metronome running")
        tunerRow.tap()
        let micAlert = springboardAlert()
        if micAlert.waitForExistence(timeout: 2) { micAlert.buttons["允许"].tap(); settle(2) }
        XCTAssertTrue(containing("参考音高 A4").waitForExistence(timeout: 5), "tuner opened while metronome had been running")
        shot("ap16-d11-tuner-opened")
        XCTAssertTrue(app.buttons["关闭"].waitForExistence(timeout: 3)); app.buttons["关闭"].tap(); settle(1)
        XCTAssertFalse(hasRunning(), "opening tuner stopped the metronome")
        if !exactButton("调音器").exists { ensureChrome(); any("工具").tap(); settle(1) }
        XCTAssertFalse(containing("正在响").exists, "after tuning, reader tools no longer shows running")
        shot("ap16-d12-after-tuner-no-running")

        metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "S03 own setting still 96")
        XCTAssertTrue(containing("曲谱标注：3/4").exists, "S03 own marking context remains")
        print("R231-AP16-D after global own labels=\(labels("节拍")) / \(labels("曲谱标注"))")
        exactButton("84").tap(); settle(0.7)
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 4), "S03 changed to 84")
        shot("ap16-d13-s03-changed-84")
        exactButton("关闭").tap(); settle(2)

        app.terminate(); settle(1); launch()
        exactButton("节拍器").tap(); settle(1)
        XCTAssertTrue(exactButton("开始").waitForExistence(timeout: 5))
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 5), "library last-used 84 after relaunch")
        shot("ap16-d14-library-last-used-84")
        exactButton("120").tap(); settle(0.5); exactButton("2").tap(); settle(0.5)
        XCTAssertTrue(bigNumber("120").waitForExistence(timeout: 4), "global changed to 120")
        XCTAssertTrue(exactButton("2").isSelected, "global 2 beats")
        shot("ap16-d15-library-global-120-2")
        exactButton("关闭").tap(); settle(1)

        openBook(); ensureChrome(); any("工具").tap(); settle(1); metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 4), "S03 keeps its own 84 despite global 120")
        print("R231-AP16-D own84 while global120 labels=\(labels("节拍"))")
        XCTAssertTrue(exactButton("3").isSelected, "S03 own 3 beats retained")
        XCTAssertTrue(containing("曲谱标注：3/4").exists)
        shot("ap16-d16-s03-own-84-while-global-120")
        exactButton("关闭").tap(); settle(2)

        app.terminate(); settle(1); launch()
        exactButton("节拍器").tap(); settle(1)
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 5), "opening S03 own 84 updates most-recent to 84 per design")
        XCTAssertFalse(hasRunning(), "not running after relaunch")
        shot("ap16-d17-library-most-recent-84-persisted")
        exactButton("关闭").tap(); settle(1)
        openBook(); ensureChrome(); any("工具").tap(); settle(1); metToolRow().tap(); settle(1)
        XCTAssertTrue(bigNumber("84").waitForExistence(timeout: 4), "S03 own 84 persisted")
        XCTAssertTrue(exactButton("3").isSelected, "S03 own 3 persisted")
        shot("ap16-d18-s03-own-84-persisted")
        exactButton("96").tap(); settle(1)
        XCTAssertTrue(bigNumber("96").waitForExistence(timeout: 4), "S03 restored to baseline 96 BPM / 3 beats")
        XCTAssertTrue(exactButton("3").isSelected)
        shot("ap16-d19-s03-restored-96-3")
        exactButton("关闭").tap(); settle(2)
        print("R231-AP16-D DONE")
    }
}
