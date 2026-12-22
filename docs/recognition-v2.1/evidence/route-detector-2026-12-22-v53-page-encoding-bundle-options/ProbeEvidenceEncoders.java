import com.guitarscore.core.recognition.contracts.CorrectionRecord;
import com.guitarscore.core.recognition.contracts.EvidenceTotals;
import com.guitarscore.core.recognition.contracts.LineResult;
import com.guitarscore.core.recognition.contracts.RecognitionEvidence;
import com.guitarscore.core.recognition.evidence.RecognitionEvidenceBundle;
import com.guitarscore.core.recognition.evidence.RecognitionEvidenceBundleBuilder;
import com.guitarscore.core.recognition.evidence.RecognitionEvidenceJson;
import com.guitarscore.core.recognition.identify.LineResultParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v53 read-only probe of the ALREADY INSTALLED single-line KMP evidence encoder
 * and bundle builder. All inputs are synthetic in-memory values plus the two
 * synthetic 1.1 lines from v52. This file does not implement or call a page
 * result encoder, page finalizer, or page-bundle builder.
 *
 * stdout is TSV: case, then key=value pairs in a fixed order. audit_page_encoding_options_v53.py
 * runs this in two separate JVMs and compares the captured output.
 */
public final class ProbeEvidenceEncoders {
    private static final String SOURCE = "e".repeat(64);
    private static final String CACHE_POLICY = "v53-probe-only";
    private static final String AT = "2026-12-22T09:00:00Z";

    private static String sha(String text) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (byte b : digest) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    private static CorrectionRecord correction(Object before) {
        return new CorrectionRecord(
                "v53-corr-1", 1, "rule_violation", "v53-n1", 0, null,
                before, null, "synthetic v53 probe", null, null, null, AT, true);
    }

    private static RecognitionEvidence evidence(Object before) {
        return new RecognitionEvidence(
                0, "p000", SOURCE, "s1-v53-probe", CACHE_POLICY,
                List.of(), List.of(), List.of(), List.of(correction(before)),
                List.of(), new EvidenceTotals(10L, 0, 0, 0, null), null,
                "recognition.evidence/1.0");
    }

    private static void row(String caseId, Map<String, String> values) {
        List<String> columns = new ArrayList<>();
        columns.add(caseId);
        for (Map.Entry<String, String> e : values.entrySet()) {
            columns.add(e.getKey() + "=" + e.getValue());
        }
        System.out.println(String.join("\t", columns));
    }

    private static String bundleValue(RecognitionEvidenceBundle bundle, String key) {
        if ("bundleVersion".equals(key)) return bundle.getBundleVersion();
        if ("bundleSha256".equals(key)) return bundle.getBundleSha256();
        if ("evidenceSha256".equals(key)) return bundle.getEvidenceSha256();
        if ("resultJsonSha256".equals(key)) return String.valueOf(bundle.getResultJsonSha256());
        if ("lineFingerprint".equals(key)) return bundle.getLineFingerprint();
        throw new IllegalArgumentException(key);
    }

