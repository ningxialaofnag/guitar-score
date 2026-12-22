import XCTest

/// 第一次统一审计 A-P19 设置、帮助、关于（复用 R175 的操作步骤与断言）。
/// 当前 51 本真实原谱基线要先在曲库搜索「爱的罗曼史」再开指法谱。
/// 本文件只做统一测试；无产品改动，发现问题只登记。
final class R234AP19AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let scoreCard = "爱的罗曼史, 未知作曲家"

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
    private func toggle(_ title: String) -> XCUIElement {
        app.switches.matching(NSPredicate(format: "label BEGINSWITH %@", title)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func dump(_ tag: String, _ limit: Int = 300) {
        let lines = app.debugDescription.split(separator: "\n").filter { $0.contains("label:") || $0.contains("identifier:") }
        print("TREE-\(tag)-BEGIN")
        for line in lines.prefix(limit) { print(line) }
        print("TREE-\(tag)-END")
    }
    private func launch() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        settle(2)
    }
    private func openSettings() {
        let settings = any("设置")
        XCTAssertTrue(settings.waitForExistence(timeout: 8), "settings entry in library")
        settings.tap(); settle(1)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "settings page")
    }
    /// 51 本基线：先在曲库搜索，再点目标指法谱卡。
    private func typeSearch() {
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
        app.typeText("爱的罗曼史"); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func openBook() {
        typeSearch()
        let book = app.buttons[scoreCard]
        XCTAssertTrue(book.waitForExistence(timeout: 10), "score card after library search")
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
    private func switchValue(_ title: String) -> String {
        let e = toggle(title)
        XCTAssertTrue(e.waitForExistence(timeout: 5), "switch \(title)")
        return String(describing: e.value ?? "")
    }
    private func label(_ prefix: String) -> String {
        let e = button(prefix: prefix)
        XCTAssertTrue(e.waitForExistence(timeout: 5), "settings row \(prefix)")
        return e.label
    }
    private func assertDefaults(_ phase: String) {
        let annotation = label("指法标注")
        let language = label("曲名语言")
        let speed = label("默认速度")
        let loop = label("默认循环")
        let rhythm = switchValue("六线谱节奏")
        let awake = switchValue("屏幕常亮")
        print("AP19-P19 \(phase) annotation=[\(annotation)] language=[\(language)] rhythm=\(rhythm) awake=\(awake) speed=[\(speed)] loop=[\(loop)]")
        XCTAssertTrue(annotation.contains("演奏默认"), "\(phase): default annotation 演奏默认")
        XCTAssertTrue(language.contains("曲名语言, 原文,"), "\(phase): default language 原文")
        XCTAssertTrue(speed.contains("1.0×　原速"), "\(phase): default speed 1.0× 原速")
        XCTAssertTrue(loop.contains("默认循环, 关,"), "\(phase): default loop 关")
        XCTAssertEqual(rhythm, "0", "\(phase): tab rhythm default off")
        XCTAssertEqual(awake, "0", "\(phase): keep awake default off")
    }

    /// R142 的主题 / 操作说明 / 关于与许可；主题从跟随系统改深色，再改回。
    func testAP19a_ThemeGuideAboutPersist() {
        continueAfterFailure = false
        launch(); openSettings()
        let theme = button(prefix: "主题")
        XCTAssertTrue(theme.waitForExistence(timeout: 5), "theme summary card")
        print("AP19-P19 theme initial=\(theme.label)")
        XCTAssertTrue(theme.label.contains("跟随系统"), "fresh settings are 跟随系统")
        shot("ap19-p19-01-settings")
        dump("ap19-p19-settings", 260)

        theme.tap(); settle(1)
        XCTAssertTrue(containing("选一套界面与谱纸的明暗外观").waitForExistence(timeout: 5), "theme chooser")
        let dark = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "深色", "谱纸纯黑")).firstMatch
        XCTAssertTrue(dark.waitForExistence(timeout: 5), "dark option")
        shot("ap19-p19-02-theme-choices")
        dark.tap(); settle(1)
        XCTAssertTrue(button(prefix: "主题").label.contains("深色"), "settings show dark after choosing")
        shot("ap19-p19-03-settings-dark")

        launch(); openSettings()
        let themeAfter = button(prefix: "主题")
        print("AP19-P19 theme after relaunch=\(themeAfter.label)")
        XCTAssertTrue(themeAfter.label.contains("深色"), "dark theme survives relaunch")
        shot("ap19-p19-04-settings-dark-after-relaunch")

        let guide = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "操作说明")).firstMatch
        XCTAssertTrue(guide.waitForExistence(timeout: 5), "guide entry in settings")
        if !guide.isHittable { app.swipeUp(); settle(1) }
        guide.tap(); settle(1)
        XCTAssertTrue(any("上手速览").waitForExistence(timeout: 5), "guide opens")
        XCTAssertTrue(containing("看谱手势").exists, "guide content")
        shot("ap19-p19-05-guide-back-entry")
        dump("ap19-p19-guide", 160)
        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5), "guide back")
        back.tap(); settle(1)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "guide back returns to same settings")

        let about = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "关于与许可")).firstMatch
        for _ in 0..<4 {
            if about.exists && about.isHittable { break }
            app.swipeUp(); settle(0.8)
        }
        XCTAssertTrue(about.exists && about.isHittable, "about entry after settings scroll")
        about.tap(); settle(1)
        XCTAssertTrue(any("关于与许可").waitForExistence(timeout: 5), "about page")
        let version = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "版本 ")).firstMatch
        XCTAssertTrue(version.waitForExistence(timeout: 5), "version readable")
        print("AP19-P19 about version=\(version.label)")
        shot("ap19-p19-06-about")
        dump("ap19-p19-about", 120)
        app.buttons["返回"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("设置").waitForExistence(timeout: 5), "about back returns to settings")

        launch(); openSettings()
        let themeForReset = button(prefix: "主题")
        themeForReset.tap(); settle(1)
        let system = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "跟随系统", "随 iPad")).firstMatch
        XCTAssertTrue(system.waitForExistence(timeout: 5), "system theme option to restore default")
        system.tap(); settle(1)
        XCTAssertTrue(button(prefix: "主题").label.contains("跟随系统"), "restored to 跟随系统")
        shot("ap19-p19-07-theme-restored")
        print("AP19-P19a DONE")
    }

    /// R144 的其余六项设置：标注 / 曲名语言 / 节奏 / 常亮 / 默认速度 / 默认循环。
    func testAP19b_RemainingSettingsApplyPersistRestore() {
        continueAfterFailure = false
        launch(); openSettings()
        let preAnnotation = label("指法标注")
        if !preAnnotation.contains("演奏默认") {
            button(prefix: "指法标注").tap(); settle(1)
            XCTAssertTrue(button(prefix: "演奏默认").waitForExistence(timeout: 5), "pre-state restore annotation option")
            button(prefix: "演奏默认").tap(); settle(1.5)
        }
        let preLanguage = label("曲名语言")
        if !preLanguage.contains("曲名语言, 原文,") {
            button(prefix: "曲名语言").tap(); settle(1)
            XCTAssertTrue(button(prefix: "原文").waitForExistence(timeout: 5), "pre-state restore language option")
            button(prefix: "原文").tap(); settle(1.5)
        }
        shot("ap19-p19-10-settings-defaults")
        dump("ap19-settings-defaults", 300)
        assertDefaults("initial")

        button(prefix: "指法标注").tap(); settle(1)
        let annotationOptions = ["全部标注", "演奏默认", "极简", "仅五线谱", "仅六线谱"]
        for name in annotationOptions {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "annotation option \(name)")
        }
        shot("ap19-p19-11-annotation-options")
        let minimalOption = button(prefix: "极简")
        XCTAssertTrue(minimalOption.label.contains("只保留六线谱与换把提示"), "极简 option explains itself: \(minimalOption.label)")
        print("AP19-P19 annotation option 极简=[\(minimalOption.label)]")
        minimalOption.tap(); settle(1.5)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "annotation choice returns to settings")
        let annotation1 = label("指法标注")
        print("AP19-P19 annotation after 极简=[\(annotation1)]")
        XCTAssertTrue(annotation1.contains("极简"), "settings summary says 极简 immediately")
        shot("ap19-p19-12-annotation-minimal")

        button(prefix: "曲名语言").tap(); settle(1)
        for name in ["原文", "中英对照", "只中文"] {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "language option \(name)")
        }
        shot("ap19-p19-13-language-options")
        button(prefix: "中英对照").tap(); settle(1.5)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "language choice returns to settings")
        let language1 = label("曲名语言")
        print("AP19-P19 language after 中英对照=[\(language1)]")
        XCTAssertTrue(language1.contains("中英对照"), "settings summary says 中英对照 immediately")
        XCTAssertTrue(language1.contains("原文在上、译文在下") || language1.contains("正在翻译") || language1.contains("已翻译") || language1.contains("保留原文"), "language caption or progress is readable")
        shot("ap19-p19-14-language-bilingual")
        let languageSettled = containing("曲名与作曲家已翻译")
        XCTAssertTrue(languageSettled.waitForExistence(timeout: 20), "translation status says already translated for the Chinese title")
        print("AP19-P19 language settled=[\(languageSettled.label)]")

        let rhythm0 = toggle("六线谱节奏")
        XCTAssertEqual(String(describing: rhythm0.value ?? ""), "0")
        rhythm0.tap(); settle(1)
        XCTAssertEqual(switchValue("六线谱节奏"), "1", "tab rhythm switch turns on")
        XCTAssertTrue(toggle("六线谱节奏").label.contains("在六线谱上显示节奏符干与符杠"), "tab rhythm explanation remains")
        shot("ap19-p19-15-tab-rhythm-on")

        let awake0 = toggle("屏幕常亮")
        XCTAssertEqual(String(describing: awake0.value ?? ""), "0")
        awake0.tap(); settle(1)
        XCTAssertEqual(switchValue("屏幕常亮"), "1", "keep awake switch turns on")
        XCTAssertTrue(toggle("屏幕常亮").label.contains("看谱时不自动锁屏"), "keep awake explanation remains")
        shot("ap19-p19-16-keep-awake-on")

        button(prefix: "默认速度").tap(); settle(1)
        for name in ["1.0×　原速", "0.75×　稍慢", "0.5×　半速"] {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "speed option \(name)")
        }
        shot("ap19-p19-17-default-speed-options")
        button(prefix: "0.75×　稍慢").tap(); settle(1.5)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "speed choice returns to settings")
        let speed1 = label("默认速度")
        print("AP19-P19 speed after 0.75×=[\(speed1)]")
        XCTAssertTrue(speed1.contains("0.75×　稍慢"), "default speed summary 0.75×　稍慢")
        shot("ap19-p19-18-default-speed-slow")

        button(prefix: "默认循环").tap(); settle(1)
        for name in ["关", "整曲", "本页"] {
            XCTAssertTrue(button(prefix: name).waitForExistence(timeout: 5), "loop option \(name)")
        }
        shot("ap19-p19-19-default-loop-options")
        button(prefix: "本页").tap(); settle(1.5)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "loop choice returns to settings")
        let loop1 = label("默认循环")
        print("AP19-P19 loop after 本页=[\(loop1)]")
        XCTAssertTrue(loop1.contains("本页循环"), "default loop summary 本页循环")
        shot("ap19-p19-20-default-loop-page")
        shot("ap19-p19-21-all-settings-changed")
        dump("ap19-settings-changed", 320)

        launch(); openSettings()
        let annotation2 = label("指法标注")
        let language2 = label("曲名语言")
        let speed2 = label("默认速度")
        let loop2 = label("默认循环")
        let rhythm2 = switchValue("六线谱节奏")
        let awake2 = switchValue("屏幕常亮")
        print("AP19-P19 after-relaunch annotation=[\(annotation2)] language=[\(language2)] rhythm=\(rhythm2) awake=\(awake2) speed=[\(speed2)] loop=[\(loop2)]")
        XCTAssertTrue(annotation2.contains("极简"), "极简 survives relaunch")
        XCTAssertTrue(language2.contains("中英对照"), "中英对照 survives relaunch")
        XCTAssertEqual(rhythm2, "1", "tab rhythm on survives relaunch")
        XCTAssertEqual(awake2, "1", "keep awake on survives relaunch")
        XCTAssertTrue(speed2.contains("0.75×　稍慢"), "0.75× 稍慢 survives relaunch")
        XCTAssertTrue(loop2.contains("本页循环"), "本页循环 survives relaunch")
        shot("ap19-p19-22-relaunch-settings-kept")

        app.buttons["返回"].firstMatch.tap(); settle(1)
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "settings changes do not lose reading position")
        shot("ap19-p19-23-reader-with-preferences")
        any("工具").tap(); settle(1)
        let speedRow = button(prefix: "播放速度")
        XCTAssertTrue(speedRow.waitForExistence(timeout: 5), "reader tools speed row")
        let loopRow = button(prefix: "循环")
        XCTAssertTrue(loopRow.waitForExistence(timeout: 5), "reader tools loop row")
        print("AP19-P19 reader tools speed=[\(speedRow.label)] loop=[\(loopRow.label)]")
        XCTAssertTrue(speedRow.label.contains("0.75×"), "newly opened reader uses default speed 0.75×")
        XCTAssertTrue(loopRow.label.contains("本页"), "newly opened reader uses default loop 本页")
        shot("ap19-p19-24-tools-reflect-settings")
        any("显示选项").tap(); settle(1)
        XCTAssertTrue(any("只影响看谱，不会改动乐谱。").waitForExistence(timeout: 5), "display options panel")
        XCTAssertTrue(button(prefix: "极简").waitForExistence(timeout: 5), "display options summary reflects settings annotation 极简")
        shot("ap19-p19-25-display-reflects-minimal")
        dump("ap19-display-minimal", 220)

        launch(); openSettings()
        button(prefix: "指法标注").tap(); settle(1)
        XCTAssertTrue(button(prefix: "演奏默认").waitForExistence(timeout: 5), "restore annotation option")
        button(prefix: "演奏默认").tap(); settle(1.5)
        XCTAssertTrue(label("指法标注").contains("演奏默认"), "annotation restored")

        button(prefix: "曲名语言").tap(); settle(1)
        XCTAssertTrue(button(prefix: "原文").waitForExistence(timeout: 5), "restore language option")
        button(prefix: "原文").tap(); settle(1.5)
        XCTAssertTrue(label("曲名语言").contains("曲名语言, 原文,"), "language restored")

        XCTAssertEqual(switchValue("六线谱节奏"), "1")
        toggle("六线谱节奏").tap(); settle(1)
        XCTAssertEqual(switchValue("六线谱节奏"), "0", "tab rhythm restored off")
        XCTAssertEqual(switchValue("屏幕常亮"), "1")
        toggle("屏幕常亮").tap(); settle(1)
        XCTAssertEqual(switchValue("屏幕常亮"), "0", "keep awake restored off")

        button(prefix: "默认速度").tap(); settle(1)
        XCTAssertTrue(button(prefix: "1.0×　原速").waitForExistence(timeout: 5), "restore speed option")
        button(prefix: "1.0×　原速").tap(); settle(1.5)
        XCTAssertTrue(label("默认速度").contains("1.0×　原速"), "speed restored")
        button(prefix: "默认循环").tap(); settle(1)
        XCTAssertTrue(button(prefix: "关").waitForExistence(timeout: 5), "restore loop option")
        button(prefix: "关").tap(); settle(1.5)
        XCTAssertTrue(label("默认循环").contains("默认循环, 关,"), "loop restored")
        shot("ap19-p19-26-settings-restored")
        dump("ap19-settings-restored", 300)

        launch(); openSettings()
        assertDefaults("final-relaunch")
        shot("ap19-p19-27-final-relaunch-defaults")
        print("AP19-P19b DONE")
    }

    /// R144 的画面往返：同一页同一缩放下只切换六线谱节奏，核对实际谱面变化。
    func testAP19c_TabRhythmVisualAndRestore() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页")
        shot("ap19-rhythm-01-off")
        launch(); openSettings()
        XCTAssertEqual(switchValue("六线谱节奏"), "0")
        toggle("六线谱节奏").tap(); settle(1)
        XCTAssertEqual(switchValue("六线谱节奏"), "1")
        shot("ap19-rhythm-02-settings-on")
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页")
        shot("ap19-rhythm-03-on")
        launch(); openSettings()
        XCTAssertEqual(switchValue("六线谱节奏"), "1")
        toggle("六线谱节奏").tap(); settle(1)
        XCTAssertEqual(switchValue("六线谱节奏"), "0")
        shot("ap19-rhythm-04-settings-relaunch-off")
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页")
        shot("ap19-rhythm-05-off-restored")
        print("AP19-P19c DONE")
    }

    /// 补统一测试的入口边界：选项页取消不改值、设置返回曲库；看谱工具「操作说明」返回原读谱会话。
    func testAP19d_OptionCancelLibraryBackAndReaderHelpReturn() {
        continueAfterFailure = false
        launch(); openSettings()
        let speedBefore = label("默认速度")
        XCTAssertTrue(speedBefore.contains("1.0×　原速"), "baseline speed before cancel")
        button(prefix: "默认速度").tap(); settle(1)
        XCTAssertTrue(button(prefix: "0.75×　稍慢").waitForExistence(timeout: 5), "speed option sheet")
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 5), "option sheet cancel")
        cancel.tap(); settle(1)
        XCTAssertTrue(any("外观").waitForExistence(timeout: 5), "cancel returns to settings")
        let speedAfter = label("默认速度")
        XCTAssertTrue(speedAfter.contains("1.0×　原速"), "cancel does not change speed: \(speedAfter)")
        shot("ap19-p19-30-settings-after-option-cancel")

        let settingsBack = app.buttons["返回"].firstMatch
        XCTAssertTrue(settingsBack.waitForExistence(timeout: 5), "settings outer back")
        settingsBack.tap(); settle(1)
        XCTAssertTrue(any("设置").waitForExistence(timeout: 5), "outer back returns to library")

        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "reader opened from library at baseline page")
        any("工具").tap(); settle(1)
        let help = app.buttons["操作说明"].firstMatch
        XCTAssertTrue(help.waitForExistence(timeout: 5), "reader tools 操作说明")
        shot("ap19-p19-31-reader-tools-help-entry")
        help.tap(); settle(1)
        XCTAssertTrue(any("上手速览").waitForExistence(timeout: 5), "reader help opens guide")
        shot("ap19-p19-32-reader-help")
        app.buttons["返回"].firstMatch.tap(); settle(1)
        XCTAssertTrue(app.staticTexts["第 5 / 11 页"].waitForExistence(timeout: 5), "guide return keeps page 5 / 11")
        XCTAssertTrue(any("工具").exists, "guide return restores reader chrome, not library")
        XCTAssertFalse(any("上手速览").exists, "guide is closed")
        shot("ap19-p19-33-reader-after-help-return")
        print("AP19-P19d DONE")
    }
}
