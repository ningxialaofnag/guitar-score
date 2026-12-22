import XCTest

/// R231 · 第一次统一审计 A-P15「播放、速度、循环、伴奏、自动翻页」。
/// M5 同一封存最终包、全新 AP15 专用模拟器；只经真实界面点击、拖动、翻页与杀进程重开。
/// 不改产品源码、不改验收期望、不把旧轮界面证据当成本轮证据。
final class R231AP15AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"

    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func button(prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }
    private func buttonContaining(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launch() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "launch foreground")
        settle(2)
    }
    private func openBook() {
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
        XCTAssertTrue(book.waitForExistence(timeout: 10), "generated 11-page book card")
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
    private func waitPage(_ expected: String, timeout: Double = 8) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if pageText() == expected { return true }
            usleep(150_000)
        }
        return false
    }
    private func waitPageChange(from start: String, since t0: Date, timeout: Double) -> (Double?, String) {
        let deadline = t0.addingTimeInterval(timeout)
        while Date() < deadline {
            let p = pageText()
            if p != start { return (Date().timeIntervalSince(t0), p) }
            usleep(150_000)
        }
        return (nil, pageText())
    }
    private func openTools() {
        ensureChrome()
        any("工具").tap(); settle(1)
        XCTAssertTrue(any("关闭").waitForExistence(timeout: 4), "tools sheet open")
    }
    private func closeTools() {
        any("关闭").tap(); settle(0.7)
        XCTAssertFalse(any("关闭").exists, "tools sheet closed")
    }
    private func jump(to page: Int) {
        ensureChrome()
        let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(nav.waitForExistence(timeout: 8), "navigator button")
        nav.tap(); settle(1)
        let target = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 \(page) 页")).firstMatch
        XCTAssertTrue(target.waitForExistence(timeout: 5), "page cell \(page)")
        target.tap(); settle(1.5)
        if !any("工具").exists { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1) }
        XCTAssertTrue(waitPage("第 \(page) / 11 页", timeout: 5), "landed page \(page); actual=\(pageText())")
    }
    private func autoTurnText() -> String {
        let t = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "自动翻页 · ")).firstMatch
        return t.exists ? t.label : ""
    }
    private func autoTurnSeconds() -> Int {
        let parts = autoTurnText().split(separator: " ")
        return parts.count >= 3 ? (Int(parts[2]) ?? -1) : -1
    }
    private func waitAutoTurn(timeout: Double = 5) -> String {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            let s = autoTurnText()
            if !s.isEmpty { return s }
            usleep(150_000)
        }
        return ""
    }
    private func recordBannerText() -> String {
        let t = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "正在记录翻页")).firstMatch
        return t.exists ? t.label : ""
    }
    private func setAutoTurn15() {
        openTools()
        let row = button(prefix: "自动翻页")
        XCTAssertTrue(row.waitForExistence(timeout: 5), "auto-turn row")
        row.tap(); settle(1)
        let fifteen = button(prefix: "15 秒")
        XCTAssertTrue(fifteen.waitForExistence(timeout: 5), "15s choice")
        fifteen.tap(); settle(1)
        XCTAssertTrue(button(prefix: "自动翻页").label.contains("15 秒"), "root shows 15 秒")
        closeTools()
    }
    private func enterAnnotation() {
        let annotate = any("批注")
        XCTAssertTrue(annotate.waitForExistence(timeout: 4), "annotation top-bar button")
        annotate.tap(); settle(0.8)
        XCTAssertTrue(app.buttons["完成"].firstMatch.waitForExistence(timeout: 4), "annotation mode active")
    }
    private func finishAnnotation() {
        let done = app.buttons["完成"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 4), "annotation done button")
        done.tap(); settle(0.8)
    }
}

extension R231AP15AuditTests {
    /// 工具根页默认值与三档速度；1.0×/0.5× 从第5页走到反复处的时间对比；暂停不回播；
    /// 杀进程重开速度回原速；播放中从页码面板跳到第7页仍继续播、不被旧光标拉回。
    func testAP15A_PlaybackSpeedPauseRelaunchJump() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")
        shot("ap15-a01-reader-baseline-page5")

        openTools()
        let speedRow0 = button(prefix: "播放速度")
        let loopRow0 = button(prefix: "循环")
        let audioRow0 = button(prefix: "伴奏音频")
        let autoRow0 = button(prefix: "自动翻页")
        XCTAssertTrue(speedRow0.waitForExistence(timeout: 5), "speed row")
        print("R231-AP15-A ROOT speed=[\(speedRow0.label)] loop=[\(loopRow0.label)] audio=[\(audioRow0.label)] auto=[\(autoRow0.label)]")
        XCTAssertTrue(speedRow0.label.contains("1.0×"), "default speed 1.0×")
        XCTAssertTrue(loopRow0.label.contains("循环, 关"), "default loop off")
        XCTAssertTrue(audioRow0.label.contains("未关联"), "clean seed audio unlinked")
        XCTAssertTrue(autoRow0.label.contains("自动翻页, 关"), "default auto-turn off")
        shot("ap15-a02-tools-root-defaults")

