package dev.dinlebi;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.File;
import java.util.*;
import org.json.*;

/** Bounded foreground queue, independent of the playback service and WebView. */
public final class Preparation extends Service {
  static final int ID = 18;
  static final String STOP = "stop";
  static volatile int epoch;
  static volatile boolean readyForNext = true;
  final Handler main = new Handler(Looper.getMainLooper());
  final LinkedHashMap<String, Intent> queue = new LinkedHashMap<>();
  PowerManager.WakeLock lock;
  volatile boolean alive;
  int generation;
  volatile int revision;
  long started;

  static void add(Context c, String id, int from, int to, boolean auto) {
    if (auto) readyForNext = true;
    try {
      c.startForegroundService(
          new Intent(c, Preparation.class)
              .putExtra("book", id)
              .putExtra("from", from)
              .putExtra("to", to)
              .putExtra("auto", auto)
              .putExtra("speaker", Reader.speaker(c))
              .putExtra("epoch", epoch));
    } catch (RuntimeException ex) {
      Reader.error = "Ön hazırlık için uygulamayı aç";
    }
  }

  static void cancel(Context c) {
    readyForNext = false;
    epoch++;
    Reader.progress = "";
    c.stopService(new Intent(c, Preparation.class));
  }

  public IBinder onBind(Intent i) {
    return null;
  }

  public void onCreate() {
    super.onCreate();
    alive = true;
    getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel(
                "render", "Bölüm hazırlama", NotificationManager.IMPORTANCE_LOW));
    lock =
        getSystemService(PowerManager.class)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dinle:prepare");
    started = SystemClock.elapsedRealtime();
    lock.acquire(3 * 60 * 60 * 1000L);
  }

  Notification notification(String text, int done, int total) {
    PendingIntent stop =
        PendingIntent.getService(
            this,
            ID,
            new Intent(this, Preparation.class).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE);
    return new Notification.Builder(this, "render")
        .setSmallIcon(R.drawable.logo)
        .setContentTitle("Dinle Bi’ Sayfa · Ön hazırlık")
        .setContentText(text)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
        .setProgress(total, done, total == 0)
        .setOngoing(true)
        .addAction(
            new Notification.Action.Builder((android.graphics.drawable.Icon) null, "Durdur", stop)
                .build())
        .build();
  }

  public int onStartCommand(Intent intent, int flags, int id) {
    if (STOP.equals(intent.getAction())) {
      cancel(this);
      return START_NOT_STICKY;
    }
    if (queue.isEmpty()) startForeground(ID, notification("Bölüm hazırlanıyor", 0, 0));
    if (intent.getIntExtra("epoch", -1) != epoch) {
      if (queue.isEmpty()) stopSelf();
      return START_NOT_STICKY;
    }
    String key =
        intent.getStringExtra("book")
            + ":"
            + intent.getIntExtra("from", 0)
            + ":"
            + intent.getIntExtra("to", 0);
    if (intent.getBooleanExtra("auto", false)) {
      // A seek changes the useful range, even when the old range contains the target.
      // Keep explicit downloads in their original order after the current book.
      revision++;
      LinkedHashMap<String, Intent> saved = new LinkedHashMap<>(queue);
      queue.clear();
      queue.put(key, intent);
      for (Map.Entry<String, Intent> entry : saved.entrySet())
        if (!entry.getValue().getBooleanExtra("auto", false)) queue.put(entry.getKey(), entry.getValue());
      next();
      return START_NOT_STICKY;
    }
    if (!queue.containsKey(key)) {
      queue.put(key, intent);
      if (queue.size() == 1) next();
    }
    return START_NOT_STICKY;
  }

  void next() {
    if (queue.isEmpty()) {
      Reader.progress = "";
      stopSelf();
      return;
    }
    String key = queue.keySet().iterator().next();
    Intent task = queue.get(key);
    String speaker = task.getStringExtra("speaker");
    int ticket = task.getIntExtra("epoch", -1);
    boolean auto = task.getBooleanExtra("auto", false);
    generation = ticket;
    int current = revision;
    Reader.progress = speaker + " · Sırada";
    class Job implements Runnable {
      File dir;
      JSONArray parts;
      int start, at, end;
      boolean produced;

      boolean valid() {
        return alive && ticket == epoch && current == revision;
      }

      public void run() {
        if (!valid()) return;
        try {
          if (SystemClock.elapsedRealtime() - started >= 170 * 60000L)
            throw new java.io.IOException("Süre sınırı");
          if (parts == null) {
            dir = Books.folder(Preparation.this, task.getStringExtra("book"));
            parts = Books.parts(dir);
            start = at = Math.max(Books.first(parts), task.getIntExtra("from", 0));
            end = Math.min(parts.length(), task.getIntExtra("to", 0));
          }
          while (at < end && Reader.ready(dir, at, speaker)) at++;
          int count = at - start, total = end - start;
          if (at >= end) {
            main.post(
                () -> {
                  if (!valid()) return;
                  queue.remove(key);
                  if (queue.isEmpty() && (!auto || produced))
                    Reader.error = "Hazırlık tamamlandı · " + speaker;
                  next();
                });
            return;
          }
          main.post(
              () -> {
                if (!valid()) return;
                Reader.progress =
                    speaker
                        + " · "
                        + count
                        + "/"
                        + total
                        + " hazır"
                        + (queue.size() > 1 ? " · +" + (queue.size() - 1) : "");
                if (Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED)
                  getSystemService(NotificationManager.class)
                      .notify(ID, notification(Reader.progress, count, total));
              });
          Reader.render(getApplicationContext(), dir, parts, at++, speaker);
          produced = true;
          if (valid()) Reader.jobs.addLast(this);
        } catch (Exception ex) {
          main.post(
              () -> {
                if (!valid()) return;
                android.util.Log.e("Dinle", "Hazırlık", ex);
                Reader.error = "Hazırlık durdu. Hazır parçalar korundu.";
                cancel(Preparation.this);
              });
        }
      }
    }
    Reader.jobs.addLast(new Job());
  }

  public void onTimeout(int startId, int fgsType) {
    cancel(this);
  }

  public void onDestroy() {
    alive = false;
    if (generation == epoch) Reader.progress = "";
    if (lock.isHeld()) lock.release();
    stopForeground(STOP_FOREGROUND_REMOVE);
    super.onDestroy();
  }
}
