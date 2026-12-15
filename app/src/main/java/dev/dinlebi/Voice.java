package dev.dinlebi;

import ai.onnxruntime.*;
import android.content.Context;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** One instance, serialized inference. Inputs and audio never leave the device. */
final class Voice {
  private final OrtEnvironment env = OrtEnvironment.getEnvironment();
  private final OrtSession text, sound, decode;
  private final Map<Character, Integer> alphabet = new HashMap<>();
  static final Locale TR = new Locale("tr");
  static final int RATE = 48000;

  Voice(Context c) throws Exception {
    try (BufferedReader in =
        new BufferedReader(
            new InputStreamReader(c.getAssets().open("vocab"), StandardCharsets.UTF_8))) {
      String line;
      int i = 0;
      while ((line = in.readLine()) != null) {
        if (line.length() == 1) alphabet.put(line.charAt(0), i);
        i++;
      }
    }
    try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) {
      o.setIntraOpNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
      o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
      o.addConfigEntry("session.intra_op.allow_spinning", "0");
      text = load(c, "text", o);
      sound = load(c, "sound", o);
      decode = load(c, "decode", o);
    }
  }

  static OrtSession load(Context c, String key, OrtSession.SessionOptions opts) throws Exception {
    try (android.content.res.AssetFileDescriptor fd = c.getAssets().openFd(key + ".onnx");
        FileInputStream stream = fd.createInputStream()) {
      return OrtEnvironment.getEnvironment()
          .createSession(
              stream
                  .getChannel()
                  .map(
                      java.nio.channels.FileChannel.MapMode.READ_ONLY,
                      fd.getStartOffset(),
                      fd.getLength()),
              opts);
    }
  }

  private static final String[] ONES = "sıfır bir iki üç dört beş altı yedi sekiz dokuz".split(" ");

  private static String number(String s) {
    if (s.length() > 9 || s.startsWith("0")) {
      StringBuilder b = new StringBuilder();
      for (char c : s.toCharArray()) b.append(ONES[c - '0']).append(' ');
      return b.toString();
    }
    int n = Integer.parseInt(s);
    if (n < 10) return ONES[n];
    if (n < 100)
      return "x on yirmi otuz kırk elli altmış yetmiş seksen doksan".split(" ")[n / 10]
          + (n % 10 == 0 ? "" : " " + ONES[n % 10]);
    int f = n >= 1000000 ? 1000000 : n >= 1000 ? 1000 : 100;
    return (n / f == 1 && f < 1000000 ? "" : number("" + (n / f)) + " ")
        + (f == 100 ? "yüz" : f == 1000 ? "bin" : "milyon")
        + (n % f == 0 ? "" : " " + number("" + (n % f)));
  }

  static String normalize(String line) {
    Matcher m = Pattern.compile("[0-9]+").matcher(line);
    StringBuffer b = new StringBuffer();
    while (m.find()) m.appendReplacement(b, " " + number(m.group()) + " ");
    return m.appendTail(b)
        .toString()
        .toLowerCase(TR)
        .replace("…", ".")
        .replace("—", " ")
        .replace("–", " ")
        .replace('â', 'a')
        .replace('î', 'i')
        .replace('û', 'u')
        .replace('’', (char) 39)
        .replace("%", " yüzde ")
        .replaceAll("[^a-zçğıöşü.,!?:;' -]", " ")
        .trim()
        .replaceAll(" +", " ");
  }

  private OnnxTensor tensor(Object a) throws Exception {
    return OnnxTensor.createTensor(env, a);
  }

  private static boolean[][] mask(int n) {
    boolean[][] m = new boolean[1][n];
    Arrays.fill(m[0], true);
    return m;
  }

  int[] create(String line, File dest) throws Exception {
    Narration narration = new Narration(line);
    String s = narration.text;
    int n = s.length(), w = 0, start = 0;
    if (n == 0) throw new IOException("Okunabilir metin yok");
    long[][] ids = new long[1][n], cw = new long[1][n], ws = new long[1][n];
    for (int i = 0; i < n; i++) {
      if (i > 0 && s.charAt(i - 1) == ' ') {
        w++;
        start = i;
      }
      ids[0][i] = alphabet.getOrDefault(s.charAt(i), 1);
      cw[0][i] = w;
      ws[0][i] = start;
    }
    try (OnnxTensor letters = tensor(ids);
        OnnxTensor mask = tensor(mask(n))) {
      Map<String, OnnxTensor> input = new HashMap<>();
      input.put("ids", letters);
      input.put("mask", mask);
      try (OrtSession.Result h = text.run(input)) {
        float[] ds = ((float[][]) h.get(1).getValue())[0], sums = new float[w + 1];
        for (int i = 0; i < n; i++) sums[(int) cw[0][i]] += ds[i];
        int[] ends = new int[w + 1];
        int t = 0;
        for (int i = 0; i <= w; i++) {
          t += Math.max(1, Math.min(250, (int) Math.rint(sums[i])));
          ends[i] = t * 40;
        }
        if (t > 750) throw new IOException("Metin parçası çok uzun");
        long[][] fw = new long[1][t];
        float[][] fp = new float[1][t];
        for (int i = 0, j = 0; i <= w; i++) {
          int count = ends[i] / 40 - j;
          for (int k = 0; k < count; k++, j++) {
            fw[0][j] = i;
            fp[0][j] = (float) k / count;
          }
        }
        Random r = new Random(s.hashCode());
        float[] noise = new float[4 * t * 64];
        for (int i = 0; i < noise.length; i++) noise[i] = (float) r.nextGaussian();
        try (OnnxTensor a = tensor(cw);
            OnnxTensor b = tensor(ws);
            OnnxTensor c = tensor(fw);
            OnnxTensor d = tensor(fp);
            OnnxTensor e = tensor(mask(t));
            OnnxTensor g =
                OnnxTensor.createTensor(env, FloatBuffer.wrap(noise), new long[] {1, 4, t, 64})) {
          input.remove("ids");
          input.put("h", (OnnxTensor) h.get(0));
          input.put("dur", (OnnxTensor) h.get(1));
          input.put("cw", a);
          input.put("wstart", b);
          input.put("fw", c);
          input.put("fp", d);
          input.put("fmask", e);
          input.put("noise", g);
          try (OrtSession.Result z = sound.run(input);
              OrtSession.Result pcm =
                  decode.run(Collections.singletonMap("z", (OnnxTensor) z.get(0)))) {
            FloatBuffer samples = ((OnnxTensor) pcm.get(0)).getFloatBuffer();
            ends = narration.finish(samples, ends);
            writeWav(dest, samples, narration.pause);
          }
        }
        return ends;
      }
    }
  }

  static void writeWav(File file, FloatBuffer samples, int pause) throws IOException {
    writeWav(file, samples, pause, RATE);
  }

  static void writeWav(File file, FloatBuffer samples, int pause, int rate) throws IOException {
    int bytes = (samples.remaining() + pause * rate / 1000) * 2;
    ByteBuffer out = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
    out.putInt(0x46464952)
        .putInt(36 + bytes)
        .putInt(0x45564157)
        .putInt(0x20746d66)
        .putInt(16)
        .putShort((short) 1)
        .putShort((short) 1)
        .putInt(rate)
        .putInt(rate * 2)
        .putShort((short) 2)
        .putShort((short) 16)
        .putInt(0x61746164)
        .putInt(bytes);
    while (samples.hasRemaining())
      out.putShort((short) (32767 * Math.max(-1, Math.min(1, samples.get()))));
    try (FileOutputStream stream = new FileOutputStream(file)) {
      stream.write(out.array());
    }
  }
}
