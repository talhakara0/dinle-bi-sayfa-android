package dev.dinlebi;

import ai.onnxruntime.*;
import android.content.Context;
import java.io.*;
import java.nio.*;
import java.text.Normalizer;
import java.util.*;
import org.json.*;

/** Serialized by Reader.jobs. All four speakers share one set of sessions. */
final class Supertonic {
  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession duration, encoder, estimator, vocoder;
  final JSONArray alphabet;
  final Map<String, JSONObject> speakers = new HashMap<>();
  static final int STEPS = 6;

  Supertonic(Context c) throws Exception {
    alphabet = new JSONArray(asset(c, "onnx/unicode_indexer.json"));
    try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) {
      o.setIntraOpNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
      o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
      o.addConfigEntry("session.intra_op.allow_spinning", "0");
      duration = Voice.load(c, "s3/onnx/duration_predictor", o);
      encoder = Voice.load(c, "s3/onnx/text_encoder", o);
      estimator = Voice.load(c, "s3/onnx/vector_estimator", o);
      vocoder = Voice.load(c, "s3/onnx/vocoder", o);
    }
  }

  static String asset(Context c, String name) throws IOException {
    try (InputStream in = c.getAssets().open("s3/" + name);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] bytes = new byte[8192];
      for (int n; (n = in.read(bytes)) != -1; ) out.write(bytes, 0, n);
      return out.toString("UTF-8");
    }
  }

  OnnxTensor style(JSONObject obj, String name, int rows, int cols) throws Exception {
    JSONArray data = obj.getJSONObject(name).getJSONArray("data").getJSONArray(0);
    float[][][] values = new float[1][rows][cols];
    for (int i = 0; i < rows; i++) {
      JSONArray row = data.getJSONArray(i);
      for (int j = 0; j < cols; j++) values[0][i][j] = (float) row.getDouble(j);
    }
    return OnnxTensor.createTensor(env, values);
  }

  OnnxTensor ones(int n) throws Exception {
    float[][][] a = new float[1][1][n];
    Arrays.fill(a[0][0], 1);
    return OnnxTensor.createTensor(env, a);
  }

  static OnnxTensor output(OrtSession.Result result) {
    return (OnnxTensor) result.get(0);
  }

  int[] create(Context c, String speaker, String line, File file) throws Exception {
    if (!speakers.containsKey(speaker))
      speakers.put(speaker, new JSONObject(asset(c, "voice_styles/" + speaker + ".json")));
    JSONObject s = speakers.get(speaker);
    Narration narration = new Narration(line);
    String text = "<tr>" + Normalizer.normalize(narration.text, Normalizer.Form.NFKD) + "</tr>";
    int n = text.length();
    long[][] ids = new long[1][n];
    for (int i = 0; i < n; i++) {
      int value = alphabet.optInt(text.charAt(i), -1);
      ids[0][i] = value < 0 ? alphabet.getInt(32) : value;
    }
    try (OnnxTensor input = OnnxTensor.createTensor(env, ids);
        OnnxTensor mask = ones(n);
        OnnxTensor dp = style(s, "style_dp", 8, 16);
        OnnxTensor ttl = style(s, "style_ttl", 50, 256)) {
      Map<String, OnnxTensor> args = new HashMap<>();
      args.put("text_ids", input);
      args.put("text_mask", mask);
      args.put("style_dp", dp);
      int frames;
      try (OrtSession.Result prediction = duration.run(args)) {
        float seconds = output(prediction).getFloatBuffer().get();
        frames = (int) Math.ceil(seconds * 44100 / 3072);
        if (frames <= 0 || frames > 575) throw new IOException("Geçersiz ses süresi");
      }
      args.remove("style_dp");
      args.put("style_ttl", ttl);
      float[] noise = new float[144 * frames];
      Random rand = new Random(text.hashCode());
      for (int i = 0; i < noise.length; i++) noise[i] = (float) rand.nextGaussian();
      try (OrtSession.Result encoded = encoder.run(args);
          OnnxTensor latentMask = ones(frames);
          OnnxTensor total = OnnxTensor.createTensor(env, new float[] {STEPS});
          OnnxTensor initial =
              OnnxTensor.createTensor(env, FloatBuffer.wrap(noise), new long[] {1, 144, frames})) {
        args.remove("text_ids");
        args.put("text_emb", output(encoded));
        args.put("latent_mask", latentMask);
        args.put("total_step", total);
        OrtSession.Result last = null;
        try {
          for (int i = 0; i < STEPS; i++) {
            if (!speaker.equals(Reader.speaker(c)))
              throw new java.util.concurrent.CancellationException();
            try (OnnxTensor step = OnnxTensor.createTensor(env, new float[] {i})) {
              args.put("current_step", step);
              args.put("noisy_latent", last == null ? initial : output(last));
              OrtSession.Result next = estimator.run(args);
              if (last != null) last.close();
              last = next;
            }
          }
          try (OrtSession.Result result =
              vocoder.run(Collections.singletonMap("latent", output(last)))) {
            FloatBuffer pcm = output(result).getFloatBuffer();
            int size = (int) (pcm.remaining() * 48000L / 44100);
            FloatBuffer samples = FloatBuffer.allocate(size);
            for (int i = 0; i < size; i++) {
              double pos = i * 44100.0 / 48000;
              int j = (int) pos;
              float sample = pcm.get(j);
              samples.put(
                  i,
                  sample
                      + (pcm.get(Math.min(j + 1, pcm.limit() - 1)) - sample) * (float) (pos - j));
            }
            Voice.writeWav(file, samples, narration.pause);
            // This model supplies utterance duration, not word boundaries.
            String[] words = line.split(" ");
            int[] ends = new int[words.length];
            int chars = 0;
            for (int i = 0; i < words.length; i++) {
              chars += words[i].length() + (i == 0 ? 0 : 1);
              ends[i] = (int) ((long) chars * size / 48 / line.length());
            }
            ends[ends.length - 1] += narration.pause;
            return ends;
          }
        } finally {
          if (last != null) last.close();
        }
      }
    }
  }
}
