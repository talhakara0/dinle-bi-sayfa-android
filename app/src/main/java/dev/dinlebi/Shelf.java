package dev.dinlebi;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;

/** Small native surface for devices where the system WebView renderer is unavailable. */
final class Shelf extends ScrollView {
  private final MainActivity host;
  private final LinearLayout list;
  private final MainActivity.Bridge bridge;
  private final boolean dark;
  private final int ink, olive, paper;

  Shelf(MainActivity activity) {
    super(activity);
    host = activity;
    bridge = host.new Bridge();
    dark = host.prefs.getBoolean("dark", false);
    ink = Color.parseColor(dark ? "#faf7ed" : "#282920");
    olive = Color.parseColor(dark ? "#cbd49f" : "#535d41");
    paper = Color.parseColor(dark ? "#1d1f19" : "#faf7ed");
    setBackgroundColor(paper);
    list = new LinearLayout(activity);
    list.setOrientation(LinearLayout.VERTICAL);
    int padding = (int) (22 * getResources().getDisplayMetrics().density);
    list.setPadding(padding, padding * 2, padding, padding);
    addView(list);
    refresh();
  }

  TextView line(String text, int size) {
    TextView t = new TextView(host);
    t.setText(text);
    t.setTextSize(size);
    t.setPadding(0, 18, 0, 18);
    t.setTextColor(ink);
    if (size >= 22) t.setTypeface(Typeface.SERIF);
    list.addView(t);
    return t;
  }

  void button(String label, OnClickListener listener) {
    TextView t = line(label, 17);
    t.setTextColor(olive);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
    t.setOnClickListener(listener);
    t.setFocusable(true);
  }

  void refresh() {
    list.removeAllViews();
    line("Dinle Bi’ Sayfa", 30).setTextColor(olive);
    line(
        "Android tam görünümü henüz başlatamadı. Telefonun ana ekranına dönüp uygulamayı"
            + " simgesinden tekrar açabilirsin.",
        15);
    button("Ana ekrana dön", v -> host.moveTaskToBack(true));
    button("＋ PDF ekle", v -> bridge.pick(""));
    try {
      JSONArray books = new JSONObject(bridge.library()).getJSONArray("books");
      for (int j = 0; j < books.length(); j++) {
        JSONObject b = books.getJSONObject(j);
        String id = b.getString("id");
        line(b.getString("title"), 23);
        if (!b.optString("author").isEmpty()) line(b.optString("author"), 15);
        button(
            b.optLong("at") > 0 ? "Devam et" : "Dinle",
            v -> {
              bridge.play(id, -1, 0);
              Toast.makeText(host, "Ses hazırlanıyor", Toast.LENGTH_SHORT).show();
            });
        button("Duraklat", v -> bridge.control("pause", 0));
      }
    } catch (Exception e) {
      line("Kitaplık okunamadı.", 16);
    }
  }
}
