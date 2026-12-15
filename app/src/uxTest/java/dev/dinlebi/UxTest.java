package dev.dinlebi;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class UxTest extends Instrumentation {
  MainActivity a;
  Bundle report=new Bundle();
  int checks;
  public void onCreate(Bundle b){super.onCreate(b); start();}
  void ok(boolean b,String label){
    if(!b)throw new AssertionError(label);
    android.util.Log.i("DinleUX","PASS "+label);
    report.putString("check"+(++checks),label);
  }
  String js(String cmd)throws Exception{
    CountDownLatch latch=new CountDownLatch(1);
    AtomicReference<String> result=new AtomicReference<>();
    runOnMainSync(()->a.web.evaluateJavascript(cmd,v->{result.set(v);latch.countDown();}));
    if(!latch.await(15,TimeUnit.SECONDS))throw new IOException("WebView timeout");
    return result.get();
  }
  void check(String cond,String label)throws Exception {ok("true".equals(js("Boolean("+cond+")")),label);}
  void until(String cond, String label, int seconds)throws Exception{
    for(int i=0;i<seconds*4;i++){
      if("true".equals(js("Boolean("+cond+")"))){ok(true,label);return;}
      Thread.sleep(250);
    }
    throw new AssertionError(label+" "+js("document.body.innerText.slice(0,180)"));
  }
  void click(String key)throws Exception {
    String value=js("(()=>{let b=document.querySelector('[data-a=\\\""+key+"\\\"]'); if(!b)return false; b.click();return true})()");
    if(!"true".equals(value))throw new AssertionError("button "+key+": "+js("document.body.innerText.slice(0,200)"));
    Thread.sleep(150);
  }
  void shot(String name, View view){
    runOnMainSync(()->{
      try(FileOutputStream out=new FileOutputStream(new File(a.getCacheDir(),name+".png"))){
        Bitmap image=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));image.compress(Bitmap.CompressFormat.PNG,100,out);image.recycle();
      }catch(Exception e){throw new RuntimeException(e);}
    });
  }
  Uri uri(String name){return Uri.parse("content://"+a.getPackageName()+".fixture/"+name);}
  void pick(String name){
    runOnMainSync(()->a.onActivityResult(1,Activity.RESULT_OK,new Intent().setData(uri(name))));
  }
  String waitImport(boolean cancel)throws Exception{
    int last=0;boolean mid=false;
    for(int i=0;i<1800;i++){
      Thread.sleep(75);
      waitForIdleSync();
      ImportPanel panel=a.importing;
      if(panel==null)return "closed";
      if(panel.finished){
        String t=panel.heading.getText().toString();
        if(panel.action.isEnabled()&&panel.action.getVisibility()==View.VISIBLE)runOnMainSync(()->panel.action.performClick());
        Thread.sleep(480);
        return t;
      }
      if(panel.value<last)throw new AssertionError("percentage reversed");
      last=panel.value;
      if(last>=8 && last<94 && !mid){
        mid=true;
        if(cancel)runOnMainSync(()->panel.action.performClick());
        else {if(panel.detail.getText().toString().contains("84"))shot("progress",panel.dialog.getWindow().getDecorView());ok(true,"progress "+last+"% "+panel.detail.getText());}
      }
    }
    throw new IOException("Import timeout");
  }
  public void onStart(){
    int result=0;
    try{
      Context c=getTargetContext();
      if(!c.getPackageName().endsWith(".uxtest"))throw new SecurityException();
      c.getSharedPreferences("reader",0).edit().clear().commit();
      for(File f:c.getFilesDir().listFiles())if(f.getName().matches("[a-f0-9]{64}"))f.renameTo(new File(c.getCacheDir(),"old-"+System.nanoTime()));
      a=(MainActivity)startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      for(int i=0;i<100&&!a.ready;i++)Thread.sleep(120);
      ok(a.ready,"WebView");
      check("books.length===0 && document.body.innerText.includes('İlk kitabını ekle')","empty");
      shot("home",a.getWindow().getDecorView());
      check("searchKey('KÜRK Mantolu')===searchKey('kurk mantolu')","Turkish search");
      click("theme");check("db.dark","dark");click("theme");
      click("library");check("page==='library'","library");click("home");
      Fixture.create(c,"Bozuk",0);Fixture.create(c,"Bos",1);Fixture.create(c,"Iptal",35);
      Fixture.create(c,"Roman",84);Fixture.create(c,"Kisa",2);
      pick("Bozuk");ok(waitImport(false).contains("eklenemedi"),"broken PDF");
      pick("Bos");ok(waitImport(false).contains("eklenemedi"),"no text");
      pick("Iptal");ok(waitImport(true).contains("iptal"),"cancel");
      check("books.length===0","no partial books");
      IntentFilter filter=new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
      filter.addDataType("application/pdf");
      filter.addCategory(Intent.CATEGORY_OPENABLE);
      ActivityMonitor monitor=addMonitor(filter,new ActivityResult(Activity.RESULT_OK,new Intent().setData(uri("Roman"))),true);
      click("add");
      for(int j=0;j<40&&a.importing==null;j++)Thread.sleep(100);
      ok(monitor.getHits()==1,"PDF picker intent");
      removeMonitor(monitor);
      waitImport(false);Thread.sleep(500);
      check("books.length===1 && books[0].pages===84 && modal==='edit'","84 pages");
      shot("editor",a.getWindow().getDecorView());
      js("document.querySelector('#title').value='';");click("save");check("modal==='edit'","required title");
      js("document.querySelector('#title').value='Deniz Yolu';document.querySelector('#author').value='Deneme';document.querySelector('#collection').value='Romanlar';");
      click("save");check("books[0].title==='Deniz Yolu' && !modal","save");
      pick("Roman");ok(waitImport(false).contains("zaten"),"duplicate");
      check("books.length===1 && books[0].title==='Deniz Yolu'","duplicate preserved");
      js("document.querySelector('#query').value='yok';document.querySelector('#query').dispatchEvent(new Event('input',{bubbles:true}))");
      check("document.body.innerText.includes('Kitap bulunamadı')","search miss");click("clearQuery");
      check("query==='' && document.querySelector('.grid')","clear search");
      String id=js("books[0].id").replace("\"","");
      click("open:"+id);check("page==='player' && lines.length>80","open player");
      shot("player",a.getWindow().getDecorView());
      click("fav");check("book.favorite","favorite");
      click("speed");click("rate:1.5");check("db.speed===1.5 && !modal","speed");
      click("voices");click("voice:EMA");check("db.speaker==='EMA'","EMA");
      click("voices");click("voice:DFKI");check("db.speaker==='DFKI'","DFKI");
      click("chapters");click("newChapter");click("chapterSave");check("!!document.querySelector('#name') && !!document.querySelector('#toast').textContent","missing chapter name");click("close");
      click("text");check("document.querySelector('.read')","text");
      js("document.querySelector('#searchText').value='denizin';textResults()");
      check("document.querySelector('.read')","book search");click("close");
      click("sleep");click("timer:15");check("modal==='sleep'","timer guard");click("close");
      Reader.playerFactory=()->{android.media.MediaPlayer p=new android.media.MediaPlayer();p.setVolume(0,0);return p;};
      click("voices");click("auto");click("close");check("!db.automatic","auto off");
      click("toggle");
      until("live.running && live.waiting","waiting visible",10);
      until("live.running && !live.waiting && live.ms>0","silent audio",40);
      click("speed");click("rate:1.25");check("db.speed===1.25 && live.running","speed while playing");
      click("sleep");click("timer:15");until("live.timer>0","timer",5);
      click("sleep");click("timer:0");until("!live.timer","timer disabled",5);
      click("skip:15000");until("live.i>0 && !live.waiting","skip",50);
      click("toggle");until("!live.running","pause",6);
      click("voices");click("auto");click("close");check("db.automatic","auto restored");
      click("chapters");click("prepare:0");until("live.progress","chapter preparation",25);
      click("chapters");click("cancel");until("!live.progress","cancel preparation",8);
      click("note");click("mark");click("close");click("notes");
      check("db.notes.length===1","bookmark");click("remove:0");click("close");
      check("db.notes.length===1","cancel deletion");click("remove:0");click("confirmRemove:0");
      check("!db.notes.length","delete");
      click("stats");click("goal:45");check("db.goal===45","daily goal");
      click("library");click("filter:Favoriler");check("!!document.querySelector('.grid')","favorites");
      runOnMainSync(()->{Intent data=new Intent().setData(uri("Kisa"));data.setClipData(ClipData.newRawUri("bad",uri("Bozuk")));a.onActivityResult(1,Activity.RESULT_OK,data);});
      ok(waitImport(false).contains("sonucu"),"mixed batch");check("books.length===2","batch count");
      result=-1;
    }catch(Throwable t){report.putString("error",android.util.Log.getStackTraceString(t));}
    finish(result,report);
  }
}