        speedRow0.tap(); settle(1)
        for name in ["1.0×　原速", "0.75×　稍慢", "0.5×　半速"] {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "speed option \(name)")
        }
        XCTAssertTrue(button(prefix: "1.0×　原速").label.contains("已选"), "1.0× selected")
        XCTAssertTrue(button(prefix: "0.75×　稍慢").label.contains("放慢到四分之三"), "0.75× plain detail")
        XCTAssertTrue(button(prefix: "0.5×　半速").label.contains("放慢到一半"), "0.5× plain detail")
        shot("ap15-a03-speed-choices")
        any("返回工具").tap(); settle(1)
        closeTools()

        let play = button(prefix: "播放")
        XCTAssertTrue(play.waitForExistence(timeout: 8), "bottom play button")
        let t0 = Date()
        play.tap()
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "1.0× starts, button becomes 暂停")
        XCTAssertTrue(containing("从第 5 页开始播放").waitForExistence(timeout: 3), "start notice names page 5")
        shot("ap15-a04-playing-from-page5-at-1x")
        let first = waitPageChange(from: "第 5 / 11 页", since: t0, timeout: 14)
        print("R231-AP15-A 1.0x from-page5-change seconds=\(String(describing: first.0)) page=[\(first.1)]")
        XCTAssertNotNil(first.0, "1.0× playback advances at repeat/Jump boundary")
        XCTAssertEqual(first.1, "第 3 / 11 页", "1.0× lands on page 3 repeated section")
        XCTAssertTrue(any("暂停").exists, "still playing after page follows clock")
        shot("ap15-a05-page3-after-1x")
        any("暂停").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放").waitForExistence(timeout: 4), "pause shows 播放 again")
        let pausedPage = pageText()
        settle(1.2)
        XCTAssertEqual(pageText(), pausedPage, "paused page does not move")
        shot("ap15-a06-paused-page-holds")

        jump(to: 5)
        openTools()
        button(prefix: "播放速度").tap(); settle(1)
        let half = button(prefix: "0.5×　半速")
        XCTAssertTrue(half.waitForExistence(timeout: 5), "half speed choice")
        half.tap(); settle(1)
        let speedRow1 = button(prefix: "播放速度")
        XCTAssertTrue(speedRow1.waitForExistence(timeout: 5), "back to tools root after speed")
        XCTAssertTrue(speedRow1.label.contains("0.5×"), "root shows 0.5×")
        shot("ap15-a07-tools-root-half-speed")
        closeTools()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "still page5 before half playback")

        let play2 = button(prefix: "播放")
        XCTAssertTrue(play2.waitForExistence(timeout: 5), "play after half selection")
        let t1 = Date()
        play2.tap()
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "half-speed playback starts")
        let second = waitPageChange(from: "第 5 / 11 页", since: t1, timeout: 26)
        print("R231-AP15-A 0.5x from-page5-change seconds=\(String(describing: second.0)) page=[\(second.1)]")
        XCTAssertNotNil(second.0, "0.5× also advances at repeat boundary")
        XCTAssertEqual(second.1, "第 3 / 11 页", "0.5× lands on page 3")
        XCTAssertGreaterThan(second.0 ?? 0, (first.0 ?? 0) * 1.5, "half speed takes about twice as long: \(String(describing: second.0)) vs \(String(describing: first.0))")
        shot("ap15-a08-page3-after-half-speed")
        any("暂停").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放").exists, "paused after half speed")

        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 3 / 11 页", "reader position persists across relaunch")
        openTools()
        let speedRow2 = button(prefix: "播放速度")
        XCTAssertTrue(speedRow2.waitForExistence(timeout: 5), "speed row after relaunch")
        XCTAssertTrue(speedRow2.label.contains("1.0×"), "temporary half speed reset on relaunch")
        XCTAssertTrue(button(prefix: "循环").label.contains("循环, 关"), "loop remains off on relaunch")
        shot("ap15-a09-relaunch-speed-reset")
        closeTools()

        let play3 = button(prefix: "播放")
        XCTAssertTrue(play3.waitForExistence(timeout: 5), "play from page3")
        play3.tap(); settle(0.5)
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "playing before manual jump")
        let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(nav.waitForExistence(timeout: 6), "navigator available while playing")
        nav.tap(); settle(1)
        let jump7 = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 7 页")).firstMatch
        XCTAssertTrue(jump7.waitForExistence(timeout: 5), "page 7 cell")
        jump7.tap(); settle(1.0)
        XCTAssertEqual(pageText(), "第 7 / 11 页", "manual jump while playing lands page7")
        XCTAssertTrue(any("暂停").exists, "still playing after manual jump")
        XCTAssertTrue(containing("从第 7 页开始播放").waitForExistence(timeout: 3), "jump notice names page7")
        shot("ap15-a10-jump-while-playing-page7")
        settle(1.5)
        XCTAssertEqual(pageText(), "第 7 / 11 页", "clock does not pull player back to previous page")
        any("暂停").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放").exists, "final pause")
        print("R231-AP15-A DONE")
    }
}

extension R231AP15AuditTests {
    /// 本页循环选中0.5×并真实绕圈，工具读到0.55×且始终留第5页；杀进程重开速度/循环回默认；
    /// 整曲循环从末页11真实绕回第1页并继续播放。
    func testAP15B_LoopsAndSessionReset() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")

        openTools()
        button(prefix: "播放速度").tap(); settle(1)
        let half = button(prefix: "0.5×　半速")
        XCTAssertTrue(half.waitForExistence(timeout: 5), "half speed")
        half.tap(); settle(1)
        button(prefix: "循环").tap(); settle(1)
        XCTAssertTrue(button(prefix: "关,").label.contains("已选"), "loop off selected initially")
        XCTAssertTrue(button(prefix: "整曲").label.contains("整首播完，从头再播"), "whole loop detail")
        let pageOption = button(prefix: "本页")
        XCTAssertTrue(pageOption.waitForExistence(timeout: 5), "page loop option")
        XCTAssertTrue(pageOption.label.contains("只重复当前这一页"), "page loop detail")
        shot("ap15-b01-loop-choices")
        pageOption.tap(); settle(1)
        XCTAssertTrue(button(prefix: "循环").label.contains("本页"), "root shows 本页")
        XCTAssertTrue(button(prefix: "播放速度").label.contains("0.5×"), "0.5× survives selecting loop")
        XCTAssertTrue(containing("循环时每绕一遍提速 0.05×，最高到原速。").exists, "loop speed-up hint")
        shot("ap15-b02-root-page-loop-half-speed")
        closeTools()

