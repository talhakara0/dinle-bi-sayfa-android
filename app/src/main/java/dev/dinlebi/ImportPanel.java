package dev.dinlebi;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.CancellationException;

/** Native so progress is visible during WebView startup and on the fallback shelf. */
final class ImportPanel {
  final MainActivity host;
  final Dialog dialog;
  final LinearLayout card;
  final TextView heading, file, stage, percent, detail, action;
  final ProgressBar bar;
  final int ink, secondary, accent;
  volatile boolean cancelled;
  int value;
  boolean finished;

  int dp(int n) { return Math.round(n * host.getResources().getDisplayMetrics().density); }

  TextView text(int size, int color, int top) {
    TextView t = new TextView(host);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setPadding(0, dp(top), 0, 0);
    card.addView(t);
    return t;
  }

  ImportPanel(MainActivity h) {
    host = h;
    boolean dark = h.prefs.getBoolean("dark", false);
    ink = Color.parseColor(dark ? "#faf7ed" : "#282920");
    secondary = Color.parseColor(dark ? "#c9c6ba" : "#625e51");
    accent = Color.parseColor(dark ? "#cbd49f" : "#535d41");
    dialog = new Dialog(h);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setCancelable(false);
    card = new LinearLayout(h);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(24),dp(22),dp(24),dp(12));
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(22));
    bg.setColor(Color.parseColor(dark ? "#1d1f19" : "#faf7ed"));
    card.setBackground(bg);
    heading = text(24,ink,0);
    heading.setTypeface(Typeface.SERIF);
    heading.setText("Kitap ekleniyor");
    file = text(15,secondary,6);
    file.setMaxLines(2);
    file.setEllipsize(android.text.TextUtils.TruncateAt.END);
    percent = text(31,accent,20);
    percent.setTypeface(Typeface.DEFAULT_BOLD);
    percent.setText("%0");
    bar = new ProgressBar(h,null,android.R.attr.progressBarStyleHorizontal);
    bar.setMax(100);
    bar.setProgressTintList(ColorStateList.valueOf(accent));
    bar.setProgressBackgroundTintList(ColorStateList.valueOf(dark ? 0xff484b3e : 0xffded9ca));
    card.addView(bar,-1,dp(16));
    stage = text(16,ink,10);
    stage.setText("PDF açılıyor…");
    detail = text(14,secondary,4);
    detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    action = text(16,accent,0);
    action.setGravity(Gravity.CENTER);
    action.setMinHeight(dp(52));
    action.setTypeface(Typeface.DEFAULT_BOLD);
    action.setText("İptal et");
    action.setBackgroundResource(android.R.drawable.list_selector_background);
    action.setFocusable(true);
    action.setOnClickListener(v -> {
      if (finished) { dialog.dismiss(); return; }
      cancelled = true;
      action.setEnabled(false);
      action.setText("İptal ediliyor…");
    });
    ScrollView scroll = new ScrollView(h);
    scroll.addView(card);
    dialog.setContentView(scroll);
    Window w = dialog.getWindow();
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setDimAmount(.48f);
    dialog.show();
    w.setLayout(Math.min(dp(420), h.getResources().getDisplayMetrics().widthPixels-dp(40)), -2);
  }

  void check() {
    if (cancelled) throw new CancellationException();
  }

  void update(String title, int index, int total, int progress, String label, String info) {
    check();
    int next = ((index - 1) * 100 + progress) / total;
    host.runOnUiThread(() -> {
      if (cancelled || finished || !dialog.isShowing()) return;
      file.setText((total > 1 ? index + " / " + total + "  ·  " : "") + title);
      value = next;
      percent.setText("%" + next);
      bar.setProgress(next);
      stage.setText(label);
      detail.setText(info);
      if (progress >= 98 && index == total) action.setVisibility(View.INVISIBLE);
    });
  }

  void result(String title, String message) {
    finished = true;
    heading.setText(title);
    file.setVisibility(View.GONE);
    bar.setVisibility(View.GONE);
    percent.setVisibility(View.GONE);
    stage.setText(message);
    detail.setVisibility(View.GONE);
    action.setText("Tamam");
    action.setEnabled(true);
    action.setVisibility(View.VISIBLE);
    dialog.setCancelable(true);
  }
}
