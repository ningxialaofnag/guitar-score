import com.guitarscore.core.recognition.ModelProfile;
import com.guitarscore.core.recognition.ValidationContext;
import com.guitarscore.core.recognition.VerificationAction;
import com.guitarscore.core.recognition.contracts.BBox;
import com.guitarscore.core.recognition.contracts.AccidentalObservation;
import com.guitarscore.core.recognition.contracts.CorrectionRecord;
import com.guitarscore.core.recognition.contracts.EvidenceCall;
import com.guitarscore.core.recognition.contracts.LineAttributes;
import com.guitarscore.core.recognition.contracts.LineObservation;
import com.guitarscore.core.recognition.contracts.LineResult;
import com.guitarscore.core.recognition.contracts.PageManifest;
import com.guitarscore.core.recognition.contracts.PendingItem;
import com.guitarscore.core.recognition.contracts.RecognitionEvent;
import com.guitarscore.core.recognition.contracts.RecognitionMeasure;
import com.guitarscore.core.recognition.contracts.Violation;
import com.guitarscore.core.recognition.identify.LineResultParser;
import com.guitarscore.core.recognition.preprocess.GrayPage;
import com.guitarscore.core.recognition.validate.RecognitionRuleValidator;
import com.guitarscore.core.recognition.validate.RuleCarry;
import com.guitarscore.core.recognition.verify.EvidenceCrop;
import com.guitarscore.core.recognition.verify.EvidenceCropPlanner;
import com.guitarscore.core.recognition.verify.PixelBox;
import com.guitarscore.core.recognition.verify.RedPoint;
import com.guitarscore.core.recognition.verify.RedPointCollector;
import com.guitarscore.core.recognition.verify.RedPointInput;
import com.guitarscore.core.recognition.verify.RedPointSource;
import com.guitarscore.core.recognition.verify.RedPointTrigger;
import com.guitarscore.core.recognition.verify.S4AttemptRecord;
import com.guitarscore.core.recognition.verify.S4AuditLedger;
import com.guitarscore.core.recognition.verify.S4Config;
import com.guitarscore.core.recognition.verify.S4Patch;
import com.guitarscore.core.recognition.verify.S4RedPointReviewer;
import com.guitarscore.core.recognition.verify.S4ReviewRequest;
import com.guitarscore.core.recognition.verify.S4ReviewResult;
import com.guitarscore.core.recognition.verify.S4ReviewStage;
import com.guitarscore.core.recognition.verify.S4ReviewUsage;
import com.guitarscore.core.recognition.verify.S4VerificationEngine;
import com.guitarscore.core.recognition.verify.S4VerificationOutcome;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Evidence-only v48 S4 accidental-observation routing harness. It uses the shipped JVM/KMP code:
 *   LineResultParser -> RecognitionRuleValidator -> RedPointCollector
 *   -> EvidenceCropPlanner -> S4VerificationEngine (with an injected deterministic
 *   scripted reviewer stub, no network/model calls).
 *
 * Modes:
 *   always_uncertain       every red point gets UNCERTAIN;
 *   fix_target_to_glyph    the group containing an observation-consistency R-04 gets a
 *                          scripted ReplaceEvent(alter -> glyph absolute alter);
 *   false_positive_new_rule the same group gets a scripted RULE_FALSE_POSITIVE.
 * The scripted patches are diagnostic probes, not model decisions or truth.
 *
 * It never edits production code or the supplied manifests/line results.
 * The real page raster is re-rendered with the shipped PDFBox dependency at
 * manifest.renderDpi/pageIndex and must have manifest.source dimensions.
 */
public final class S4ObservationAuditHarness {
    private static final String FIXED_TIME = "2026-12-22T00:00:00Z";
    private static final String STUB_RESPONSE_SHA = "a".repeat(64);
    private static final String ZERO_SHA = "0".repeat(64);

