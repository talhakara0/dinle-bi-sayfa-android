package dev.dinlebi;

import android.app.Instrumentation;
import android.content.*;
import android.media.MediaPlayer;
import android.os.*;
import android.util.Log;
import java.io.*;
import org.json.*;

public class BufferTest extends Instrumentation {
  static final String TAG="DinleTest";
  static final class Probe extends Reader {
    long start, wait, worst, first, seekStart;
    int transitions;
    volatile int started=-1;
    volatile boolean failed;
    Probe(Context c, File data, JSONArray text) {
      attachBaseContext(c);
      prefs = c.getSharedPreferences("isolated-test",0);
      wake = c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"dinle:test");
      wake.setReferenceCounted(false);
      dir=data; parts=text; chapters=new JSONArray(); id="probe"; i=0; speed=1.5f;
    }
    @Override MediaPlayer newPlayer() {
      MediaPlayer p=new MediaPlayer();
      p.setVolume(0f,0f);
      return p;
    }
    @Override void prepareAhead() {}
    @Override void pause() {failed=true;running=false;cancelSeek();release();}
    @Override void notifyState() {
      long now=SystemClock.elapsedRealtime();
      if (buffering) {wait=now;return;}
      if (player==null || !player.isPlaying()) return;
      long gap=now-wait;
      if (first==0) first=gap;
      else {transitions++;worst=Math.max(worst,gap);}
      Log.i(TAG,"part="+i+" gapMs="+gap+" speed="+player.getPlaybackParams().getSpeed()+" duration="+player.getDuration()+" at="+(now-start));
      started=i;
    }
  }
  Probe r;
  String book;
  public void onCreate(Bundle args){super.onCreate(args);book=args.getString("book");start();}
  void await(int part, int seconds) throws Exception {
    long deadline=SystemClock.elapsedRealtime()+seconds*1000L;
    while (!r.failed && r.started<part && SystemClock.elapsedRealtime()<deadline) Thread.sleep(100);
    if(r.failed || r.started<part) throw new IOException("part="+r.started+" "+Reader.error);
  }
  public void onStart(){
    Bundle out=new Bundle(); int result=0;
    try {
      Context c=getTargetContext();
      File original=Books.folder(c,book);
      JSONArray src=Books.parts(original),copy=new JSONArray();
      for(int j=2;j<100;j++) copy.put(src.getJSONObject(j));
      File data=new File(c.getCacheDir(),"reserve-"+SystemClock.elapsedRealtime());
      if(!data.mkdirs())throw new IOException("cache");
      runOnMainSync(()->{r=new Probe(c,data,copy);r.running=true;r.start=SystemClock.elapsedRealtime();r.load(true);});
      await(0,180);
      out.putLong("startupMs",r.first);
      int n=0; long ms=0;
      while(n<copy.length() && Reader.ready(data,n,"DFKI")) ms+=Reader.durationMs(Reader.audio(data,n++,"DFKI"));
      out.putLong("reserveMs",ms);
      if(ms<67500)throw new IOException("short reserve "+ms);
      Log.i(TAG,"readyMs="+ms);
      await(4,70);
      int before=r.started;
      long mark=SystemClock.elapsedRealtime();
      runOnMainSync(()->r.skip(15000));
      await(before+1,10);
      out.putLong("skipMs",SystemClock.elapsedRealtime()-mark);
      int after=r.started;
      await(after+12,165);
      out.putLong("worstMs",r.worst);
      out.putInt("transitions",r.transitions);
      if(Reader.ready(data,85,"DFKI"))throw new IOException("target already ready");
      mark=SystemClock.elapsedRealtime();
      runOnMainSync(()->{r.move(80,0);r.move(85,0);});
      await(85,55);
      out.putLong("coldSeekMs",SystemClock.elapsedRealtime()-mark);
      out.putLong("coldSwitchGapMs",r.worst);
      out.putInt("finalPart",r.started);
      result=-1;
    }catch(Throwable t){out.putString("error",Log.getStackTraceString(t));}
    finally {runOnMainSync(()->{if(r!=null){r.running=false;r.cancelSeek();r.release();}});}
    finish(result,out);
  }
}
