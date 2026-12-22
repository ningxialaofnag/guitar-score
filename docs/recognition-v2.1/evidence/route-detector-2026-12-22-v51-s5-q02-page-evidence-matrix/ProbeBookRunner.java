import com.guitarscore.core.recognition.contracts.EvidenceTotals;
import com.guitarscore.core.recognition.contracts.RecognitionEvidence;
import com.guitarscore.core.recognition.evidence.BookCheckpoint;
import com.guitarscore.core.recognition.evidence.BookPageKeys;
import com.guitarscore.core.recognition.evidence.BookPageSpec;
import com.guitarscore.core.recognition.evidence.BookPageTask;
import com.guitarscore.core.recognition.evidence.BookRunReport;
import com.guitarscore.core.recognition.evidence.BookCheckpointStore;
import com.guitarscore.core.recognition.evidence.InMemoryBookCheckpointStore;
import com.guitarscore.core.recognition.evidence.PageRecognitionArtifact;
import com.guitarscore.core.recognition.evidence.RecognitionBookRunner;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlinx.coroutines.BuildersKt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * v51 read-only probe of the already compiled KMP RecognitionBookRunner.
 * Synthetic in-memory records only. No KMP source, contract, storage or product
 * code is changed; this harness does not implement a page finalizer.
 */
public final class ProbeBookRunner {
    private static final String SOURCE = "e".repeat(64);
    private static final String OTHER = "f".repeat(64);
    private static final String PREPROCESS = "s1-test/0.2";
    private static final String CACHE_POLICY = "v21-403/1";
    private static final String EVIDENCE_SCHEMA = "recognition.evidence/1.0";
    private static final String CLOCK = "2026-12-22T09:00:00Z";
    private static final String VALID_A = "{\"lines\":[{\"systemId\":\"p000-s01\",\"events\":[]}]}";
    private static final String VALID_B = "{\"lines\":[{\"systemId\":\"p000-s01\",\"events\":[{\"id\":\"n1\"}]}]}";

    private static final class Outcome {
        final BookRunReport report;
        final int taskCalls;
        Outcome(BookRunReport report, int taskCalls) {
            this.report = report;
            this.taskCalls = taskCalls;
        }
    }