    public static void main(String[] args) throws Exception {
        if (args.length < 5) {
            throw new IllegalArgumentException(
                    "usage: S4ObservationAuditHarness <mode> <pdf> <pageIndex> <manifest.json> <line-result.json>...");
        }
        String mode = args[0];
        if (!Set.of("always_uncertain", "fix_target_to_glyph", "false_positive_new_rule").contains(mode)) {
            throw new IllegalArgumentException("unknown reviewer mode: " + mode);
        }
        Path pdf = Path.of(args[1]);
        int pageIndex = Integer.parseInt(args[2]);
        Path manifestPath = Path.of(args[3]);
        // Reuse the CLI's existing strict manifest decoder. This evidence-only
        // reflection does not change that decoder or the manifest.
        Method decode = Class.forName("com.guitarscore.tools.recognitioncli.localdetector.LocalDetectCliKt")
                .getDeclaredMethod("parsePageManifest", String.class);
        decode.setAccessible(true);
        PageManifest manifest = (PageManifest) decode.invoke(
                null, Files.readString(manifestPath, StandardCharsets.UTF_8));
        if (manifest.getPageIndex() != pageIndex) {
            throw new IllegalArgumentException("manifest.page_index != supplied pageIndex");
        }
        GrayPage page;
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            BufferedImage image = new PDFRenderer(document).renderImageWithDPI(
                    pageIndex, (float) manifest.getRenderDpi(), ImageType.GRAY);
            page = toGray(image);
        }
        if (page.getWidth() != manifest.getSource().getWidthPx()
                || page.getHeight() != manifest.getSource().getHeightPx()) {
            throw new IllegalStateException(
                    "rendered " + page.getWidth() + "x" + page.getHeight()
                            + " != manifest.source " + manifest.getSource().getWidthPx()
                            + "x" + manifest.getSource().getHeightPx());
        }

        final LineResultParser parser = LineResultParser.INSTANCE;
        final RecognitionRuleValidator validator = new RecognitionRuleValidator();
        final RedPointCollector collector = new RedPointCollector();
        final EvidenceCropPlanner planner = new EvidenceCropPlanner();
        final S4Config s4Config = new S4Config("high", 8, 2, 1, 0.6, 0.5, 1, 2.0, 2.0);
        final ModelProfile reviewerModel = new ModelProfile(
                "audit-stub-always-uncertain", "evidence/1.0", "none/audit-stub", ZERO_SHA, "low", ZERO_SHA);
        final ModelProfile finalModel = new ModelProfile(
                "audit-stub-final-always-uncertain", "evidence/1.0", "none/audit-stub", ZERO_SHA, "high", ZERO_SHA);
        List<LineResult> lines = new ArrayList<>();
        List<String> lineFiles = new ArrayList<>();
        for (int i = 4; i < args.length; i++) {
            Path linePath = Path.of(args[i]);
            lines.add(parser.parse(Files.readString(linePath, StandardCharsets.UTF_8), 2_000_000));
            lineFiles.add(linePath.getFileName().toString());
        }
        final S4VerificationEngine engine = new S4VerificationEngine(
                new ScriptedReviewer(mode), s4Config, () -> FIXED_TIME, validator);

