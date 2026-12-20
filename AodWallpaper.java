package local.motostack.lsp;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import java.lang.ref.WeakReference;
import de.robv.android.xposed.*;

// Blend only during a DozeService session. Never insert children into
// the lock screen, change its opacity or request a wake lock.
final class AodWallpaper {
 static final String TAG="MotoStack", KEY="motostack_aod_wallpaper";
 static WeakReference<View> rear=new WeakReference<>(null);
 static boolean active,logged;
 static int generation;
 static Bitmap image;
 static Handler main;
 
 static void hook(ClassLoader cl)throws Exception{
  main=new Handler(Looper.getMainLooper());
  Class<?> shade=Class.forName("com.android.systemui.shade.NotificationShadeWindowView",false,cl);
  Class<?> service=Class.forName("com.android.systemui.doze.DozeService",false,cl);
  XposedBridge.hookMethod(Entry.method(service,"onDreamingStopped"),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){stop();}
  });
  XposedBridge.hookMethod(shade.getDeclaredConstructor(Context.class,android.util.AttributeSet.class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){View window=(View)p.thisObject;
    window.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
     public void onViewAttachedToWindow(View v){
      if(v.getDisplay()==null||v.getDisplay().getDisplayId()!=0)return;
      rear=new WeakReference<>(v);
      if(active&&image!=null)retry(generation,12);
     }
     public void onViewDetachedFromWindow(View v){
      if(rear.get()==v)rear.clear();
      if(owner==v)detach();
     }
    });}
  });
  XposedBridge.hookMethod(Entry.method(service,"onDreamingStarted"),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    try{start(((Context)p.thisObject).getApplicationContext());}
    catch(Throwable e){stop();Log.w(TAG,"AOD start",e);}
   }
  });
 }
 static final class Layer extends android.graphics.drawable.Drawable{
  final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
  final RectF dst=new RectF();
  Layer(){paint.setBlendMode(BlendMode.SCREEN);paint.setAlpha(83);}
  public void setAlpha(int alpha){paint.setAlpha(alpha);}
  public void setColorFilter(ColorFilter f){}
  public int getOpacity(){return PixelFormat.TRANSLUCENT;}
  public void draw(Canvas c){
   try{
    if(!active||image==null||image.isRecycled())return;
    float w=getBounds().width(),h=getBounds().height();
    float scale=Math.max(w/image.getWidth(),h/image.getHeight());
    float x=(w-image.getWidth()*scale)/2,y=(h-image.getHeight()*scale)/2;
    dst.set(x,y,w-x,h-y);
    c.drawBitmap(image,null,dst,paint);
    if(!logged){logged=true;Log.i(TAG,"AOD overlay painted "+w+"x"+h);}
   }catch(Throwable err){active=false;Log.w(TAG,"AOD draw",err);}
  }
 }
 static Layer layer;
 static View owner;
 static void retry(int token,int count){
  if(token!=generation||!active||image==null)return;
  try{
   View v=rear.get();
   if(v!=null&&v.isAttachedToWindow()&&v.getWidth()>0&&v.getHeight()>0){
    if(owner!=v){detach();refresh();}
   }else if(count>0)main.postDelayed(()->retry(token,count-1),100);
   else Log.w(TAG,"AOD shade not attached");
  }catch(Throwable t){Log.w(TAG,"AOD overlay",t);}
 }
 static void refresh(){
  View v=rear.get();
  if(v==null||!v.isAttachedToWindow()||v.getDisplay()==null||v.getDisplay().getDisplayId()!=0)return;
  owner=v;layer=new Layer();
  layer.setBounds(0,0,v.getWidth(),v.getHeight());
  v.getOverlay().add(layer);v.invalidate();
 }
 static void stop(){
  generation++;active=false;logged=false;image=null;detach();
 }
 static void detach(){
  if(owner!=null&&layer!=null)try{owner.getOverlay().remove(layer);owner.invalidate();}catch(Throwable ignored){}
  owner=null;layer=null;
 }
 static void start(Context c){
  stop();
  if(Settings.Secure.getInt(c.getContentResolver(),KEY,1)==0||
     Settings.Secure.getInt(c.getContentResolver(),"doze_always_on",0)==0)return;
  active=true;int token=generation;
  Log.i(TAG,"AOD start rear="+(rear.get()!=null));
  new Thread(()->{
   try{
    WallpaperManager wm=c.getSystemService(WallpaperManager.class);
    int which=wm.getWallpaperId(WallpaperManager.FLAG_LOCK)>0?WallpaperManager.FLAG_LOCK:WallpaperManager.FLAG_SYSTEM;
    Bitmap b;
    try(ParcelFileDescriptor file=wm.getWallpaperFile(which)){
     if(file==null)throw new java.io.IOException("No static wallpaper");
     BitmapFactory.Options o=new BitmapFactory.Options();
     o.inSampleSize=1;o.inJustDecodeBounds=true;BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(),null,o);
     while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>2048)o.inSampleSize*=2;
     o.inJustDecodeBounds=false;
     b=BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(),null,o);
    }
    if(b==null)throw new java.io.IOException("Wallpaper decode failed");
    main.post(()->{
     if(active&&token==generation){
      try{image=b;retry(token,20);}catch(Throwable t){stop();Log.w(TAG,"AOD attach",t);}
      Log.i(TAG,"AOD ready "+b.getWidth()+"x"+b.getHeight()+" rear="+(rear.get()!=null));
     }
    });
   }catch(Throwable e){Log.w(TAG,"AOD load",e);}
  },"StackWallpaper").start();
 }
}


