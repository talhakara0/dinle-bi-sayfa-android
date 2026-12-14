package dev.dinlebi;

import java.nio.FloatBuffer;
import java.util.*;
import java.util.regex.*;

/** Keep a map from PDF words to model words even when one number expands to many. */
final class Narration {
  static final Map<String, String> readings = new HashMap<>();

  static {
    for (String pair :
        new String[] {
          "TBMM=te be me me",
          "MGM=me ge me",
          "OED=o e de",
          "ABD=a be de",
          "TRT=te re te",
          "TDK=te de ke",
          "TCDD=te ce de de",
          "KDV=ke de ve",
          "TC=te ce",
          "SGK=se ge ke",
          "Dr.=doktor",
          "Prof.=profesör",
          "Doç.=doçent",
          "Av.=avukat",
          "Sn.=sayın",
          "vb.=ve benzeri",
          "vs.=vesaire",
          "örn.=örneğin"
        }) {
      String[] row = pair.split("=");
      readings.put(row[0], row[1]);
    }
  }

  static final Pattern code = Pattern.compile("^([\\p{Lu}.]+)(['’]\\p{L}+)?([,;:!?]?)$");
  static final Pattern emphasis =
      Pattern.compile(
          "(?:ACİL|ASLA|BAK|BEKLE|BIRAK|ÇABUK|DERHAL|DİKKAT|DİNLE|DUR|EVET|GEL|GERİ|GİT|HAYIR|HEMEN|KESİN|LÜTFEN|MUTLAKA|SAKIN|ŞİMDİ|SUS|TAMAM|UNUTMA|YAP|YAPMA|YALNIZ|YETER)");
  final int[] last;
  final boolean[] stress;
  final int pause;
  final String text;

  // Prefer a sentence or clause boundary inside the model's context window.
  static int cut(String text, int start) {
    int limit = Math.min(start + 180, text.length());
    if (limit == text.length()) return limit;
    int space = start, sentence = start, clause = start;
    for (int i = start + 1; i <= limit; i++) {
      if (text.charAt(i) != ' ') continue;
      char mark = text.charAt(i - 1);
      if (".!?…".indexOf(mark) >= 0) {
        String prev = text.substring(space, i).trim();
        if (!readings.containsKey(prev) && !prev.matches("(?:\\p{Lu}\\.)+")) sentence = i;
      } else if (",;:".indexOf(mark) >= 0) clause = i;
      space = i;
    }
    if (sentence > start) return sentence;
    if (clause > start + 35) return clause;
    return space > start ? space : limit;
  }

  Narration(String line) {
    String[] tokens = line.trim().split("\\s+");
    last = new int[tokens.length];
    stress = new boolean[tokens.length];
    StringBuilder out = new StringBuilder();
    int count = 0;
    boolean prose = line.matches(".*\\p{Ll}.*");
    for (int i = 0; i < tokens.length; i++) {
      String token = tokens[i];
      int span = 1;
      if (token.matches("\\p{Lu}\\.?")) {
        String run = token.replace(".", "");
        for (int j = i + 1;
            j < tokens.length && j < i + 4 && tokens[j].matches("\\p{Lu}\\.?");
            j++) {
          run += tokens[j].replace(".", "");
          if (j >= i + 2 && readings.containsKey(run)) {
            span = j - i + 1;
            token = run;
            break;
          }
        }
      }
      Matcher m = code.matcher(token);
      if (m.matches()) {
        String key = m.group(1).replace(".", "");
        if (readings.containsKey(key)) {

          token = readings.get(key) + (m.group(2) == null ? "" : m.group(2)) + m.group(3);
        }
      }
      String clean = Voice.normalize(readings.getOrDefault(token, token));
      String word = tokens[i].replaceAll("[^\\p{L}]", "");
      stress[i] = prose && emphasis.matcher(word).matches();
      if (!clean.isEmpty()) {
        if (out.length() > 0) out.append(' ');
        out.append(clean);
        count += clean.split(" ").length;
      }
      for (int k = 0; k < span; k++) last[i + k] = count - span + k;
      i += span - 1;
    }
    String s = out.toString();
    pause = s.matches(".*[.?!]$") ? 250 : 120;
    text = s.isEmpty() || pause == 250 ? s : s.replaceFirst("[,;:]$", "") + ".";
  }

  int[] finish(FloatBuffer pcm, int[] ends) {
    int[] mapped = new int[last.length];
    int start = 0;
    for (int i = 0; i < last.length; i++) {
      int end = last[i] < 0 ? 0 : ends[last[i]];
      mapped[i] = end;
      if (stress[i]) boost(pcm, start * 48, Math.min(end * 48, pcm.limit()));
      start = end;
    }
    mapped[mapped.length - 1] = pcm.remaining() / 48 + pause;
    return mapped;
  }

  static void boost(FloatBuffer pcm, int a, int b) {
    int ramp = Math.min(960, (b - a) / 3);
    if (ramp <= 0) return;
    float peak = 0;
    for (int i = a; i < b; i++) peak = Math.max(peak, Math.abs(pcm.get(i)));
    float gain = Math.min(1.1885022f, .99f / peak);
    if (gain <= 1) return;
    for (int i = a; i < b; i++) {
      float fade = (float) Math.min(ramp, Math.min(i - a, b - 1 - i)) / ramp;
      pcm.put(i, pcm.get(i) * (1 + (gain - 1) * fade));
    }
  }
}