        let play = button(prefix: "播放")
        XCTAssertTrue(play.waitForExistence(timeout: 5), "play with page loop")
        play.tap(); settle(0.4)
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "page-loop playback starts")
        let started = Date()
        var seen = Set<String>()
        while Date().timeIntervalSince(started) < 11.2 {
            seen.insert(pageText())
            usleep(180_000)
        }
        print("R231-AP15-B page-loop 11.2s seen=\(seen) page=[\(pageText())] playing=\(any("暂停").exists)")
        XCTAssertEqual(seen, Set(["第 5 / 11 页"]), "page loop remains on page5 past one normal 0.5× span")
        XCTAssertTrue(any("暂停").exists, "still playing after page-loop wrap")
        shot("ap15-b03-page5-looping-after-wrap")

        any("工具").tap(); settle(0.8)
        let rootSpeed = button(prefix: "播放速度")
        let rootLoop = button(prefix: "循环")
        XCTAssertTrue(rootSpeed.waitForExistence(timeout: 5), "tools root while loop playing")
        print("R231-AP15-B after first page wrap speed=[\(rootSpeed.label)] loop=[\(rootLoop.label)] page=[\(pageText())]")
        XCTAssertTrue(rootSpeed.label.contains("0.55×"), "page-loop first wrap raises current speed 0.50→0.55×, got [\(rootSpeed.label)]")
        XCTAssertTrue(rootLoop.label.contains("本页"), "loop still 本页")
        shot("ap15-b04-page-loop-speed-raised-to-0-55")
        closeTools()
        any("暂停").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放").exists, "paused after page loop")

        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "page loop never advanced reader page")
        openTools()
        let speedAfter = button(prefix: "播放速度")
        XCTAssertTrue(speedAfter.waitForExistence(timeout: 5), "tools root after relaunch")
        XCTAssertTrue(speedAfter.label.contains("1.0×"), "looped temporary rate resets to 1.0× on relaunch")
        XCTAssertTrue(button(prefix: "循环").label.contains("循环, 关"), "page loop is session-only; off after relaunch")
        shot("ap15-b05-relaunch-loop-speed-reset")
        button(prefix: "循环").tap(); settle(1)
        let whole = button(prefix: "整曲")
        XCTAssertTrue(whole.waitForExistence(timeout: 5), "whole loop choice")
        whole.tap(); settle(1)
        XCTAssertTrue(button(prefix: "循环").label.contains("整曲"), "root shows 整曲")
        closeTools()

        jump(to: 11)
        XCTAssertEqual(pageText(), "第 11 / 11 页", "starts whole loop at last page")
        let playWhole = button(prefix: "播放")
        XCTAssertTrue(playWhole.waitForExistence(timeout: 5), "play at last page")
        let t0 = Date()
        playWhole.tap(); settle(0.4)
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "whole loop playback starts")
        let wrapped = waitPageChange(from: "第 11 / 11 页", since: t0, timeout: 30)
        print("R231-AP15-B whole-loop wrap seconds=\(String(describing: wrapped.0)) page=[\(wrapped.1)] playing=\(any("暂停").exists)")
        XCTAssertNotNil(wrapped.0, "whole loop wraps from last page to page1")
        XCTAssertEqual(wrapped.1, "第 1 / 11 页", "whole loop lands on first page")
        XCTAssertTrue(any("暂停").exists, "still playing after whole-loop wrap")
        shot("ap15-b06-whole-loop-wrapped-page1-playing")
        settle(2)
        XCTAssertEqual(pageText(), "第 1 / 11 页", "after wrap clock stays on page1")
        XCTAssertTrue(any("暂停").exists, "still playing on page1 after loop wrap")
        shot("ap15-b07-page1-still-playing-2s")
        any("暂停").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放").exists, "pause after whole loop")
        print("R231-AP15-B DONE")
    }
}

extension R231AP15AuditTests {
    /// 自动翻页六档、15秒选择；工具暂停与关闭重计；切后台16.5秒不翻并重计；
    /// 杀进程重开回到关；第10页15秒翻第11页、末页再15秒自动停并说明原因。
    func testAP15C_AutoTurnChoicesPauseBackgroundAndStopAtLast() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")
        XCTAssertEqual(autoTurnText(), "", "auto-turn off at baseline")

        openTools()
        let autoRow = button(prefix: "自动翻页")
        XCTAssertTrue(autoRow.waitForExistence(timeout: 5), "auto-turn row")
        XCTAssertTrue(autoRow.label.contains("自动翻页, 关"), "auto-turn starts off")
        autoRow.tap(); settle(1)
        for name in ["关,", "15 秒", "30 秒", "45 秒", "60 秒", "90 秒"] {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "auto-turn choice \(name)")
        }
        XCTAssertTrue(button(prefix: "关,").label.contains("已选"), "关 selected initially")
        XCTAssertTrue(button(prefix: "15 秒").label.contains("每 15 秒翻一页"), "15s plain detail")
        shot("ap15-c01-auto-turn-choices")
        button(prefix: "15 秒").tap(); settle(1)
        XCTAssertTrue(button(prefix: "自动翻页").label.contains("15 秒"), "root shows 15 秒")
        XCTAssertTrue(containing("已暂停：本页还剩 15 秒").exists, "tools explains countdown waits until closed")
        shot("ap15-c02-root-auto-turn-15-paused")
        closeTools()
        let c0 = waitAutoTurn(timeout: 5)
        let n0 = autoTurnSeconds()
        print("R231-AP15-C after close countdown=[\(c0)] page=[\(pageText())]")
        XCTAssertTrue((12...15).contains(n0), "countdown starts full 15s, got [\(c0)]")
        shot("ap15-c03-countdown-running")
        settle(2.2)
        let c1 = autoTurnText()
        print("R231-AP15-C 2.2s later countdown=[\(c1)]")
        XCTAssertLessThan(autoTurnSeconds(), n0, "countdown decreases while pure reading")

        openTools()
        XCTAssertEqual(autoTurnText(), "", "tools hides running countdown")
        let hint = containing("已暂停：本页还剩")
        XCTAssertTrue(hint.exists, "tools reports paused remaining seconds")
        print("R231-AP15-C tools paused hint=[\(hint.label)] page=[\(pageText())]")
        shot("ap15-c04-tools-paused-remaining")
        settle(15.2)
        XCTAssertEqual(pageText(), "第 5 / 11 页", "tools open blocks auto-turn past due time")
        closeTools()
        let c2 = waitAutoTurn(timeout: 5)
        XCTAssertEqual(pageText(), "第 5 / 11 页", "closing tools still page5")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "closing tools restarts from 15s, got [\(c2)]")
        shot("ap15-c05-countdown-restarts-after-tools")

        XCUIDevice.shared.press(.home)
        settle(16.5)
        app.activate()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 15), "app back foreground")
        settle(0.8)
        let c3 = waitAutoTurn(timeout: 5)
        print("R231-AP15-C after background page=[\(pageText())] countdown=[\(c3)]")
        XCTAssertEqual(pageText(), "第 5 / 11 页", "16.5s background does not fire auto-turn")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "return resets countdown to full interval, got [\(c3)]")
        shot("ap15-c06-after-background-countdown-restarts")

        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "relaunch preserves page5")
        openTools()
        let autoAfter = button(prefix: "自动翻页")
        XCTAssertTrue(autoAfter.waitForExistence(timeout: 5), "auto-turn row after relaunch")
        print("R231-AP15-C after relaunch auto row=[\(autoAfter.label)]")
        XCTAssertTrue(autoAfter.label.contains("自动翻页, 关"), "auto-turn is session-only; relaunch is off")
        shot("ap15-c07-relaunch-auto-turn-off")
        closeTools()

        jump(to: 10)
        setAutoTurn15()
        let c4 = waitAutoTurn(timeout: 5)
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "auto-turn restarts at page10, got [\(c4)]")
        let t0 = Date()
        let turned = waitPageChange(from: "第 10 / 11 页", since: t0, timeout: 22)
        print("R231-AP15-C page10->11 seconds=\(String(describing: turned.0)) page=[\(turned.1)]")
        XCTAssertNotNil(turned.0, "15s auto-turn moves page10 to page11")
        XCTAssertEqual(turned.1, "第 11 / 11 页", "auto-turn lands last page")
        let immediateAfterTurn = autoTurnText()
        print("R231-AP15-C countdown immediately as page11 appears=[\(immediateAfterTurn)]")
        var c5 = immediateAfterTurn
        let recountDeadline = Date().addingTimeInterval(5)
        while Date() < recountDeadline {
            let n = autoTurnSeconds()
            if (12...15).contains(n) { usleep(150_000); c5 = autoTurnText(); break }
            usleep(100_000)
        }
        print("R231-AP15-C countdown after page11 settles=[\(c5)]")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "last page restarts countdown after next frame, got [\(immediateAfterTurn)] -> [\(c5)]")
        shot("ap15-c08-last-page-countdown")

        let stopDeadline = Date().addingTimeInterval(22)
        var stopped = false
        while Date() < stopDeadline {
            if autoTurnText().isEmpty { stopped = true; break }
            usleep(200_000)
        }
        XCTAssertTrue(stopped, "last-page countdown ends and auto-turn stops")
        settle(0.4)
        XCTAssertEqual(pageText(), "第 11 / 11 页", "last page stays put; does not open next score")
        XCTAssertTrue(containing("已是最后一页，自动翻页已停止").waitForExistence(timeout: 3), "stop reason visible")
        shot("ap15-c09-last-page-stopped-notice")
        openTools()
        let autoOff = button(prefix: "自动翻页")
        XCTAssertTrue(autoOff.waitForExistence(timeout: 5), "auto-turn root after stop")
        XCTAssertTrue(autoOff.label.contains("自动翻页, 关"), "last-page stop resets auto-turn to 关")
        shot("ap15-c10-after-stop-auto-turn-off")
        closeTools()
        print("R231-AP15-C DONE")
    }
}

