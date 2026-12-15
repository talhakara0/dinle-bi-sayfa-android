package dev.dinlebi;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.util.*;


public class DeviceTest extends UxTest {
  String mode;
  public void onCreate(Bundle args){ mode=args.getString("mode","all");super.onCreate(args); }
  void log(String s){android.util.Log.i("DinleDevice",s);}
  long now(){return SystemClock.elapsedRealtime();}
  void send(int key)throws Exception{
    MediaController control=Reader.active.session.getController();
    for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})
      if(!control.dispatchMediaButtonEvent(new KeyEvent(action,key)))throw new IOException("key "+key);
    Thread.sleep(500);
  }
  int[] state(){
    int[] s=new int[5];
    runOnMainSync(()->{
      Reader r=Reader.active;
      if(r==null)return;
      s[0]=r.i;s[1]=r.position();s[2]=r.running?1:0;s[3]=r.buffering?1:0;
      s[4]=r.player!=null && r.player.isPlaying()?1:0;
    });
    return s;
  }
  void started(int seconds)throws Exception{
    long end=now()+seconds*1000L;
    while(now()<end){
      if(state()[4]==1)return;
      Thread.sleep(200);
    }
    throw new IOException("start timeout "+Arrays.toString(state())+" "+Reader.error);
  }
  boolean chooseCover()throws Exception{
    UiAutomation ui=getUiAutomation();
    android.accessibilityservice.AccessibilityServiceInfo info=ui.getServiceInfo();
    info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
    ui.setServiceInfo(info);
    for(int i=0;i<32;i++){
      Thread.sleep(500);
      AccessibilityNodeInfo root=ui.getRootInActiveWindow();
      if(root==null||!String.valueOf(root.getPackageName()).contains("documentsui"))continue;
      String pkg=root.getPackageName().toString();
      List<AccessibilityNodeInfo> list=root.findAccessibilityNodeInfosByViewId(pkg+":id/sub_menu_list");
      if(!list.isEmpty()){
        list.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Thread.sleep(800);
        continue;
      }
      for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("Kurk-Mantolu-Madonna-kapak")){
        if(!node.isVisibleToUser() || !"Kurk-Mantolu-Madonna-kapak.jpg".contentEquals(String.valueOf(node.getText())))continue;
        while(node!=null && !String.valueOf(node.getViewIdResourceName()).endsWith("item_root"))node=node.getParent();
        if(node!=null && node.isClickable())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
      }
    }
    return false;
  }
  void gallery()throws Exception{
    click("pick");
    ok(chooseCover(),"system picker filename");
    until("draft.coverDraft && draft.cover==='custom' && document.querySelector('.preview img')?.naturalWidth>0","gallery preview",20);
    click("save");
    check("books[0].cover==='custom' && books[0].custom","cover persisted");
    js("if(page==='player')goBack()");
    click("home");click("library");
    until("document.querySelector('.tile img')?.naturalWidth>0","library cover",10);
    shot("gallery",a.getWindow().getDecorView());
    log("GALLERY_OK");
  }
  void preview(int color)throws Exception{
    Bitmap image=Bitmap.createBitmap(80,120,Bitmap.Config.ARGB_8888);
    image.eraseColor(color);
    Books.save(image,new File(a.getCacheDir(),"TestCover.jpg"));
    runOnMainSync(()->{
      a.editing=bookId;
      a.onActivityResult(2,Activity.RESULT_OK,new Intent().setData(uri("TestCover")));
    });
    until("draft.coverDraft && document.querySelector('.preview img')?.naturalWidth===80","new cover preview",8);
  }
  String bookId;
  void cancelCover()throws Exception{
    bookId=js("books[0].id").replace("\"","");
    js("closeSheet();navigate('library')");
    click("open:"+bookId);click("edit");
    preview(Color.BLUE);click("save");
    check("books[0].cover==='custom' && books[0].custom","custom cover saved");
    File folder=a.dir(bookId);
    String saved=js("books[0].alternateCover ? 'custom2.jpg' : 'custom.jpg'").replace("\"","");
    File original=new File(folder,saved);
    byte[] bytes=java.nio.file.Files.readAllBytes(original.toPath());
    click("edit");preview(Color.RED);
    File tmp=new File(a.getCacheDir(),js("draft.coverDraft").replace("\"",""));
    click("close");
    js("refresh()");
    ok(!tmp.exists() && Arrays.equals(bytes,java.nio.file.Files.readAllBytes(original.toPath())),
        "discard leaves original cover intact");
    click("edit");preview(Color.GREEN);click("save");
    ok(!original.exists(),"replace old cover after saving");
    until("document.querySelector('.art img')?.naturalWidth===80","reloaded saved cover",6);
    click("edit");
  }
  void controls()throws Exception{
    started(160);
    log("PLAYING");
    send(KeyEvent.KEYCODE_MEDIA_PAUSE);
    ok(state()[2]==0,"media pause");
    int[] paused=state();
    Thread.sleep(1000);
    ok(state()[1]==paused[1],"pause position");
    send(KeyEvent.KEYCODE_MEDIA_PLAY);started(30);
    ok(state()[4]==1,"media play");
    int initial=state()[0];
    send(KeyEvent.KEYCODE_MEDIA_NEXT);started(10);
    int forward=state()[0];
    ok(forward>initial,"media next");
    send(KeyEvent.KEYCODE_MEDIA_PREVIOUS);started(10);
    ok(state()[0]<forward,"media previous");
    send(KeyEvent.KEYCODE_HEADSETHOOK);
    Thread.sleep(650);
    ok(state()[2]==0,"hook pause");
    send(KeyEvent.KEYCODE_HEADSETHOOK);
    Thread.sleep(650);started(30);
    ok(state()[4]==1,"hook resume");
    int before=state()[0];
    send(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);started(15);
    int after=state()[0];
    ok(after>before,"fast forward");
    send(KeyEvent.KEYCODE_MEDIA_REWIND);started(15);
    ok(state()[0]<after,"rewind");
    runOnMainSync(()->Reader.active.unplug.onReceive(a,new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)));
    ok(state()[2]==0,"simulated unplug pause");
    send(KeyEvent.KEYCODE_MEDIA_PLAY);started(30);
    log("KEYS_OK");
  }
  void locked()throws Exception{
    PowerManager power=a.getSystemService(PowerManager.class);
    KeyguardManager keyguard=a.getSystemService(KeyguardManager.class);
    BatteryManager battery=a.getSystemService(BatteryManager.class);
    log("LOCK_READY");
    long deadline=now()+90000;
    while(power.isInteractive()&&now()<deadline)Thread.sleep(300);
    ok(!power.isInteractive(),"screen off");
    long start=now(),last=start,off=0,locked=0,buf=0,stall=0,max=0,sample=start;
    int[] prev=state();int first=prev[0];
    boolean tested=false;
    while(now()-start<600000){
      if(!tested && now()-start>15000 && Build.VERSION.SDK_INT>=29){
        tested=true;
        runOnMainSync(()->{
          if(a.web!=null && a.web.getWebViewRenderProcess()!=null)
            log("renderer termination requested="+a.web.getWebViewRenderProcess().terminate());
        });
        Thread.sleep(900);
        ok(a.web==null && Reader.active!=null,"renderer loss isolated");
        last=now();
      }
      Thread.sleep(450);
      long t=now(),dt=t-last; last=t;
      if(!power.isInteractive())off+=dt;
      if(keyguard.isKeyguardLocked())locked+=dt;
      int[] s=state();
      if(s[2]==0)throw new IOException("unexpected pause "+Arrays.toString(s));
      if(s[3]==1)buf+=dt;
      if(s[0]==prev[0]&&s[1]==prev[1])stall+=dt;else stall=0;
      max=Math.max(max,stall);
      prev=s;
      if(t-sample>=30000){
        int level=battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        log("elapsed="+(t-start)+" off="+off+" locked="+locked+" part="+s[0]+" pos="+s[1]+" buffer="+buf+" longest="+max+" battery="+level);
        sample=t;
        if(level>=0&&level<3)throw new IOException("low battery");
      }
    }
    report.putLong("screenOffMs",off);report.putLong("lockedMs",locked);
    report.putLong("bufferSamplesMs",buf);report.putLong("longestStillMs",max);
    report.putInt("partsAdvanced",prev[0]-first);
    ok(off>=590000 && prev[0]>first+10,"long playback");
    send(KeyEvent.KEYCODE_MEDIA_PAUSE);
    ok(state()[2]==0,"pause screen off");
    if(tested){
      log("WAKE_READY");
      long timeout=now()+60000;
      while(now()<timeout && (!power.isInteractive() || !a.ready))Thread.sleep(250);
      ok(a.ready && a.web!=null,"interface restored");
      check("books.length>0","library restored");
    }
  }
  public void onStart(){
    int result=0;
    try {
      Context c=getTargetContext();
      if(!c.getPackageName().endsWith(".uxtest"))throw new SecurityException();
      a=(MainActivity)startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      for(int i=0;i<120&&!a.ready;i++)Thread.sleep(100);
      ok(a.ready,"startup");
      Reader.playerFactory=()->{MediaPlayer p=new MediaPlayer();p.setVolume(0,0);return p;};
      if("true".equals(js("books.length===0"))){
        Fixture.create(c,"Roman",60);
        pick("Roman");waitImport(false);Thread.sleep(500);
        check("modal==='edit'","fixture loaded");
      }else{
        String key=js("books[0].id").replace("\"","");
        click("library");click("open:"+key);click("edit");
      }
      if(!mode.equals("play")&&!mode.equals("keys")){
        cancelCover();
        if(!mode.equals("cover"))gallery();
      }
      if(mode.equals("play")||mode.equals("all")||mode.equals("keys")){
        js("closeSheet();navigate('home');db.speed=1.5;prefs();");
        String id=js("books[0].id").replace("\"","");
        click("start:"+id);
        log("PRIMING");
        controls();
        if(!mode.equals("keys"))locked();
      }
      result=-1;
    }catch(Throwable t){report.putString("error",android.util.Log.getStackTraceString(t));log("ERROR "+t);}
    finally{
      runOnMainSync(()->{if(Reader.active!=null)Reader.active.pause();Preparation.cancel(getTargetContext());});
    }
    finish(result,report);
  }
}
