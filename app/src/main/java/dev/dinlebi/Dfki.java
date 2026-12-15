package dev.dinlebi;

import android.content.Context;
import android.content.res.AssetManager;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.nio.FloatBuffer;

/** Serialized by Reader.jobs. eSpeak requires a real directory on Android. */
final class Dfki {
  private final OfflineTts engine;
  Dfki(Context c) throws IOException {
    File root = new File(c.getNoBackupFilesDir(), "dfki-v1");
    File ready = new File(root, "ready");
    if (!ready.exists()) {
      unpack(c.getAssets(), "dfki", root);
      ready.createNewFile();
    }
    OfflineTtsConfig config = new OfflineTtsConfig();
    OfflineTtsModelConfig model = config.getModel();
    model.setNumThreads(3);
    OfflineTtsVitsModelConfig v = model.getVits();
    v.setModel(new File(root, "model.onnx").getPath());
    v.setTokens(new File(root, "tokens.txt").getPath());
    v.setDataDir(new File(root, "espeak-ng-data").getPath());
    v.setNoiseScale(.5f);
    v.setNoiseScaleW(.333f);
    engine = new OfflineTts(null, config);
  }

  private static void unpack(AssetManager assets, String path, File file) throws IOException {
    String[] children = assets.list(path);
    if (children != null && children.length > 0) {
      if (!file.isDirectory() && !file.mkdirs()) throw new IOException("Ses klasörü açılamadı");
      for (String child : children) unpack(assets, path + "/" + child, new File(file, child));
      return;
    }
    try (InputStream in = assets.open(path); FileOutputStream out = new FileOutputStream(file)) {
      byte[] buf = new byte[65536];
      for (int n; (n = in.read(buf)) > 0;) out.write(buf, 0, n);
    }
  }

  int[] create(String line, File dest) throws IOException {
    Narration n = new Narration(line);
    if (n.text.isEmpty()) throw new IOException("Okunabilir metin yok");
    GeneratedAudio audio = engine.generate(n.text, 0, 1f);
    float[] pcm = audio.getSamples();
    int hz = audio.getSampleRate();
    if (hz < 1 || pcm.length == 0) throw new IOException("DFKI ses üretemedi");
    Voice.writeWav(dest, FloatBuffer.wrap(pcm), n.pause, hz);
    String[] words = line.split(" ");
    int[] ends = new int[words.length];
    int chars = 0;
    for (int i = 0; i < words.length; i++) {
      chars += words[i].length() + (i == 0 ? 0 : 1);
      ends[i] = (int) (1000L * pcm.length * chars / hz / line.length());
    }
    ends[ends.length - 1] += n.pause;
    return ends;
  }
}