extension R231AP15AuditTests {
    /// 自动翻页在批注中暂停，完成后重新完整计时；合成试听中点批注立即安全停播，
    /// 退出批注后按钮是「播放」而不是仍在播的「暂停」。
    func testAP15D_AutoTurnPausesInAnnotationAndSynthStopsSafely() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")
        setAutoTurn15()
        let c0 = waitAutoTurn(timeout: 5)
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "countdown active before annotation, got [\(c0)]")

        enterAnnotation()
        XCTAssertEqual(autoTurnText(), "", "annotation hides auto-turn countdown")
        shot("ap15-d01-annotation-pauses-auto-turn")
        settle(15.2)
        XCTAssertEqual(pageText(), "第 5 / 11 页", "15.2s in annotation crosses deadline without turning")
        finishAnnotation()
        let c1 = waitAutoTurn(timeout: 5)
        print("R231-AP15-D after annotation countdown=[\(c1)] page=[\(pageText())]")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "leaving annotation restarts full interval, got [\(c1)]")
        shot("ap15-d02-auto-turn-resumes-after-annotation")

        let play = button(prefix: "播放")
        XCTAssertTrue(play.waitForExistence(timeout: 4), "synthesized play button")
        play.tap(); settle(0.5)
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 4), "synthesized playback started")
        XCTAssertEqual(autoTurnText(), "", "playing pauses auto-turn countdown")
        shot("ap15-d03-synth-playing-auto-turn-hidden")
        enterAnnotation()
        settle(1.2)
        finishAnnotation()
        XCTAssertFalse(any("暂停").exists, "annotation stopped synthesized playback; not paused-but-running")
        XCTAssertTrue(button(prefix: "播放").waitForExistence(timeout: 4), "after annotation bottom control is 播放")
        XCTAssertEqual(pageText(), "第 5 / 11 页", "stopped playback did not advance page during annotation")
        shot("ap15-d04-after-annotation-synth-stopped")
        print("R231-AP15-D DONE")
    }
}

extension R231AP15AuditTests {
    /// 系统文件选择器新启在「最近项目」时先点「我的iPad」，再进 App 的「吉他谱务」文件夹。
    /// 如果选择器记住上次位置已能看见夹具，则直接返回。
    private func locateFixtureInOpenPicker() -> XCUIElement {
        let cell = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "R146_伴奏验收_28秒")).firstMatch
        if cell.waitForExistence(timeout: 3) { return cell }
        let my = app.cells.matching(NSPredicate(format: "label == %@", "我的iPad")).firstMatch
        if my.waitForExistence(timeout: 3) {
            my.tap(); settle(2)
            if cell.waitForExistence(timeout: 2) { return cell }
        }
        let folder = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "吉他谱务")).firstMatch
        if folder.waitForExistence(timeout: 4) { folder.tap(); settle(2) }
        return cell
    }
}

extension R231AP15AuditTests {
    /// 伴奏：未关联→文件选择取消/选中/更换取消→重开关联仍在；录制4个翻页点；
    /// 重开第4页自动对齐到该页翻页时刻并播放跟到第5页；批注停播；面板真实拖动进度条、
    /// 播到自然结束、清除翻页点后从头播不再被旧点翻走、移除后重开未关联。
    func testAP15E_AccompanimentPickRecordFollowSeekClearRemove() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")
        openTools()
        let audioRow0 = button(prefix: "伴奏音频")
        XCTAssertTrue(audioRow0.waitForExistence(timeout: 5), "audio row")
        XCTAssertTrue(audioRow0.label.contains("未关联"), "clean AP15 seed starts unlinked")
        shot("ap15-e01-tools-audio-unlinked")
        audioRow0.tap(); settle(1)
        XCTAssertTrue(containing("还没有伴奏音频").waitForExistence(timeout: 5), "empty audio panel")
        shot("ap15-e02-audio-empty-panel")

