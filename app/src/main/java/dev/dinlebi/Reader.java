package dev.dinlebi;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Player state and MediaPlayer live on the main looper. Only inference runs on the worker. */
public class Reader extends Service {
  static volatile Reader active;
  static volatile String error = "", progress = "";
  static Supertonic studio;
  static Dfki dfki;
  static final ExecutorService cachedPlayback = Executors.newSingleThreadExecutor();

  static String speaker(Context c) {
    return c.getSharedPreferences("reader", 0).getString("speaker", "DFKI");
  }

  static String suffix(String speaker) {
    if (speaker.equals("DFKI")) return ".dfki1";
    return speaker.equals("EMA") ? ".v2" : "." + speaker + ".s3";
  }

  static final LinkedBlockingDeque<Runnable> jobs = new LinkedBlockingDeque<>();
  static volatile Voice voice;

  static void warm(Context ctx) {
    if (!speaker(ctx).equals("EMA") || voice != null) return;
    Context app = ctx.getApplicationContext();
    jobs.addLast(
        () -> {
          if (voice == null)
            try {
              voice = new Voice(app);
            } catch (Exception e) {
              fail(e);
            }
        });
  }

  static {
    Thread worker =
        new Thread(
            () -> {
              while (true)
                try {
                  jobs.take().run();
                } catch (Exception ex) {
                  fail(ex);
                }
            },
            "EMA");
    worker.start();
  }

  static void fail(Exception e) {
    android.util.Log.e("Dinle", "Ses", e);
    error = "Ses üretilemedi. " + e.getClass().getSimpleName();
  }

  final Handler main = new Handler(Looper.getMainLooper());
  SharedPreferences prefs;
  MediaSession session;
  AudioManager am;
  AudioFocusRequest focus;
  PowerManager.WakeLock wake;
  MediaPlayer player;
  File dir;
  JSONObject book;
  JSONArray parts, chapters;
  String id = "";
  volatile int gen;
  int i, offset;
  boolean running, buffering, focusPaused, stopAtEnd;
  long sleep, lastTick;
  volatile float speed;
  volatile String bufferLabel = "";
  private static final int START_SECONDS = 45;
  private static final int AHEAD_SECONDS = 60;
  private volatile int windowToken, seekSerial;
  int pendingIndex = -1, pendingMs;

  void cancelSeek() {
    seekSerial++;
    pendingIndex = -1;
  }


  static java.util.function.Supplier<MediaPlayer> playerFactory = MediaPlayer::new;
  MediaPlayer newPlayer() { return playerFactory.get(); }

  static boolean ready(File d, int index, String voiceName) {
    return audio(d, index, voiceName).length() > 44
        && new File(d, index + suffix(voiceName) + ".time").isFile();
  }

  int endOfWindow() {
    if (stopAtEnd)
      for (int n = 0; n < chapters.length(); n++) {
        int end = chapters.optJSONObject(n).optInt("i");
        if (end > i) return end;
      }
    return parts.length();
  }

  // Only one inference may run at a time. Yield after each part so a seek can overtake it.
  void reserve(boolean startup, Runnable start) {
    int token = ++windowToken, version = gen, first = i, limit = endOfWindow();
    File folder = dir;
    JSONArray lines = parts;
    String selected = speaker(this);
    int pos = position(), epoch = Preparation.epoch;
    class Window implements Runnable {
      int next = first;
      long total = -pos;
      boolean valid() { return token == windowToken && version == gen; }
      public void run() {
        if (!valid()) return;
        try {
          int goal = startup ? START_SECONDS : AHEAD_SECONDS;
          long target = Math.round(goal * 1000 * speed);
          while (next < limit && total < target && ready(folder, next, selected)) {
            total += durationMs(audio(folder, next++, selected));
          }
          if (!valid()) return;
          if (total >= target || next >= limit || epoch != Preparation.epoch) {
            if (startup) {
              bufferLabel = "";
              if (ready(folder, first, selected)) cachedPlayback.execute(start);
              else jobs.addFirst(start);
            }
            return;
          }
          if (startup) bufferLabel = "Ses hazırlanıyor · " +
              Math.max(0, (int)(total / 1000 / speed)) + " / " + goal + " sn";
          render(getApplicationContext(), folder, lines, next, selected);
          if (valid()) jobs.addFirst(this);
        } catch (Exception ex) {
          if (!valid()) return;
          if (startup) {
            bufferLabel = "";
            jobs.addFirst(start);
          }
          android.util.Log.w("Dinle", "DFKI ön hazırlığı", ex);
        }
      }
    }
    jobs.addFirst(new Window());
  }

