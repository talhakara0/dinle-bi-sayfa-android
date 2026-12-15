package dev.dinlebi;
import android.app.Instrumentation;
import android.os.Bundle;
import java.io.File;
import org.json.*;
public class DfkiTest extends Instrumentation {
  public void onCreate(Bundle args) { super.onCreate(args); start(); }
  public void onStart() {
    Bundle result = new Bundle();
    try {
      android.content.Context c = getTargetContext();
      File dir = new File(c.getCacheDir(), "dfki-test");
      dir.mkdirs();
      String text = "Akşamın serinliği açık pencereden içeri süzülüyordu. Birden kapı çaldı. Bu saatte kim gelmiş olabilirdi?";
      String speaker = Reader.speaker(c);
      if (!speaker.equals("DFKI")) throw new Exception("Default: " + speaker);
      JSONArray lines = new JSONArray().put(new JSONObject().put("s",text));
      long start = System.currentTimeMillis();
      JSONObject timing = Reader.render(c,dir,lines,0,speaker);
      result.putString("default",speaker);
      result.putString("timing",timing.toString());
      result.putLong("ms",System.currentTimeMillis()-start);
      result.putLong("bytes",Reader.audio(dir,0,speaker).length());
      finish(-1,result);
    } catch(Throwable t) {result.putString("error", android.util.Log.getStackTraceString(t));finish(0,result);}
  }
}
