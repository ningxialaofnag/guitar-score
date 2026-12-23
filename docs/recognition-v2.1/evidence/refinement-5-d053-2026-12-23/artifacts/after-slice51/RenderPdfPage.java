import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.pdmodel.PDDocument;
import java.io.File;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

public class RenderPdfPage {
  public static void main(String[] args) throws Exception {
    try (PDDocument doc = Loader.loadPDF(new File(args[0]))) {
      PDFRenderer r = new PDFRenderer(doc);
      BufferedImage img = r.renderImageWithDPI(Integer.parseInt(args[1]), 600.0f, ImageType.GRAY);
      ImageIO.write(img, "png", new File(args[2]));
      System.out.println(img.getWidth()+"x"+img.getHeight());
    }
  }
}