  JSONArray timings = new JSONArray();

  static String day() {
    return new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date());
  }

  final BroadcastReceiver unplug =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent intent) {
          pause();
        }
      };

  static long durationMs(File f) {
    int hz = f.getName().endsWith(".dfki1.wav") ? 22050 : Voice.RATE;
    return Math.max(0L, f.length() - 44) * 500 / hz;
  }

  static File audio(File d, int n, String speaker) {
    return new File(d, n + suffix(speaker) + ".wav");
  }

  static JSONObject render(Context c, File d, JSONArray lines, int n, String speaker)
      throws Exception {
    File file = audio(d, n, speaker);
    if (file.exists() && new File(d, n + suffix(speaker) + ".time").exists())
      return Books.read(d, n + suffix(speaker) + ".time");

    File temp = new File(d, n + ".part");
    if (d.getUsableSpace() < 32000000) throw new IOException("Depolama alanı yetersiz");
    int[] ends;
    String line = lines.getJSONObject(n).getString("s");
    if (speaker.equals("DFKI")) {
      if (dfki == null) dfki = new Dfki(c);
      ends = dfki.create(line, temp);
    } else if (speaker.equals("EMA")) {
      if (voice == null) voice = new Voice(c);
      ends = voice.create(line, temp);
    } else {
      if (studio == null) studio = new Supertonic(c);
      ends = studio.create(c, speaker, line, temp);
    }
    JSONObject result = new JSONObject().put("ends", new JSONArray(ends));
    Books.write(d, n + suffix(speaker) + ".time", result);
    if (!temp.renameTo(file)) throw new IOException("Ses saklanamadı");
    new File(d, n + ".wav").delete();
    new File(d, n + ".time").delete();
    return result;
  }

  public IBinder onBind(Intent intent) {
    return null;
  }

  public void onCreate() {
    super.onCreate();
    active = this;
    prefs = getSharedPreferences("reader", 0);
    speed = prefs.getFloat("speed", 1f);
    getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel("play", "Dinleme", NotificationManager.IMPORTANCE_LOW));
    wake =
        getSystemService(PowerManager.class)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dinle:voice");
    wake.setReferenceCounted(false);
    am = getSystemService(AudioManager.class);
    focus =
        new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes())
            .setOnAudioFocusChangeListener(
                change -> {
                  if (change < 0) {
                    boolean was = running;
                    focusPaused = change != AudioManager.AUDIOFOCUS_LOSS;
                    pause();
                    focusPaused = was && change != AudioManager.AUDIOFOCUS_LOSS;
                  } else if (change == AudioManager.AUDIOFOCUS_GAIN && focusPaused) {
                    focusPaused = false;
                    play();
                  }
                })
            .build();
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(
          unplug,
          new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
          RECEIVER_NOT_EXPORTED);
    else registerReceiver(unplug, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    session = new MediaSession(this, "Dinle");
    session.setCallback(
        new MediaSession.Callback() {
          public void onPlay() {
            play();
          }

          public void onPause() {
            pause();
          }

          public void onStop() {
            pause();
            stopSelf();
          }

          public void onSkipToNext() {
            skip(15000);
          }

          public void onSkipToPrevious() {
            skip(-15000);
          }

          public void onFastForward() {
            skip(15000);
          }

          public void onRewind() {
            skip(-15000);
          }

          public void onSeekTo(long ms) {
            move(i, (int) ms);
          }
        });
    session.setActive(true);
    lastTick = SystemClock.elapsedRealtime();
    main.postDelayed(tick, 500);
  }

  AudioAttributes attributes() {
    return new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build();
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          long now = SystemClock.elapsedRealtime();
          if (running && !buffering && player != null) {
            String key = "day" + day();
            prefs
                .edit()
                .putLong(key, prefs.getLong(key, 0) + Math.min(1000, now - lastTick))
                .apply();
            save();
          }
          lastTick = now;
          if (sleep > 0 && now >= sleep) {
            sleep = 0;
            pause();
          }
          main.postDelayed(this, 1000);
        }
      };

  int position() {
    return player == null ? offset : player.getCurrentPosition();
  }

  void save() {
    if (id.isEmpty()) return;
    prefs
        .edit()
        .putInt(id + "i", i)
        .putInt(id + "ms", position())
        .putString(id + "positionVoice", speaker(this))
        .putLong(id + "at", System.currentTimeMillis())
        .apply();
  }

  void release() {
    if (player != null) {
      offset = position();
      player.release();
      player = null;
    }
    if (wake.isHeld()) wake.release();
    gen++;
    windowToken++;
    bufferLabel = "";
    buffering = false;
  }

  void pause() {
    cancelSeek();
    if (!focusPaused) am.abandonAudioFocusRequest(focus);
    focusPaused = false;
    running = false;
    release();
    save();
    notifyState();
    stopForeground(STOP_FOREGROUND_DETACH);
  }

  public void onDestroy() {
    cancelSeek();
    active = null;
    running = false;
    release();
    save();
    main.removeCallbacksAndMessages(null);
    unregisterReceiver(unplug);
    am.abandonAudioFocusRequest(focus);
    session.release();
    getSystemService(NotificationManager.class).cancel(7);
    super.onDestroy();
  }

  public int onStartCommand(Intent intent, int flags, int start) {
    startForeground(7, notification());
    try {
      String action = intent.getAction();
      if ("pause".equals(action)) {
        pause();
        return START_NOT_STICKY;
      }
      if ("back".equals(action) || "forward".equals(action)) {
        skip("back".equals(action) ? -15000 : 15000);
        if (!running) stopForeground(STOP_FOREGROUND_DETACH);
        return START_NOT_STICKY;
      }
      String next = intent.getStringExtra("id");
      boolean switched = next != null && !next.equals(id);
      if (switched) {
        cancelSeek();
        save();
        release();
        running = false;
        dir = Books.folder(this, next);
        book = Books.read(dir, "meta");
        parts = Books.parts(dir);
        chapters = book.getJSONArray("chapters");
        id = next;
        i = prefs.getInt(id + "i", 0);
        offset =
            speaker(this).equals(prefs.getString(id + "positionVoice", "EMA"))
                ? prefs.getInt(id + "ms", 0)
                : 0;
        if (prefs.getBoolean(id + "done", false)) {
          i = 0;
          offset = 0;
        } else if (System.currentTimeMillis() - prefs.getLong(id + "at", 0) > 1800000)
          offset = Math.max(0, offset - 5000);
        stopAtEnd = false;
      }
      if (id.isEmpty()) {
        stopSelf();
        return START_NOT_STICKY;
      }
      if (!switched
          && !running
          && !intent.hasExtra("index")
          && System.currentTimeMillis() - prefs.getLong(id + "at", 0) > 1800000)
        offset = Math.max(0, offset - 5000);
      if (intent.hasExtra("index")) {
        prefs.edit().putBoolean(id + "done", false).apply();
        int target = Math.max(Books.first(parts), Math.min(parts.length() - 1, intent.getIntExtra("index", 0)));
        if (running && !switched && intent.getIntExtra("ms", 0) != -2) {
          move(target, Math.max(0, intent.getIntExtra("ms", 0)));
          return START_NOT_STICKY;
        }
        cancelSeek();
        release();
        i = target;
        offset = Math.max(0, intent.getIntExtra("ms", 0));
      }
      if (intent.getIntExtra("ms", 0) == -2) {
        stopAtEnd = true;
        sleep = 0;
      }
      play(intent.hasExtra("index"));
    } catch (Exception ex) {
      fail(ex);
      stopSelf();
    }
    return START_NOT_STICKY;
  }

  void play() { play(false); }

  void play(boolean seek) {
    if (id.isEmpty()) return;
    if (am.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
      error = "Ses başka bir uygulama tarafından kullanılıyor";
      pause();
      return;
    }
    if (prefs.getBoolean(id + "done", false) && i == parts.length() - 1 && offset == 0) {
      i = 0;
      offset = 0;
    }
    if (i < Books.first(parts)) {
      i = Books.first(parts);
      offset = 0;
    }
    running = true;
    prefs.edit().putBoolean(id + "done", false).putString("last", id).apply();
    startForeground(7, notification());
    load(!seek);
    prepareAhead();
  }

  void prepareAhead() {
    if (prefs.getBoolean("automatic", true)) {
      int end = parts.length();
      int found = 0;
      for (int j = 0; j < chapters.length(); j++) {
        int boundary = chapters.optJSONObject(j).optInt("i");
        if (boundary > i && ++found == (stopAtEnd ? 1 : 2)) {
          end = boundary;
          break;
        }
      }
      Preparation.add(this, id, i, end, true);
    }
  }

  void move(int index, int ms) {
    cancelSeek();
    int target = Math.max(Books.first(parts), Math.min(parts.length() - 1, index));
    if (running && player != null && target == i) {
      player.seekTo(Math.min(ms, player.getDuration() - 1), MediaPlayer.SEEK_CLOSEST);
      return;
    }
    if (running && player != null && speaker(this).equals("DFKI") && !ready(dir, target, "DFKI")) {
      // Leave audible playback alone while the requested part is being made.
      int ticket = seekSerial;
      File folder = dir;
      JSONArray lines = parts;
      pendingIndex = target;
      pendingMs = ms;
      ++windowToken;
      jobs.addFirst(() -> {
        if (ticket != seekSerial) return;
        try {
          render(getApplicationContext(), folder, lines, target, "DFKI");
          main.post(() -> {
            if (ticket != seekSerial || !running) return;
            cancelSeek();
            commitMove(target, ms);
          });
        } catch (Exception e) {
          main.post(() -> {
            if (ticket == seekSerial) { cancelSeek(); fail(e); }
          });
        }
      });
      return;
    }
    commitMove(target, target == index ? ms : 0);
  }

  private void commitMove(int index, int ms) {
    release();
    i = Math.max(Books.first(parts), index);
    offset = i == index ? ms : 0;
    save();
    if (running) {
      load(false);
      if (Preparation.readyForNext) prepareAhead();
    } else notifyState();
  }

  int length(int k) {
    File f = audio(dir, k, speaker(this));
    return f.exists() ? (int) (Reader.durationMs(f)) : parts.optJSONObject(k).optInt("ms");
  }

  void skip(int delta) {
    if (parts == null) return;
    int k = pendingIndex >= 0 ? pendingIndex : i;
    int v = (pendingIndex >= 0 ? pendingMs : position()) + delta;
    while (v < 0 && k > 0) v += length(--k);
    while (k < parts.length() - 1 && v >= length(k)) v -= length(k++);
    move(k, Math.max(0, Math.min(length(k) - 1, v)));
  }

  void load(boolean prime) {
    release();
    int version = gen, at = i;
    String selected = speaker(this);
    File folder = dir;
    JSONArray lines = parts;
    buffering = true;
    timings = new JSONArray();
    wake.acquire(120000);
    save();
    notifyState();
    boolean cached = ready(folder, at, selected);
    Runnable playPart =
        () -> {
          if (version != gen) return;
          try {
            JSONObject generated =
                cached
                    ? Books.read(folder, at + suffix(selected) + ".time")
                    : render(getApplicationContext(), folder, lines, at, selected);
            main.post(
                () -> {
                  if (version != gen) return;
                  try {
                    timings = generated.getJSONArray("ends");
                    MediaPlayer p = newPlayer();
                    player = p;
                    p.setAudioAttributes(attributes());
                    p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
                    p.setDataSource(audio(folder, at, selected).getPath());
                    p.prepare();
                    p.setOnCompletionListener(
                        mp -> {
                          if (version == gen) advance();
                        });
                    p.setOnErrorListener(
                        (mp, a, b) -> {
                          if (version == gen) {
                            error = "Ses oynatılamadı";
                            pause();
                          }
                          return true;
                        });
                    if (offset > 0)
                      p.seekTo(Math.min(offset, p.getDuration() - 1), MediaPlayer.SEEK_CLOSEST);
                    p.setPlaybackParams(p.getPlaybackParams().setSpeed(speed));
                    p.start();
                    buffering = false;
                    if (selected.equals("DFKI") && prefs.getBoolean("automatic", true)
                        && Preparation.readyForNext) reserve(false, null);
                    notifyState();
                  } catch (Exception ex) {
                    fail(ex);
                    pause();
                  }
                });
            if (selected.equals("EMA") || !prefs.getBoolean("automatic", true))
              for (int j = at + 1; j < Math.min(at + 4, lines.length()); j++) {
                int ahead = j;
                jobs.addLast(
                    () -> {
                      if (version == gen)
                        try {
                          render(getApplicationContext(), folder, lines, ahead, selected);
                        } catch (Exception ex) {
                          android.util.Log.w("Dinle", "Ön hazırlık", ex);
                        }
                    });
              }
          } catch (Exception ex) {
            main.post(
                () -> {
                  if (version == gen) {
                    fail(ex);
                    pause();
                  }
                });
          }
        };
    if (prime && selected.equals("DFKI") && prefs.getBoolean("automatic", true)) {
      // A cached start never needs to queue behind a long synthesis.
      int end = endOfWindow();
      long buffered = -offset;
      for (int k = at; k < end && buffered < START_SECONDS * speed * 1000 && ready(folder,k,selected); k++)
        buffered += durationMs(audio(folder,k,selected));
      if (cached && buffered >= START_SECONDS * speed * 1000) cachedPlayback.execute(playPart);
      else reserve(true, playPart);
    } else if (cached) cachedPlayback.execute(playPart);
    else jobs.addFirst(playPart);
  }

  void advance() {
    release();
    offset = 0;
    if (i + 1 >= parts.length()) {
      prefs.edit().putBoolean(id + "done", true).putString(id + "finish", day()).apply();
      stopAtEnd = false;
      pause();
      return;
    }
    i++;
    if (stopAtEnd)
      for (int j = 0; j < chapters.length(); j++)
        if (chapters.optJSONObject(j).optInt("i") == i) {
          stopAtEnd = false;
          pause();
          return;
        }
    load(false);
    if (!stopAtEnd && Preparation.readyForNext) {
      for (int j = 0; j < chapters.length(); j++)
        if (chapters.optJSONObject(j).optInt("i") == i) {
          prepareAhead();
          break;
        }
    }
  }

  void changeSpeed(float s) {
    if (speed == s) return;
    speed = s;
    prefs.edit().putFloat("speed", s).apply();
    if (player != null) {
      player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
      if (running && speaker(this).equals("DFKI") && prefs.getBoolean("automatic", true)
          && Preparation.readyForNext) reserve(false, null);
    }
    notifyState();
  }

  PendingIntent command(String a) {
    return PendingIntent.getService(
        this, 0, new Intent(this, Reader.class).setAction(a), PendingIntent.FLAG_IMMUTABLE);
  }

  Notification notification() {
    PendingIntent open =
        PendingIntent.getActivity(
            this,
            0,
            getPackageManager().getLaunchIntentForPackage(getPackageName()),
            PendingIntent.FLAG_IMMUTABLE);
    return new Notification.Builder(this, "play")
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle(book == null ? "Dinle Bi’ Sayfa" : book.optString("title"))
        .setContentIntent(open)
        .setContentText(
            buffering ? "Ses hazırlanıyor…" : book == null ? "" : book.optString("author"))
        .setStyle(
            new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2))
        .addAction(android.R.drawable.ic_media_rew, "15 sn geri", command("back"))
        .addAction(
            running ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
            running ? "Duraklat" : "Dinle",
            command(running ? "pause" : "play"))
        .addAction(android.R.drawable.ic_media_ff, "15 sn ileri", command("forward"))
        .setOnlyAlertOnce(true)
        .build();
  }

  // Only the active MediaSession notification is posted here. It is exempt on Android 13+.
  @android.annotation.SuppressLint("NotificationPermission")
  void notifyState() {
    if (book == null) return;
    session.setMetadata(
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, book.optString("title"))
            .putString(MediaMetadata.METADATA_KEY_ARTIST, book.optString("author"))
            .putLong(MediaMetadata.METADATA_KEY_DURATION, length(i))
            .build());
    session.setPlaybackState(
        new PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_STOP
                    | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_FAST_FORWARD
                    | PlaybackState.ACTION_REWIND
                    | PlaybackState.ACTION_SEEK_TO)
            .setState(
                buffering
                    ? PlaybackState.STATE_BUFFERING
                    : running ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                position(),
                speed)
            .build());
    getSystemService(NotificationManager.class).notify(7, notification());
  }
}
