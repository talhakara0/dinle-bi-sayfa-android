package dev.dinlebi;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MainActivity extends Activity {
  WebView web;
  Shelf shelf;
  boolean backgrounded;
  Runnable restoreUi;
  long lastRendererLoss;
  ImportPanel importing;
  SharedPreferences prefs;
  final ExecutorService disk = Executors.newSingleThreadExecutor();
  String editing = "", recordingId = "";
  File recording;
  private static final String DRAFT = "cover-[0-9]+[.]jpg";
  private static File savedCover(File folder, JSONObject meta) {
    return new File(folder, meta.optBoolean("alternateCover") ? "custom2.jpg" : "custom.jpg");
  }
  int recI, recMs;
  MediaRecorder mic;
  MediaPlayer note;
  boolean ready;
  final ArrayDeque<String> pending = new ArrayDeque<>();

  void allowProgress() {
    if (Build.VERSION.SDK_INT >= 33
        && !prefs.getBoolean("askedProgress", false)
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
      prefs.edit().putBoolean("askedProgress", true).apply();
      requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 9);
    }
  }

  protected void onCreate(Bundle state) {
    super.onCreate(state);
    PDFBoxResourceLoader.init(getApplicationContext());
    prefs = getSharedPreferences("reader", 0);
    boolean dark = prefs.getBoolean("dark", false);
    bars(dark);
    android.widget.TextView title = new android.widget.TextView(this);
    title.setText("Dinle Bi’ Sayfa");
    title.setTextSize(26);
    title.setTypeface(android.graphics.Typeface.SERIF);
    title.setGravity(android.view.Gravity.CENTER);
    title.setTextColor(Color.parseColor(dark ? "#cbd49f" : "#535d41"));
    title.setBackgroundColor(Color.parseColor(dark ? "#1d1f19" : "#faf7ed"));
    setContentView(title);
    title.postDelayed(
        () -> {
          if (!isDestroyed() && !isFinishing()) startUi(title, true);
        },
        550);
  }

  private void startUi(android.widget.TextView title, boolean initial) {
    if (WebView.getCurrentWebViewPackage() == null) {
      nativeShelf();
      Reader.warm(this);
      if (initial) receive(getIntent(), false);
      return;
    }
    try {
      web = new WebView(this);
    } catch (RuntimeException | LinkageError unavailable) {
      nativeShelf();
      if (initial) receive(getIntent(), false);
      return;
    }
    android.view.ViewGroup parent = (android.view.ViewGroup) title.getParent();
    parent.addView(web, 0);

    web.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          if (Build.VERSION.SDK_INT >= 35) {
            android.graphics.Insets b =
                insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout()
                        | android.view.WindowInsets.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
          }
          return insets;
        });
    bars(prefs.getBoolean("dark", false));
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setTextZoom(100);
    web.addJavascriptInterface(new Bridge(), "Native");
    web.setWebViewClient(
        new WebViewClient() {
          public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            return true;
          }

          @Override
          public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            // Android may reclaim the hidden renderer. Keep Reader and its audio session alive.
            if (v != web) return true;
            ready = false;
            web = null;
            parent.removeView(v);
            v.destroy();
            if (isDestroyed() || isFinishing() || shelf != null) return true;
            if (title.getParent() == null) parent.addView(title);
            long now = SystemClock.elapsedRealtime();
            boolean repeated = lastRendererLoss != 0 && now - lastRendererLoss < 15000;
            lastRendererLoss = now;
            restoreUi = () -> {
              if (isDestroyed() || isFinishing() || web != null || shelf != null) return;
              if (repeated) nativeShelf();
              else startUi(title, false);
            };
            if (!backgrounded) restoreWhenVisible();
            return true;
          }

          public void onPageFinished(WebView v, String url) {
            if (v != web) return;
            ready = true;
            if (shelf == null) parent.removeView(title);
            while (!pending.isEmpty()) js(pending.remove());
          }

          public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (!"dinle.invalid".equals(u.getHost())) return blocked();
            String path = u.getPath().substring(1);
            try {
              if (path.matches(DRAFT))
                return new WebResourceResponse("image/jpeg", null,
                    new FileInputStream(new File(getCacheDir(), path)));
              if (path.matches("[a-f0-9]{64}/(custom2?|page)\\.jpg"))
                return new WebResourceResponse(
                    "image/jpeg",
                    null,
                    new FileInputStream(Books.cover(new File(getFilesDir(), path))));
              if (path.matches("[a-z]+\\.(html|js|css|ttf)")) {
                String type =
                    path.endsWith(".js")
                        ? "application/javascript"
                        : path.endsWith(".css")
                            ? "text/css"
                            : path.endsWith(".ttf") ? "font/ttf" : "text/html";
                return new WebResourceResponse(type, "UTF-8", getAssets().open(path));
              }
            } catch (Exception ignored) {
            }
            return blocked();
          }

          WebResourceResponse blocked() {
            return new WebResourceResponse(
                "text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
          }
        });
    web.loadUrl("https://dinle.invalid/index.html");
    WebView opening = web;
    web.postDelayed(
        () -> {
          if (opening == web && !ready && !isDestroyed() && shelf == null) nativeShelf();
        },
        4700);
    Reader.warm(this);
    if (initial) receive(getIntent(), false);
  }

  private boolean markedStopped() {
    try {
      return (getPackageManager().getPackageInfo(getPackageName(), 0).applicationInfo.flags
              & android.content.pm.ApplicationInfo.FLAG_STOPPED)
          != 0;
    } catch (android.content.pm.PackageManager.NameNotFoundException e) {
      return false;
    }
  }

  private void nativeShelf() {
    shelf = new Shelf(this);
    setContentView(shelf);
    bars(prefs.getBoolean("dark", false));
  }

  private void restoreWhenVisible() {
    if (restoreUi == null) return;
    Runnable task = restoreUi;
    restoreUi = null;
    getWindow().getDecorView().post(task);
  }

  protected void onResume() {
    super.onResume();
    if (shelf != null
        && importing == null
        && backgrounded
        && !markedStopped()
        && WebView.getCurrentWebViewPackage() != null) {
      setIntent(new Intent(Intent.ACTION_MAIN));
      recreate();
    }
    backgrounded = false;
    restoreWhenVisible();
  }

  void bars(boolean dark) {
    int color = Color.parseColor(dark ? "#1d1f19" : "#faf7ed");
    getWindow().setStatusBarColor(color);
    getWindow().setNavigationBarColor(color);
    getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : 8208);
    if (web != null) web.setBackgroundColor(color);
  }

  void js(String call) {
    runOnUiThread(
        () -> {
          if (isDestroyed()) return;
          if (shelf != null) {
            if (call.startsWith("imported")) shelf.refresh();
            return;
          }
          if (!ready) pending.add(call);
          else web.evaluateJavascript(call, null);
        });
  }

  void message(String t) {
    runOnUiThread(() -> {
      if (shelf != null) android.widget.Toast.makeText(this,t,android.widget.Toast.LENGTH_LONG).show();
      else js("toast(" + JSONObject.quote(t) + ")");
    });
  }

  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    receive(intent, false);
  }

  void receive(Intent intent, boolean picker) {
    if (intent == null
        || (!picker
            && !Arrays.asList(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)
                .contains(intent.getAction()))) return;
    Set<Uri> files = new LinkedHashSet<>();
    if (intent.getData() != null) files.add(intent.getData());
    ClipData clips = intent.getClipData();
    if (clips != null)
      for (int i = 0; i < clips.getItemCount(); i++) files.add(clips.getItemAt(i).getUri());
    if (Intent.ACTION_SEND.equals(intent.getAction()))
      files.add(intent.getParcelableExtra(Intent.EXTRA_STREAM));
    if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
      ArrayList<Uri> many = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
      if (many != null) files.addAll(many);
    }
    files.remove(null);
    if (files.isEmpty()) { message("Dosya seçilemedi. PDF ekle ile tekrar deneyin."); return; }
    setIntent(new Intent(Intent.ACTION_MAIN));
    if (importing != null) {
      message("Önce devam eden yüklemenin bitmesini bekleyin.");
      return;
    }
    ImportPanel panel = new ImportPanel(this);
    importing = panel;
    panel.dialog.setOnDismissListener(d -> { if (importing == panel) importing = null; });
    disk.execute(() -> {
      int n = 0, added = 0, duplicates = 0;
      String last = "";
      ArrayList<String> errors = new ArrayList<>();
      for (Uri u : files) {
        if (panel.cancelled) break;
        int index = ++n;
        String title = Books.name(this,u);
        try {
          File result = Books.add(this,u,
              (pct, label, info) -> panel.update(title,index,files.size(),pct,label,info));
          if (result == null) duplicates++;
          else { last = result.getName(); added++; }
          panel.update(title,index,files.size(),100,
              result == null ? "Zaten kitaplıkta" : "Kitap eklendi", "");
        } catch (CancellationException stopped) {
          break;
        } catch (Exception e) {
          android.util.Log.e("Dinle", "PDF", e);
          String reason = e instanceof com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
              ? "Şifre korumalı PDF. Şifresiz bir kopyasını seçin."
              : e instanceof SecurityException ? "Erişim izni yok. Dosyayı yeniden seçin."
              : e.getMessage() != null && e.getMessage().startsWith("Metin") ? e.getMessage()
              : "PDF okunamadı. Dosyanın açılabildiğini ve boş olmadığını kontrol edin.";
          errors.add(title + " · " + reason);
        }
      }
      final int count = added, skipped = duplicates;
      final String saved = last;
      runOnUiThread(() -> {
        if (isDestroyed() || isFinishing()) return;
        if (count > 0 || skipped > 0)
          js("imported(" + JSONObject.quote(saved) + "," + files.size() + ")");
        if (panel.cancelled || !errors.isEmpty() || skipped > 0 || files.size() > 1) {
          String summary = panel.cancelled ? "Yükleme iptal edildi" :
              files.size()==1 && skipped>0 ? "Bu kitap zaten kitaplığında" :
              files.size()==1 ? "Kitap eklenemedi" : "Yükleme sonucu";
          String details = files.size()>1 ? count+" eklendi · "+skipped+" zaten var · "+errors.size()+" hata" :
              skipped>0 ? "İkinci bir kopya oluşturulmadı. Kaldığın yer ve notların korundu." :
              panel.cancelled ? (count>0 ? "Kitap kaydedildi." : "PDF dosyan değişmedi.") : "";
          for (String error : errors) details += (details.isEmpty() ? "" : "\n\n") + error;
          panel.result(summary,details);
        } else {
          panel.finished = true;
          panel.card.postDelayed(() -> { if (!isDestroyed()) panel.dialog.dismiss(); },350);
        }
      });
    });
  }

  protected void onActivityResult(int req, int result, Intent data) {
    super.onActivityResult(req, result, data);
    if (result != RESULT_OK || data == null) return;
    if (req == 1) receive(data, true);
    if (req == 2) {
      String id = editing;
      disk.execute(
          () -> {
            try {
              File draft = Books.custom(this, data.getData());
              js("customReady(" + JSONObject.quote(id) + "," + JSONObject.quote(draft.getName()) + ")");
            } catch (Exception e) {
              message("Görsel açılamadı");
            }
          });
    }
  }

  public void onBackPressed() {
    if (!ready || shelf != null) moveTaskToBack(true);
    else js("goBack()");
  }

  protected void onStop() {
    backgrounded = true;
    stopRecording();
    super.onStop();
  }

  protected void onDestroy() {
    if (importing != null) {
      importing.cancelled = true;
      importing.dialog.dismiss();
    }
    if (note != null) note.release();
    disk.shutdown();
    if (web != null) web.destroy();
    super.onDestroy();
  }

  File dir(String id) {
    return Books.folder(this, id);
  }

  JSONArray notes() {
    try {
      return new JSONArray(prefs.getString("notes", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  void addNote(String id, int i, int ms, String text, String file) throws Exception {
    JSONArray a = notes();
    a.put(
        new JSONObject()
            .put("id", id)
            .put("i", i)
            .put("ms", ms)
            .put("text", text)
            .put("file", file)
            .put("date", System.currentTimeMillis()));
    prefs.edit().putString("notes", a.toString()).apply();
  }

  void record() {
    if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 5);
      return;
    }
    if (mic != null) return;
    try {
      if (Reader.active != null) Reader.active.pause();
      recording = File.createTempFile("voice", ".m4a", dir(recordingId));
      mic = new MediaRecorder();
      mic.setAudioSource(MediaRecorder.AudioSource.MIC);
      mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
      mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
      mic.setOutputFile(recording.getPath());
      mic.prepare();
      mic.start();
      js("recordState(true)");
    } catch (Exception e) {
      if (mic != null) mic.release();
      mic = null;
      message("Mikrofon kullanılamıyor");
    }
  }

  public void onRequestPermissionsResult(int req, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(req, permissions, results);
    if (req != 5) return;
    if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED)
      record();
    else message("Sesli not için mikrofon izni gerekli");
  }

  void stopRecording() {
    if (mic == null) return;
    try {
      mic.stop();
      addNote(recordingId, recI, recMs, "Sesli not", recording.getName());
    } catch (Exception e) {
      recording.delete();
      message("Kayıt çok kısa");
    } finally {
      mic.release();
      mic = null;
      js("recordState(false)");
    }
  }

  class Bridge {
    @JavascriptInterface
    public String library() {
      try {
        JSONArray books = new JSONArray();
        File[] files = getFilesDir().listFiles();
        if (files != null)
          for (File f : files)
            if (f.getName().matches("[a-f0-9]{64}") && new File(f, "meta").exists()) {
              String id = f.getName();
              JSONObject meta = Books.read(f, "meta");
              books.put(
                  meta
                      .put("i", prefs.getInt(id + "i", 0))
                      .put(
                          "ms",
                          Reader.speaker(MainActivity.this)
                                  .equals(prefs.getString(id + "positionVoice", "EMA"))
                              ? prefs.getInt(id + "ms", 0)
                              : 0)
                      .put("done", prefs.getBoolean(id + "done", false))
                      .put("at", prefs.getLong(id + "at", 0))
                      .put("finish", prefs.getString(id + "finish", ""))
                      .put(
                          "page",
                          new File(f, "page.jpg").exists() || new File(f, "page3.jpg").exists())
                      .put("custom", savedCover(f, meta).exists()));
            }
        JSONObject days = new JSONObject();
        for (String k : prefs.getAll().keySet())
          if (k.startsWith("day")) days.put(k.substring(3), prefs.getLong(k, 0));
        return new JSONObject()
            .put("books", books)
            .put("speaker", Reader.speaker(MainActivity.this))
            .put("automatic", prefs.getBoolean("automatic", true))
            .put("dark", prefs.getBoolean("dark", false))
            .put("notes", notes())
            .put("days", days)
            .put("goal", prefs.getInt("goal", 30))
            .put("speed", prefs.getFloat("speed", 1))
            .toString();
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }

    @JavascriptInterface
    public String parts(String id) {
      try {
        File d = dir(id);
        JSONArray lines = Books.parts(d);
        String ending = Reader.suffix(Reader.speaker(MainActivity.this)) + ".wav";
        for (File f : d.listFiles())
          if (f.getName().endsWith(ending)) {
            int i = Integer.parseInt(f.getName().split("\\.")[0]);
            lines.getJSONObject(i).put("ms", Reader.durationMs(f)).put("ready", true);
          }
        return lines.toString();
      } catch (Exception e) {
        return "[]";
      }
    }

    @JavascriptInterface
    public void discardCover(String name) {
      if (name.matches(DRAFT)) new File(getCacheDir(), name).delete();
    }

    @JavascriptInterface
    public boolean save(String id, String json) {
      try {
        JSONObject m = Books.read(dir(id), "meta"), edit = new JSONObject(json);
        for (String k :
            new String[] {
              "title", "author", "cover", "collection", "favorite", "chapters", "revision"
            }) if (edit.has(k)) m.put(k, edit.get(k));
        String draft = edit.optString("coverDraft");
        File previous = savedCover(dir(id), m);
        boolean replace = !draft.isEmpty() && "custom".equals(m.optString("cover"));
        if (replace) {
          // Write the inactive slot first. Only the atomic metadata update publishes it.
          if (!draft.matches(DRAFT)) throw new IOException();
          m.put("alternateCover", !m.optBoolean("alternateCover"));
          java.nio.file.Files.copy(new File(getCacheDir(), draft).toPath(),
              savedCover(dir(id), m).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        Books.write(dir(id), "meta", m);
        if (replace) previous.delete();
        Reader r = Reader.active;
        if (r != null && r.id.equals(id))
          runOnUiThread(
              () -> {
                r.book = m;
                r.chapters = m.optJSONArray("chapters");
                r.notifyState();
              });
        return true;
      } catch (Exception e) {
        message("Kitap kaydedilemedi");
        return false;
      }
    }

    @JavascriptInterface
    public void pick(String id) {
      runOnUiThread(
          () -> {
            editing = id;
            boolean pdf = id.isEmpty();
            Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(pdf ? "application/pdf" : "image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, pdf);
            try {
              startActivityForResult(intent, pdf ? 1 : 2);
            } catch (Exception e) {
              message("Dosya seçici bulunamadı");
            }
          });
    }

    @JavascriptInterface
    public void settings(boolean dark, int goal, float speed) {
      prefs.edit().putBoolean("dark", dark).putInt("goal", goal).putFloat("speed", speed).apply();
      runOnUiThread(
          () -> {
            bars(dark);
            if (Reader.active != null) Reader.active.changeSpeed(speed);
          });
    }

    @JavascriptInterface
    public void play(String id, int i, int ms) {
      Intent start = new Intent(MainActivity.this, Reader.class).putExtra("id", id);
      if (i >= 0) start.putExtra("index", i).putExtra("ms", ms);
      runOnUiThread(
          () -> {
            if (mic != null) return;
            if (note != null) {
              note.release();
              note = null;
            }
            startForegroundService(start);
            if (prefs.getBoolean("automatic", true)) allowProgress();
          });
    }

    @JavascriptInterface
    public void control(String key, int v) {
      runOnUiThread(
          () -> {
            Reader r = Reader.active;
            if (r == null) {
              message("Önce dinlemeyi başlat");
              return;
            }
            if (key.equals("pause")) r.pause();
            if (key.equals("skip")) r.skip(v);
            if (key.equals("timer")) {
              r.stopAtEnd = v == -1;
              r.sleep = v > 0 ? SystemClock.elapsedRealtime() + v * 60000L : 0;
            }
          });
    }

    @JavascriptInterface
    public void status() {
      runOnUiThread(
          () -> {
            try {
              Reader r = Reader.active;
              JSONObject s = new JSONObject().put("progress", Reader.progress);
              if (!Reader.error.isEmpty()) {
                message(Reader.error);
                Reader.error = "";
              }
              if (r != null && !r.id.isEmpty())
                s.put("id", r.id)
                    .put("i", r.i)
                    .put("ms", r.position())
                    .put("running", r.running)
                    .put("waiting", r.buffering)
                    .put("bufferLabel", r.bufferLabel)
                    .put("seeking", r.pendingIndex >= 0)
                    .put("ends", r.timings)
                    .put("done", prefs.getBoolean(r.id + "done", false))
                    .put(
                        "timer",
                        r.stopAtEnd
                            ? -1
                            : Math.max(
                                0, (r.sleep - SystemClock.elapsedRealtime() + 59999) / 60000));
              js("update(" + s + ")");
            } catch (Exception ignored) {
            }
          });
    }

    @JavascriptInterface
    public void prepare(String id, int from, int to) {
      runOnUiThread(
          () -> {
            Preparation.add(MainActivity.this, id, from, to, false);
            allowProgress();
          });
    }

    @JavascriptInterface
    public void cancel() {
      Preparation.cancel(MainActivity.this);
    }

    @JavascriptInterface
    public void automatic(boolean enabled) {
      prefs.edit().putBoolean("automatic", enabled).apply();
      if (!enabled) cancel();
    }

    @JavascriptInterface
    public String license() {
      try (InputStream in = getAssets().open("Supertonic.txt");
          Scanner scanner = new Scanner(in, "UTF-8")) {
        return scanner.useDelimiter("\\\\A").next();
      } catch (Exception e) {
        return "Lisans dosyası açılamadı";
      }
    }

    @JavascriptInterface
    public void choose(String speaker) {
      if (!speaker.matches("DFKI|EMA|[FM][12]") || speaker.equals(Reader.speaker(MainActivity.this)))
        return;
      cancel();
      prefs.edit().putString("speaker", speaker).apply();
      runOnUiThread(
          () -> {
            Reader r = Reader.active;
            if (r == null || r.id.isEmpty()) return;
            boolean resume = r.running;
            r.cancelSeek();
            r.release();
            r.offset = 0;
            r.timings = new JSONArray();
            r.save();
            if (resume) r.play();
            else r.notifyState();
          });
    }

    @JavascriptInterface
    public boolean mark(String id, int i, int ms, String text) {
      try {
        addNote(id, i, ms, text, "");
        return true;
      } catch (Exception e) {
        message("Not kaydedilemedi");
        return false;
      }
    }

    @JavascriptInterface
    public void removeNote(int index) {
      JSONArray a = notes();
      JSONObject n = a.optJSONObject(index);
      if (n != null && !n.optString("file").isEmpty())
        new File(dir(n.optString("id")), n.optString("file")).delete();
      a.remove(index);
      prefs.edit().putString("notes", a.toString()).apply();
    }

    @JavascriptInterface
    public void voice(String id, int i, int ms) {
      runOnUiThread(
          () -> {
            if (mic != null) stopRecording();
            else {
              recordingId = id;
              recI = i;
              recMs = ms;
              record();
            }
          });
    }

    @JavascriptInterface
    public void listen(String id, String file) {
      runOnUiThread(
          () -> {
            if (!file.matches("voice[0-9-]+\\.m4a")) return;
            try {
              if (Reader.active != null) Reader.active.pause();
              if (note != null) note.release();
              note = new MediaPlayer();
              note.setDataSource(new File(dir(id), file).getPath());
              note.prepare();
              note.start();
            } catch (Exception e) {
              message("Not oynatılamadı");
            }
          });
    }

    @JavascriptInterface
    public void exit() {
      runOnUiThread(() -> moveTaskToBack(true));
    }
  }
}
