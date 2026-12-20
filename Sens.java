package local.motostack.lsp;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;

public final class Sens extends ContentProvider {
 static final Uri URI=Uri.parse("content://local.motostack.lsp.tuning/levels");
 static final String[] keys={"v3_leftSlow","v3_leftFast","v3_rightSlow","v3_rightFast"};
 static volatile int[] levels=Geometry.defaults();
 static final String SPREAD="deck_spacing", DEPTH="deck_depth", MEMORY="deck_memory";
 static volatile int spread=100,depth=100;
 static volatile boolean memory=true;
 static final String MENU="deck_actions";
 static volatile int[] actions=Geometry.menu(null);
 static int[] actions(SharedPreferences prefs){
  int[] data=new int[4];
  for(int i=0;i<4;i++)data[i]=prefs.getInt(MENU+i,i+2);
  return Geometry.menu(data);
 }
 static int[] read(Context c){
  SharedPreferences p=c.getSharedPreferences("panel",0);
  int[] a=Geometry.defaults();
  for(int i=0;i<4;i++){
   a[i]=Math.max(50,Math.min(150,p.getInt(keys[i],a[i])));
  }
  return a;
 }
 public boolean onCreate(){return true;}
 public Bundle call(String method,String arg,Bundle extras){
  if(!"read".equals(method)||!"com.motorola.launcher3".equals(getCallingPackage()))return null;
  Bundle b=new Bundle();b.putIntArray("levels",read(getContext()));
  SharedPreferences prefs=getContext().getSharedPreferences("panel",0);
  b.putInt(SPREAD,prefs.getInt(SPREAD,100));
  b.putInt(DEPTH,prefs.getInt(DEPTH,100));
  b.putIntArray(MENU,actions(prefs));
  b.putBoolean(MEMORY,prefs.getBoolean(MEMORY,true));return b;
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
 public String getType(Uri u){return null;}
 public Uri insert(Uri u,ContentValues v){return null;}
 public int delete(Uri u,String s,String[] a){return 0;}
 public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
 static Handler worker;
 static synchronized void init(Context c){
  if(worker!=null)return;
  ContentResolver resolver=c.getApplicationContext().getContentResolver();
  HandlerThread t=new HandlerThread("StackSettings");t.start();worker=new Handler(t.getLooper());
  Runnable read=()->{
   try{
    Bundle b=resolver.call(URI,"read",null,null);
    int[] a=b==null?null:b.getIntArray("levels");
    if(a==null||a.length!=4){Log.w("MotoStack","No tuning data");return;}
    for(int i:a)if(i<50||i>150)return;
    spread=Math.max(75,Math.min(125,b.getInt(SPREAD,100)));
    depth=Math.max(0,Math.min(100,b.getInt(DEPTH,100)));
    memory=b.getBoolean(MEMORY,true);
    actions=Geometry.menu(b.getIntArray(MENU));
    levels=a;Log.i("MotoStack","Deck spacing="+spread+" depth="+depth+" memory="+memory+" sensitivity="+java.util.Arrays.toString(a));
   }catch(Exception e){Log.w("MotoStack","Tuning read",e);}
  };
  worker.post(()->{
   try{resolver.registerContentObserver(URI,false,new ContentObserver(worker){
    public void onChange(boolean self){read.run();}
   });}catch(Exception e){Log.w("MotoStack","Tuning observer",e);}
   read.run();
  });
 }
}
