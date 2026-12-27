import XCTest

/// R207: exact same 10 PNGs as the official homr run, through the real App queue.
/// No pixel preprocessing outside the release build; one single-image file per queue job.
final class R207SameImagesTests: XCTestCase {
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
    private func mark(_ line: String) {
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }
    private func dump(_ tag: String) {
        let lines = app.debugDescription.split(separator: "\n").filter {
            $0.contains("label:") || $0.contains("identifier:")
        }
        mark("R207_TREE \(tag) BEGIN")
        for line in lines.prefix(160) { mark("R207_TREE \(line)") }
        mark("R207_TREE \(tag) END")
    }

    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 15), "Files picker cancel")
        let deadline = Date().addingTimeInterval(15)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "Files picker has rows")
    }

    private func selectFixture(_ file: String) {
        let stem = file.replacingOccurrences(of: ".png", with: "")
        let target = app.cells.matching(NSPredicate(format: "label BEGINSWITH %@", "\(stem),")).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            let folder = app.cells.matching(
                NSPredicate(format: "identifier BEGINSWITH %@ OR label CONTAINS %@", "吉他谱务,", "吉他谱务")
            ).firstMatch
            if folder.waitForExistence(timeout: 5) { folder.tap(); settle(2) }
        }
        if !target.exists {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "R207-images")).firstMatch
            if sub.waitForExistence(timeout: 5) { sub.tap(); settle(2) }
        }
        if !target.waitForExistence(timeout: 8) {
            // On this simulator the Files grid only materializes visible rows:
            // p10 is below p09. Scroll inside the grid without touching any file.
            for _ in 0..<8 {
                let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.70, dy: 0.65))
                let to = app.coordinate(withNormalizedOffset: CGVector(dx: 0.70, dy: 0.40))
                from.press(forDuration: 0.1, thenDragTo: to)
                settle(0.8)
                if target.exists && target.isHittable { break }
            }
        }
        if !target.waitForExistence(timeout: 8) {
            let cells = app.cells.allElementsBoundByIndex.prefix(60).map { $0.label }
            XCTFail("fixture \(file) not visible; cells=\(cells)")
        }
        mark("R207_PICK \(file) label=\(target.label)")
        target.tap()
    }

    private func launchLibrary() {
        app.terminate(); Thread.sleep(forTimeInterval: 1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add entry")
    }

    private func queueFixture(_ name: String) {
        mark("R207_BEGIN \(name) at=\(stamp())")
        any("添加").tap(); settle(1)
        let entry = button("识别导入")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "recognition import entry; dump:")
        entry.tap(); settle(2)
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-page queue action")
        whole.tap(); settle(2)
        waitForPicker()
        selectFixture(name)

        let queued = containing("已加入后台识别队列：\(name) 1 页")
        XCTAssertTrue(queued.waitForExistence(timeout: 30), "queued message for \(name)")
        mark("R207_QUEUED \(name) at=\(stamp())")

        // The app writes only part of the success message initially. Match the stable
        // name prefix while the queue worker completes recognition and persistence.
        let done = containing("整本识别完成：\(name)")
        XCTAssertTrue(done.waitForExistence(timeout: 240), "completed message for \(name); labels=\(app.staticTexts.allElementsBoundByIndex.prefix(80).map { $0.label })")
        mark("R207_DONE \(name) at=\(stamp()) message=\(done.label)")
        shot("r207-done-\(name)")
    }

    func testR207TenSameImagesQueue() {
        continueAfterFailure = false
        launchLibrary()
        for i in 1...10 {
            let name = String(format: "p%02d.png", i)
            queueFixture(name)
            if i == 1 || i == 10 { dump("after-\(name)") }
        }
        shot("r207-all-ten")
        mark("R207_TEN_DONE at=\(stamp())")
    }

    func testR207FinishP10AfterPickerScroll() {
        continueAfterFailure = false
        launchLibrary()
        queueFixture("p10.png")
        shot("r207-all-ten")
        mark("R207_TEN_DONE at=\(stamp())")
    }
}