        let choose = buttonContaining("选择音频文件")
        XCTAssertTrue(choose.waitForExistence(timeout: 4), "choose audio file")
        choose.tap(); settle(3)
        let fileCell = locateFixtureInOpenPicker()
        XCTAssertTrue(fileCell.waitForExistence(timeout: 8), "WAV fixture visible in system file picker after browsing My iPad / 吉他谱务")
        shot("ap15-e03-file-picker-before-cancel")
        let cancel = app.buttons.matching(NSPredicate(format: "label == %@", "取消")).firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 4), "file picker cancel")
        cancel.tap(); settle(1)
        XCTAssertTrue(containing("还没有伴奏音频").waitForExistence(timeout: 4), "cancel leaves audio unlinked")
        XCTAssertFalse(any("R146_伴奏验收_28秒.wav").exists, "cancel does not pick track")
        shot("ap15-e04-after-picker-cancel-still-empty")

        XCTAssertTrue(buttonContaining("选择音频文件").waitForExistence(timeout: 4), "choose again")
        buttonContaining("选择音频文件").tap(); settle(3)
        XCTAssertTrue(locateFixtureInOpenPicker().waitForExistence(timeout: 8), "WAV fixture visible again")
        fileCell.tap(); settle(3)
        XCTAssertTrue(containing("R146_伴奏验收_28秒.wav").waitForExistence(timeout: 5), "picked filename shown")
        XCTAssertTrue(containing("0:00 / 0:28").waitForExistence(timeout: 5), "picked WAV loads 28 seconds")
        XCTAssertTrue(button(prefix: "播放伴奏").exists && button(prefix: "移除音频").exists, "track controls appear")
        shot("ap15-e05-picked-audio-loaded")

        let replace = buttonContaining("更换音频")
        XCTAssertTrue(replace.exists, "replace audio control")
        replace.tap(); settle(3)
        XCTAssertTrue(locateFixtureInOpenPicker().waitForExistence(timeout: 8), "picker for replacement")
        let cancel2 = app.buttons.matching(NSPredicate(format: "label == %@", "取消")).firstMatch
        XCTAssertTrue(cancel2.waitForExistence(timeout: 4), "cancel replacement picker")
        cancel2.tap(); settle(1)
        XCTAssertTrue(containing("R146_伴奏验收_28秒.wav").waitForExistence(timeout: 4), "cancel replacement keeps current track")
        XCTAssertTrue(containing("0:00 / 0:28").waitForExistence(timeout: 4), "cancel replacement keeps duration")
        shot("ap15-e06-after-cancel-replace-keeps-track")

        any("完成").tap(); settle(0.8)
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "reader page after audio pick relaunch")
        openTools()
        let audioRow1 = button(prefix: "伴奏音频")
        XCTAssertTrue(audioRow1.waitForExistence(timeout: 5), "audio row after relaunch")
        print("R231-AP15-E after relaunch audio row=[\(audioRow1.label)]")
        XCTAssertTrue(audioRow1.label.contains("R146_伴奏验收_28秒.wav"), "audio association persisted across relaunch")
        shot("ap15-e07-relaunch-tools-track-persisted")
        audioRow1.tap(); settle(2)
        XCTAssertTrue(containing("0:00 / 0:28").waitForExistence(timeout: 5), "relaunched audio loaded at 0:00 (no cues yet)")
        shot("ap15-e08-relaunch-audio-loaded")

        let record = button(prefix: "记录翻页")
        XCTAssertTrue(record.waitForExistence(timeout: 5), "record turn points")
        record.tap(); settle(0.9)
        XCTAssertTrue(any("完成记录").waitForExistence(timeout: 4), "recording banner")
        print("R231-AP15-E record start banner=[\(recordBannerText())]")
        XCTAssertTrue(recordBannerText().contains("第 1 / 11 页"), "recording starts page1")
        shot("ap15-e09-recording-page1")
        for i in 1...4 {
            settle(1.1)
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.72)).tap()
            settle(0.9)
            let banner = recordBannerText()
            print("R231-AP15-E record tap\(i) banner=[\(banner)]")
            XCTAssertTrue(banner.contains("第 \(i + 1) / 11 页"), "record tap \(i) advances to page \(i + 1)")
        }
        shot("ap15-e10-recording-page5-before-finish")
        any("完成记录").tap(); settle(1.5)
        XCTAssertTrue(containing("已保存 4 个翻页点。").waitForExistence(timeout: 5), "four turn points saved")
        XCTAssertTrue(containing("已记录 4 个翻页点").waitForExistence(timeout: 4), "panel says four points")
        let labelsAfterRecord = app.staticTexts.allElementsBoundByIndex.map { $0.label }
        print("R231-AP15-E panel texts after record: \(labelsAfterRecord.prefix(45))")
        var clocks: [Int: String] = [:]
        for p in 2...5 {
            let label = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "第 \(p) 页  ")).firstMatch
            XCTAssertTrue(label.exists, "recorded turn point row for page \(p)")
            let token = label.label.split(separator: " ").last.map(String.init) ?? label.label
            clocks[p] = token
        }
        print("R231-AP15-E recorded clocks=\(clocks)")
        XCTAssertNotNil(clocks[4], "page4 cue time parsed")
        XCTAssertNotEqual(clocks[4], "0:00", "page4 cue is after start")
        shot("ap15-e11-four-turn-points-recorded")
        XCTAssertTrue(button(prefix: "清除翻页点").exists, "clear points button after recording")

        any("完成").tap(); settle(0.8)
        ensureChrome()
        let navAfterRecord = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(navAfterRecord.waitForExistence(timeout: 6), "navigator after recording")
        navAfterRecord.tap(); settle(1)
        let page4Cell = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 4 页")).firstMatch
        XCTAssertTrue(page4Cell.waitForExistence(timeout: 5), "page4 cell")
        page4Cell.tap()
        let followNotice = containing("伴奏跟页：第 4 页")
        XCTAssertTrue(followNotice.waitForExistence(timeout: 3), "manual jump while paused seeks audio and sets reader notice for page4")
        shot("ap15-e12-jump-page4-audio-seek-notice")
        XCTAssertTrue(waitPage("第 4 / 11 页", timeout: 5), "manual jump lands page4 with cues")
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 4 / 11 页", "reader restores recorded page4")
        openTools()
        let audioRow2 = button(prefix: "伴奏音频")
        XCTAssertTrue(audioRow2.waitForExistence(timeout: 5), "audio row at restored page4")
        audioRow2.tap(); settle(2)
        let expectedStatus = (clocks[4] ?? "0:04") + " / 0:28"
        XCTAssertTrue(containing(expectedStatus).waitForExistence(timeout: 5), "relaunch aligns audio to page4 cue \(expectedStatus), not 0:00")
        let statusLabel = containing(expectedStatus).label
        print("R231-AP15-E relaunch page4 status=[\(statusLabel)] expected=\(expectedStatus)")
        shot("ap15-e13-relaunch-page4-audio-aligned-to-cue")

        let audioPlay = button(prefix: "播放伴奏")
        XCTAssertTrue(audioPlay.waitForExistence(timeout: 4), "play accompaniment from page4 cue")
        let tPlay = Date()
        audioPlay.tap(); settle(0.3)
        XCTAssertTrue(any("暂停伴奏").waitForExistence(timeout: 3), "accompaniment playing in mini bar")
        XCTAssertTrue(waitPage("第 5 / 11 页", timeout: 8), "accompaniment auto-follows page4 cue -> page5")
        let followSeconds = Date().timeIntervalSince(tPlay)
        print("R231-AP15-E page4->page5 auto-follow seconds=\(followSeconds) page=[\(pageText())]")
        XCTAssertTrue(any("暂停伴奏").exists, "accompaniment still playing after auto-follow")
        shot("ap15-e14-audio-auto-follows-page5")

        enterAnnotation()
        XCTAssertFalse(any("暂停伴奏").exists, "opening annotation stops accompaniment")
        shot("ap15-e15-annotation-stops-accompaniment")
        settle(1.2)
        finishAnnotation()
        XCTAssertFalse(any("暂停伴奏").exists, "accompaniment does not auto-resume after annotation")
        XCTAssertTrue(button(prefix: "播放伴奏").waitForExistence(timeout: 4), "mini bar shows 播放伴奏 after annotation")
        shot("ap15-e16-after-annotation-audio-stays-stopped")

        let options = button(prefix: "伴奏选项")
        XCTAssertTrue(options.waitForExistence(timeout: 4), "audio options in mini bar")
        options.tap(); settle(1.2)
        let bar = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "伴奏进度条")).firstMatch
        XCTAssertTrue(bar.waitForExistence(timeout: 5), "audio progress bar")
        let beforeDrag = bar.label
        print("R231-AP15-E seek bar before drag=[\(beforeDrag)] frame=[\(bar.frame)]")
        shot("ap15-e17-panel-before-drag")
        let from = bar.coordinate(withNormalizedOffset: CGVector(dx: 0.30, dy: 0.5))
        let to = bar.coordinate(withNormalizedOffset: CGVector(dx: 0.12, dy: 0.5))
        from.press(forDuration: 0.2, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.3)
        settle(1.2)
        let draggedBar = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "伴奏进度条")).firstMatch.label
        let seekMessage = containing("已跳到")
        print("R231-AP15-E after drag bar=[\(draggedBar)] message=[\(seekMessage.exists ? seekMessage.label : "(none)")]")
        XCTAssertNotEqual(draggedBar, beforeDrag, "real drag changes audio position")
        XCTAssertTrue(draggedBar.contains("0:03 / 0:28"), "drag to 12% lands at 0:03; got [\(draggedBar)]")
        XCTAssertTrue(seekMessage.waitForExistence(timeout: 4), "drag release seeks and names resulting page")
        XCTAssertTrue(button(prefix: "播放伴奏").exists, "drag seek does not start playback")
        XCTAssertFalse(any("暂停伴奏").exists, "still paused after drag seek")
        shot("ap15-e18-after-drag-seek-paused")

        bar.coordinate(withNormalizedOffset: CGVector(dx: 0.80, dy: 0.5)).tap(); settle(1)
        let endBar = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "伴奏进度条")).firstMatch
        XCTAssertTrue(endBar.label.contains("0:22 / 0:28"), "tap 80% seeks to 0:22; got [\(endBar.label)]")
        shot("ap15-e19-seeked-0-22")
        let endPlay = button(prefix: "播放伴奏")
        XCTAssertTrue(endPlay.waitForExistence(timeout: 3), "play near end")
        let tEnd = Date()
        endPlay.tap()
        XCTAssertTrue(any("暂停伴奏").waitForExistence(timeout: 2), "near-end audio starts playing")
        while any("暂停伴奏").exists && Date().timeIntervalSince(tEnd) < 9 { usleep(100_000) }
        let naturalSeconds = Date().timeIntervalSince(tEnd)
        print("R231-AP15-E natural-end seconds=\(naturalSeconds) page=[\(pageText())] pauseShown=\(any("暂停伴奏").exists)")
        XCTAssertFalse(any("暂停伴奏").exists, "audio stops naturally at 0:28")
        XCTAssertLessThan(naturalSeconds, 8.5, "0:22 to end stops within remaining 6s plus query slack")
        XCTAssertTrue(any("伴奏选项").exists, "mini bar remains after natural end")
        XCTAssertTrue(button(prefix: "播放伴奏").exists, "mini bar button is 播放伴奏 after end")
        shot("ap15-e20-audio-natural-end-mini")

        options.tap(); settle(1.2)
        XCTAssertTrue(containing("0:28 / 0:28").waitForExistence(timeout: 5), "panel shows audio at its natural end")
        shot("ap15-e21-panel-at-audio-end")
        let clear = button(prefix: "清除翻页点")
        XCTAssertTrue(clear.waitForExistence(timeout: 4), "clear turn points")
        clear.tap(); settle(1)
        XCTAssertTrue(containing("已清除翻页点").waitForExistence(timeout: 4), "clear points feedback")
        XCTAssertFalse(containing("已记录 4 个翻页点").exists, "recorded points gone")
        XCTAssertTrue(button(prefix: "记录翻页").exists, "record button returns after clear")
        XCTAssertTrue(containing("还没有翻页点").exists, "panel explains no turn points")
        shot("ap15-e22-cleared-turn-points")

        let restart = button(prefix: "从头播放")
        XCTAssertTrue(restart.waitForExistence(timeout: 4), "restart audio from beginning")
        restart.tap(); settle(1)
        XCTAssertTrue(waitPage("第 1 / 11 页", timeout: 5), "从头播放 resets reader to page1")
        XCTAssertTrue(any("暂停伴奏").exists, "audio restarted playing")
        shot("ap15-e23-restart-page1-after-clear")
        var maxCueSeconds = 4.0
        for p in 2...5 {
            if let c = clocks[p] {
                let parts = c.split(separator: ":").compactMap { Int($0) }
                if parts.count == 2 { maxCueSeconds = max(maxCueSeconds, Double(parts[0] * 60 + parts[1])) }
            }
        }
        let observeSeconds = maxCueSeconds + 2.5
        let tRestart = Date()
        var seen = Set<String>()
        while Date().timeIntervalSince(tRestart) < observeSeconds {
            seen.insert(pageText())
            usleep(180_000)
        }
        print("R231-AP15-E after clear restart observe=\(observeSeconds)s seen=\(seen) page=[\(pageText())] playing=\(any("暂停伴奏").exists)")
        XCTAssertEqual(seen, Set(["第 1 / 11 页"]), "old cues no longer turn pages after clear")
        XCTAssertTrue(any("暂停伴奏").exists, "still playing after previous cue times")
        shot("ap15-e24-old-cue-no-turn-after-clear")
        any("暂停伴奏").tap(); settle(0.8)
        XCTAssertTrue(button(prefix: "播放伴奏").exists, "paused after cleared-cue observation")

        button(prefix: "伴奏选项").tap(); settle(1)
        let remove = button(prefix: "移除音频")
        XCTAssertTrue(remove.waitForExistence(timeout: 4), "remove audio")
        remove.tap(); settle(1)
        XCTAssertTrue(containing("已移除伴奏音频").waitForExistence(timeout: 4), "remove audio feedback")
        XCTAssertTrue(containing("还没有伴奏音频").exists, "panel empty after removal")
        XCTAssertTrue(buttonContaining("选择音频文件").exists, "can choose another audio after removal")
        shot("ap15-e25-removed-audio-empty")
        any("完成").tap(); settle(0.8)

        launch(); openBook(); ensureChrome()
        openTools()
        let audioAfter = button(prefix: "伴奏音频")
        XCTAssertTrue(audioAfter.waitForExistence(timeout: 5), "audio row after removal relaunch")
        print("R231-AP15-E after removal relaunch audio row=[\(audioAfter.label)]")
        XCTAssertTrue(audioAfter.label.contains("未关联"), "removal persists; audio unlinked after relaunch")
        shot("ap15-e26-relaunch-audio-unlinked")
        closeTools()
        print("R231-AP15-E DONE")
    }
}


