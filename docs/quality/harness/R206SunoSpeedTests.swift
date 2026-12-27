import XCTest

/// R206: current release, same M5 iPad simulator, full 10-page real score.
/// The fixture is copied into Documents/R206-fixtures before install; import goes
/// through the real Files picker, then the normal whole-book queue.
final class R206SunoSpeedTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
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
    private func stamp() -> String { ISO8601DateFormatter().string(from: Date()) }
    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 12), "file picker cancel")
        let deadline = Date().addingTimeInterval(15)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "picker rows")
    }
    private func selectFixture(_ file: String) {
        let target = app.cells.matching(NSPredicate(format: "label CONTAINS %@", file)).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            let folder = app.cells.matching(NSPredicate(format: "identifier BEGINSWITH %@", "吉他谱务,")).firstMatch
            if folder.waitForExistence(timeout: 6) { folder.tap(); settle(2) }
        }
        if !target.exists {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "R206-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 6) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 8), "fixture \(file); cells=\(app.cells.allElementsBoundByIndex.prefix(30).map { $0.label })")
        print("R206_TIMING tapFile=\(stamp()) target=\(target.label)")
        target.tap()
    }
    private func doneCount() -> Int {
        let labels = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@ OR label BEGINSWITH %@", "已完成 ", "已完成"))
            .allElementsBoundByIndex.map { $0.label }
        var best = -1
        for s in labels {
            let digits = s.filter { $0.isNumber }
            if let n = Int(digits), n > best { best = n }
        }
        return best
    }
    func testR206WholeBookTenPageSpeed() {
        continueAfterFailure = false
        app.terminate(); Thread.sleep(forTimeInterval: 1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add entry")
        any("添加").tap(); settle(1)
        let entry = button("识别导入")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "recognition import entry")
        entry.tap(); settle(2)
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF action")
        whole.tap(); settle(2)
        waitForPicker()
        selectFixture("r206-sueno-10p")
        let queued = containing("已加入后台识别队列")
        XCTAssertTrue(queued.waitForExistence(timeout: 30), "enqueued notice")
        let t1 = Date()
        print("R206_TIMING queuedAt=\(stamp())")
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 10), "queue bar")
        // Wait from the library screen; the bar updates doneCount without opening a page.
        var seen = Set<Int>()
        let deadline = Date().addingTimeInterval(20 * 60)
        var last = -2
        while Date() < deadline {
            let n = doneCount()
            if n != last {
                if n >= 0 { seen.insert(n) }
                print("R206_TIMING observation n=\(n) at=\(stamp()) elapsedFromQueued=\(String(format: "%.2f", Date().timeIntervalSince(t1)))")
                last = n
            }
            if n >= 10 { break }
            Thread.sleep(forTimeInterval: 0.15)
        }
        let t2 = Date()
        XCTAssertEqual(last, 10, "all 10 pages completed; labels=\(app.staticTexts.allElementsBoundByIndex.prefix(40).map { $0.label })")
        print("R206_TIMING doneAt=\(stamp()) totalFromQueued=\(String(format: "%.3f", t2.timeIntervalSince(t1))) seen=\(seen.sorted())")
        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); screenshot.name = "r206-all-ten-done"; screenshot.lifetime = .keepAlways; add(screenshot)
        print("R206_MARKER_ALL_DONE")
    }
}
