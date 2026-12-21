import java.nio.file.*;
import com.guitarscore.core.llmomr.*;
var initAttrs = new DraftAttributes(1, 2, 2, "G", 2, -1);
var original = DraftJson.INSTANCE.parseSystem(Files.readString(Path.of("docs/quality/evidence/R213/runs/p01/final-draft.json")));
var originalReport = ScoreValidator.INSTANCE.validate(original.getMeasures(), 1, initAttrs, original.getUncertainties());
var originalCounts = new java.util.TreeMap<String,Integer>();
for (var it : originalReport.getIssues()) originalCounts.merge(it.getCode(), 1, Integer::sum);
System.out.println("R213_REPLAY original_validator_issues=" + originalReport.getIssues().size() + " by_code=" + originalCounts);
var derived = DraftJson.INSTANCE.parseSystem(Files.readString(Path.of("docs/quality/evidence/R213/diagnostics/root-cause-41/counterfactual-with-initial-start-attributes.json")));
var derivedReport = ScoreValidator.INSTANCE.validate(derived.getMeasures(), 1, initAttrs, derived.getUncertainties());
var derivedCounts = new java.util.TreeMap<String,Integer>();
for (var it : derivedReport.getIssues()) derivedCounts.merge(it.getCode(), 1, Integer::sum);
System.out.println("R213_REPLAY counterfactual_validator_issues=" + derivedReport.getIssues().size() + " by_code=" + derivedCounts);
System.out.println("R213_REPLAY uncertainty_count=" + derived.getUncertainties().size());
/exit