        final StringBuilder out = new StringBuilder();
        out.append('{')
           .append("\"reviewer_mode\":").append(quote(mode)).append(',')
           .append("\"manifest_page_index\":").append(manifest.getPageIndex()).append(',')
           .append("\"manifest_page_id\":").append(quote(manifest.getPageId())).append(',')
           .append("\"manifest_preprocess_version\":").append(quote(manifest.getPreprocessVersion())).append(',')
           .append("\"manifest_render_dpi\":").append(manifest.getRenderDpi()).append(',')
           .append("\"manifest_source\":").append(systemSourceJson(manifest)).append(',')
           .append("\"manifest_systems\":").append(manifest.getSystems().size()).append(',')
           .append("\"rendered_page\":[")
           .append(page.getWidth()).append(',').append(page.getHeight()).append("],")
           .append("\"lines\":[");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) out.append(',');
            final LineResult line = lines.get(i);
            appendLineAudit(out, lineFiles.get(i), line, manifest, page, validator, collector, planner, engine,
                    reviewerModel, finalModel);
        }
        out.append("]}");
        System.out.println(out);
    }

    private static void appendLineAudit(
            StringBuilder out,
            String lineFile,
            LineResult line,
            PageManifest manifest,
            GrayPage page,
            RecognitionRuleValidator validator,
            RedPointCollector collector,
            EvidenceCropPlanner planner,
            S4VerificationEngine engine,
            ModelProfile reviewerModel,
            ModelProfile finalModel) throws Exception {
        final int pageIndex = manifest.getPageIndex();
        final LineAttributes selfAttrs = new LineAttributes(line.getClef(), line.getKey(), line.getTime());
        // Same most-favourable self-consistent placeholder context as v17.
        final ValidationContext context = new ValidationContext(pageIndex, 0, selfAttrs, null);
        final List<Violation> violations = validator.validateLine(line, context, new RuleCarry(), true)
                .getViolations();
        final List<RedPoint> redPoints = collector.collect(new RedPointInput(
                manifest, List.of(line), violations,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList()));

        out.append('{')
           .append("\"line_file\":").append(quote(lineFile)).append(',')
           .append("\"system_id\":").append(quote(line.getSystemId())).append(',')
           .append("\"event_count\":").append(line.getMeasures().stream().mapToInt(m -> m.getEvents().size()).sum()).append(',')
           .append("\"uncertainty_count\":").append(line.getUncertainties().size()).append(',')
           .append("\"violations\":[");
        for (int i = 0; i < violations.size(); i++) {
            if (i > 0) out.append(',');
            Violation v = violations.get(i);
            appendViolation(out, v);
        }
        out.append(']').append(",\"red_point_count\":").append(redPoints.size())
           .append(",\"red_points\":[");
        Set<String> distinctPng = new LinkedHashSet<>();
        Set<String> distinctPixels = new LinkedHashSet<>();
        Set<String> distinctBoxes = new LinkedHashSet<>();
        for (int i = 0; i < redPoints.size(); i++) {
            if (i > 0) out.append(',');
            RedPoint rp = redPoints.get(i);
            EvidenceCrop crop = planner.crop(page, manifest, line, rp);
            PixelBox box = crop.getPixelBox();
            distinctPng.add(crop.getPngSha256());
            distinctPixels.add(crop.getPixelsSha256());
            distinctBoxes.add(box.getX0() + "," + box.getY0() + "," + box.getX1() + "," + box.getY1());
            out.append('{')
               .append("\"id\":").append(quote(rp.getId())).append(',')
               .append("\"measure\":").append(rp.getMeasure() == null ? "null" : rp.getMeasure()).append(',')
               .append("\"event_id\":").append(rp.getEventId() == null ? "null" : quote(rp.getEventId())).append(',')
               .append("\"bbox_in_page\":").append(bboxJson(rp.getBboxInPage())).append(',')
               .append("\"triggers\":[");
            for (int t = 0; t < rp.getTriggers().size(); t++) {
                if (t > 0) out.append(',');
                RedPointTrigger tr = rp.getTriggers().get(t);
                out.append('{')
                   .append("\"source\":").append(quote(tr.getSource().getWire())).append(',')
                   .append("\"reference_id\":").append(tr.getReferenceId() == null ? "null" : quote(tr.getReferenceId())).append(',')
                   .append("\"severity\":").append(tr.getSeverity() == null ? "null" : quote(tr.getSeverity())).append(',')
                   .append("\"event_id\":").append(tr.getEventId() == null ? "null" : quote(tr.getEventId())).append(',')
                   .append("\"measure\":").append(tr.getMeasure() == null ? "null" : tr.getMeasure()).append(',')
                   .append("\"rule_code\":").append(tr.getRuleCode() == null ? "null" : quote(tr.getRuleCode())).append(',')
                   .append("\"message\":").append(quote(tr.getMessage()))
                   .append('}');
            }
            out.append("],\"crop\":{")
               .append("\"pixel_box\":[").append(box.getX0()).append(',').append(box.getY0()).append(',')
               .append(box.getX1()).append(',').append(box.getY1()).append("],")
               .append("\"width\":").append(box.getWidth()).append(',')
               .append("\"height\":").append(box.getHeight()).append(',')
               .append("\"included_measures\":").append(crop.getIncludedMeasures()).append(',')
               .append("\"pixels_sha256\":").append(quote(crop.getPixelsSha256())).append(',')
               .append("\"png_sha256\":").append(quote(crop.getPngSha256())).append(',')
               .append("\"png_bytes_length\":").append(crop.getPngBytes().length)
               .append("}}");
        }
        out.append("],\"crop_distinct_png\":").append(distinctPng.size())
           .append(",\"crop_distinct_pixels\":").append(distinctPixels.size())
           .append(",\"crop_distinct_boxes\":").append(distinctBoxes.size())
           .append(",\"crop_png_hashes\":[");
        int k = 0;
        for (String s : distinctPng) {
            if (k++ > 0) out.append(',');
            out.append(quote(s));
        }
        out.append("],\"crop_boxes\":[");
        k = 0;
        for (String s : distinctBoxes) {
            if (k++ > 0) out.append(',');
            out.append(quote(s));
        }
        out.append(']');

        // Real engine code, no network: an evidence stub returns UNCERTAIN for
        // every REVIEWER and FINAL_REVIEW request, with the actual crop hash.
        Object result = engine.verify(
                page, manifest, line, context, new RuleCarry(), true,
                reviewerModel, finalModel,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                new DirectContinuation<S4VerificationOutcome>());
        if (!(result instanceof S4VerificationOutcome)) {
            throw new IllegalStateException("stub reviewer unexpectedly suspended or returned wrong type");
        }
        S4VerificationOutcome outcome = (S4VerificationOutcome) result;
        S4AuditLedger ledger = outcome.getLedger();
        List<String> collectedIds = redPoints.stream().map(RedPoint::getId).toList();
        List<String> engineIds = outcome.getInitialRedPoints().stream().map(RedPoint::getId).toList();
        Map<String, Integer> callStages = new TreeMap<>();
        for (EvidenceCall call : ledger.getCalls()) {
            callStages.merge(call.getStage(), 1, Integer::sum);
        }
        Map<String, Integer> attemptStages = new TreeMap<>();
        Map<String, Integer> attemptOutcomes = new TreeMap<>();
        for (S4AttemptRecord attempt : ledger.getAttempts()) {
            attemptStages.merge(attempt.getStage().getWire(), 1, Integer::sum);
            attemptOutcomes.merge(attempt.getOutcome(), 1, Integer::sum);
        }
        Map<String, Integer> pendingReasons = new TreeMap<>();
        for (PendingItem p : outcome.getPendingList()) {
            pendingReasons.merge(p.getReason(), 1, Integer::sum);
        }
        out.append(",\"engine\":{")
           .append("\"config\":{\"highest_reasoning_effort\":\"high\",\"max_calls\":8,\"max_review_rounds_before_final\":2,\"max_final_rounds\":1,\"low_confidence_below\":0.6,\"merge_iou_ratio\":0.5,\"neighbor_measures\":1,\"horizontal_pad_line_spacings\":2.0,\"vertical_pad_line_spacings\":2.0},")
           .append("\"red_points_match_collector\":").append(collectedIds.equals(engineIds)).append(',')
           .append("\"initial_red_points\":").append(outcome.getInitialRedPoints().size()).append(',')
           .append("\"calls\":").append(ledger.getCalls().size()).append(',')
           .append("\"call_stages\":").append(mapJson(callStages)).append(',')
           .append("\"attempts\":").append(ledger.getAttempts().size()).append(',')
           .append("\"attempt_stages\":").append(mapJson(attemptStages)).append(',')
           .append("\"attempt_outcomes\":").append(mapJson(attemptOutcomes)).append(',')
           .append("\"corrections\":").append(ledger.getCorrections().size()).append(',')
           .append("\"resolved_red_point_ids\":").append(ledger.getResolvedRedPointIds().size()).append(',')
           .append("\"rule_false_positive_violation_ids\":").append(ledger.getRuleFalsePositiveViolationIds().size()).append(',')
           .append("\"pending_count\":").append(outcome.getPendingList().size()).append(',')
           .append("\"pending_kinds\":").append(mapJson(countPendingKinds(outcome.getPendingList()))).append(',')
           .append("\"pending_reasons\":").append(mapJson(pendingReasons)).append(',')
           .append("\"violations_after\":").append(outcome.getViolations().size()).append(',')
           .append("\"working_line_changed\":").append(!outcome.getLine().equals(line)).append(',')
           .append("\"observations_unchanged\":").append(outcome.getLine().getObservations().equals(line.getObservations())).append(',')
           .append("\"budget_exhausted\":").append(outcome.getBudgetExhausted()).append(',')
           .append("\"fully_resolved\":").append(outcome.getFullyResolved()).append(',')
           .append("\"resolved_ids\":").append(stringArray(ledger.getResolvedRedPointIds())).append(',')
           .append("\"false_positive_ids\":").append(stringArray(ledger.getRuleFalsePositiveViolationIds())).append(',')
           .append("\"attempt_records\":[");
        for (int a = 0; a < ledger.getAttempts().size(); a++) {
            if (a > 0) out.append(',');
            appendAttempt(out, ledger.getAttempts().get(a));
        }
        out.append("],\"correction_records\":[");
        for (int c = 0; c < ledger.getCorrections().size(); c++) {
            if (c > 0) out.append(',');
            appendCorrection(out, ledger.getCorrections().get(c));
        }
        out.append("],\"pending_items\":[");
        for (int p = 0; p < outcome.getPendingList().size(); p++) {
            if (p > 0) out.append(',');
            appendPending(out, outcome.getPendingList().get(p));
        }
        out.append("],\"active_violations\":[");
        for (int v = 0; v < outcome.getViolations().size(); v++) {
            if (v > 0) out.append(',');
            appendViolation(out, outcome.getViolations().get(v));
        }
        out.append(']').append("}}");
    }

    private static void appendViolation(StringBuilder out, Violation v) {
        String details = v.getEvidence() == null ? null : v.getEvidence().getDetails();
        Object expected = v.getEvidence() == null ? null : v.getEvidence().getExpected();
        Object actual = v.getEvidence() == null ? null : v.getEvidence().getActual();
        out.append('{').append("\"id\":").append(quote(v.getId()))
           .append(",\"code\":").append(quote(v.getCode()))
           .append(",\"measure\":").append(v.getMeasure() == null ? "null" : v.getMeasure())
           .append(",\"severity\":").append(quote(v.getSeverity()))
           .append(",\"bbox_in_page\":").append(bboxJson(v.getBboxInPage()))
           .append(",\"message\":").append(quote(v.getMessage()))
           .append(",\"expected\":").append(value(expected))
           .append(",\"actual\":").append(value(actual))
           .append(",\"details\":").append(value(details))
           .append(",\"has_new_rule_marker\":")
           .append(details != null && details.contains("rule=accidental_observation_consistency"))
           .append('}');
    }

    private static void appendAttempt(StringBuilder out, S4AttemptRecord a) {
        out.append('{')
           .append("\"red_point_id\":").append(quote(a.getRedPointId())).append(',')
           .append("\"round\":").append(a.getRound()).append(',')
           .append("\"stage\":").append(quote(a.getStage().getWire())).append(',')
           .append("\"action\":").append(a.getAction() == null ? "null" : quote(a.getAction())).append(',')
           .append("\"accepted\":").append(a.getAccepted()).append(',')
           .append("\"outcome\":").append(quote(a.getOutcome())).append(',')
           .append("\"reason\":").append(a.getReason() == null ? "null" : quote(a.getReason())).append(',')
           .append("\"rejection\":").append(a.getRejection() == null ? "null" : quote(a.getRejection())).append(',')
           .append("\"correction_id\":").append(a.getCorrectionId() == null ? "null" : quote(a.getCorrectionId())).append(',')
           .append("\"call_index\":").append(a.getCallIndex())
           .append('}');
    }

    private static void appendCorrection(StringBuilder out, CorrectionRecord c) {
        out.append('{')
           .append("\"correction_id\":").append(quote(c.getCorrectionId())).append(',')
           .append("\"trigger\":").append(quote(c.getTrigger())).append(',')
           .append("\"event_id\":").append(c.getEventId() == null ? "null" : quote(c.getEventId())).append(',')
           .append("\"measure\":").append(c.getMeasure() == null ? "null" : c.getMeasure()).append(',')
           .append("\"bbox_in_page\":").append(bboxJson(c.getBboxInPage())).append(',')
           .append("\"revalidation_passed\":").append(c.getRevalidationPassed()).append(',')
           .append("\"before\":").append(quote(String.valueOf(c.getBefore()))).append(',')
           .append("\"after\":").append(quote(String.valueOf(c.getAfter()))).append(',')
           .append("\"reason\":").append(quote(c.getReason())).append(',')
           .append("\"evidence_crop_sha256\":")
           .append(c.getEvidenceCropSha256() == null ? "null" : quote(c.getEvidenceCropSha256())).append(',')
           .append("\"model_id\":").append(c.getModelId() == null ? "null" : quote(c.getModelId())).append(',')
           .append("\"reasoning_effort\":")
           .append(c.getReasoningEffort() == null ? "null" : quote(c.getReasoningEffort()))
           .append('}');
    }

    private static void appendPending(StringBuilder out, PendingItem p) {
        out.append('{')
           .append("\"id\":").append(quote(p.getId())).append(',')
           .append("\"kind\":").append(quote(p.getKind())).append(',')
           .append("\"measure\":").append(p.getMeasure() == null ? "null" : p.getMeasure()).append(',')
           .append("\"bbox_in_page\":").append(bboxJson(p.getBboxInPage())).append(',')
           .append("\"reason\":").append(quote(p.getReason())).append(',')
           .append("\"detail\":").append(p.getDetail() == null ? "null" : quote(p.getDetail()))
           .append('}');
    }

    private static String stringArray(List<String> values) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) b.append(',');
            b.append(quote(values.get(i)));
        }
        return b.append(']').toString();
    }

    private static Map<String, Integer> countPendingKinds(List<PendingItem> pending) {
        Map<String, Integer> out = new TreeMap<>();
        for (PendingItem p : pending) out.merge(p.getKind(), 1, Integer::sum);
        return out;
    }

    /**
     * Evidence-only deterministic reviewer. The two non-UNCERTAIN modes exist only to
     * exercise code paths that a hypothetical future reviewer proposal would enter; they
     * do not read the image and are not evidence of what any real model would decide.
     */
    private static final class ScriptedReviewer implements S4RedPointReviewer {
        private final String mode;

        private ScriptedReviewer(String mode) {
            this.mode = mode;
        }

        @Override
        public Object review(S4ReviewRequest request, Continuation<? super S4ReviewResult> continuation) {
            VerificationAction action = VerificationAction.UNCERTAIN;
            S4Patch patch = null;
            String reason;

            if (!"always_uncertain".equals(mode) && isObservationConsistencyGroup(request.getRedPoint())) {
                if ("fix_target_to_glyph".equals(mode)) {
                    PatchTarget target = mismatchedTarget(request.getLine());
                    if (target != null) {
                        RecognitionEvent e = target.event;
                        RecognitionEvent replacement = new RecognitionEvent(
                                e.getId(), e.getKind(), e.getStep(), target.expectedAlter, e.getOctave(),
                                e.getDuration(), e.getType(), e.getDots(), e.getRest(), e.getGrace(), e.getVoice(),
                                e.getStaff(), e.getOnset(), e.getTie(), e.getSlur(), e.getTuplet(), e.getNotehead(),
                                e.getFingerLeft(), e.getFingerRight(), e.getTech(), e.getBbox(), e.getConfidence());
                        action = VerificationAction.CORRECTED;
                        patch = new S4Patch.ReplaceEvent(target.measureNumber, e.getId(), replacement);
                    }
                } else if ("false_positive_new_rule".equals(mode)) {
                    action = VerificationAction.RULE_FALSE_POSITIVE;
                }
            }

            if (action == VerificationAction.CORRECTED) {
                reason = "evidence-only scripted stub: propose ReplaceEvent(alter -> glyph absolute alter); not a model decision";
            } else if (action == VerificationAction.RULE_FALSE_POSITIVE) {
                reason = "evidence-only scripted stub: mark observation-consistency R-04 group as rule false positive; not a model decision";
            } else {
                reason = "evidence-only stub: " + request.getStage().getWire() + " returns UNCERTAIN; no model called";
            }
            S4ReviewUsage usage = new S4ReviewUsage(
                    FIXED_TIME, 0L, 0, 0, null, STUB_RESPONSE_SHA,
                    "audit_stub_" + mode + "_" + request.getStage().getWire(),
                    null, false);
            return new S4ReviewResult(
                    action,
                    patch,
                    reason,
                    request.getCrop().getPngSha256(),
                    usage);
        }
    }

    private static boolean isObservationConsistencyGroup(RedPoint redPoint) {
        for (RedPointTrigger trigger : redPoint.getTriggers()) {
            String message = trigger.getMessage();
            if (message != null && message.contains("观察项 ") && message.contains("的印刷 ")) return true;
        }
        return false;
    }

    private static Integer expectedAlter(String glyph) {
        switch (glyph) {
            case "sharp": return 1;
            case "flat": return -1;
            case "natural": return 0;
            case "double_sharp": return 2;
            case "double_flat": return -2;
            default: return null;
        }
    }

    private static PatchTarget mismatchedTarget(LineResult line) {
        for (LineObservation observation : line.getObservations()) {
            if (!(observation instanceof AccidentalObservation)) continue;
            AccidentalObservation accidental = (AccidentalObservation) observation;
            if (accidental.getEventIds().size() != 1) continue;
            Integer expected = expectedAlter(accidental.getGlyph());
            if (expected == null) continue;
            for (RecognitionMeasure measure : line.getMeasures()) {
                for (RecognitionEvent event : measure.getEvents()) {
                    if (!event.getId().equals(accidental.getEventIds().get(0))) continue;
                    if (!"note".equals(event.getKind()) || event.getAlter() == null) return null;
                    if (!event.getAlter().equals(expected)) {
                        return new PatchTarget(measure.getNumber(), event, expected);
                    }
                }
            }
        }
        return null;
    }

    private static final class PatchTarget {
        private final int measureNumber;
        private final RecognitionEvent event;
        private final int expectedAlter;

        private PatchTarget(int measureNumber, RecognitionEvent event, int expectedAlter) {
            this.measureNumber = measureNumber;
            this.event = event;
            this.expectedAlter = expectedAlter;
        }
    }

    private static final class DirectContinuation<T> implements Continuation<T> {
        @Override
        public CoroutineContext getContext() {
            return EmptyCoroutineContext.INSTANCE;
        }

        @Override
        public void resumeWith(Object result) {
            // The evidence stub never suspends, so the engine returns directly.
        }
    }

    private static GrayPage toGray(BufferedImage image) {
        final int w = image.getWidth();
        final int h = image.getHeight();
        byte[] pixels = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                pixels[y * w + x] = (byte) image.getRaster().getSample(x, y, 0);
            }
        }
        return new GrayPage(w, h, pixels);
    }

    private static String systemSourceJson(PageManifest manifest) {
        return "{\"file_hash\":" + quote(manifest.getSource().getFileHash())
                + ",\"width_px\":" + manifest.getSource().getWidthPx()
                + ",\"height_px\":" + manifest.getSource().getHeightPx()
                + ",\"dpi\":" + manifest.getSource().getDpi() + "}";
    }

    private static String bboxJson(BBox b) {
        if (b == null) return "null";
        return "[" + b.getX0() + "," + b.getY0() + "," + b.getX1() + "," + b.getY1() + "]";
    }

    private static String mapJson(Map<String, Integer> map) {
        StringBuilder out = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (i++ > 0) out.append(',');
            out.append(quote(e.getKey())).append(':').append(e.getValue());
        }
        return out.append('}').toString();
    }

    private static String value(Object v) {
        if (v == null) return "null";
        if (v instanceof Number || v instanceof Boolean) return v.toString();
        return quote(v.toString());
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