    private static String sha(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x & 0xff));
            return b.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static BookPageSpec spec(int index, String pageId) {
        return new BookPageSpec(index, pageId, sha("input-" + index));
    }

    private static RecognitionEvidence evidence(
            int pageIndex, String pageId, String sourceHash, String preprocessVersion,
            String resultHash, String schemaVersion, long totalsWallMs) {
        return new RecognitionEvidence(
                pageIndex, pageId, sourceHash, preprocessVersion, CACHE_POLICY,
                List.of(), List.of(), List.of(), List.of(), List.of(),
                new EvidenceTotals(totalsWallMs, 0, 0, 0, null), resultHash, schemaVersion);
    }

    private static RecognitionEvidence baseEvidence(int pageIndex, String pageId, String resultJson) {
        return evidence(pageIndex, pageId, SOURCE, PREPROCESS, sha(resultJson), EVIDENCE_SCHEMA, 10L);
    }

    private static PageRecognitionArtifact artifact(
            int pageIndex, String pageId, String resultJson, RecognitionEvidence evidence) {
        return new PageRecognitionArtifact(pageIndex, pageId, resultJson, evidence, null, 10L);
    }

    private static Outcome execute(
            String runKey, List<BookPageSpec> specs, Function<BookPageSpec, PageRecognitionArtifact> factory)
            throws InterruptedException {
        AtomicInteger calls = new AtomicInteger();
        BookPageTask task = new BookPageTask() {
            @Override
            public Object run(BookPageSpec spec, Continuation<? super PageRecognitionArtifact> completion) {
                calls.incrementAndGet();
                return factory.apply(spec);
            }
        };
        InMemoryBookCheckpointStore store = new InMemoryBookCheckpointStore();
        RecognitionBookRunner runner = new RecognitionBookRunner(task, store, () -> CLOCK);
        BookRunReport report = BuildersKt.runBlocking(
                EmptyCoroutineContext.INSTANCE,
                (scope, completion) -> runner.run(runKey, specs, completion));
        return new Outcome(report, calls.get());
    }

    private static Outcome single(String caseId, BookPageSpec spec, PageRecognitionArtifact value)
            throws InterruptedException {
        return execute("book-" + caseId.toLowerCase(), List.of(spec), ignored -> value);
    }

    private static String joinInts(List<Integer> xs) {
        if (xs.isEmpty()) return "-";
        List<String> s = new ArrayList<>();
        for (Integer x : xs) s.add(String.valueOf(x));
        return String.join(",", s);
    }

    private static void emit(String caseId, Outcome o) {
        BookRunReport r = o.report;
        String failure = "-";
        if (!r.getFailedPages().isEmpty()) {
            var f = r.getFailedPages().get(0);
            failure = f.getPageIndex() + "\t" + f.getErrorType() + "\t" + f.getMessage().replace("\t", " ").replace("\r", " ").replace("\n", " ");
        } else {
            failure = "-\t-\t-";
        }
        System.out.println(String.join("\t",
                caseId,
                String.valueOf(r.getAllCompleted()),
                joinInts(r.getCompletedPages()),
                joinInts(r.getResumedPages()),
                joinInts(r.getRanPages()),
                String.valueOf(r.getFailedPages().size()),
                failure,
                String.valueOf(o.taskCalls)));
    }

    public static void main(String[] args) throws Exception {
        BookPageSpec s0 = spec(0, "p000");

        // B0: sanity baseline, matching result/evidence binding.
        emit("B0", single("B0", s0, artifact(0, "p000", VALID_A, baseEvidence(0, "p000", VALID_A))));

        // N01-N03: checks already present in RecognitionBookRunner.
        emit("N01", single("N01", s0, artifact(1, "p001", VALID_A,
                evidence(1, "p001", SOURCE, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L))));
        emit("N02", single("N02", s0, artifact(0, "p999", VALID_A, baseEvidence(0, "p999", VALID_A))));
        emit("N03", single("N03", s0, artifact(0, "p000", VALID_A,
                evidence(1, "p000", SOURCE, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L))));

        // N04-N08: artifact page identity is right; evidence identity/hash disagrees.
        emit("N04", single("N04", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p999", SOURCE, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L))));
        emit("N05", single("N05", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", OTHER, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L))));
        emit("N06", single("N06", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, "s1-other/9.9", sha(VALID_A), EVIDENCE_SCHEMA, 10L))));
        emit("N07", single("N07", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, PREPROCESS, OTHER, EVIDENCE_SCHEMA, 10L))));
        emit("N08", single("N08", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, PREPROCESS, null, EVIDENCE_SCHEMA, 10L))));

        // N09-N11: result bytes are not parsed/validated as a page result.
        emit("N09", single("N09", s0, artifact(0, "p000", "not-json",
                evidence(0, "p000", SOURCE, PREPROCESS, sha("not-json"), EVIDENCE_SCHEMA, 10L))));
        emit("N10", single("N10", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, PREPROCESS, sha(VALID_B), EVIDENCE_SCHEMA, 10L))));
        emit("N11", single("N11", s0, artifact(0, "p000", "{}",
                evidence(0, "p000", SOURCE, PREPROCESS, sha("{}"), EVIDENCE_SCHEMA, 10L))));

        // N12-N14: evidence schema/hash syntax and accounting consistency.
        emit("N12", single("N12", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, PREPROCESS, sha(VALID_A), "recognition.evidence/9.9", 10L))));
        emit("N13", single("N13", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", "not-a-sha256", PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L))));
        emit("N14", single("N14", s0, artifact(0, "p000", VALID_A,
                evidence(0, "p000", SOURCE, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 999L))));

        // N15: two requested pages; page 1 artifact claims p001 but its evidence carries p000 identity/source.
        BookPageSpec s1 = spec(1, "p001");
        PageRecognitionArtifact a0 = artifact(0, "p000", VALID_A, baseEvidence(0, "p000", VALID_A));
        PageRecognitionArtifact a1 = artifact(1, "p001", VALID_B,
                evidence(1, "p000", SOURCE, PREPROCESS, sha(VALID_B), EVIDENCE_SCHEMA, 10L));
        Outcome two = execute("book-n15", Arrays.asList(s0, s1), s -> s.getPageIndex() == 0 ? a0 : a1);
        emit("N15", two);

        // N16: resume path trusts a pre-existing checkpoint entry with mismatched evidence pageId.
        BookPageSpec rs0 = spec(0, "p000");
        String runKey = "book-n16";
        String key = BookPageKeys.INSTANCE.key(runKey, rs0);
        PageRecognitionArtifact bad = artifact(0, "p000", VALID_A,
                evidence(0, "p999", SOURCE, PREPROCESS, sha(VALID_A), EVIDENCE_SCHEMA, 10L));
        InMemoryBookCheckpointStore seeded = new InMemoryBookCheckpointStore();
        Map<String, PageRecognitionArtifact> completed = new LinkedHashMap<>();
        completed.put(key, bad);
        Map<String, com.guitarscore.core.recognition.evidence.BookPageFailure> failures = new LinkedHashMap<>();
        seeded.save(new BookCheckpoint(runKey, completed, failures, CLOCK));
        AtomicInteger calls = new AtomicInteger();
        BookPageTask shouldNotRun = new BookPageTask() {
            @Override
            public Object run(BookPageSpec spec, Continuation<? super PageRecognitionArtifact> completion) {
                calls.incrementAndGet();
                return bad;
            }
        };
        RecognitionBookRunner resumedRunner = new RecognitionBookRunner(shouldNotRun, seeded, () -> CLOCK);
        BookRunReport resumed = BuildersKt.runBlocking(
                EmptyCoroutineContext.INSTANCE,
                (scope, completion) -> resumedRunner.run(runKey, List.of(rs0), completion));
        emit("N16", new Outcome(resumed, calls.get()));
    }
}
