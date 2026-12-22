import XCTest

/// 第一次统一审计 · E-05 替换干净：触发整理原谱保存回执的旧识别队列文案。
/// 只走 M5 封存的最终包和真实界面；除 --skip-guide 不传产品参数。
final class R232E05AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let fixtureFolder = "E05-fixtures"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(100).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(80).map { $0.label }
    }
    private func button(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func mark(_ line: String) {
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(6))")
    }
    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 15), "system file picker cancel")
        let deadline = Date().addingTimeInterval(15)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "system file picker shows rows")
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
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", fixtureFolder)).firstMatch
            if sub.waitForExistence(timeout: 5) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 8),
                      "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(30).map { $0.label })")
        print("E05 picker fixture=\(target.label)")
        target.tap(); settle(2)
    }
    private func openWholePDFQueue(_ fixture: String) {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "recognition import entry")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF action")
        whole.tap(); settle(2)
        waitForPicker()
        selectFixture(fixture)
        let queued = containing("已加入后台识别队列")
        XCTAssertTrue(queued.waitForExistence(timeout: 30), "enqueue notice; labels=\(labels("已加入").prefix(8))")
        print("E05 ENQUEUE=\(queued.label)")
    }
    private func summaryTexts() -> [String] {
        let prefixes = ["等待 ", "识别中 ", "已完成 ", "失败 ", "已取消 "]
        return app.staticTexts.allElementsBoundByIndex.map { $0.label }.filter { label in
            label.hasSuffix("页") && prefixes.contains { label.hasPrefix($0) }
        }
    }
    private func waitSummary(_ fragments: [String], timeout: Double, _ why: String) -> String {
        let deadline = Date().addingTimeInterval(timeout)
        var current: [String] = []
        while Date() < deadline {
            current = summaryTexts()
            if current.contains(where: { s in fragments.allSatisfy { s.contains($0) } }) {
                let hit = current.first(where: { s in fragments.allSatisfy { s.contains($0) } })!
                print("E05 SUMMARY \(why)=\(hit)")
                return hit
            }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTFail("summary missing \(fragments); got=\(current) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(60).map { $0.label })")
        return ""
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
    private func ensureViewerChrome() {
        if app.buttons["更多"].waitForExistence(timeout: 1.2) { return }
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        if !app.buttons["更多"].waitForExistence(timeout: 15) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(app.buttons["更多"].waitForExistence(timeout: 8),
                      "viewer chrome; labels=\(labels("第").prefix(12)) buttons=\(buttons("返回").prefix(8))")
    }

    // 已知真实失败的两页原谱先经当前新识别队列真实入队并失败；保留失败任务返回曲库，
    // 在原谱整理页右转第 1 页并保存。回执中检查是否还会把当前新识别的任务称为「旧识别队列任务」。
    func testE05D105OrganizerReceiptAfterCurrentQueueFailure() {
        continueAfterFailure = false
        launch()
        shot("e05-d105-01-library-start")
        openWholePDFQueue("r160-lagrima")
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 20), "library queue bar after enqueue; labels=\(labels("识别").prefix(12))")
        shot("e05-d105-02-library-current-new-queue-running-or-failed")
        bar.tap(); settle(1.2)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "queue screen")
        _ = waitSummary(["失败 2 页"], timeout: 240, "both pages failed under current local recognizer")
        print("E05 QUEUE_LABELS=\(labels("识别").prefix(30))")
        shot("e05-d105-03-current-new-recognizer-queue-both-failed")

        let backs = app.buttons.matching(NSPredicate(format: "label == %@", "返回")).allElementsBoundByIndex.filter { $0.isHittable }
        XCTAssertFalse(backs.isEmpty, "queue back visible")
        backs.first!.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "back to library")

        typeSearch("r160-lagrima")
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "r160-lagrima")).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 8), "original card after failure; labels=\(buttons("r160").prefix(20))")
        print("E05 ORIGINAL_CARD=\(card.label)")
        shot("e05-d105-04-library-original-from-failed-new-queue")
        card.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer")
        settle(2.5)
        ensureViewerChrome()
        app.buttons["更多"].tap(); settle(1.2)
        let organizer = button("整理页面")
        XCTAssertTrue(organizer.waitForExistence(timeout: 6), "organizer menu item; buttons=\(buttons("整理").prefix(8))")
        organizer.tap(); settle(2.2)
        XCTAssertTrue(containing("整理原谱页面").waitForExistence(timeout: 12), "organizer heading")
        let right = button("第 1 页，向右转")
        XCTAssertTrue(right.waitForExistence(timeout: 6), "rotate page 1")
        right.tap(); settle(1.2)
        XCTAssertTrue(containing("已右转 90°").waitForExistence(timeout: 5), "rotation applied")
        shot("e05-d105-05-organizer-rotated-page1-before-save")
        let save = button("保存整理后的原谱")
        XCTAssertTrue(save.waitForExistence(timeout: 6), "organizer save")
        XCTAssertTrue(save.isEnabled, "changed organizer can save")
        save.tap()

        let notice = containing("页面已更新：现在共 2 页")
        XCTAssertTrue(notice.waitForExistence(timeout: 120), "save receipt; labels=\(labels("页面已更新").prefix(6))")
        let receipt = notice.label
        print("E05_D105_RECEIPT=\(receipt)")
        mark("E05_D105_RECEIPT=\(receipt)")
        shot("e05-d105-06-save-receipt-still-says-old-recognition-queue")
        XCTAssertTrue(receipt.contains("旧识别队列任务已移除"),
                      "expected stale old-recognition wording in current new-recognition receipt, got: \(receipt)")
    }
}