extension R231AP15AuditTests {
    /// A-P15 最后一条真实边界：补充种子为含 51 本真实原谱的旧基线副本
    /// （/private/tmp/r202-start），其中《梦中的森林》35页第19页无播放事件。
    /// 从可播第17页起播，再在播放中手动跳第19页：必须立即停播并白话说明。
    func testAP15F_NoEventPageManualJumpPausesAndExplains() {
        continueAfterFailure = false
        launch()
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 10), "library search")
        placeholder.tap(); settle(0.5)
        app.typeText("梦中的森林"); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        let book = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", "梦中的森林", ".*[0-9]+ 页.*")).firstMatch
        XCTAssertTrue(book.waitForExistence(timeout: 10), "real 35-page forest book card")
        shot("ap15-f01-search-real-forest-book")
        book.tap()
        let loadDeadline = Date().addingTimeInterval(120)
        while Date() < loadDeadline && !pageText().hasSuffix("/ 35 页") {
            if !any("工具").exists { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
            settle(0.8)
        }
        print("R231-AP15-F loaded page=[\(pageText())]")
        XCTAssertTrue(pageText().hasSuffix("/ 35 页"), "35-page real book loaded, got [\(pageText())]")
        ensureChrome()

        func go(to page: Int) {
            ensureChrome()
            let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
            XCTAssertTrue(nav.waitForExistence(timeout: 8), "navigator button")
            nav.tap(); settle(1)
            let target = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 \(page) 页")).firstMatch
            var up = 0
            while up < 18 && !(target.exists && target.isHittable) { app.swipeUp(); settle(0.5); up += 1 }
            if up > 0 { shot("ap15-f-nav-scrolled-\(page)") }
            XCTAssertTrue(target.exists && target.isHittable, "page \(page) cell reachable")
            target.tap(); settle(2)
            if !any("工具").exists { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1) }
        }
        go(to: 17)
        XCTAssertEqual(pageText(), "第 17 / 35 页", "reached playable page 17 before no-event page")
        shot("ap15-f02-page17-before-play")

        let play = button(prefix: "播放")
        XCTAssertTrue(play.waitForExistence(timeout: 8), "bottom play on page17")
        play.tap(); settle(0.5)
        XCTAssertTrue(any("暂停").waitForExistence(timeout: 5), "synthesized playback running on page17")
        shot("ap15-f03-page17-playing")

        let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(nav.waitForExistence(timeout: 5), "navigator while playing")
        nav.tap(); settle(1)
        let target = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 19 页")).firstMatch
        var up = 0
        while up < 18 && !(target.exists && target.isHittable) { app.swipeUp(); settle(0.5); up += 1 }
        XCTAssertTrue(target.exists && target.isHittable, "page 19 cell reachable while playing")
        target.tap(); settle(1.2)

        let notice = containing("第 19 页没有可播放的内容，已暂停")
        print("R231-AP15-F after jump page=[\(pageText())] notice=[\(notice.exists ? notice.label : "(none)")] pauseShown=\(any("暂停").exists) playShown=\(button(prefix: "播放").exists)")
        shot("ap15-f04-jump-no-event-page19-paused-with-notice")
        XCTAssertEqual(pageText(), "第 19 / 35 页", "manual jump reached no-event page 19")
        XCTAssertTrue(notice.waitForExistence(timeout: 5), "plain-language no-event page stop notice")
        XCTAssertFalse(any("暂停").exists, "bottom bar is back to not playing")
        XCTAssertTrue(button(prefix: "播放").exists, "bottom bar returns to 播放")
        settle(1.5)
        XCTAssertEqual(pageText(), "第 19 / 35 页", "stopped on no-event page stays put")
        XCTAssertFalse(any("暂停").exists, "still not playing after 1.5s")
        print("R231-AP15-F DONE")
    }
}

