import XCTest

/// 第一次统一审计 · E-04：真实识别队列 · 整本。
/// 只走 M5 封存的最终包和真实界面；除 --skip-guide 外不传识别/保存参数。
final class R219E04AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let fixtureFolder = "E04-queue-fixtures"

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
            .allElementsBoundByIndex.prefix(120).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(60).map { $0.label }
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }

    private func launch() {
        app.terminate(); Thread.sleep(forTimeInterval: 1)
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
        XCTAssertTrue(target.waitForExistence(timeout: 8), "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(30).map { $0.label }) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(45).map { $0.label })")
        print("R219 picker fixture=\(target.label)")
        target.tap(); settle(2)
    }
    private func openRecognitionImport() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "add menu recognition import; buttons=\(buttons("").prefix(25))")
        print("R219 recognition import entry=\(entry.label)")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
        XCTAssertTrue(containing("选一张谱面照片或 PDF").waitForExistence(timeout: 6), "recognition import subtitle")
    }
    private func openWholePDFQueue(_ fixture: String) {
        openRecognitionImport()
        shot("e04-01-recognition-import-sources")
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF recognition action; labels=\(labels("按页").prefix(8))")
        print("R219 whole action=\(whole.label)")
        whole.tap(); settle(2)
        waitForPicker()
        shot("e04-02-system-file-picker")
        selectFixture(fixture)
        let queued = containing("已加入后台识别队列")
        XCTAssertTrue(queued.waitForExistence(timeout: 30), "enqueue notice; labels=\(labels("已加入").prefix(5))")
        print("R219 NOTICE=\(queued.label)")
    }
    private func openQueueFromBar() {
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 15), "library queue bar; labels=\(labels("识别").prefix(12))")
        print("R219 BAR=\(bar.label)")
        shot("e04-03-library-queue-bar")
        bar.tap(); settle(1.2)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "queue screen heading")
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
                print("R219 SUMMARY \(why)=\(hit) after=\(current.count)")
                return hit
            }
            Thread.sleep(forTimeInterval: 0.15)
        }
        XCTFail("summary missing \(fragments) for \(why); got=\(current) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(60).map { $0.label })")
        return ""
    }
    private func waitDetectorProgress(_ shotName: String, timeout: Double = 80) -> String {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            let hits = labels("本地检测器").filter { $0.contains("新识别") && $0.contains("读取第") }
            if let hit = hits.first {
                print("R219 DETECTOR_PROGRESS=\(hit)")
                XCTAssertTrue(any("识别队列").exists, "queue screen remains while local detector runs")
                shot(shotName)
                return hit
            }
            if !summaryTexts().contains(where: { $0.contains("识别中") }) { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        XCTFail("new local-detector progress not visible; labels=\(labels("本地检测器").prefix(8)) summary=\(summaryTexts())")
        return ""
    }
    private func observeDetectorProgress(_ shotName: String, timeout: Double = 6) -> String? {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            let hits = labels("本地检测器").filter { $0.contains("新识别") && $0.contains("读取第") }
            if let hit = hits.first {
                print("R219 RETRY_DETECTOR_PROGRESS_OBSERVED=\(hit)")
                shot(shotName)
                return hit
            }
            if !summaryTexts().contains(where: { $0.contains("识别中") }) { return nil }
            Thread.sleep(forTimeInterval: 0.08)
        }
        print("R219 RETRY_DETECTOR_PROGRESS_OBSERVED=none")
        return nil
    }
    private func visibleButtons(_ label: String) -> [XCUIElement] {
        app.buttons.matching(NSPredicate(format: "label == %@", label)).allElementsBoundByIndex
            .filter { $0.isHittable }.sorted { $0.frame.minY < $1.frame.minY }
    }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 10) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome visible; labels=\(labels("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }

    // A. 三页真实 PDF 入队 → 逐页新识别进度 → 取消排队第 3 页 → 两页已识别但未合并 →
    // 重试被取消页 → 运行中硬终止。恢复与合并由下一个用例普通启动后验证。
    func testE04WholePDFQueuesNewDetectorCancelsQueuedPageAndKillsDuringRetry() {
        continueAfterFailure = false
        launch()
        shot("e04-00-library-with-fixture-only")
        openWholePDFQueue("three-pages-omr-page")
        shot("e04-04-whole-pdf-enqueued-notice")
        openQueueFromBar()
        _ = waitSummary(["等待 2 页", "识别中 1 页"], timeout: 15, "three pages initially queued")
        XCTAssertTrue(containing("three-pages-omr-page.pdf · 第 1/3 页").waitForExistence(timeout: 8), "page 1 row")
        XCTAssertTrue(containsRow("第 2/3 页") && containsRow("第 3/3 页"), "all three rows present")
        _ = waitDetectorProgress("e04-05-page1-new-detector-running")

        _ = waitSummary(["已完成 1 页", "识别中 1 页"], timeout: 180, "page 1 done and page 2 running")
        XCTAssertGreaterThanOrEqual(labels("已识别").count, 1, "page 1 shows 已识别")
        XCTAssertFalse(labels("已生成指法谱").contains("已生成指法谱"), "partial book not marked generated")
        shot("e04-06-page1-done-page2-running")

        let cancels = visibleButtons("取消")
        print("R219 cancel buttons count=\(cancels.count) frames=\(cancels.map { $0.frame })")
        XCTAssertGreaterThanOrEqual(cancels.count, 2, "running page 2 and queued page 3 both offer cancel")
        cancels[1].tap(); settle(1)
        _ = waitSummary(["已完成 1 页", "识别中 1 页", "已取消 1 页"], timeout: 15, "queued page 3 cancelled; page 2 still runs")
        shot("e04-07-queued-page3-cancelled-page2-running")

        _ = waitSummary(["已完成 2 页", "已取消 1 页"], timeout: 180, "page 2 done, page 3 still cancelled, no merge")
        XCTAssertTrue(summaryTexts().contains { $0.contains("已取消 1 页") }, "queue summary explicitly shows one cancelled")
        XCTAssertFalse(app.buttons["打开指法谱"].exists, "not complete, so no whole-book open action")
        XCTAssertFalse(labels("已生成指法谱").contains("已生成指法谱"), "no job claims a merged book")
        print("R219 PARTIAL_TEXTS=\(labels("已").prefix(30))")
        shot("e04-08-two-pages-done-one-cancelled-no-book")

        let retries = visibleButtons("重试")
        XCTAssertEqual(retries.count, 1, "only cancelled page offers retry")
        retries[0].tap(); settle(1)
        _ = waitSummary(["已完成 2 页", "识别中 1 页"], timeout: 15, "cancelled page 3 retried and running")
        _ = waitDetectorProgress("e04-09-page3-retried-new-detector-running")
        settle(1.5)
        shot("e04-10-before-hard-terminate-page3-running")
        print("R219_MARKER_TERMINATE_WHILE_RETRY_RUNNING")
        app.terminate(); settle(2)
        print("R219_MARKER_TERMINATED")
    }
    private func containsRow(_ text: String) -> Bool {
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch.exists
    }

    // B. 普通启动（只 --skip-guide）自动恢复缺失的第 3 页；不重跑已完成页；
    // 完成后生成整本，打开真实看谱页。
    func testE04OrdinaryRelaunchResumesOnlyMissingPageMergesAndOpens() {
        continueAfterFailure = false
        launch()
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 20), "ordinary relaunch automatically restores queue; labels=\(labels("识别").prefix(10))")
        print("R219 RESTORED_BAR=\(bar.label)")
        shot("e04-11-ordinary-relaunch-restored-queue-bar")
        bar.tap(); settle(1.2)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "restored queue opens")
        XCTAssertTrue(containsRow("第 3/3 页"), "missing page 3 is restored")
        XCTAssertFalse(containsRow("第 1/3 页"), "already cached page 1 not re-queued")
        XCTAssertFalse(containsRow("第 2/3 页"), "already cached page 2 not re-queued")
        print("R219 RESTORED_ROWS=\(labels("第 ").prefix(20)) restored_summary=\(summaryTexts())")
        shot("e04-12-restored-queue-only-page3")

        let finished = waitSummary(["已完成 1 页"], timeout: 300, "restored page 3 completes")
        XCTAssertTrue(labels("已生成指法谱").contains("已生成指法谱"), "restored row shows generated fingering score")
        XCTAssertTrue(containing("这本 3 页已合成一份整本指法谱").waitForExistence(timeout: 8), "merged book message shown")
        print("R219 COMPLETED_SUMMARY=\(finished) labels=\(labels("已").prefix(25))")
        shot("e04-13-resumed-page-completes-whole-book-merged")

        let open = app.buttons["打开指法谱"].firstMatch
        XCTAssertTrue(open.waitForExistence(timeout: 8), "merged row offers open fingering score")
        open.tap(); settle(4)
        ensureReaderChrome()
        let page = pageText()
        print("R219 READER_PAGE=\(page) bar=\(labels("查看队列").prefix(4))")
        XCTAssertNotEqual(page, "(no page text)", "merged whole-book score opens in real reader")
        XCTAssertTrue(containing("查看队列").waitForExistence(timeout: 8), "queue bar remains over opened merged book")
        shot("e04-14-whole-book-merged-open-reader")
        print("R219_MARKER_OPENED_MERGED_READER")
    }

    // C. 已知真实失败的两页 PDF（宿主运行中）：两页都在新识别失败终态 → 失败重试再次真实运行并失败 →
    // 再重试后运行中取消 → 移除取消行、移除失败行 → 返回曲库并普通重开无残留。
    func testE04FailureRetryRunningCancelThenRemove() {
        continueAfterFailure = false
        launch()
        shot("e04-20-clean-library-failure-flow")
        openWholePDFQueue("r160-lagrima")
        shot("e04-21-failing-pdf-enqueued-notice")
        openQueueFromBar()
        _ = waitSummary(["失败 2 页"], timeout: 360, "both real pages fail in new queue path")
        print("R219 FAILED_LABELS=\(labels("失败").prefix(12))")
        print("R219 FAILED_TRACEBACK_VISIBLE=\(!labels("Traceback").isEmpty)")
        shot("e04-22-both-pages-failed-retry-remove")
        XCTAssertEqual(visibleButtons("重试").count, 2, "both failed rows can retry")
        XCTAssertEqual(visibleButtons("移除").count, 2, "both failed rows can be removed")

        let retryStart = Date()
        visibleButtons("重试")[0].tap(); settle(1)
        _ = waitSummary(["失败 1 页", "识别中 1 页"], timeout: 15, "retry enters running while other failed row stays failed")
        shot("e04-23-failed-row-retried-running")
        _ = observeDetectorProgress("e04-23b-failed-row-retry-new-detector")
        _ = waitSummary(["失败 2 页"], timeout: 300, "retry runs to a new failed terminal")
        print("R219 RETRY_TO_FAILURE_SECONDS=\(Date().timeIntervalSince(retryStart))")
        XCTAssertEqual(visibleButtons("重试").count, 2, "after second failure both rows offer retry again")
        shot("e04-24-retry-failed-again")

        visibleButtons("重试")[0].tap(); settle(1)
        _ = waitSummary(["失败 1 页", "识别中 1 页"], timeout: 15, "second retry enters running")
        let cancel = visibleButtons("取消")
        print("R219 running cancel count=\(cancel.count) frames=\(cancel.map { $0.frame })")
        XCTAssertEqual(cancel.count, 1, "one running row offers cancel")
        cancel[0].tap(); settle(1)
        _ = waitSummary(["失败 1 页", "已取消 1 页"], timeout: 20, "running cancel makes cancelled terminal")
        XCTAssertTrue(visibleButtons("重试").count == 2 && visibleButtons("移除").count == 2, "cancelled and failed rows offer retry/remove")
        shot("e04-26-running-row-cancelled-and-other-failed")

        visibleButtons("移除")[0].tap(); settle(1)
        _ = waitSummary(["失败 1 页"], timeout: 10, "cancelled row removed")
        XCTAssertFalse(summaryTexts().contains { $0.contains("已取消 1 页") }, "no cancelled row left")
        let remove = visibleButtons("移除")
        XCTAssertEqual(remove.count, 1, "one failed row remains")
        remove[0].tap(); settle(1)
        XCTAssertTrue(any("还没有识别任务").waitForExistence(timeout: 10), "removing last terminal row leaves empty queue")
        shot("e04-27-queue-empty-after-removing-failed-rows")

        let backs = app.buttons.matching(NSPredicate(format: "label == %@", "返回")).allElementsBoundByIndex.filter { $0.isHittable }
        XCTAssertFalse(backs.isEmpty, "queue back visible")
        backs.first!.tap(); settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 10), "queue back returns library")
        XCTAssertFalse(containing("查看队列").exists, "no queue bar after all failed rows removed")
        shot("e04-28-library-no-queue-ghost")
        app.terminate(); settle(1)
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "relaunch after cleanup foreground")
        XCTAssertTrue(any("添加").waitForExistence(timeout: 20), "relaunch after cleanup library")
        settle(2)
        XCTAssertFalse(containing("查看队列").exists, "no queue ghost after ordinary relaunch")
        shot("e04-29-relaunch-after-cleanup-no-ghost")
        print("R219_MARKER_FAILURE_RETRY_CANCEL_REMOVE_DONE")
    }
}
