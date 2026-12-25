import Foundation
import Vision
import AppKit

let args = CommandLine.arguments
guard args.count >= 3 else { fputs("usage: ocr image out.json\n", stderr); exit(2) }
let url = URL(fileURLWithPath: args[1])
guard let img = NSImage(contentsOf: url), let tiff = img.tiffRepresentation, let rep = NSBitmapImageRep(data: tiff), let cg = rep.cgImage else { exit(3) }
let request = VNRecognizeTextRequest()
request.recognitionLevel = .accurate
request.usesLanguageCorrection = true
request.recognitionLanguages = ["zh-Hans", "en-US"]
request.minimumTextHeight = 0.005
let handler = VNImageRequestHandler(cgImage: cg, options: [:])
try handler.perform([request])
var rows: [[String: Any]] = []
for obs in request.results ?? [] {
  guard let cand = obs.topCandidates(1).first else { continue }
  let b = obs.boundingBox
  let x0 = Int((b.origin.x * CGFloat(cg.width)).rounded())
  let y0 = Int(((1 - b.origin.y - b.height) * CGFloat(cg.height)).rounded())
  let x1 = Int((b.maxX * CGFloat(cg.width)).rounded())
  let y1 = Int(((1 - b.origin.y) * CGFloat(cg.height)).rounded())
  rows.append(["text": cand.string, "confidence": cand.confidence, "bbox_px": [x0,y0,x1,y1]])
}
rows.sort { ($0["bbox_px"] as! [Int])[1] < ($1["bbox_px"] as! [Int])[1] }
let data = try JSONSerialization.data(withJSONObject: ["image_size":[cg.width,cg.height],"items":rows], options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes])
try data.write(to: URL(fileURLWithPath: args[2]))
print("rows", rows.count)
