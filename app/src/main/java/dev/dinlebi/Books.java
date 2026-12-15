package dev.dinlebi;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

final class Books {
  static File folder(Context c, String id) {
    if (!id.matches("[a-f0-9]{64}")) throw new IllegalArgumentException();
    return new File(c.getFilesDir(), id);
  }

  static JSONObject read(File dir, String key) throws Exception {
    return new JSONObject(
        new String(new AtomicFile(new File(dir, key)).readFully(), StandardCharsets.UTF_8));
  }

  static void write(File dir, String key, JSONObject data) throws IOException {
    AtomicFile f = new AtomicFile(new File(dir, key));
    FileOutputStream out = f.startWrite();
    try {
      out.write(data.toString().getBytes(StandardCharsets.UTF_8));
      f.finishWrite(out);
    } catch (IOException ex) {
      f.failWrite(out);
      throw ex;
    }
  }

  static String name(Context c, Uri u) {
    try (Cursor cur =
        c.getContentResolver()
            .query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (cur != null && cur.moveToFirst()) return cur.getString(0).replaceFirst("(?i)\\.pdf$", "");
    } catch (Exception ignored) {
    }
    return "Başlıksız kitap";
  }

  static InputStream open(Context c, Uri u) throws IOException {
    if (u == null || !"content".equals(u.getScheme())) throw new IOException("Dosya seçilemedi");
    InputStream in = c.getContentResolver().openInputStream(u);
    if (in == null) throw new IOException("Dosyaya erişilemiyor");
    return in;
  }

  interface Progress {
    void show(int value, String stage, String detail);
  }