extension R231AP15AuditTests {
    /// A-P15 补全暂停触发点：手动翻页先跨过到期时刻则计时重置；显示选项、调音器、
    /// 节拍器、指法编辑、实时校准、演奏模式内 5.2 秒不自动翻页；退出回纯读谱后从
    /// 完整 15 秒重计，并最终真实翻到下一页。沿用 clean AP15 seed。
    func testAP15G_AutoTurnManualResetAndPausesInSixModes() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "seed reader page")
        setAutoTurn15()
        let startCountdown = waitAutoTurn(timeout: 5)
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "countdown active, got [\(startCountdown)]")
        var startPage = "第 5 / 11 页"
        var nextPage = "第 6 / 11 页"

        func waitCountdownLow(_ maxSeconds: Int = 4, timeout: Double = 16) {
            let deadline = Date().addingTimeInterval(timeout)
            while Date() < deadline {
                let n = autoTurnSeconds()
                if n >= 0 && n <= maxSeconds { return }
                usleep(150_000)
            }
            XCTFail("countdown did not reach <= \(maxSeconds)s; current [\(autoTurnText())]")
        }
        func allowMicIfAsked() {
            let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            for title in ["允许", "Allow", "使用 App 时允许"] {
                let b = sb.buttons[title]
                if b.waitForExistence(timeout: 1.0) {
                    print("R231-AP15-G microphone prompt allow=\(title)")
                    b.tap(); settle(2); return
                }
            }
            print("R231-AP15-G microphone prompt absent or already decided")
        }
        func assertResumed(_ tag: String, closeStartedAt: Date) {
            let text = waitAutoTurn(timeout: 6)
            let elapsed = Date().timeIntervalSince(closeStartedAt)
            let n = autoTurnSeconds()
            let floor = max(0, 15 - Int(elapsed.rounded(.up)) - 1)
            print("R231-AP15-G \(tag) resumed countdown=[\(text)] page=[\(pageText())] wall=\(String(format: "%.1f", elapsed))s floor=\(floor)s")
            XCTAssertEqual(pageText(), startPage, "\(tag): mode must not advance the page")
            XCTAssertLessThanOrEqual(n, 15, "\(tag): countdown never exceeds full interval, got [\(text)]")
            XCTAssertGreaterThanOrEqual(n, floor, "\(tag): return restarts a full 15s interval allowing UI query time, got [\(text)] after \(elapsed)s")
            shot("ap15-g-\(tag)-resumed-countdown")
        }

        // 手动翻页计时重置：先等到剩 <=4 秒，再手动翻到第 6 页；新页必须回到 12–15 秒。
        waitCountdownLow()
        let beforeManual = autoTurnSeconds()
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.72)).tap(); settle(0.5)
        XCTAssertTrue(waitPage(nextPage, timeout: 4), "manual tap turns to page6")
        let afterManual = waitAutoTurn(timeout: 5)
        print("R231-AP15-G manual turn reset countdown before=\(beforeManual) after=[\(afterManual)] page=[\(pageText())]")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "manual page turn resets countdown to full interval, got [\(afterManual)]")
        shot("ap15-g02-manual-turn-reset")
        startPage = "第 6 / 11 页"
        nextPage = "第 7 / 11 页"

        // 1. 显示选项
        waitCountdownLow()
        openTools()
        XCTAssertEqual(autoTurnText(), "", "tools hides countdown")
        XCTAssertTrue(any("显示选项").waitForExistence(timeout: 5)); any("显示选项").tap(); settle(1)
        XCTAssertTrue(any("只影响看谱，不会改动乐谱。").waitForExistence(timeout: 5), "display options panel")
        XCTAssertEqual(autoTurnText(), "", "display options hides countdown")
        shot("ap15-g03-display-options-paused")
        settle(5.2)
        let displayClose = Date(); any("完成").firstMatch.tap(); settle(0.8); ensureChrome()
        assertResumed("01-display-options", closeStartedAt: displayClose)

        // 2. 调音器
        waitCountdownLow()
        openTools()
        XCTAssertTrue(any("调音器").waitForExistence(timeout: 5)); any("调音器").tap(); settle(1)
        allowMicIfAsked(); settle(2)
        XCTAssertTrue(any("关闭").waitForExistence(timeout: 8), "tuner open")
        XCTAssertEqual(autoTurnText(), "", "tuner hides countdown")
        shot("ap15-g04-tuner-paused")
        settle(5.2)
        let tunerClose = Date(); any("关闭").tap(); settle(0.8); ensureChrome()
        assertResumed("02-tuner", closeStartedAt: tunerClose)

        // 3. 节拍器
        waitCountdownLow()
        openTools()
        XCTAssertTrue(any("节拍器").waitForExistence(timeout: 5)); any("节拍器").tap(); settle(1)
        XCTAssertTrue(any("关闭").waitForExistence(timeout: 8), "metronome open")
        XCTAssertEqual(autoTurnText(), "", "metronome hides countdown")
        shot("ap15-g05-metronome-paused")
        settle(5.2)
        let metronomeClose = Date(); any("关闭").tap(); settle(0.8); ensureChrome()
        assertResumed("03-metronome", closeStartedAt: metronomeClose)

        // 4. 指法编辑（加载时不计时）
        waitCountdownLow()
        openTools()
        XCTAssertTrue(any("指法编辑").waitForExistence(timeout: 5)); any("指法编辑").tap(); settle(2)
        XCTAssertTrue(any("改指法").waitForExistence(timeout: 90), "fingering editor bar")
        XCTAssertEqual(autoTurnText(), "", "fingering editor hides countdown")
        shot("ap15-g06-editor-paused")
        settle(5.2)
        let editorClose = Date(); app.buttons["完成"].firstMatch.tap(); settle(1); ensureChrome()
        assertResumed("04-editor", closeStartedAt: editorClose)

        // 5. 实时校准（不开始采集，只验模式占住谱面时停表）
        waitCountdownLow()
        openTools()
        XCTAssertTrue(any("实时校准").waitForExistence(timeout: 5)); any("实时校准").tap(); settle(2)
        XCTAssertTrue(any("未开始").waitForExistence(timeout: 8), "practice idle")
        XCTAssertEqual(autoTurnText(), "", "practice hides countdown")
        shot("ap15-g07-practice-paused")
        settle(5.2)
        let practiceClose = Date(); any("收起").tap(); settle(0.8); ensureChrome()
        assertResumed("05-practice", closeStartedAt: practiceClose)

        // 6. 演奏模式（有自己的行推进；自动翻页的页号/倒计时必须停）
        waitCountdownLow()
        openTools()
        XCTAssertTrue(any("演奏模式").waitForExistence(timeout: 5)); any("演奏模式").tap(); settle(1)
        let row = containing(" / 81 行")
        XCTAssertTrue(row.waitForExistence(timeout: 8), "performance row status")
        let beforeRow = row.label
        XCTAssertEqual(autoTurnText(), "", "performance mode hides countdown")
        print("R231-AP15-G performance beforeRow=[\(beforeRow)] page=[\(pageText())]")
        shot("ap15-g08-performance-paused")
        settle(5.2)
        XCTAssertTrue(containing(" / 81 行").exists, "performance remains active")
        XCTAssertEqual(autoTurnText(), "", "performance still hides auto-turn")
        let performanceClose = Date(); app.buttons["‹ 退出"].tap(); settle(1); ensureChrome()
        assertResumed("06-performance", closeStartedAt: performanceClose)

        // 六模式后不是永久停住：继续等，真实翻到下一页并重新计时。
        waitCountdownLow(2, timeout: 16)
        XCTAssertTrue(waitPage(nextPage, timeout: 6), "auto-turn still fires after six modes; got [\(pageText())]")
        let immediateAfterSixModes = waitAutoTurn(timeout: 5)
        print("R231-AP15-G immediately after turn page=[\(pageText())] countdown=[\(immediateAfterSixModes)]")
        var cAfterTurn = immediateAfterSixModes
        let settleDeadline = Date().addingTimeInterval(5)
        while Date() < settleDeadline {
            let n = autoTurnSeconds()
            if (12...15).contains(n) { usleep(150_000); cAfterTurn = autoTurnText(); break }
            usleep(100_000)
        }
        print("R231-AP15-G after settle turned page=[\(pageText())] countdown=[\(cAfterTurn)]")
        XCTAssertTrue((12...15).contains(autoTurnSeconds()), "new page restarts countdown after next frame, got [\(immediateAfterSixModes)] -> [\(cAfterTurn)]")
        shot("ap15-g09-really-turned-to-page7-after-six-modes")
        print("R231-AP15-G DONE")
    }
}