    public static void main(String[] args) throws Exception {
        // 1) Two semantically equal DTOs whose only difference is the insertion
        // order of a Map allowed by the existing correction.schema before/after.
        Map<String, Object> ascending = new LinkedHashMap<>();
        ascending.put("type", "note");
        ascending.put("alter", 1);
        Map<String, Object> descending = new LinkedHashMap<>();
        descending.put("alter", 1);
        descending.put("type", "note");
        RecognitionEvidence evidenceAscending = evidence(ascending);
        RecognitionEvidence evidenceDescending = evidence(descending);
        String jsonAscending = RecognitionEvidenceJson.INSTANCE.encode(evidenceAscending);
        String jsonDescending = RecognitionEvidenceJson.INSTANCE.encode(evidenceDescending);
        Map<String, String> mapOrder = new LinkedHashMap<>();
        mapOrder.put("beforeMapEquals", String.valueOf(ascending.equals(descending)));
        mapOrder.put("dtoEquals", String.valueOf(evidenceAscending.equals(evidenceDescending)));
        mapOrder.put("encodedEqual", String.valueOf(jsonAscending.equals(jsonDescending)));
        mapOrder.put("ascendingLen", String.valueOf(jsonAscending.length()));
        mapOrder.put("descendingLen", String.valueOf(jsonDescending.length()));
        mapOrder.put("ascendingSha256", sha(jsonAscending));
        mapOrder.put("descendingSha256", sha(jsonDescending));
        row("MAP_INSERTION_ORDER", mapOrder);

        // 2) The single-line builder accepts an opaque "{}" result when the
        // caller-supplied evidence hash matches it. The line is never compared
        // with the result text. Both distinct parsed synthetic lines are accepted
        // with the same evidence and the same opaque result.
        if (args.length != 2) throw new IllegalArgumentException("need two v52 line JSON paths");
        LineResult line1 = LineResultParser.INSTANCE.parse(
                Files.readString(Path.of(args[0]), StandardCharsets.UTF_8), 1_000_000);
        LineResult line2 = LineResultParser.INSTANCE.parse(
                Files.readString(Path.of(args[1]), StandardCharsets.UTF_8), 1_000_000);
        String opaque = "{}";
        String opaqueSha = sha(opaque);
        RecognitionEvidence opaqueEvidence = new RecognitionEvidence(
                0, "p000", SOURCE, "s1-v53-probe", CACHE_POLICY,
                List.of(), List.of(), List.of(), List.of(), List.of(),
                new EvidenceTotals(10L, 0, 0, 0, null), opaqueSha,
                "recognition.evidence/1.0");
        RecognitionEvidenceBundle bundle1 = RecognitionEvidenceBundleBuilder.INSTANCE
                .build(opaqueEvidence, line1, opaque);
        RecognitionEvidenceBundle bundle2 = RecognitionEvidenceBundleBuilder.INSTANCE
                .build(opaqueEvidence, line2, opaque);
        Map<String, String> opaqueResult = new LinkedHashMap<>();
        opaqueResult.put("resultText", opaque);
        opaqueResult.put("resultSha256", opaqueSha);
        opaqueResult.put("line1SystemId", line1.getSystemId());
        opaqueResult.put("line2SystemId", line2.getSystemId());
        opaqueResult.put("line1Accepted", "true");
        opaqueResult.put("line2Accepted", "true");
        opaqueResult.put("lineFingerprintsDiffer", String.valueOf(
                !bundle1.getLineFingerprint().equals(bundle2.getLineFingerprint())));
        opaqueResult.put("fileNames", String.join(",", bundle1.getFiles().stream()
                .map(f -> f.getName()).toList()));
        opaqueResult.put("evidenceActuallyContainsLine1Id", String.valueOf(
                bundle1.file("evidence.json").getContent().contains(line1.getSystemId())));
        opaqueResult.put("evidenceActuallyContainsLine1EventId", String.valueOf(
                bundle1.file("evidence.json").getContent().contains("s01-n1")));
        opaqueResult.put("resultIsLineSerialization", "false (opaque {})");
        row("OPAQUE_RESULT_ACCEPTED", opaqueResult);

        // 3) With the same opaque result, a different declared result hash is
        // rejected. This shows which check exists: hash agreement, not content.
        Map<String, String> mismatch = new LinkedHashMap<>();
        try {
            RecognitionEvidence wrongDeclared = new RecognitionEvidence(
                    0, "p000", SOURCE, "s1-v53-probe", CACHE_POLICY,
                    List.of(), List.of(), List.of(), List.of(), List.of(),
                    new EvidenceTotals(10L, 0, 0, 0, null), sha("other"),
                    "recognition.evidence/1.0");
            RecognitionEvidenceBundleBuilder.INSTANCE.build(wrongDeclared, line1, opaque);
            mismatch.put("rejected", "false");
            mismatch.put("exceptionClass", "-");
        } catch (IllegalArgumentException expected) {
            mismatch.put("rejected", "true");
            mismatch.put("exceptionClass", expected.getClass().getName());
        }
        mismatch.put("lineFingerprintComputedEvenWhenResultOpaque", String.valueOf(
                bundle1.getLineFingerprint().length() == 64));
        mismatch.put("bundleShaDependsOnLineFingerprint", String.valueOf(
                !bundle1.getBundleSha256().equals(bundle2.getBundleSha256())));
        row("HASH_MISMATCH_REJECTED", mismatch);
    }
}
