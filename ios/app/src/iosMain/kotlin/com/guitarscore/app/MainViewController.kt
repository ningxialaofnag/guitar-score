package com.guitarscore.app

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController

/** 根控制器强引用：文档选择器要从它 present（见 UserLibrary.ios.kt）。 */
internal var appRootViewController: UIViewController? = null

/** iOS 入口：给 ios/host/main.swift 调用。 */
fun MainViewController(): UIViewController {
    val arguments = NSProcessInfo.processInfo.arguments.filterIsInstance<String>()
    val initialScoreId = LaunchArguments.parseOpenScoreId(arguments)
    val autoplay = LaunchArguments.parseAutoplay(arguments)
    val performance = LaunchArguments.parsePerformance(arguments)
    val performanceLocked = LaunchArguments.parsePerformanceLocked(arguments)
    val annotation = LaunchArguments.parseAnnotation(arguments)
    val annotationDemo = LaunchArguments.parseAnnotationDemo(arguments)
    val zoom = LaunchArguments.parseZoom(arguments) ?: 1.0f
    val edit = LaunchArguments.parseEdit(arguments)
    val editDemo = LaunchArguments.parseEditDemo(arguments)
    val audioCheck = LaunchArguments.parseAudioCheck(arguments)
    val audioCheckStart = LaunchArguments.parseAudioCheckStart(arguments)
    val loopbackCheck = LaunchArguments.parseLoopbackCheck(arguments)
    val practice = LaunchArguments.parsePractice(arguments)
    val omrDemo = LaunchArguments.parseOmrDemo(arguments)
    val omrPage = LaunchArguments.parseOmrPage(arguments)
    val omrPreview = LaunchArguments.parseOmrPreview(arguments)
    val omrPreviewAuto = LaunchArguments.parseOmrPreviewAuto(arguments)
    val omrDemoState = LaunchArguments.parseOmrDemoState(arguments)
    val importChooser = LaunchArguments.parseImportChooser(arguments)
    val queueOpen = LaunchArguments.parseQueueOpen(arguments)
    val queueDemo = LaunchArguments.parseQueueDemo(arguments)
    val importSource = LaunchArguments.parseImportSource(arguments)
    val scanDemo = LaunchArguments.parseScanDemo(arguments)
    val originalDemo = LaunchArguments.parseOriginalDemoName(arguments)
    val settings = LaunchArguments.parseSettings(arguments)
    val annotationLevel = LaunchArguments.parseAnnotationLevel(arguments)
    val about = LaunchArguments.parseAbout(arguments)
    val page = LaunchArguments.parsePage(arguments)
    val tuner = LaunchArguments.parseTuner(arguments)
    val tunerDemo = LaunchArguments.parseTunerDemoCents(arguments)
    val metronome = LaunchArguments.parseMetronome(arguments)
    val metronomeStart = LaunchArguments.parseMetronomeStart(arguments)
    val skipGuide = LaunchArguments.parseSkipGuide(arguments)
    val controller = ComposeUIViewController {
        GuitarScoreApp(
            initialScoreId = initialScoreId,
            autoplay = autoplay,
            initialPerformance = performance,
            initialPerformanceLocked = performanceLocked,
            initialAnnotation = annotation,
            initialAnnotationDemo = annotationDemo,
            initialZoom = zoom,
            initialEdit = edit,
            initialEditDemo = editDemo,
            initialAudioCheck = audioCheck,
            initialAudioCheckStart = audioCheckStart,
            initialLoopbackCheck = loopbackCheck,
            initialPractice = practice,
            initialOmrDemo = omrDemo,
            initialOmrPage = omrPage,
            initialOmrPreview = omrPreview,
            initialOmrPreviewAuto = omrPreviewAuto,
            initialOmrDemoState = omrDemoState,
            initialImportChooser = importChooser,
            initialQueue = queueOpen,
            initialQueueDemo = queueDemo,
            initialImportSource = importSource,
            initialScanDemo = scanDemo,
            initialOriginalDemo = originalDemo,
            initialSettings = settings,
            initialAnnotationLevel = annotationLevel,
            initialAbout = about,
            initialPage = page,
            initialTuner = tuner,
            initialTunerDemoCents = tunerDemo,
            initialMetronome = metronome,
            initialMetronomeStart = metronomeStart,
            initialSkipGuide = skipGuide,
        )
    }
    appRootViewController = controller
    return controller
}
