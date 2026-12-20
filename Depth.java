package local.motostack.lsp;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.OverScroller;
import java.lang.reflect.Method;
import de.robv.android.xposed.*;

// Only the preview rectangle casts a shadow. The toolbar remains transparent.
final class Depth extends ViewOutlineProvider {
 private final Rect bounds=new Rect();
 private float radius;
 private final android.graphics.drawable.ColorDrawable seam=new android.graphics.drawable.ColorDrawable(0xff1c1c1e);
 private boolean joined;
 static final java.util.WeakHashMap<View,Boolean> halves=new java.util.WeakHashMap<>();
 static void install(ClassLoader l)throws Exception{
  Class<?> c=l.loadClass("com.android.quickstep.views.TaskThumbnailView");
  XposedBridge.hookMethod(Entry.method(c,"drawOnCanvas",Canvas.class,float.class,float.class,float.class,float.class,float.class),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){if(halves.containsKey(p.thisObject))p.args[5]=0f;}
  });
 }
 private static final class Lower extends ViewOutlineProvider{
  float r;
  public void getOutline(View v,Outline o){o.setRoundRect(0,-(int)Math.ceil(r),v.getWidth(),v.getHeight(),r);}
 }
 private final Lower lower=new Lower();
 private java.lang.ref.WeakReference<View> last,first;
 private ViewOutlineProvider old;
 private boolean clip;
 void unjoin(View v){
  if(!joined)return;
  View lo=last.get();halves.remove(first.get());halves.remove(lo);
  if(lo!=null&&lo.getOutlineProvider()==lower){lo.setOutlineProvider(old);lo.setClipToOutline(clip);lo.invalidate();}
  if(first.get()!=null)first.get().invalidate();
  v.getOverlay().remove(seam);joined=false;old=null;
 }
 private ViewOutlineProvider previous;
 private final GradientDrawable shade=new GradientDrawable();
 private boolean attached;
 private int alpha;
 Depth(){shade.setColor(0xff102037);shade.setAlpha(0);}
 public void getOutline(View view,Outline o){
  o.setRoundRect(bounds,radius);o.setAlpha(.96f);
 }
 void apply(View v,View image,float round,float behind){
  if(image==null||image.getWidth()<1||image.getHeight()<1){reset(v);return;}
  int l=image.getLeft(),t=image.getTop(),r=image.getRight(),b=image.getBottom();
  View mate=null;
  if(v instanceof ViewGroup&&v.getClass().getSimpleName().contains("Grouped")){
   ViewGroup group=(ViewGroup)v;
   for(int i=0;i<group.getChildCount();i++){
    View x=group.getChildAt(i);
    if(x!=image&&x.getClass()==image.getClass()&&x.getY()>=b-1&&x.getWidth()==image.getWidth()&&x.getHeight()>0){mate=x;break;}
   }
  }
  if(joined&&(last.get()!=mate||first.get()!=image))unjoin(v);
  if(mate!=null){
   if(!joined){
    last=new java.lang.ref.WeakReference<>(mate);first=new java.lang.ref.WeakReference<>(image);
    old=mate.getOutlineProvider();clip=mate.getClipToOutline();joined=true;
    halves.put(image,true);halves.put(mate,true);
    mate.setOutlineProvider(lower);mate.setClipToOutline(true);
    v.getOverlay().add(seam);image.invalidate();mate.invalidate();
   }
   if(lower.r!=round){lower.r=round;mate.invalidateOutline();}
   seam.setBounds(l,b-1,r,Math.round(mate.getY())+1);b=Math.round(mate.getY())+mate.getHeight();
  }
  boolean changed=l!=bounds.left||t!=bounds.top||r!=bounds.right||b!=bounds.bottom||radius!=round;
  if(changed){
   bounds.set(l,t,r,b);radius=round;shade.setBounds(bounds);shade.setCornerRadius(radius);
  }
  if(v.getOutlineProvider()!=this){
   previous=v.getOutlineProvider();v.setOutlineProvider(this);
  }else if(changed)v.invalidateOutline();
  int a=Math.round(42*behind);
  if(a!=alpha){alpha=a;shade.setAlpha(a);}
  if(a>0&&!attached){v.getOverlay().add(shade);attached=true;}
  else if(a==0&&attached){v.getOverlay().remove(shade);attached=false;}
 }
 void reset(View v){
  unjoin(v);
  if(v.getOutlineProvider()==this)v.setOutlineProvider(previous);
  if(attached){v.getOverlay().remove(shade);attached=false;}
 }
}

