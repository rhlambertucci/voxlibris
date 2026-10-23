// Descartável: Android API 35+ via app_process, sob UID shell, sem ciclo de vida de app.
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageTextContent;
import android.os.ParcelFileDescriptor;
import android.os.Build;
import android.graphics.RectF;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class Extract {
  public static void main(String[] args) throws Exception {
    long start=System.nanoTime();
    JSONObject root=new JSONObject(); root.put("engine","Android PdfRenderer");
    root.put("sdk",Build.VERSION.SDK_INT); root.put("model",Build.MODEL);
    root.put("execution","app_process / UID shell; not an installed application");
    JSONArray pages=new JSONArray();
    try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(new File(args[0]),ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer pdf=new PdfRenderer(fd)) {
      for(int n=0;n<pdf.getPageCount();n++) {
        try(PdfRenderer.Page page=pdf.openPage(n)) {
          JSONObject p=new JSONObject(); p.put("page",n+1);p.put("width",page.getWidth());p.put("height",page.getHeight());
          JSONArray items=new JSONArray(); StringBuilder text=new StringBuilder(); int i=0;
          for(PdfPageTextContent content:page.getTextContents()) {
            JSONObject item=new JSONObject();item.put("index",i++);item.put("text",content.getText());
            JSONArray bounds=new JSONArray();
            for(RectF r:content.getBounds()) {JSONArray b=new JSONArray();b.put(r.left);b.put(r.top);b.put(r.right);b.put(r.bottom);bounds.put(b);}
            item.put("bounds",bounds);items.put(item);text.append(content.getText()).append('\n');
          }
          p.put("items",items);p.put("text",text.toString());pages.put(p);
        }
      }
    }
    root.put("pages",pages);root.put("elapsedMs",(System.nanoTime()-start)/1e6);
    try(Writer writer=new OutputStreamWriter(new FileOutputStream(args[1]),StandardCharsets.UTF_8)){writer.write(root.toString(2));}
    System.out.println("Extracted "+pages.length()+" pages");
  }
}
