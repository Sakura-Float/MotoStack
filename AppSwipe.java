package local.motostack.lsp;
import android.graphics.*;
import android.os.SystemClock;
import android.util.Log;
import android.view.*;
import java.lang.reflect.*;
import de.robv.android.xposed.*;

// Only track the system's existing app-to-overview gesture. Never intercept app input.
final class AppSwipe extends XC_MethodHook {
 final Entry.Deck deck;
 final Field handler,recents,down,started;
 final Method running;
 final Object overview;
 Object consumer,ending;
 ViewGroup host,layer;
 View live;
 Object task;
 Actions.Disc left,right;android.widget.TextView hint;
 long until,began,ended,pressedAt;
 int choice,generation;
 boolean active;
 float lift,pull,releasePull;
 boolean parking,horizontal,occupied;
 volatile long parkingOverviewUntil;
 int landingMs=148;
 float originX,originY,peakRise;
 boolean returning;
 long nativeUntil,blendStart;
 // A chained DOWN can arrive before the previous app has filled the display.
 // Keep the native row through the undecided samples, including that first draw.
 boolean nativeSwitch(){return nativeUntil!=0&&SystemClock.uptimeMillis()<nativeUntil;}
 void enterStack(){
  if(nativeUntil!=0)blendStart=SystemClock.uptimeMillis();
  horizontal=false;nativeUntil=0;
 }
 float stackMix(long time){
  return blendStart==0?1f:Geometry.smooth((time-blendStart)/165f);
 }
 boolean miniReady;
 final RectF dock=new RectF();
 View bridge;
 ViewGroup bridgeRoot;
 void removeBridge(){
  if(bridge!=null){bridge.animate().cancel();bridgeRoot.getOverlay().remove(bridge);bridge=null;bridgeRoot=null;}
 }
 // Reuse only Quickstep's own thumbnail. Never read the display or persist a frame.
 void bridgeFrame(){
  if(!parking||bridge!=null||live==null||host==null)return;
  try{
   Object thumb=deck.image.get(live);
   if(thumb==null||!deck.key.get(task).equals(deck.key.get(deck.getTask.invoke(live))))return;
   Bitmap image=(Bitmap)thumb.getClass().getMethod("getThumbnail").invoke(thumb);
   if(image==null||image.isRecycled()||image.getWidth()<=0)return;
   ViewGroup root=(ViewGroup)host.getRootView();
   View card=new View(root.getContext()){
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    protected void onDraw(Canvas c){
     if(image.isRecycled())return;
     float factor=Math.max(getWidth()/(float)image.getWidth(),getHeight()/(float)image.getHeight());
     c.scale(factor,factor);c.drawBitmap(image,0,0,paint);
    }
   };
   card.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){
    o.setRoundRect(0,0,v.getWidth(),v.getHeight(),v.getWidth()*.078f);
   }});
   card.setClipToOutline(true);card.layout(Math.round(dock.left),Math.round(dock.top),Math.round(dock.right),Math.round(dock.bottom));
   root.getOverlay().add(card);bridge=card;bridgeRoot=root;
  }catch(Throwable ignored){}
 }
 void completeMini(int stamp,boolean submitted){
  if(stamp!=generation)return;
  if(bridge!=null&&submitted){
   // Keep the dock opaque through the first draw of the resumed task. The
   // new window is above this overlay, so its contents take over immediately.
   bridge.animate().alpha(0).setStartDelay(305).setDuration(55).withEndAction(()->{if(stamp==generation)reset();}).start();
  }else reset();
 }
 int taskId=-1;
 Field idField;
 Object candidate;
 final RectF lastFrame=new RectF(),releaseFrame=new RectF();
 void track(Object h)throws Exception{
  ViewGroup r=(ViewGroup)recents.get(h);
  if(r==null||!r.isAttachedToWindow()||!deck.portrait(r)||deck.grid.getBoolean(r)||(boolean)deck.split.invoke(r))return;
  View v=(View)running.invoke(r);if(v==null||!deck.task.isInstance(v))return;
  Object data=deck.getTask.invoke(v);
  if(data==null||idField==null)return;
  taskId=idField.getInt(deck.key.get(data));host=r;live=v;task=data;
 }
 void bindSurface(ClassLoader l)throws Exception{
  Class<?> sim=l.loadClass("com.android.quickstep.util.TaskViewSimulator");
  idField=Entry.field(deck.key.getType(),"id");
  Field matrix=Entry.field(sim,"mMatrix"),crop=Entry.field(sim,"mTmpCropRect");
  for(Method build:sim.getDeclaredMethods()){
   if(!build.getName().equals("onBuildTargetParams")||build.getParameterCount()!=3)continue;
   Class<?>[] args=build.getParameterTypes();
   Field id=Entry.field(args[1],"taskId");
   Method radius=args[0].getMethod("setCornerRadius",float.class);radius.setAccessible(true);
   Method cropWindow=args[0].getMethod("setWindowCrop",Rect.class);cropWindow.setAccessible(true);
   Method set=args[0].getMethod("setMatrix",Matrix.class);set.setAccessible(true);
   XposedBridge.hookMethod(build,new XC_MethodHook(){
    final Matrix copy=new Matrix();final Rect clip=new Rect();final RectF bounds=new RectF();
    protected void afterHookedMethod(MethodHookParam p){
     if(taskId<0||host==null||(!active&&ending==null))return;
     try{
      if(id.getInt(p.args[1])!=taskId||host.getWidth()>host.getHeight())return;
      long now=SystemClock.uptimeMillis();
      if(ending!=null&&now-ended>700&&!parking)return;
      copy.set((Matrix)matrix.get(p.thisObject));bounds.set((Rect)crop.get(p.thisObject));
      copy.mapRect(bounds);
      int height=host.getRootView().getHeight(),width=host.getRootView().getWidth();
      if(bounds.isEmpty()||width<=0||height<=0)return;
      // The native surface is replaced with a 97.4% thumbnail below the title.
      // Align the last live frame with that thumbnail before Quickstep swaps them.
      float progress=Geometry.smooth((1-bounds.width()/width)/.32f)*stackMix(now);
      float cx=bounds.centerX(),cy=bounds.centerY()+height*.042f*progress;
      float size=bounds.width()*(1-.026f*progress);
      float k=pull;
      if(ending!=null){
       if(releaseFrame.isEmpty())releaseFrame.set(cx-size/2,cy-1,cx+size/2,cy+1);
       float t=Geometry.settle((now-ended)/(parking?(float)landingMs:210f));
       float dest=live.getWidth()>0?live.getWidth()*.974f:width*.656f;
       float endX=width*.5f,endY=height*.50316f;
       if(parking){dest=dock.width();endX=dock.centerX();endY=dock.centerY();}
       k=releasePull+((parking?1:0)-releasePull)*t;
       size=releaseFrame.width()+(dest-releaseFrame.width())*t;
       cx=releaseFrame.centerX()+(endX-releaseFrame.centerX())*t;
       // Moto portrait stack center measured at 796.5 / 1584, below display center.
       cy=releaseFrame.centerY()+(endY-releaseFrame.centerY())*t;
      }else{
       if(k>0){
        size+=(dock.width()-size)*k;
        cx+=(dock.centerX()-cx)*k;
        cy+=(dock.centerY()-cy)*k;
        if(occupied)cy+=dock.height()*1.035f*k*k;
        cx=Math.min(width-size*.5f,cx);
        cy=Math.max(size*.5f*(height/(float)width+(1.64f-height/(float)width)*k),cy);
       }
       lastFrame.set(cx-size/2,cy-1,cx+size/2,cy+1);
       releasePull=k;
      }
      float s=size/bounds.width();
      if(!Float.isFinite(s)||s<.12f||s>2.4f)return;
      if(k>0){
       clip.set((Rect)crop.get(p.thisObject));
       int cut=Math.round(k*Math.max(0,clip.height()-clip.width()*1.64f));
       clip.bottom-=cut;
       cy+=cut*copy.mapRadius(1)*s*.5f;
       cropWindow.invoke(p.args[0],clip);
      }
      copy.postScale(s,s,bounds.centerX(),bounds.centerY());
      copy.postTranslate(cx-bounds.centerX(),cy-bounds.centerY());
      set.invoke(p.args[0],copy);
      float pRound=Geometry.smooth((1-size/width)/.34f);
      if(pRound>0){
       float base=width*.049f;
       float radiusPx=base+(size*(.116f-.038f*k)-base)*pRound;
       radius.invoke(p.args[0],radiusPx/Math.max(.1f,copy.mapRadius(1)));
      }
     }catch(Throwable error){taskId=-1;Log.w(Entry.TAG,"Surface alignment skipped",error);}
    }
   });
   miniReady=true;Log.i(Entry.TAG,"App surface alignment ready");return;
  }
 }
 static void install(Entry.Deck d,Class<?> r,ClassLoader l){
  try{new AppSwipe(d,r,l);}catch(Throwable e){Log.w(Entry.TAG,"Native app gesture retained",e);}
 }
 AppSwipe(Entry.Deck d,Class<?> r,ClassLoader l)throws Exception{
  deck=d;
  try{WindowRoute.bindIcon(l);}catch(Throwable e){Log.w(Entry.TAG,"Icon hook unavailable",e);}
  Class<?> input=l.loadClass("com.android.quickstep.inputconsumers.OtherActivityInputConsumer");
  handler=Entry.field(input,"mInteractionHandler");down=Entry.field(input,"mDownPos");
  Class<?> h=handler.getType();started=Entry.field(h,"mGestureStarted");recents=Entry.field(h,"mRecentsView");
  running=r.getDeclaredMethod("getRunningTaskView");running.setAccessible(true);
  Method target=h.getDeclaredMethod("calculateEndTarget",PointF.class,float.class,boolean.class,boolean.class);
  overview=target.getReturnType().getField("RECENTS").get(null);
  // Parking uses RECENTS as an intermediate state only. Announcing that
  // hidden page as a real overview makes Moto minimize the existing window.
  try{
   Method notify=l.loadClass("com.android.launcher3.Utilities").getDeclaredMethod(
       "notifyOverviewStatusChange",android.content.Context.class,int.class);
   XposedBridge.hookMethod(notify,new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p){
     if((Integer)p.args[1]==1&&SystemClock.uptimeMillis()<parkingOverviewUntil){
      parkingOverviewUntil=0;
      p.setResult(null);
      Log.i(Entry.TAG,"Mini keeping visible row");
     }
    }
   });
  }catch(Exception ignored){}
  // Limit just the parking handler and its pager, never ordinary paging.
  try{
   Method progress=h.getDeclaredMethod("animateToProgress",float.class,float.class,long.class,
     android.view.animation.Interpolator.class,target.getReturnType(),PointF.class);
   XposedBridge.hookMethod(progress,new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p){
     if(parking&&p.thisObject==ending&&p.args[4]==overview)p.args[2]=(long)landingMs+12;
    }
   });
   Method snap=l.loadClass("com.android.launcher3.PagedView").getDeclaredMethod("snapToPage",int.class,int.class);
   XposedBridge.hookMethod(snap,new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p){
     if(parking&&p.thisObject==host&&ending!=null&&(Integer)p.args[1]>landingMs+12)p.args[1]=landingMs+12;
    }
   });
  }catch(Throwable ignored){}
  XposedBridge.hookMethod(target,new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    long now=SystemClock.uptimeMillis();
    if(p.thisObject!=ending&&p.thisObject!=candidate||now>until)return;
    Object result=p.getResult();if(result==null)return;
    String name=((Enum<?>)result).name();
    if(returning){
     if(result==overview||name.equals("HOME")){
      try{p.setResult(overview.getClass().getField("LAST_TASK").get(null));}
      catch(ReflectiveOperationException ignored){}
     }
     if(p.getResult()!=overview){holdSwitch();return;}
     returning=false;
    }
    if(nativeSwitch()){
     if(result!=overview){holdSwitch();return;}
     enterStack();
    }
    if(p.thisObject==ending&&(name.equals("HOME")||name.equals("LAST_TASK")||name.equals("NEW_TASK")))p.setResult(overview);
    if(p.getResult()==overview){
     try{if(taskId<0)track(p.thisObject);}catch(Throwable ignored){}
     if(host!=null&&taskId>=0){ending=p.thisObject;ended=now;releaseFrame.set(lastFrame);host.invalidate();}
    }else if(ending==null)reset();
   }
  });
  XposedBridge.hookMethod(input.getDeclaredMethod("onMotionEvent",MotionEvent.class),this);
  deck.app=this;
  try{
   Class<?> nativeTarget=l.loadClass("com.android.quickstep.views.OverviewFreeFormView");
   Class<?> floating=l.loadClass("com.android.quickstep.views.AbsOverviewFloatingView");
   for(Method m:floating.getDeclaredMethods())if(m.getName().equals("slideInToShow")&&m.getReturnType()==void.class)
    XposedBridge.hookMethod(m,new XC_MethodHook(){
     protected void beforeHookedMethod(MethodHookParam p){
      if((active||parking)&&nativeTarget.isInstance(p.thisObject))p.setResult(null);
     }
    });
  }catch(Throwable ignored){}
  try{bindSurface(l);}catch(Throwable ex){Log.w(Entry.TAG,"Native app surface",ex);}
  Log.i(Entry.TAG,"App gesture ready");
 }
 float weight(ViewGroup r,long now){
  if(host!=r)return 0;
  if(parking)return 1;
  if(active)return lift*Geometry.smooth((now-began)/125f);
  return lift*(1-Geometry.smooth((now-ended)/265f));
}
 void clear(){
  if(layer!=null){
   if(hint!=null){layer.getOverlay().remove(hint);hint=null;}
   if(left!=null)layer.getOverlay().remove(left);
   if(right!=null)layer.getOverlay().remove(right);
  }
  left=right=null;layer=null;choice=0;active=false;
 }