  static File add(Context c, Uri uri, Progress progress) throws Exception {
    progress.show(1, "PDF kopyalanıyor", "Dosya bu cihazda işlenir.");
    File staging = null;
    File tmp = File.createTempFile("import", ".pdf", c.getCacheDir());
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      try (InputStream in = open(c, uri);
          OutputStream out = new FileOutputStream(tmp)) {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) != -1) {
          if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
          md.update(buf, 0, n);
          out.write(buf, 0, n);
        }
      }
      StringBuilder hash = new StringBuilder();
      for (byte b : md.digest()) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
      File target = folder(c, hash.toString());
      if (new File(target, "meta").exists()) return null;
      progress.show(4, "PDF açılıyor", "Sayfalar ve bölümler kontrol ediliyor.");
      File dir = java.nio.file.Files.createTempDirectory(c.getFilesDir().toPath(), "incoming-").toFile();
      staging = dir;
      JSONObject meta =
          new JSONObject().put("id", target.getName()).put("added", System.currentTimeMillis());
      JSONArray parts = new JSONArray(), chapters = new JSONArray();
      TreeMap<Integer, String> outline = new TreeMap<>();
      int firstLength = 0;
      try (PDDocument doc =
          PDDocument.load(
              tmp, MemoryUsageSetting.setupMixed(12L * 1024 * 1024).setTempDir(c.getCacheDir()))) {
        PDDocumentInformation info = doc.getDocumentInformation();
        String title = info.getTitle(), author = info.getAuthor();
        if (title == null || title.trim().isEmpty() || title.equalsIgnoreCase("untitled"))
          title = name(c, uri);
        meta.put("title", title)
            .put(
                "author",
                author == null
                        || author.equalsIgnoreCase("anonymous")
                        || author.matches("[a-z0-9_.-]+")
                    ? ""
                    : author);
        PDDocumentOutline root = doc.getDocumentCatalog().getDocumentOutline();
        if (root != null)
          try {
            int count = 0;
            for (PDOutlineItem item = root.getFirstChild();
                item != null && count++ < 2000;
                item = item.getNextSibling()) {
              PDPage page = item.findDestinationPage(doc);
              if (page != null && item.getTitle() != null)
                outline.put(doc.getPages().indexOf(page), item.getTitle());
            }
          } catch (Exception ignored) {
          }
        boolean headings = outline.isEmpty();
        int pages = doc.getNumberOfPages();
        meta.put("pages", pages);
        StringWriter pageText = new StringWriter();
        final String displayName = name(c, uri);
        final String initialTitle = title;
        final JSONArray extractedChapters = chapters;
        class Extract extends PDFTextStripper {
          int firstSize;
          Extract() throws IOException { super(); }
          @Override public void processPage(PDPage page) throws IOException {
            int i = getCurrentPageNo() - 1;
            progress.show(5 + (int)(89L * i / pages), "Metin okunuyor",
                "Sayfa " + (i + 1) + " / " + pages);
            pageText.getBuffer().setLength(0);
            super.processPage(page);
            String raw = pageText.toString().replaceAll("(?m)^\\s*[0-9]{1,5}\\s*$", "").trim();
            try {
              if (i == 0) {
                firstSize = raw.length();
                embedded(doc, dir, firstSize);
              }
              String head = raw.split("\\R", 2)[0].trim();
              if (i == 0
                  && head.length() > 5
                  && head.length() < 90
                  && initialTitle.equals(displayName)
                  && !head.endsWith(".")) meta.put("title", head);
              if (headings
                  && head.length() < 95
                  && head.matches(
                      "(?iu)^(?:(?:birinci|ikinci|üçüncü|dördüncü|beşinci|[ivxlcdm0-9]+)[."
                          + " ]+)?(?:bölüm|kısım|chapter|önsöz|giriş|sonsöz)\\b.*"))
                outline.put(i, head);
              if (outline.containsKey(i)) chapter(extractedChapters, parts.length(), outline.get(i));
              String text = raw.replaceAll("-\\s*\\R(?=\\p{Ll})", "").replaceAll("\\s+", " ");
              for (int start = 0; start < text.length(); ) {
                int end = Narration.cut(text, start);
                String piece = text.substring(start, end).trim();
                start = end;
                while (start < text.length() && text.charAt(start) == ' ') start++;
                String norm = Voice.normalize(piece);
                if (norm.matches(".*[a-zçğıöşü].*"))
                  parts.put(
                      new JSONObject()
                          .put("s", piece)
                          .put("p", i + 1)
                          .put("ms", Math.max(550, norm.length() * 62)));
              }
            } catch (JSONException e) { throw new IOException(e); }
          }
        }
        Extract extractor = new Extract();
        extractor.writeText(doc, pageText);
        firstLength = extractor.firstSize;
      }
      progress.show(94, "Bölümler düzenleniyor", "Okuma sırası oluşturuluyor.");
      if (parts.length() == 0)
        throw new IOException("Metin bulunamadı. Bu PDF taranmış olabilir. Metni seçilebilen bir PDF deneyin.");
      if (chapters.length() > 0
          && chapters.getJSONObject(chapters.length() - 1).getInt("i") >= parts.length())
        chapters.remove(chapters.length() - 1);
      if (chapters.length() == 0) {
        int next = 1;
        for (int j = 0; j < parts.length(); j++) {
          int page = parts.getJSONObject(j).getInt("p");
          if (page >= next) {
            chapter(
                chapters,
                j,
                "Sayfa "
                    + page
                    + (page == meta.getInt("pages")
                        ? ""
                        : " – " + Math.min(page + 7, meta.getInt("pages"))));
            next = page + 8;
          }
        }
      } else if (chapters.getJSONObject(0).getInt("i") != 0) {
        JSONArray all = new JSONArray();
        chapter(all, 0, "Başlangıç");
        for (int j = 0; j < chapters.length(); j++) all.put(chapters.get(j));
        chapters = all;
      }
      int total = 0;
      for (int j = 0; j < parts.length(); j++) total += parts.getJSONObject(j).getInt("ms");
      meta.put("count", parts.length()).put("duration", total).put("chapters", chapters);
      progress.show(96, "Kapak hazırlanıyor", "Kitap bilgileri düzenleniyor.");
      write(dir, "text", new JSONObject().put("parts", parts));
      try {
        if (new File(dir, "page3.jpg").exists() || pageCover(tmp, dir, firstLength))
          meta.put("cover", "page");
      } catch (Exception ignored) {
      }
      progress.show(98, "Kitaplığa kaydediliyor", "Son kontroller yapılıyor.");
      if (!tmp.renameTo(new File(dir, "book.pdf"))) throw new IOException("PDF saklanamadı");
      write(dir, "meta", meta);
      if (target.exists() && !new File(target,"meta").exists()) {
        // Preserve leftovers from interrupted imports made by older versions.
        if (!target.renameTo(new File(c.getCacheDir(), "partial-" + UUID.randomUUID())))
          throw new IOException("Eski kayıt taşınamadı");
      }
      if (!dir.renameTo(target)) throw new IOException("PDF saklanamadı");
      staging = null;
      return target;
    } finally {
      if (staging != null) {
        File[] leftovers = staging.listFiles();
        if (leftovers != null) for (File f : leftovers) f.delete();
        staging.delete();
      }
      tmp.delete();
    }
  }

  // Preserve the original PDF, chunk indices, notes and saved positions.
  static JSONArray parts(File dir) throws Exception {
    JSONArray lines = read(dir, "text").getJSONArray("parts");
    for (int i = 0; i < Math.min(lines.length(), 10); i++) {
      JSONObject part = lines.getJSONObject(i);
      if (part.getInt("p") > 5) break;
      String raw = part.getString("s");
      String trimmed =
          raw.replaceFirst(
              "^[\\p{Lu}\\d ’'&.\\-]{0,65}(?:BASIMEVİ|BASIMEVI|MATBAASI|MATBAA|BASIM EVİ)[\\p{Lu}"
                  + " ,.:–—-]{0,60}(?:18|19|20)\\d{2}\\b[. ]*",
              "");
      if (raw.equals(trimmed)) continue;
      int first = i;
      if (trimmed.isEmpty()) {
        if (i + 1 >= lines.length()) break;
        first++;
      } else part.put("s", trimmed).put("ms", Math.max(550, trimmed.length() * 62));
      if (i == 0
          || lines
              .getJSONObject(i - 1)
              .getString("s")
              .matches(".*(?:KİTABEVİ|KITABEVI|YAYINLARI|YAYINEVİ).*")) {
        for (int j = 0; j < first; j++) lines.getJSONObject(j).put("s", "").put("ms", 0);
      } else if (trimmed.isEmpty()) part.put("s", raw);
      break;
    }
    return lines;
  }

  static int first(JSONArray lines) {
    int i = 0;
    while (i + 1 < lines.length() && lines.optJSONObject(i).optString("s").isEmpty()) i++;
    return i;
  }

  static void chapter(JSONArray a, int at, String title) throws JSONException {
    if (a.length() > 0 && a.getJSONObject(a.length() - 1).getInt("i") == at)
      a.remove(a.length() - 1);
    a.put(new JSONObject().put("i", at).put("title", title));
  }

  static void save(Bitmap b, File file) throws IOException {
    try (FileOutputStream out = new FileOutputStream(file)) {
      if (!b.compress(Bitmap.CompressFormat.JPEG, 90, out))
        throw new IOException("Kapak kaydedilemedi");
    } finally {
      b.recycle();
    }
  }

  static boolean embedded(PDDocument doc, File dir, int chars) {
    if (chars >= 180) return false;
    File target = new File(dir, "page3.jpg");
    try {
      PDResources resources = doc.getPage(0).getResources();
      if (resources == null) return false;
      PDImageXObject best = null;
      long area = 0;
      for (COSName name : resources.getXObjectNames()) {
        if (!resources.isImageXObject(name)) continue;
        PDImageXObject image = (PDImageXObject) resources.getXObject(name);
        int w = image.getWidth(), h = image.getHeight();
        long size = (long) w * h;
        if (w >= 180 && h >= 240 && w <= h && w >= h * .42 && size > area && size <= 8000000) {
          area = size;
          best = image;
        }
      }
      if (best == null) return false;
      save(best.getImage(), target);
      return true;
    } catch (Exception ignored) {
      target.delete();
      return false;
    }
  }

  static synchronized File cover(File file) {
    if (!file.getName().equals("page.jpg")) return file;
    File dir = file.getParentFile(), updated = new File(dir, "page3.jpg");
    if (!updated.exists()) {
      try {
        JSONArray lines = read(dir, "text").getJSONArray("parts");
        int chars = 0;
        for (int i = 0; i < lines.length() && lines.getJSONObject(i).getInt("p") == 1; i++)
          chars += lines.getJSONObject(i).getString("s").length();
        File pdf = new File(dir, "book.pdf");
        if (chars < 180) {
          try (PDDocument doc =
              PDDocument.load(
                  pdf, MemoryUsageSetting.setupMixed(12L * 1024 * 1024).setTempDir(dir))) {
            if (embedded(doc, dir, chars)) return updated;
          } catch (Exception ignored) {
          }
        }
        pageCover(pdf, dir, chars);
      } catch (Exception ignored) {
        updated.delete();
        return file;
      }
    }
    return updated;
  }

  static boolean pageCover(File f, File dir, int chars) throws Exception {
    try (PdfRenderer renderer =
            new PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY));
        PdfRenderer.Page page = renderer.openPage(0)) {
      int h = Math.min(1250, (int) (540.0 * page.getHeight() / page.getWidth()));
      Bitmap b = Bitmap.createBitmap(540, h, Bitmap.Config.ARGB_8888);
      b.eraseColor(Color.WHITE);
      page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
      int ink = 0, n = 0;
      int left = 540, right = 0, top = h, bottom = 0;
      for (int y = 0; y < h; y += 6)
        for (int x = 0; x < 540; x += 6) {
          n++;
          int pixel = b.getPixel(x, y);
          if (Math.min(Color.red(pixel), Math.min(Color.green(pixel), Color.blue(pixel))) < 225) {
            ink++;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
          }
        }
      // Trim only large, dense cover art. Preserve the margins of text pages.
      int w = right - left, height = bottom - top;
      if (chars < 180 && w > 190 && height > 250 && w <= height && ink * 36 > w * height * .42) {
        int x = Math.max(0, left - 6), y = Math.max(0, top - 6);
        Bitmap cropped =
            Bitmap.createBitmap(b, x, y, Math.min(540, right + 7) - x, Math.min(h, bottom + 7) - y);
        if (cropped != b) b.recycle();
        b = cropped;
      }
      save(b, new File(dir, "page3.jpg"));
      return ink > n * .17 || (chars < 180 && ink > n * .018);
    }
  }

  static File custom(Context c, Uri uri) throws Exception {
    BitmapFactory.Options opt = new BitmapFactory.Options();
    opt.inJustDecodeBounds = true;
    opt.inSampleSize = 1;
    try (InputStream in = open(c, uri)) {
      BitmapFactory.decodeStream(in, null, opt);
    }
    while (Math.max(opt.outHeight, opt.outWidth) / opt.inSampleSize > 1500) opt.inSampleSize *= 2;
    opt.inJustDecodeBounds = false;
    try (InputStream in = open(c, uri)) {
      Bitmap bmp = BitmapFactory.decodeStream(in, null, opt);
      if (bmp == null) throw new IOException("Görsel okunamadı");
      File draft = File.createTempFile("cover-", ".jpg", c.getCacheDir());
      try {
        save(bmp, draft);
        return draft;
      } catch (Exception e) {
        draft.delete();
        throw e;
      }
    }
  }
}
