package local.motostack.lsp;
import android.view.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import java.lang.ref.WeakReference;

// Draw only a short launcher-provided caption. Keep the real icon clickable.
final class Caption extends Drawable {
 final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
 final Rect clip=new Rect();
 final Corners corners=new Corners();
 WeakReference<View> savedIcon,savedImage,savedSecond;
 Rect oldClip,oldClip2;
 float oldX,appliedX,oldY,appliedY,oldX2,appliedX2,oldY2,appliedY2,oldSX,oldSY,oldSX2,oldSY2;
 boolean attached,oldClipping;
 ViewOutlineProvider oldOutline;
 String title="",shortText="";
 int cachedWidth,alpha;
 Caption(){
  paint.setColor(Color.WHITE);paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
  paint.setShadowLayer(5f,0,2,0x88000000);
 }
 static final class Corners extends ViewOutlineProvider{
  float radius;boolean joined;
  public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight()+(joined?(int)Math.ceil(radius):0),radius);}
 }
 private static final android.util.LruCache<String,String> labels=new android.util.LruCache<>(72);
 private static final java.util.HashSet<String> pending=new java.util.HashSet<>();
 private static final java.util.concurrent.ExecutorService loader=java.util.concurrent.Executors.newSingleThreadExecutor();
 static String label(View v,String pkg){
  if(pkg==null||pkg.isEmpty())return "";
  String value=labels.get(pkg);
  if(value!=null)return value;
  if(pending.add(pkg)){
   android.content.pm.PackageManager pm=v.getContext().getApplicationContext().getPackageManager();
   WeakReference<View> owner=new WeakReference<>(v);
   android.os.Handler ui=new android.os.Handler(android.os.Looper.getMainLooper());
   loader.execute(()->{
    String result="";
    try{result=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
    final String resolved=result;
    ui.post(()->{pending.remove(pkg);labels.put(pkg,resolved);View card=owner.get();if(card!=null)card.invalidate();});
   });
  }
  return "";
 }
 int lock;
 float offset,unit;
 final Paint latch=new Paint(Paint.ANTI_ALIAS_FLAG);
 // Moto IconView draws the app at START and a separate arrow at END.
 // Clip in local coordinates, then compensate for the view's scale pivot.
 float align(View v,int size,float target,float left,float cy){
  float scale=target/size;
  if(v.getScaleX()!=scale)v.setScaleX(scale);
  if(v.getScaleY()!=scale)v.setScaleY(scale);
  if(!v.getClipBounds(clip)||clip.left!=0||clip.top!=0||clip.right!=size||clip.bottom!=v.getHeight()){
   clip.set(0,0,size,v.getHeight());v.setClipBounds(clip);
  }
  float x=left-v.getLeft()-(1-scale)*v.getPivotX();
  float y=cy-v.getTop()-v.getHeight()*.5f*scale-(1-scale)*v.getPivotY();
  if(v.getTranslationX()!=x)v.setTranslationX(x);
  if(v.getTranslationY()!=y)v.setTranslationY(y);
  return x;
 }
 void apply(View parent,View image,View icon,View second,int size,int mateSize,int std,String text,float q,float round,float visibility,int state,float available){
  if(image==null||icon==null||size<1||icon.getWidth()<1||image.getWidth()<1){reset(parent);return;}
  if(savedIcon==null||savedIcon.get()!=icon||savedImage.get()!=image||(savedSecond==null?null:savedSecond.get())!=second){
   reset(parent);savedIcon=new WeakReference<>(icon);savedImage=new WeakReference<>(image);
   oldClip=icon.getClipBounds();oldX=icon.getTranslationX();oldY=icon.getTranslationY();
   oldSX=icon.getScaleX();oldSY=icon.getScaleY();
   oldOutline=image.getOutlineProvider();oldClipping=image.getClipToOutline();
   image.setOutlineProvider(corners);image.setClipToOutline(true);
  }
  if(second!=null&&savedSecond==null){
   savedSecond=new WeakReference<>(second);oldX2=second.getTranslationX();oldY2=second.getTranslationY();
   oldSX2=second.getScaleX();oldSY2=second.getScaleY();oldClip2=second.getClipBounds();
  }
  if(round!=corners.radius||corners.joined!=(second!=null)){corners.joined=second!=null;corners.radius=round;image.invalidateOutline();}
  int width=parent.getWidth(),left=Math.round(width*.022f);
  float density=parent.getResources().getDisplayMetrics().density,gap=Math.round(5*density);
  if(second!=null){
   if(mateSize<1||std<1){reset(parent);return;}
   float cy=image.getTop()-std*.5f-width*.017f;
   appliedX=align(icon,size,std,left,cy);
   appliedY=icon.getTranslationY();
   appliedX2=align(second,mateSize,std,left+std+gap,cy);
   appliedY2=second.getTranslationY();
   if(!shortText.isEmpty()){shortText="";title="";cachedWidth=0;invalidateSelf();}
   if(attached){parent.getOverlay().remove(this);attached=false;}
   return;
  }
  appliedX=left-icon.getLeft();
  if(icon.getTranslationX()!=appliedX)icon.setTranslationX(appliedX);
  appliedY=image.getTop()-icon.getTop()-icon.getHeight()*.5f-size*.5f-width*.017f;
  if(icon.getTranslationY()!=appliedY)icon.setTranslationY(appliedY);
  if(clip.right!=size||clip.bottom!=icon.getHeight()){
   clip.set(0,0,size,icon.getHeight());icon.setClipBounds(clip);
  }
  int start=left+size+Math.round(7*density),top=Math.round(icon.getTop()+appliedY);
  int w=(int)(width*.315f);
  if(cachedWidth!=w||!title.equals(text)||lock!=state||unit!=density){
   lock=state;unit=density;
   paint.setTextSize(14*density);title=text;cachedWidth=w;
   shortText=TextUtils.ellipsize(title,paint,Math.max(0,w-(lock==0?0:17*density)),TextUtils.TruncateAt.END).toString();
   offset=paint.measureText(shortText)+6*density;
   invalidateSelf();
  }
  setBounds(start,top,start+w,top+icon.getHeight());
  float spare=available-size-offset-(lock==0?7:18)*density;
  setAlpha(Math.round(255*visibility*icon.getAlpha()*Geometry.smooth((q+.68f)/.55f)*Geometry.smooth(spare/(12*density))));
  if(!attached){parent.getOverlay().add(this);attached=true;}
 }
 public void draw(Canvas c){
  if(alpha<=0||shortText.isEmpty())return;
  Rect b=getBounds();c.drawText(shortText,b.left,b.exactCenterY()-(paint.ascent()+paint.descent())*.5f,paint);
  if(lock!=0){
   c.save();c.translate(b.left+offset,b.exactCenterY());c.scale(unit,unit);
   latch.setColor(lock==2?0xffffd36d:Color.WHITE);latch.setAlpha(alpha);
   latch.setStyle(Paint.Style.STROKE);latch.setStrokeWidth(1.45f);
   c.drawRoundRect(2.2f,-5.6f,7.8f,1.5f,2.8f,2.8f,latch);
   latch.setStyle(Paint.Style.FILL);c.drawRoundRect(0,-1.4f,10,5.9f,1.8f,1.8f,latch);
   c.restore();
  }
 }
 public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 public int getAlpha(){return alpha;}
 public void setAlpha(int value){if(alpha!=value){alpha=value;paint.setAlpha(value);invalidateSelf();}}
 public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
 void reset(View parent){
  if(attached){parent.getOverlay().remove(this);attached=false;}
  View icon=savedIcon==null?null:savedIcon.get(),image=savedImage==null?null:savedImage.get();
  if(icon!=null){
   if(icon.getTranslationX()==appliedX)icon.setTranslationX(oldX);
   if(icon.getTranslationY()==appliedY)icon.setTranslationY(oldY);
   if(icon.getScaleX()!=oldSX){icon.setScaleX(oldSX);icon.setScaleY(oldSY);}
   icon.setClipBounds(oldClip);
  }
  View mate=savedSecond==null?null:savedSecond.get();
  if(mate!=null){
   if(mate.getTranslationX()==appliedX2)mate.setTranslationX(oldX2);
   if(mate.getTranslationY()==appliedY2)mate.setTranslationY(oldY2);
   if(mate.getScaleX()!=oldSX2){mate.setScaleX(oldSX2);mate.setScaleY(oldSY2);}
   mate.setClipBounds(oldClip2);
  }
  if(image!=null&&image.getOutlineProvider()==corners){image.setOutlineProvider(oldOutline);image.setClipToOutline(oldClipping);}
  savedIcon=null;savedImage=null;savedSecond=null;clip.setEmpty();
 }
}
