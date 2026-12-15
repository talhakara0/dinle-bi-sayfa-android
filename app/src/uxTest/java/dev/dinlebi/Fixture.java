package dev.dinlebi;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

public class Fixture extends ContentProvider {
  public boolean onCreate(){return true;}
  public String getType(Uri u){return "TestCover".equals(u.getLastPathSegment())?"image/jpeg":"application/pdf";}
  public Cursor query(Uri u,String[] p,String s,String[] a,String o){
    MatrixCursor m=new MatrixCursor(new String[]{"_display_name"});
    m.addRow(new Object[]{u.getLastPathSegment()+".pdf"});return m;
  }
  public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
    String name=u.getLastPathSegment();
    if("TestCover".equals(name))return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),"TestCover.jpg"),ParcelFileDescriptor.MODE_READ_ONLY);
    if(!name.matches("Roman|Bozuk|Bos|Kisa|Iptal"))throw new FileNotFoundException();
    File f=new File(getContext().getCacheDir(),name+".pdf");
    return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
  }
  static void create(Context c,String name,int count)throws Exception{
    File f=new File(c.getCacheDir(),name+".pdf");
    PdfDocument pdf=new PdfDocument(); try(FileOutputStream out=new FileOutputStream(f)){
      if(count==0){out.write(1);return;}
      Paint paint=new Paint();paint.setTextSize(16);
      for(int i=0;i<count;i++){
        PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(560,800,i+1).create());
        if(!name.equals("Bos")){
          page.getCanvas().drawText(name+" Yolu "+(i+1),35,48,paint);
          for(int j=0;j<12;j++)page.getCanvas().drawText("Sabah oldu. Yol boyunca denizin sesini dinledi.",35,92+40*j,paint);
        }
        pdf.finishPage(page);
      }
      pdf.writeTo(out);
    } finally {pdf.close();}
  }
  public Uri insert(Uri u,ContentValues v){return null;}
  public int update(Uri u,ContentValues v,String s,String[]a){return 0;}
  public int delete(Uri u,String s,String[]a){return 0;}
}
