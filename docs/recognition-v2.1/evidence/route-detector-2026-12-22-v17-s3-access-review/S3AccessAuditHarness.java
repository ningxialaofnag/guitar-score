import com.guitarscore.core.recognition.ValidationContext;
import com.guitarscore.core.recognition.contracts.LineAttributes;
import com.guitarscore.core.recognition.contracts.LineResult;
import com.guitarscore.core.recognition.contracts.Violation;
import com.guitarscore.core.recognition.contracts.ViolationEvidence;
import com.guitarscore.core.recognition.identify.LineResultParser;
import com.guitarscore.core.recognition.validate.RecognitionRuleValidator;
import com.guitarscore.core.recognition.validate.RuleCarry;
import com.guitarscore.core.recognition.validate.RuleConfig;
import com.guitarscore.core.recognition.validate.RuleLineOutcome;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Evidence-only harness: calls the shipped JVM/KMP LineResultParser and
 * RecognitionRuleValidator without editing either. It emits one JSON object
 * per input file. Modes:
 *   self0final  - the most favorable self-consistent caller context:
 *                 pageIndex from system_id, expectedStartMeasure=0,
 *                 initialAttributes copied from the same LineResult,
 *                 previousLineEndAttributes=null, empty carry, final line.
 *   start1control - same, except expectedStartMeasure=1. This is a deliberate
 *                 counterfactual sensitivity control, NOT a truth context.
 */
public final class S3AccessAuditHarness {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("usage: S3AccessAuditHarness <self0final|start1control> <line-result.json>...");
        }
        final String mode = args[0];
        final int expectedStart;
        if ("self0final".equals(mode)) {
            expectedStart = 0;
        } else if ("start1control".equals(mode)) {
            expectedStart = 1;
        } else {
            throw new IllegalArgumentException("unknown mode: " + mode);
        }
        final LineResultParser parser = LineResultParser.INSTANCE;
        final RecognitionRuleValidator validator = new RecognitionRuleValidator(new RuleConfig());
        for (int i = 1; i < args.length; i++) {
            final Path path = Path.of(args[i]);
            final LineResult result = parser.parse(Files.readString(path, StandardCharsets.UTF_8), 2_000_000);
            final String sid = result.getSystemId();
            final int pageIndex = Integer.parseInt(sid.substring(1, 4));
            final LineAttributes attrs = new LineAttributes(
                    result.getClef(), result.getKey(), result.getTime());
            final ValidationContext context = new ValidationContext(pageIndex, expectedStart, attrs, null);
            final RuleLineOutcome outcome = validator.validateLine(
                    result, context, new RuleCarry(), true);
            final StringBuilder out = new StringBuilder();
            out.append('{')
               .append("\"file\":").append(quote(path.toString())).append(',')
               .append("\"system_id\":").append(quote(sid)).append(',')
               .append("\"mode\":").append(quote(mode)).append(',')
               .append("\"page_index\":").append(pageIndex).append(',')
               .append("\"expected_start_measure\":").append(expectedStart).append(',')
               .append("\"context_initial_attributes_source\":\"result_self_attributes\",")
               .append("\"context_previous_line_end_attributes\":null,")
               .append("\"carry_in_open_ties\":0,\"carry_in_open_slurs\":0,\"is_final_line\":true,")
               .append("\"carry_out_open_ties\":").append(outcome.getCarry().getOpenTies().size()).append(',')
               .append("\"carry_out_open_slurs\":").append(outcome.getCarry().getOpenSlurs()).append(',')
               .append("\"violation_count\":").append(outcome.getViolations().size()).append(',')
               .append("\"violations\":[");
            final List<Violation> violations = outcome.getViolations();
            for (int j = 0; j < violations.size(); j++) {
                if (j > 0) out.append(',');
                Violation v = violations.get(j);
                ViolationEvidence e = v.getEvidence();
                out.append('{')
                   .append("\"id\":").append(quote(v.getId())).append(',')
                   .append("\"code\":").append(quote(v.getCode())).append(',')
                   .append("\"severity\":").append(quote(v.getSeverity())).append(',')
                   .append("\"measure\":").append(v.getMeasure() == null ? "null" : v.getMeasure()).append(',')
                   .append("\"message\":").append(quote(v.getMessage())).append(',')
                   .append("\"expected\":").append(value(e.getExpected())).append(',')
                   .append("\"actual\":").append(value(e.getActual())).append(',')
                   .append("\"details\":").append(value(e.getDetails()))
                   .append('}');
            }
            out.append("]}");
            System.out.println(out);
        }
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

    private static String value(Object v) {
        if (v == null) return "null";
        if (v instanceof Number || v instanceof Boolean) return v.toString();
        return quote(v.toString());
    }
}
