import com.guitarscore.core.recognition.contracts.LineResult;
import com.guitarscore.core.recognition.contracts.LineObservation;
import com.guitarscore.core.recognition.contracts.RecognitionMeasure;
import com.guitarscore.core.recognition.contracts.RecognitionEvent;
import com.guitarscore.core.recognition.contracts.Uncertainty;
import com.guitarscore.core.recognition.identify.LineResultParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only v52 fixture shape check: parse two synthetic LineResult 1.1
 * documents with the already installed KMP parser. No file is written.
 * Output is one TSV row per input path:
 * basename, systemId, schemaVersion, cropSha256, eventIds, uncertaintyIds,
 * observationIds, observationKinds.
 */
public final class ParseFixtureLines {
    private static String join(List<String> values) {
        return values.isEmpty() ? "-" : String.join(",", values);
    }

    public static void main(String[] args) throws Exception {
        for (String arg : args) {
            Path path = Path.of(arg);
            String json = Files.readString(path, StandardCharsets.UTF_8);
            LineResult parsed = LineResultParser.INSTANCE.parse(json, 1_000_000);
            List<String> events = new ArrayList<>();
            for (RecognitionMeasure measure : parsed.getMeasures()) {
                for (RecognitionEvent event : measure.getEvents()) events.add(event.getId());
            }
            List<String> uncertainties = new ArrayList<>();
            for (Uncertainty uncertainty : parsed.getUncertainties()) uncertainties.add(uncertainty.getId());
            List<String> observationIds = new ArrayList<>();
            List<String> observationKinds = new ArrayList<>();
            for (LineObservation observation : parsed.getObservations()) {
                observationIds.add(observation.getId());
                observationKinds.add(observation.getKind());
            }
            System.out.println(String.join("\t",
                    path.getFileName().toString(),
                    parsed.getSystemId(),
                    parsed.getSchemaVersion(),
                    parsed.getCropSha256(),
                    join(events),
                    join(uncertainties),
                    join(observationIds),
                    join(observationKinds)));
        }
    }
}
