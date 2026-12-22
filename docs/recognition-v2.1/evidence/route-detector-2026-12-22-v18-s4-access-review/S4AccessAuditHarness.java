import com.guitarscore.core.recognition.ModelProfile;
import com.guitarscore.core.recognition.ValidationContext;
import com.guitarscore.core.recognition.VerificationAction;
import com.guitarscore.core.recognition.contracts.BBox;
import com.guitarscore.core.recognition.contracts.EvidenceCall;
import com.guitarscore.core.recognition.contracts.LineAttributes;
import com.guitarscore.core.recognition.contracts.LineResult;
import com.guitarscore.core.recognition.contracts.PageManifest;
import com.guitarscore.core.recognition.contracts.PendingItem;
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
 * Evidence-only S4 access harness. It uses the shipped JVM/KMP code:
 *   LineResultParser -> RecognitionRuleValidator -> RedPointCollector
 *   -> EvidenceCropPlanner -> S4VerificationEngine (with an injected deterministic
 *   "always UNCERTAIN" reviewer stub, no network/model calls).
 *
 * It never edits production code or the supplied manifests/line results.
 * The real page raster is re-rendered with the shipped PDFBox dependency at
 * manifest.renderDpi/pageIndex and must have manifest.source dimensions.
 */
public final class S4AccessAuditHarness {
    private static final String FIXED_TIME = "2026-12-22T00:00:00Z";
    private static final String STUB_RESPONSE_SHA = "a".repeat(64);
    private static final String ZERO_SHA = "0".repeat(64);

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            throw new IllegalArgumentException(
                    "usage: S4AccessAuditHarness <pdf> <pageIndex> <manifest.json> <line-result.json>...");
        }
        Path pdf = Path.of(args[0]);
        int pageIndex = Integer.parseInt(args[1]);
        Path manifestPath = Path.of(args[2]);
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
        final S4VerificationEngine engine = new S4VerificationEngine(
                new AlwaysUncertainReviewer(), s4Config, () -> FIXED_TIME, validator);

        List<LineResult> lines = new ArrayList<>();
        List<String> lineFiles = new ArrayList<>();
        for (int i = 3; i < args.length; i++) {
            Path linePath = Path.of(args[i]);
            lines.add(parser.parse(Files.readString(linePath, StandardCharsets.UTF_8), 2_000_000));
            lineFiles.add(linePath.getFileName().toString());
        }

        final StringBuilder out = new StringBuilder();
        out.append('{')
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
            out.append('{').append("\"id\":").append(quote(v.getId()))
               .append(",\"code\":").append(quote(v.getCode()))
               .append(",\"measure\":").append(v.getMeasure() == null ? "null" : v.getMeasure())
               .append(",\"severity\":").append(quote(v.getSeverity())).append('}');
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
                   .append("\"rule_code\":").append(tr.getRuleCode() == null ? "null" : quote(tr.getRuleCode()))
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
        out.append(",\"engine_stub\":{")
           .append("\"stub\":\"always_uncertain_no_network\",")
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
           .append("\"budget_exhausted\":").append(outcome.getBudgetExhausted()).append(',')
           .append("\"fully_resolved\":").append(outcome.getFullyResolved())
           .append("}}");
    }

    private static Map<String, Integer> countPendingKinds(List<PendingItem> pending) {
        Map<String, Integer> out = new TreeMap<>();
        for (PendingItem p : pending) out.merge(p.getKind(), 1, Integer::sum);
        return out;
    }

    private static final class AlwaysUncertainReviewer implements S4RedPointReviewer {
        @Override
        public Object review(S4ReviewRequest request, Continuation<? super S4ReviewResult> continuation) {
            S4ReviewUsage usage = new S4ReviewUsage(
                    FIXED_TIME, 0L, 0, 0, null, STUB_RESPONSE_SHA,
                    request.getStage() == S4ReviewStage.FINAL_REVIEW ? "audit_stub_final" : "audit_stub_review",
                    null, false);
            return new S4ReviewResult(
                    VerificationAction.UNCERTAIN,
                    null,
                    request.getStage() == S4ReviewStage.FINAL_REVIEW
                            ? "evidence-only stub: final review returns UNCERTAIN; no model called"
                            : "evidence-only stub: reviewer returns UNCERTAIN; no model called",
                    request.getCrop().getPngSha256(),
                    usage);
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