final class Glide extends XC_MethodHook {
 final Entry.Deck deck;
 final Method scroller;
 final java.lang.reflect.Field last,dragged,free;
 float carry,rightSpeed,leftSpeed;
 long previousTime;
 boolean single;
 long gesture=-1;float down,path,lastX,peak;int origin;
 boolean tiny;
 float cardWidth;
 android.view.VelocityTracker own;
 java.lang.reflect.Field curve;
 Object oldCurve;OverScroller easing;
 int serial;
 void restoreCurve(){
  serial++;
  if(easing!=null)try{curve.set(easing,oldCurve);}catch(Exception ignored){}
  easing=null;oldCurve=null;
 }
 float widthAt(ViewGroup r,int scroll){
  float width=r.getWidth()*.656f;int best=Integer.MAX_VALUE;
  for(int i=0;i<r.getChildCount();i++){
   View v=r.getChildAt(i);if(!deck.task.isInstance(v)||v.getWidth()<1)continue;
   try{int delta=Math.abs(scroll-(int)deck.page.invoke(r,i));
    if(delta<best){best=delta;width=v.getWidth()*.974f*r.getScaleX();}
   }catch(Exception ignored){}
  }
  return width;
 }
 // Release speed in card widths per second. A private tracker measures the same
 // 100 ms window Quickstep uses for its own fling; the page's tracker can still
 // hold a velocity from the previous gesture, so killing the sample history on
 // every touch down keeps a slow short stroke from inheriting an old flick.
 float releaseSpeed(ViewGroup r,long elapsed){
  float vx=0;
  if(own!=null){
   try{
    own.computeCurrentVelocity(1000);
    vx=Math.abs(own.getXVelocity())/Math.max(1f,r.getWidth());
   }catch(Throwable ignored){}
   own.recycle();own=null;
  }
  float average=elapsed>0?path*1000f/(elapsed*Math.max(1f,r.getWidth())):0;
  float speed=Math.max(vx,average);
  // Fewer than two samples: the fastest observed frame is all there is.
  return speed>0?speed:peak;
 }
 void forget(){
  if(own!=null){own.recycle();own=null;}
  carry=rightSpeed=leftSpeed=0;previousTime=0;single=false;
 }
 void settleSmall(ViewGroup r,OverScroller s)throws Exception{
  int from=-1,best=Integer.MAX_VALUE,target=0;
  for(int i=0;i<r.getChildCount();i++)if(deck.task.isInstance(r.getChildAt(i))){
   int x=(int)deck.page.invoke(r,i),d=Math.abs(x-origin);
   if(d<best){best=d;from=i;target=x;}
  }
  if(from<0||best>r.getWidth()*.39f)return;
  if(target<right.min.getInt(r)||target>right.max.getInt(r))return;
  // A short stroke always returns to the page nearest the original touch.
  int duration=315+Math.round(130*Math.min(1f,Math.abs(start-target)/Math.max(1f,cardWidth)));
  restoreCurve();
  try{
   if(curve==null)curve=Entry.field(OverScroller.class,"mInterpolator");
   oldCurve=curve.get(s);
   curve.set(s,(android.view.animation.Interpolator)Geometry::settle);easing=s;
   int token=serial;r.postDelayed(()->{if(token==serial)restoreCurve();},duration+30);
  }catch(Exception ignored){}
  deck.arrival.destination=target;deck.arrival.children=r.getChildCount();
  deck.arrival.settle=android.os.SystemClock.uptimeMillis();
  s.startScroll(start,0,target-start,0,duration);
  right.next.setInt(r,from);r.postInvalidateOnAnimation();android.util.Log.d(Entry.TAG,"Short drag target="+(target-origin)+" travel="+(lastX-down));
 }
 RightFling right;
 boolean logged;
 OverScroller current;
 int start;
 boolean measured;
 Glide(Entry.Deck d,Class<?> r)throws Exception{deck=d;scroller=r.getMethod("getScroller");
  Class<?> paged=Class.forName("com.android.launcher3.PagedView",false,r.getClassLoader());
  last=Entry.field(paged,"mLastMotion");dragged=Entry.field(paged,"mIsBeingDragged");free=Entry.field(paged,"mFreeScroll");
  try{right=new RightFling(paged,r);}catch(Exception ignored){android.util.Log.w(Entry.TAG,"Using stock release");}
  XposedBridge.hookMethod(Entry.method(r,"onNotSnappingToPageInFreeScroll"),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p)throws Exception{
    if(current!=null&&!deck.failed&&deck.accepts((ViewGroup)p.thisObject)){
     p.setResult(null);
     if(single&&right!=null&&current.getFinalX()!=start){
      try{right.apply((ViewGroup)p.thisObject,current,start);}
      catch(Exception ignored){android.util.Log.w(Entry.TAG,"Release adjustment skipped");}
     }
     if(!logged){logged=true;android.util.Log.i(Entry.TAG,"Free glide active");}
    }
   }
  });
 }
 protected void beforeHookedMethod(MethodHookParam p)throws Exception{
  ViewGroup r=(ViewGroup)p.thisObject;
  MotionEvent e=(MotionEvent)p.args[0];
  if(deck.failed||!deck.accepts(r)){forget();return;}
  int a=e.getActionMasked();
  long now=e.getEventTime(),dt=now-previousTime;previousTime=now;
  if(gesture!=e.getDownTime()){
   restoreCurve();gesture=e.getDownTime();Actions ui=deck.ui;
   boolean known=ui!=null&&ui.pressTime==gesture;
   down=lastX=known?ui.pressX:e.getRawX();origin=known?ui.pressScroll:r.getScrollX();path=peak=0;cardWidth=widthAt(r,origin);
   if(own!=null)own.recycle();
   own=android.view.VelocityTracker.obtain();
  }
  if(own!=null)own.addMovement(e);
  if(e.getPointerCount()!=1)path=Float.MAX_VALUE;
  path=Math.max(path,Math.abs(e.getRawX()-down));lastX=e.getRawX();
  if(a!=MotionEvent.ACTION_MOVE)carry=0;
  if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_CANCEL||dt>90||dt<0)rightSpeed=leftSpeed=0;
  if(e.getPointerCount()>1)rightSpeed=leftSpeed=0;
  if(a==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1&&dragged.getBoolean(r)&&free.getBoolean(r)){
   // Change only the primary delta consumed by PagedView. Raw events remain
   // intact for the velocity tracker, tap dispatch and vertical dismissals.
   int prev=last.getInt(r),pointer=(int)e.getX(),delta=prev-pointer;
   if(delta!=0&&Math.abs(delta)<r.getWidth()/3){
    float instant=Math.abs(delta)*1000f/(Math.max(4,Math.min(32,dt))*Math.max(1f,r.getWidth()));
    peak=Math.max(peak,instant);
    float blend=dt>0&&dt<=45?dt/(dt+11f):.35f;
    float speed=delta<0?rightSpeed:leftSpeed;
    speed+=blend*(Math.min(5f,instant)-speed);
    rightSpeed=delta<0?speed:0;leftSpeed=delta>0?speed:0;
    float gain=(delta<0?Geometry.dragGain(speed):Geometry.GAIN)*Geometry.sensitivity(Sens.levels,delta<0,speed);
    float extra=delta*(gain-1)+carry;
    int rounded=(int)(extra+Math.copySign(.5f,extra));carry=extra-rounded;
    last.setInt(r,prev+rounded);
   }
  }
  if(a!=MotionEvent.ACTION_UP||!dragged.getBoolean(r)||!free.getBoolean(r))return;
  single=e.getPointerCount()==1&&(rightSpeed>0||leftSpeed>0);rightSpeed=leftSpeed=0;
  float speed=releaseSpeed(r,now-e.getDownTime());
  tiny=right!=null&&deck.ui!=null&&deck.ui.pressTime==gesture&&
    Geometry.shortStroke(path,e.getRawY()-deck.ui.pressY,cardWidth,speed);
  if(!tiny&&right!=null&&path<cardWidth*.25f&&speed>=Geometry.FLICK)
   android.util.Log.i(Entry.TAG,"Flick release speed="+speed+" travel="+(lastX-down));
  current=(OverScroller)scroller.invoke(r);start=r.getScrollX();
  current.setFriction(ViewConfiguration.getScrollFriction()*.79f);
 }
 protected void afterHookedMethod(MethodHookParam p){
  if(current==null)return;
  if(tiny){
   try{settleSmall((ViewGroup)p.thisObject,current);}catch(Exception ignored){}
  }
  current.setFriction(ViewConfiguration.getScrollFriction());
  if(!measured&&Math.abs(current.getFinalX()-start)>40){
   android.util.Log.i(Entry.TAG,"Glide distance="+Math.abs(current.getFinalX()-start));measured=true;
  }
  current=null;
 }
}