void reset(){
  peakRise=0;returning=occupied=false;landingMs=148;parkingOverviewUntil=0;
  horizontal=false;nativeUntil=blendStart=0;removeBridge();parking=false;pull=releasePull=0;dock.setEmpty();
  if(host!=null)host.invalidate();
  generation++;taskId=-1;candidate=null;lastFrame.setEmpty();releaseFrame.setEmpty();clear();ending=consumer=null;host=null;task=null;live=null;lift=0;until=0;
}
 Actions.Disc button(int id,String name,int cx,int cy,int size){
  Actions.Disc b=new Actions.Disc(host.getContext(),id,name);
  b.setClickable(false);b.setFocusable(false);b.setAlpha(0);b.setScaleX(.54f);b.setScaleY(.54f);
  int spec=View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY);
  b.measure(spec,spec);b.layout(cx-size/2,cy-size/2,cx-size/2+size,cy-size/2+size);
  layer.getOverlay().add(b);
  b.animate().alpha(.93f).scaleX(1).scaleY(1).setDuration(175).start();return b;
 }
 void aim(MotionEvent e){
  int next=Geometry.dragZone(e.getRawX(),e.getRawY(),lastFrame.centerX(),lastFrame.centerY(),
     layer.getWidth(),layer.getHeight(),choice);
  if(occupied&&next==0)next=Geometry.zone(e.getRawX(),e.getRawY()-dock.centerY()-dock.height()*1.035f+layer.getHeight()*.155f,layer.getWidth(),layer.getHeight(),choice);
  if(occupied&&next==0&&Geometry.dragZone(e.getRawX(),e.getRawY(),lastFrame.centerX(),
     lastFrame.centerY()-dock.height()*1.035f*releasePull*releasePull,layer.getWidth(),layer.getHeight(),choice)==4)next=4;
  pull=dock.isEmpty()?0:Geometry.dock(e.getRawX(),e.getRawY(),layer.getWidth(),layer.getHeight());
  right.setTransitionAlpha(1-Geometry.smooth((pull-.38f)/.54f));
  left.setTransitionAlpha(1-Geometry.smooth((pull-.45f)/.54f));
  if(next==choice)return;
  choice=next;
  if(hint!=null){
   hint.setText(next==3?"松开分屏":next==4?"松开挂起":"拖至左侧分屏 · 右侧迷你小窗");
   int width=layer.getWidth(),height=layer.getHeight();
   hint.measure(View.MeasureSpec.makeMeasureSpec(width,1073741824),View.MeasureSpec.makeMeasureSpec(height/16,1073741824));
   hint.layout(0,height*80/100,width,height*80/100+height/16);
   hint.setTextColor(next==0?0xffffffff:0xffacffe2);
   hint.invalidate();
   hint.animate().alpha(next==0?.78f:1f).setDuration(90).start();
  }
  for(Actions.Disc b:new Actions.Disc[]{left,right}){
   boolean over=b.type==choice;float s=over?1.25f:1;
   b.active=over;b.invalidate();b.animate().scaleX(s).scaleY(s).alpha(over?1:.89f).setDuration(110).start();
  }
 }
 void holdSwitch(){
  consumer=null;nativeUntil=SystemClock.uptimeMillis()+950;
  final int stamp=generation;
  try{
   View r=candidate==null?null:(View)recents.get(candidate);
   if(r!=null)r.postDelayed(()->{
    if(stamp==generation&&nativeUntil!=0&&!nativeSwitch()){reset();r.invalidate();}
   },966);
  }catch(Exception ignored){}
 }
 protected void beforeHookedMethod(MethodHookParam p){
  try{
   MotionEvent e=(MotionEvent)p.args[0];int a=e.getActionMasked();
   if(a==0){
    reset();originX=e.getRawX();originY=e.getRawY();pressedAt=e.getEventTime();consumer=p.thisObject;
    nativeUntil=SystemClock.uptimeMillis()+3000;
    return;
   }
   if(consumer!=p.thisObject)return;
   if(a==3||e.getPointerCount()!=1){reset();return;}
   int width=android.content.res.Resources.getSystem().getDisplayMetrics().widthPixels;
   float dx=e.getRawX()-originX,up=originY-e.getRawY();
   peakRise=Math.max(peakRise,up);
   if(!active&&(a==2||a==1)){
    if(horizontal&&up>width*.22f&&up>Math.abs(dx)*1.15f)horizontal=false;
    // A returning arc loses vertical displacement. Its initial direction
    // must not become horizontal just because the finger reached the edge.
    if(nativeUntil!=0&&Geometry.quickSwitch(dx,peakRise,width))horizontal=true;
    if(nativeUntil!=0)nativeUntil=SystemClock.uptimeMillis()+3000;
   }
   if(a==1){
    candidate=handler.get(consumer);until=SystemClock.uptimeMillis()+650;
    returning=!horizontal&&Geometry.shallowReturn(dx,up,peakRise,width);
    if(returning){
     clear();holdSwitch();
     if(host!=null)host.invalidate();
     return;
    }
   }
   if(horizontal){
    if(a==1)holdSwitch();
    return;
   }
   Object h=handler.get(consumer);
   if(h==null||!started.getBoolean(h)){if(active)reset();else if(a==1)holdSwitch();return;}

   if(a==1){
    candidate=h;until=SystemClock.uptimeMillis()+650;
    if(!active){
     if(nativeUntil!=0){holdSwitch();return;}
     int token=generation;ViewGroup r=(ViewGroup)recents.get(h);
     if(r!=null)r.postDelayed(()->{if(generation==token)reset();},1000);
     return;
    }
    aim(e);
    int id=choice;long now=SystemClock.uptimeMillis();
    boolean commit=id!=0||e.getEventTime()-pressedAt>=180&&lift>.3f;
    if(id==4&&dock.isEmpty()){
     android.widget.Toast.makeText(host.getContext(),"当前无法挂起迷你小窗",0).show();reset();return;
    }
    if(id==4){
     int count=WindowRoute.occupancy(host,taskId,dock);
     if(count<0||count>=4){
      android.widget.Toast.makeText(host.getContext(),count<0?"小窗正在移动，请稍后再试":"已挂起 4 个小窗，请先收起一个",0).show();
      returning=true;clear();holdSwitch();host.invalidate();return;
     }
     occupied=count>0;
    }
    parking=id==4;
    if(parking&&occupied){
     dock.offset(0,dock.height()*1.035f);
     parkingOverviewUntil=now+420;
    }
    lift=weight(host,now);ended=now;clear();host.invalidate();
    if(commit){ending=h;releaseFrame.set(lastFrame);until=now+650;}
    int stamp=generation;
    if(parking){
     // Do not swap in a thumbnail while the live surface is still travelling.
     host.postDelayed(()->{if(stamp==generation&&parking)bridgeFrame();},landingMs);
    }
    if(id!=0)host.postDelayed(()->fire(stamp,id,0),parking?landingMs+7:290);
    host.postDelayed(()->{if(generation==stamp)reset();},2350);
    Log.i(Entry.TAG,"App release overview="+commit+" action="+id);return;
   }
   if(a!=2)return;
   ViewGroup r=(ViewGroup)recents.get(h);if(r==null||!r.isAttachedToWindow()||!deck.portrait(r))return;
   PointF start=(PointF)down.get(consumer);
   int w=r.getRootView().getWidth(),height=r.getRootView().getHeight();
   float rise=start.y-e.getY();
   if(!active){
    if(rise<height*.115f||rise<Math.abs(start.x-e.getX())*1.05f||deck.grid.getBoolean(r)||(boolean)deck.split.invoke(r))return;
    View v=(View)running.invoke(r);
    if(v==null||!deck.task.isInstance(v)||!(r.getRootView() instanceof ViewGroup))return;
    Object data=deck.getTask.invoke(v);if(data==null)return;
    enterStack();
    host=r;live=v;task=data;layer=(ViewGroup)r.getRootView();active=true;began=SystemClock.uptimeMillis();
    if(idField!=null)try{taskId=idField.getInt(deck.key.get(data));}catch(Exception ignored){}
    if(miniReady&&taskId>=0)WindowRoute.target(w,height,dock);
    occupied=!dock.isEmpty()&&WindowRoute.occupancy(r,taskId,dock)!=0;
    int size=Math.round(w*.145f),cy=Math.round(height*.155f);
    if(occupied)cy=Math.round(dock.centerY()+dock.height()*1.035f);
    left=button(3,"分屏",Math.round(w*.16f),cy,size);right=button(4,"迷你小窗",Math.round(w*.84f),cy,size);
    hint=new android.widget.TextView(r.getContext());hint.setText("拖至左侧分屏 · 右侧迷你小窗");hint.setTextSize(14);
    hint.setGravity(17);hint.setTextColor(0xffffffff);hint.setAlpha(.78f);hint.setShadowLayer(7,0,2,0xaa000000);
    int hh=height/16;
    hint.measure(View.MeasureSpec.makeMeasureSpec(w,1073741824),View.MeasureSpec.makeMeasureSpec(hh,1073741824));
    hint.layout(0,height*80/100,w,height*80/100+hh);layer.getOverlay().add(hint);
    int stamp=generation;r.postDelayed(()->{if(stamp==generation&&active)reset();},30000);
    Log.i(Entry.TAG,"App drag active");
   }
   lift=Geometry.smooth((rise/height-.065f)/.125f);
   if(lift==0){
    clear();pull=releasePull=0;lastFrame.setEmpty();r.invalidate();return;
   }
   aim(e);r.invalidate();
  }catch(Throwable ex){reset();Log.w(Entry.TAG,"App gesture skipped",ex);}
 }
 void startMini(View v,int stamp,int id,int attempt)throws Exception{
  ViewGroup r=host;
  if(v!=deck.ui.current.invoke(r)){
   deck.ui.select.invoke(r,r.indexOfChild(v));
   Log.i(Entry.TAG,"Mini aligned page "+r.indexOfChild(v));
   if(attempt<12){r.postOnAnimation(()->fire(stamp,4,attempt+1));return;}
  }
  Object controls=deck.ui.actions.get(r);
  View button=(View)Entry.field(controls.getClass(),"mFreeform").get(controls);
  if(v!=deck.ui.current.invoke(r)||button==null||!button.isEnabled()||button.getVisibility()!=View.VISIBLE||
     ((java.util.List<?>)deck.ui.containers.invoke(v)).size()!=1){
   if(attempt<14){r.postDelayed(()->fire(stamp,4,attempt+1),24);return;}
   Log.w(Entry.TAG,"Mini rejected current="+(v==deck.ui.current.invoke(r))+" button="+button);
   android.widget.Toast.makeText(r.getContext(),"该任务暂不支持迷你小窗",0).show();reset();return;
  }
  Method finish=r.getClass().getMethod("finishRecentsAnimation",boolean.class,boolean.class,Runnable.class);
  Runnable done=()->{if(stamp==generation){
   candidate=ending=null;until=0;
   r.post(()->homeThenMini(stamp,id));
  }};
  Runnable snapshot=()->{
   if(stamp!=generation||!parking)return;
   try{
    if(!r.hasWindowFocus()||v!=deck.ui.current.invoke(r)){reset();return;}
    bridgeFrame();Log.i(Entry.TAG,"Mini screenshot ready");finish.invoke(r,true,false,done);
   }catch(Throwable t){reset();Log.w(Entry.TAG,"Overview finish",t);}
  };
  r.getClass().getMethod("switchToScreenshot",Runnable.class).invoke(r,snapshot);
 }
 void homeThenMini(int stamp,int id){
  if(stamp!=generation||!parking||taskId!=id)return;
  try{
   ViewGroup r=host;
   if(!r.isAttachedToWindow()||!r.hasWindowFocus()||!r.isShown()||!deck.portrait(r)){reset();return;}
   Object sm=r.getClass().getMethod("getStateManager").invoke(r);
   Method state=sm.getClass().getMethod("isInStableState",r.getClass().getClassLoader().loadClass("com.android.launcher3.statemanager.BaseState"));
   Object normal=r.getClass().getClassLoader().loadClass("com.android.launcher3.LauncherState").getField("NORMAL").get(null);
   r.getClass().getMethod("startHome",boolean.class).invoke(r,true);
   if(occupied){
    float lower=dock.height()*1.035f;
    dock.offset(0,-lower);
    float x=dock.left;
    if(!WindowRoute.makeRoom(r,id,dock)){reset();return;}
    if(bridge!=null)bridge.animate().translationX(dock.left-x).translationY(-lower)
      .setStartDelay(32).setDuration(215).setInterpolator(Geometry::smooth).start();
   }
   long start=SystemClock.uptimeMillis();
   View root=r.getRootView();
   root.postOnAnimation(new Runnable(){
    public void run(){
     if(stamp!=generation)return;
     try{
      long dt=SystemClock.uptimeMillis()-start;
      if(!root.hasWindowFocus()||!root.isAttachedToWindow()||dt>720){reset();return;}
      if(dt<(occupied?243:100)||!(boolean)state.invoke(sm,normal)){root.postOnAnimation(this);return;}
      if(dt<580&&!WindowRoute.ready(r,id)){root.postDelayed(this,48);return;}
      boolean ok=WindowRoute.launchMini(r,id,dock,()->stamp==generation&&parking,
        success->{
         if(stamp!=generation)return;
         if(!success&&root.hasWindowFocus())android.widget.Toast.makeText(root.getContext(),"暂时无法挂起，请从多任务重新打开",0).show();
         completeMini(stamp,success);
        });
      if(!ok){
       android.widget.Toast.makeText(root.getContext(),"暂时无法挂起，请从多任务重新打开",0).show();
       reset();
      }
     }catch(Throwable t){reset();Log.w(Entry.TAG,"Dock commit",t);}
    }
   });
  }catch(Throwable t){reset();Log.w(Entry.TAG,"Dock handover",t);}
 }
 void fire(int stamp,int id,int attempt){
  if(generation!=stamp||host==null||task==null)return;
  try{
   if(deck.ui!=null&&deck.ui.host==host&&host.hasWindowFocus()&&host.isShown()&&deck.accepts(host)&&deck.arrival.visible){
    for(int i=0;i<host.getChildCount();i++){
     View v=host.getChildAt(i);if(!deck.task.isInstance(v))continue;
     Object info=deck.getTask.invoke(v);
     if(info==task||info!=null&&deck.key.get(task).equals(deck.key.get(info))){
      if(id==4){
       if(!parking||idField.getInt(deck.key.get(info))!=taskId){reset();return;}
       startMini(v,stamp,taskId,attempt);
      }else deck.ui.perform(v,info,id);
      return;
     }
    }
   }
   if(attempt<(parking?50:22))host.postDelayed(()->fire(stamp,id,attempt+1),parking?23:55);
   else {Log.w(Entry.TAG,"No matching visible task for app drop");reset();}
  }catch(Throwable ex){reset();Log.w(Entry.TAG,"Gesture action skipped",ex);}
 }
}
