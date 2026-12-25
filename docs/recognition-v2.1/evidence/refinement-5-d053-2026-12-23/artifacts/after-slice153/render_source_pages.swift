import Foundation
import PDFKit
import AppKit

let args = CommandLine.arguments
guard args.count >= 4, let doc = PDFDocument(url: URL(fileURLWithPath: args[1])) else {
    fputs("usage: render pdf outdir scale\n", stderr); exit(2)
}
let out = args[2]; let scale = CGFloat(Double(args[3]) ?? 2.0)
try FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true)
for i in 0..<doc.pageCount {
    guard let page = doc.page(at: i) else { exit(3) }
    let b = page.bounds(for: .mediaBox)
    let w = Int((b.width * scale).rounded()), h = Int((b.height * scale).rounded())
    let cs = CGColorSpace(name: CGColorSpace.sRGB)!
    guard let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: cs, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { exit(4) }
    ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
    ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
    ctx.saveGState()
    ctx.scaleBy(x: scale, y: scale)
    page.draw(with: .mediaBox, to: ctx)
    ctx.restoreGState()
    guard let img = ctx.makeImage() else { exit(5) }
    let rep = NSBitmapImageRep(cgImage: img)
    guard let data = rep.representation(using: .png, properties: [:]) else { exit(6) }
    let name = String(format: "p%03d.png", i + 1)
    try data.write(to: URL(fileURLWithPath: out).appendingPathComponent(name))
    print(name, w, h, String(format: "%.2f", b.width), String(format: "%.2f", b.height))
}