// Called synchronously inside Quickstep's native release callback, before
// the scroller has drawn a frame. Keep its original limits and page bookkeeping.
final class RightFling {
 final java.lang.reflect.Field min,max,next,tracker,maxV;
 final Method destination;
 boolean tested;
 RightFling(Class<?> paged,Class<?> r)throws Exception{
  min=Entry.field(paged,"mMinScroll");max=Entry.field(paged,"mMaxScroll");
  next=Entry.field(paged,"mNextPage");tracker=Entry.field(paged,"mVelocityTracker");
  maxV=Entry.field(paged,"mMaximumVelocity");
  destination=r.getDeclaredMethod("getDestinationPage",int.class);destination.setAccessible(true);
 }
 void apply(ViewGroup r,OverScroller s,int start)throws Exception{
  int lo=min.getInt(r),hi=max.getInt(r),before=s.getFinalX();
  if(start<lo||start>hi||before==start||s.isFinished())return;
  VelocityTracker vt=(VelocityTracker)tracker.get(r);
  boolean right=before<start;
  float vx=vt==null?s.getCurrVelocity():vt.getXVelocity()*(right?1:-1);
  if(vx<=0||r.getWidth()==0)return;
  float speedRatio=vx/r.getWidth();
  float gain=(right?Geometry.releaseGain(speedRatio):1f)*Geometry.sensitivity(Sens.levels,right,speedRatio);
  int speed=Math.min(maxV.getInt(r),Math.round(vx*gain));
  if(speed<1||Math.abs(speed-vx)<=1)return;
  // Scaling friction in proportion to speed keeps the duration bounded.
  // Stop flywheel accumulation so the initial native velocity isn't added twice.
  s.forceFinished(true);
  s.setFriction(ViewConfiguration.getScrollFriction()*.79f*(speed/vx));
  s.fling(start,0,right?-speed:speed,0,lo,hi,0,0,Math.round(r.getWidth()*.035f),0);
  next.setInt(r,(Integer)destination.invoke(r,s.getFinalX()));
  if(!tested&&gain>1.35f){
   android.util.Log.i(Entry.TAG,"Release: native="+(start-before)+" adjusted="+(start-s.getFinalX())+" gain="+gain);
   tested=true;
  }
 }
}

