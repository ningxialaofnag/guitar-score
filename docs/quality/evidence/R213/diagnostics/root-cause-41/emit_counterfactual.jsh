import java.nio.file.*;
import com.guitarscore.core.llmomr.*;
var initAttrs = new DraftAttributes(1, 2, 2, "G", 2, -1);
var derived = DraftJson.INSTANCE.parseSystem(Files.readString(Path.of("docs/quality/evidence/R213/diagnostics/root-cause-41/counterfactual-with-initial-start-attributes.json")));
var xml = MusicXmlEmitter.INSTANCE.emit("R213 counterfactual diagnostic only", initAttrs, derived.getMeasures());
Files.writeString(Path.of("docs/quality/evidence/R213/diagnostics/root-cause-41/counterfactual-with-initial-start-attributes.musicxml"), xml);
System.out.println("R213_REPLAY emitted_counterfactual_xml_length=" + xml.length());
/exit
