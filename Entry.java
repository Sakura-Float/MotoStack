package local.motostack.lsp;
import android.view.*;

import android.util.Log;
import java.lang.reflect.*;
import java.util.WeakHashMap;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class Entry implements IXposedHookLoadPackage {
 static final String HOST="com.motorola.launcher3", TAG="MotoStack";
 public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
  if(android.os.Build.VERSION.SDK_INT!=37)return;
  
  if("com.android.systemui".equals(p.packageName)){
   if(!p.packageName.equals(p.processName))return;
   try{io.github.libxposfd.api.XposedModule.bind(p.classLoader);}catch(Throwable err){Log.w(TAG,"Caption",err);}
   try{SignalStack.install(p.classLoader);}catch(Throwable err){Log.w(TAG,"Signal",err);}
   try{ AodWallpaper.hook(p.classLoader); Log.i(TAG,"AOD wallpaper hook ready 3.8.5"); }
   catch(Throwable e){ Log.w(TAG,"AOD wallpaper hook failed",e); }
   return;
  }
  if(!HOST.equals(p.packageName)||!HOST.equals(p.processName))return;
  try{
   Class<?> rec=Class.forName("com.android.quickstep.views.RecentsView",false,p.classLoader);
   Class<?> task=Class.forName("com.android.quickstep.views.TaskView",false,p.classLoader);
   Desk.install(p.classLoader);
   try{Depth.install(p.classLoader);}catch(Throwable ignored){}
   Deck deck=new Deck(rec,task);deck.arrival.install(p.classLoader);
   XposedBridge.hookMethod(method(rec,"onAttachedToWindow"),deck);
   XposedBridge.hookMethod(method(rec,"onDetachedFromWindow"),new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p){deck.detach((ViewGroup)p.thisObject);}
   });
   try{
    Actions ui=new Actions(deck,rec,task);
    Class<?> layer=Class.forName("com.android.launcher3.views.BaseDragLayer",false,p.classLoader);
    XposedBridge.hookMethod(layer.getDeclaredMethod("dispatchTouchEvent",MotionEvent.class),ui.pull);
    XposedBridge.hookMethod(task.getDeclaredMethod("dispatchTouchEvent",MotionEvent.class),ui);
    XposedBridge.hookMethod(rec.getDeclaredMethod("setOverviewStateEnabled",boolean.class),new XC_MethodHook(){
     protected void afterHookedMethod(MethodHookParam q){
      try{
       ui.memory.enabled=(Boolean)q.args[0];deck.arrival.state(ui.memory.enabled);if(!ui.memory.enabled)ui.leaveOverview((ViewGroup)q.thisObject);
      }catch(Throwable t){Log.w(TAG,"Overview leave",t);}
     }
    });
    XposedBridge.hookMethod(rec.getDeclaredMethod("onWindowVisibilityChanged",int.class),new XC_MethodHook(){
     protected void afterHookedMethod(MethodHookParam q){
      try{
       if(q.args!=null&&q.args.length>0&&((Integer)q.args[0])!=View.VISIBLE)ui.leaveOverview((ViewGroup)q.thisObject);
      }catch(Throwable t){Log.w(TAG,"Hide leave",t);}
     }
    });
    deck.ui=ui;AppSwipe.install(deck,rec,p.classLoader);
   }catch(Throwable e){Log.w(TAG,"Keeping native controls",e);}
   try{
    Class<?> state=Class.forName("com.android.launcher3.uioverrides.states.OverviewState",false,p.classLoader);
    Method depth=state.getDeclaredMethod("getDepthUnchecked",android.content.Context.class);
    if(depth.getReturnType()==float.class)XposedBridge.hookMethod(depth,new XC_MethodHook(){
     protected void afterHookedMethod(MethodHookParam q){
      int percent=Sens.depth;
      if(percent==100||q.thisObject.getClass()!=state||!(q.getResult() instanceof Float))return;
      android.content.Context c=(android.content.Context)q.args[0];
      if(c!=null&&c.getResources().getConfiguration().orientation==1)
       q.setResult((Float)q.getResult()*(percent*.01f));
     }
    });
   }catch(Throwable err){Log.w(TAG,"Native overview depth retained",err);}
   Log.i(TAG,"Quickstep hook ready 3.8.5");
   XposedBridge.hookMethod(method(rec,"vibrateForScroll"),new XC_MethodHook(){
    boolean seen;
    protected void beforeHookedMethod(MethodHookParam p)throws Exception{
     if(deck.failed||!deck.accepts((ViewGroup)p.thisObject))return;
     p.setResult(null);
     if(!seen){seen=true;Log.i(TAG,"Scroll haptic suppressed");}
    }
   });
   XposedBridge.hookMethod(rec.getDeclaredMethod("onTouchEvent",MotionEvent.class),new Glide(deck,rec));
  }catch(Throwable e){Log.w(TAG,"Hook setup incomplete",e);}
  try{
   Class<?> cw=Class.forName("android.content.ContextWrapper",false,p.classLoader);
   XposedBridge.hookMethod(cw.getDeclaredMethod("attachBaseContext",android.content.Context.class),new XC_MethodHook(){
    protected void afterHookedMethod(MethodHookParam p){
     try{
      if(p.args!=null&&p.args.length>0&&p.args[0] instanceof android.content.Context){
       android.content.Context c=(android.content.Context)p.args[0];
       
       RateCore.init(c);
      }
     }catch(Throwable e){Log.w(TAG,"Context init",e);}
    }
   });
  }catch(Throwable e){Log.w(TAG,"Rate hook failed",e);}
 }
 static Field field(Class<?> c,String n)throws Exception{
  Field f=c.getDeclaredField(n);f.setAccessible(true);return f;
 }
 static Method method(Class<?> c,String n,Class<?>... params)throws Exception{
  Method m=c.getDeclaredMethod(n,params);m.setAccessible(true);return m;
 }
 static final class Card {
  final Depth depth=new Depth();final Caption caption=new Caption();
  float z,original,dx,dy,scale=1,baseAlpha=1,lastAlpha=-1,baseLayer=1,lastLayer=-1,baseAlpha2=1,lastAlpha2=-1;
  float visX=Float.NaN,offset; long settle;
  boolean ours;
  java.lang.ref.WeakReference<View> extra;
  void partner(View view){
   View old=extra==null?null:extra.get();
   if(old==view)return;
   if(old!=null&&old.getTransitionAlpha()==lastAlpha2)old.setTransitionAlpha(baseAlpha2);
   extra=view==null?null:new java.lang.ref.WeakReference<>(view);
   baseAlpha2=1;lastAlpha2=-1;
  }
 }
 static final class Deck extends XC_MethodHook {
  Actions ui;
  final Class<?> task; final Field image,dismissX; final Method radius,getTask,iconWidth; final Field taskTitle,key; final Method packageName;
  final Field dismissY;
  final Field grid,gridProgress,anim,tx,ty,sx,adjacent,iconView,taskOffset,modal,content;
  final Method split,ready,page,transform;
  final Method handler,natural,orientation,displayRotation,touchRotation,currentPage;
  final WeakHashMap<View,Card> states=new WeakHashMap<>();
  boolean failed,logged,stock,early,listed; final int[] location=new int[2];
  final java.util.IdentityHashMap<ViewGroup,ViewTreeObserver.OnPreDrawListener> listeners=new java.util.IdentityHashMap<>();
  void detach(ViewGroup r){
   try{
    if(app!=null&&app.host==r)app.reset();
    if(ui!=null)ui.reset(r);
    if(owner==r){owner=null;count=-1;filling=false;}
    ViewTreeObserver.OnPreDrawListener l=listeners.remove(r);
    if(l!=null&&r.getViewTreeObserver().isAlive())r.getViewTreeObserver().removeOnPreDrawListener(l);
    for(int i=0;i<r.getChildCount();i++)restore(r.getChildAt(i));
   }catch(Throwable e){Log.w(TAG,"Detach",e);}
  }
  Deck(Class<?> r,Class<?> t)throws Exception{
   handler=method(r,"getPagedOrientationHandler");
   natural=handler.getReturnType().getMethod("isLayoutNaturalToLauncher");
   orientation=method(r,"getPagedViewOrientedState");
   displayRotation=orientation.getReturnType().getMethod("getDisplayRotation");
   touchRotation=orientation.getReturnType().getMethod("getTouchRotation");
   dismissX=field(t,"mDismissTranslationX");
   Field vertical=null;
   try{vertical=field(t,"mDismissTranslationY");}catch(Exception ignored){}
   dismissY=vertical;
   getTask=t.getMethod("getTask");taskTitle=field(getTask.getReturnType(),"title");key=field(getTask.getReturnType(),"key");packageName=key.getType().getMethod("getPackageName");task=t;image=field(t,"mSnapshotView");radius=t.getMethod("getTaskCornerRadius");iconView=field(t,"mIconView");iconWidth=iconView.getType().getMethod("getDrawableWidth");
   taskOffset=field(t,"mTaskOffsetTranslationX"); grid=field(r,"mOverviewGridEnabled");
   gridProgress=field(r,"mGridProgress"); modal=field(r,"mTaskModalness");content=field(r,"mContentAlpha");
   adjacent=field(r,"mAdjacentPageHorizontalOffset");anim=field(r,"mOverviewLayoutSwitchAnimator");
   split=method(r,"isSplitSelectionActive");ready=method(r,"isPageScrollsInitialized");
   page=r.getMethod("getScrollForPage",int.class);
   currentPage=r.getMethod("getCurrentPage");
   tx=field(t,"mOverviewLayoutSwitchTranslationX");ty=field(t,"mOverviewLayoutSwitchTranslationY");sx=field(t,"mOverviewLayoutSwitchScaleX");
   transform=t.getMethod("setOverviewLayoutSwitchTransform",float.class,float.class,float.class,float.class);
  }
  protected void beforeHookedMethod(MethodHookParam p){
   if(failed)return;
   ViewGroup r=(ViewGroup)p.thisObject;
   if(listeners.containsKey(r))return;
   Sens.init(r.getContext());
   ViewTreeObserver.OnPreDrawListener listener=()->{drawStack(r);return true;};
   r.getViewTreeObserver().addOnPreDrawListener(listener);
   listeners.put(r,listener);
  }
  void drawStack(ViewGroup r){
   if(failed||!r.isShown()||r.getAlpha()<=0f){logged=false;if(ui!=null)ui.closeHidden(r);return;}
   try{render(r);}catch(Throwable e){
    failed=true;
    if(ui!=null)ui.reset(r);
    for(int i=0;i<r.getChildCount();i++)try{restore(r.getChildAt(i));}catch(Throwable ignored){}
    Log.w(TAG,"Stack disabled for this process",e);
   }
  }
  void fade(View v,Card c,float amount,float room)throws Exception{
   View icon=(View)iconView.get(v);
   if(icon==null)return;
   float current=icon.getTransitionAlpha();
   if(current!=c.lastAlpha)c.baseAlpha=current;
   float next=c.baseAlpha*amount;
   if(current!=next)icon.setTransitionAlpha(next);
   c.lastAlpha=next;
   View extra=c.extra==null?null:c.extra.get();
   if(extra!=null){
    float second=extra.getTransitionAlpha();
    if(second!=c.lastAlpha2)c.baseAlpha2=second;
    float value=c.baseAlpha2*amount*room;
    if(second!=value)extra.setTransitionAlpha(value);
    c.lastAlpha2=value;
   }
  }
  // The icon size an ordinary card uses, so a grouped pair can match it.
  int unit(ViewGroup r,int fallback){
   try{
    for(int i=0;i<r.getChildCount();i++){
     View c=r.getChildAt(i);
     if(c.getClass()!=task||c.getWidth()<1)continue;
     View b=(View)iconView.get(c);
     if(b==null||b.getWidth()<1)continue;
     int w=(Integer)iconWidth.invoke(b);
     if(w>0)return w;
    }
   }catch(Throwable ignored){}
   return fallback;
  }
  // The second icon of a grouped task, or null for an ordinary card.
  final java.util.IdentityHashMap<Class<?>,java.lang.reflect.Field> partners=new java.util.IdentityHashMap<>();
  final java.util.HashSet<String> pairMiss=new java.util.HashSet<>();
  View pair(View v,View badge){
   if(badge==null||v.getClass()==task)return null;
   try{
    java.lang.reflect.Field f=partners.get(v.getClass());
    if(f==null){
     for(Class<?> c=v.getClass();c!=null&&f==null;c=c.getSuperclass())
      try{f=Entry.field(c,"mIconView2");}catch(NoSuchFieldException ignored){}
     if(f==null){
      if(pairMiss.add(v.getClass().getName()+":field"))
       Log.i(TAG,"Pair miss "+v.getClass().getSimpleName()+" has no mIconView2");
      return null;
     }
     partners.put(v.getClass(),f);
    }
    View second=(View)f.get(v);
    if(second==null||second.getWidth()<1||second.getVisibility()!=View.VISIBLE||second.getParent()!=v){
     if(pairMiss.add(v.getClass().getName()+":state"))
      Log.i(TAG,"Pair miss "+v.getClass().getSimpleName()+" second="+(second==null?"null":second.getClass().getSimpleName()
        +" w="+second.getWidth()+" vis="+second.getVisibility()+" parent="+(second.getParent()==v?"self":second.getParent()==null?"null":second.getParent().getClass().getSimpleName())));
     return null;
    }
    return second;
   }catch(Throwable e){return null;}
  }
  void fadeLayer(View v,Card c,float amount){
   float current=v.getTransitionAlpha();
   if(current!=c.lastLayer)c.baseLayer=current;
   float next=c.baseLayer*amount;
   if(current!=next)v.setTransitionAlpha(next);
   c.lastLayer=next;
  }
  void restore(View v)throws Exception{
   Card c=states.get(v);if(c==null||!c.ours)return;
   c.ours=false;c.caption.reset(v);fadeLayer(v,c,1);c.depth.reset(v);fade(v,c,1f,1f);c.visX=Float.NaN;
   c.partner(null);
   if(v.getTranslationZ()==c.z)v.setTranslationZ(c.original);
   if(tx.getFloat(v)==c.dx && ty.getFloat(v)==c.dy && sx.getFloat(v)==c.scale)transform.invoke(v,0f,0f,1f,1f);
  }
  // Quickstep can stay in a portrait window and rotate only its paging axis.
  boolean portrait(ViewGroup r)throws Exception{
   if(r.getWidth()<=0||r.getHeight()<=r.getWidth()||
      r.getResources().getConfiguration().orientation!=android.content.res.Configuration.ORIENTATION_PORTRAIT)return false;
   Display display=r.getDisplay();
   if(display==null||(display.getRotation()&1)!=0)return false;
   Object axis=handler.invoke(r),state=orientation.invoke(r);
   return axis!=null&&state!=null&&(boolean)natural.invoke(axis)
     &&(((int)displayRotation.invoke(state)|(int)touchRotation.invoke(state))&1)==0;
  }
  boolean accepts(ViewGroup r)throws Exception{
   return (app==null||!app.nativeSwitch())&&portrait(r)&&!grid.getBoolean(r)&&gridProgress.getFloat(r)<.01f&&
    anim.get(r)==null&&modal.getFloat(r)==0f&&(boolean)ready.invoke(r)&&!(boolean)split.invoke(r);
  }
  AppSwipe app;
  final Arrival arrival=new Arrival();
  int count=-1;
  boolean filling;
  ViewGroup owner;
  void render(ViewGroup r)throws Exception{
   // Position cards before the first visible frame, even during a live gesture.
   // Let Quickstep animate the whole surface and preserve modal task offsets.
   float density=r.getResources().getDisplayMetrics().density;
   if(!listed&&r.getChildCount()>0){
    listed=true;StringBuilder b=new StringBuilder();
    for(int i=0;i<r.getChildCount();i++){View c=r.getChildAt(i);
     b.append(c.getClass().getSimpleName()).append(' ');}
    Log.i(TAG,"Children "+b);
   }
   // Native in-app overviews animate their adjacent-page offset on release without
   // a tracked drag; applying the incoming offsets there makes settled cards jump.
   boolean entering=Math.abs(adjacent.getFloat(r))>.00001f && modal.getFloat(r)==0f
     && (arrival.tracking||arrival.amount>0f);
   boolean stack=(app==null||!app.nativeSwitch())&&portrait(r) && !grid.getBoolean(r)
    && gridProgress.getFloat(r)<.01f && !(boolean)split.invoke(r);
   if(!stack){
    if(ui!=null)ui.reset(r);
    // Grid, landscape or split selection: hand every card back to the launcher.
    if(owner==r){owner=null;count=-1;filling=false;}
    if(!stock){stock=true;Log.i(TAG,"Native recents: "+handler.invoke(r)+" "+r.getWidth()+"x"+r.getHeight());logged=false;}
    if(states.isEmpty())return;
    for(int i=0;i<r.getChildCount();i++)restore(r.getChildAt(i));
    return;
   }
   stock=false;
   if(ui!=null)ui.update(r);
   // While parking, the live surface and then our thumbnail own the preview.
   // Quickstep can rebind the running page during its overview layout animation.
   if(app!=null&&app.host==r&&app.parking){
    for(int i=0;i<r.getChildCount();i++){
     View v=r.getChildAt(i);if(!task.isInstance(v))continue;
     Card c=states.get(v);
     if(c==null){c=new Card();states.put(v,c);}
     c.ours=true;fadeLayer(v,c,0);
    }
    return;
   }
   float focus=ui==null?0:ui.progress;
   // Transient states (delete animation running, page indexes re-initialising) must
   // not restore the native layout: doing so makes the whole row snap back and forth
   // for one frame. While Quickstep still initialises the page list for the in-app
   // overview panel, keep our stack layout active with estimate positions so the
   // panel never shows native cards and then snaps when the real positions arrive.
   if(anim.get(r)!=null)return;
   boolean pageReady;
   try{pageReady=(boolean)ready.invoke(r);}catch(Throwable e){pageReady=false;}
   int pageIndex=-1;
   if(!pageReady){
    try{pageIndex=(int)currentPage.invoke(r);}catch(Throwable ignored){}
    if(pageIndex<0||pageIndex>=r.getChildCount())pageIndex=0;
   }
   int n=r.getChildCount();
   boolean moving=false;
   for(int j=0;j<n;j++){
    View child=r.getChildAt(j);
    if(task.isInstance(child)&&Math.abs(dismissX.getFloat(child))>.01f){moving=true;break;}
   }
   boolean removed=owner==r&&n<count;
   boolean settle=removed||(owner==r&&filling&&!moving);
   
   count=n;owner=r;filling=moving;
   long now=android.view.animation.AnimationUtils.currentAnimationTimeMillis();
   float grab=arrival.weight(now);
   float inApp=app==null?0:app.weight(r,now);
   float mix=app==null?1:app.stackMix(now);
   if(mix<1)r.postInvalidateOnAnimation();
   if(inApp>0&&(!app.active||now-app.began<160))r.postInvalidateOnAnimation();
   float since=arrival.visible?Math.max(0,now-arrival.entered):999;
   if(arrival.settle!=0&&now-arrival.settle>=455)arrival.settle=0;
   float header=ui==null?1:ui.header(now);
   if(since<490||grab>0&&!arrival.tracking||arrival.settle!=0||header>0&&header<1)r.postInvalidateOnAnimation();
   r.getLocationOnScreen(location);
   float parentScale=Math.max(.1f,r.getScaleX());
   float frontIcon=Float.POSITIVE_INFINITY;
   int spread=Sens.spread;
   for(int i=0;i<r.getChildCount();i++){
    View v=r.getChildAt(i);
    if(!task.isInstance(v))continue;
    float w=v.getWidth();
    if(w<1||v.getVisibility()!=View.VISIBLE){restore(v);continue;}
    float raw;
    if(pageReady)raw=(int)page.invoke(r,i)-r.getScrollX();
    else{
     // Same pitch as the settled paged layout (1.054 card widths) relative to the
     // current page; the real page scrolls replace this before the first draw settle.
     raw=Math.round((pageIndex-i)*w*1.0536f);
     if(!early){early=true;Log.i(TAG,"Early stack page="+pageIndex+" children="+r.getChildCount());}
    }
    Card c=states.get(v);
    if(c==null){c=new Card();states.put(v,c);}
    // Cancel native full-page translation and settle once in stack coordinates.
    float nativeX=dismissX.getFloat(v);
    float x=raw+(moving?Math.max(-1.06f*w,Math.min(1.06f*w,nativeX)):0);
    if(!c.ours||entering)c.offset=0;
    else {
     if(settle){
      c.offset=Geometry.residual(c.visX,x,w);c.settle=now;
     }
     if(c.offset!=0){
      float t=Math.min(1f,(now-c.settle)/212f);
      x+=c.offset*(1-Geometry.settle(t));
      if(t<1)r.postInvalidateOnAnimation();else c.offset=0;
     }
    }
    c.visX=x;
    float d=Math.abs(x)/w;
    if(d>=5){restore(v);continue;}
    if(!c.ours||v.getTranslationZ()!=c.z)c.original=v.getTranslationZ();
    float behind=Geometry.smooth(-x/(w*1.9f));
    float z=c.original+density*(13+Math.min(1.5f,Math.max(-3.4f,x/w))*3.6f)*(1-Geometry.smooth(d-4));
    float round=Math.max(w*.116f,(float)radius.invoke(v));
    float stackOffset=Geometry.offset(x,w,spread);
    float dx=stackOffset+(x-raw)-nativeX;
    if(entering && x<0)dx-=taskOffset.getFloat(v)*Geometry.smooth(d*4f)*(1-Geometry.smooth(d-4));
    float reveal=Geometry.smooth(Math.abs(adjacent.getFloat(r)));
    if(entering&&x<0)dx-=w*.18f*reveal*Geometry.smooth(d*2);
    float phase=Math.max(0,Math.min(3,-x/w));
    float incoming=app!=null&&app.host==r?0:1-Geometry.smooth((since-phase*49)/305f);
    float scale=Geometry.scale(x/w)*(1-.026f*Geometry.smooth(content.getFloat(r)))*(1-.36f*grab)*(1-.095f*incoming);
    // Scale about the thumbnail center even on a launcher with a top pivot.
    View preview=(View)image.get(v);
    float mid=preview==null?v.getHeight()*.5f:(preview.getTop()+preview.getBottom())*.5f;
    if(preview!=null&&v.getClass()!=task&&v instanceof ViewGroup){
     ViewGroup grouped=(ViewGroup)v;
     int top=preview.getTop(),bottom=preview.getBottom();
     for(int k=0;k<grouped.getChildCount();k++){
      View half=grouped.getChildAt(k);
      if(half.getClass()==preview.getClass()&&half.getVisibility()==View.VISIBLE){
       top=Math.min(top,Math.round(half.getY()));bottom=Math.max(bottom,Math.round(half.getY())+half.getHeight());
      }
     }
     mid=(top+bottom)*.5f;
    }
    float dy=(1-scale)*(mid-v.getPivotY());
    dx+=(1-scale)*(w*.5f-v.getPivotX());
    float q=x/w;
    float left=v.getLeft()-r.getScrollX()+v.getTranslationX()-tx.getFloat(v)+dx
       +(1-scale)*v.getPivotX()+location[0]/parentScale;
    if(q<0 && modal.getFloat(r)==0f)dx+=Geometry.inset(left,w,q);
    float unit=r.getWidth()/parentScale;
    float flatten=grab*(1-focus);
    dx+=flatten*(x*.53f-stackOffset-x+arrival.horizontal/parentScale);
    dx-=unit*(.08f+.205f*phase)*incoming*Geometry.smooth(phase*2);
    dy+=(r.getHeight()*.042f*Geometry.smooth(content.getFloat(r))+r.getHeight()*.062f*incoming+arrival.vertical*flatten)/parentScale;
    boolean selected=focus>0&&ui.selected==v;
    if(selected){
     float target=Math.min(1.045f,.707f*r.getWidth()/(w*parentScale));
     float aim=(ui.menuLeft?.974f*r.getWidth()/parentScale-w*target:.026f*r.getWidth()/parentScale)-location[0]/parentScale
       -v.getLeft()+r.getScrollX()-v.getTranslationX()+tx.getFloat(v)-(1-target)*v.getPivotX();
     dx+=(aim-dx)*focus;
     scale+=(target-scale)*focus;
     dy=(1-scale)*(mid-v.getPivotY())+r.getHeight()*.042f*(1-focus)/parentScale;
     z+=density*22*focus;
     behind*=1-focus;
    }
    if(focus>0&&!selected&&ui.selected!=null&&ui.selectedIndex>=0&&ui.selectedIndex<n){
     float side=Math.signum((int)page.invoke(r,i)-(int)page.invoke(r,ui.selectedIndex));
     dx+=side*focus*r.getWidth()*.82f/parentScale;
    }
    if(inApp>0&&v!=app.live){
     dx-=unit*.19f*inApp;dy+=r.getHeight()*.025f*inApp;
    }
    if(ui!=null&&ui.moving==v)dy+=ui.travel;
    dx*=mix;dy*=mix;scale=1+(scale-1)*mix;
    c.ours=true;
    c.depth.apply(v,preview,round,behind);
    View badge=(View)iconView.get(v);
    View extra=pair(v,badge);
    c.partner(extra);
    float room=1,iconAlpha=Geometry.icon(q)*header*(1-grab)*(1-inApp)*mix;
    if(badge!=null&&(v.getClass()==task||extra!=null)&&modal.getFloat(r)==0){
     Object info=extra==null?getTask.invoke(v):null;
     String name=info==null?null:(String)taskTitle.get(info);
     if((name==null||name.isEmpty())&&info!=null&&q>-.8f&&q<2)name=Caption.label(v,(String)packageName.invoke(key.get(info)));if(name==null)name="";
     int state=ui==null||extra!=null?0:ui.state(v);
     int size=(int)iconWidth.invoke(badge);
     int mateSize=extra==null?0:(int)iconWidth.invoke(extra);
     int standard=extra==null?size:unit(r,size);
     // Newest first. Compare the final transformed edges, including the inset
     // applied to the back layers, before the next icon can overlap this pair.
     float iconLeft=v.getLeft()-r.getScrollX()+v.getTranslationX()-tx.getFloat(v)+dx
        +(1-scale)*v.getPivotX()+scale*Math.round(w*.022f);
     float available=(frontIcon-iconLeft)/Math.max(.1f,scale);
     int gap=Math.round(5*density);
     if(extra!=null)room=Geometry.pairRoom(available,standard,gap);
     if(standard>0)iconAlpha*=Geometry.smooth((available-standard-gap)/(.36f*standard));
     float lift=dismissY!=null?dismissY.getFloat(v):v.getTranslationY()-ty.getFloat(v);
     frontIcon=Math.min(frontIcon,Geometry.headerEdge(iconLeft,lift,standard,w,scale));
     c.caption.apply(v,preview,badge,extra,size,mateSize,standard,name,q,round,iconAlpha,state,available);
    }else c.caption.reset(v);
    float opacity=(Geometry.opacity(q)*(1-grab)+grab*(1-Geometry.smooth(d-2)))*(1-incoming*Geometry.smooth(phase*2))*(x<0?1-reveal*Geometry.smooth(d*2):1);

    if(inApp>0&&v!=app.live)opacity*=1-.93f*inApp;
    if(app!=null&&app.host==r){
     if(v!=app.live)opacity*=1-app.pull;
    }
    opacity=1+(opacity-1)*mix;
    fadeLayer(v,c,(selected?opacity+(1-opacity)*focus:opacity*(1-Geometry.smooth((focus-.32f)/.68f)))*(ui==null?1:1-ui.hide));
    fade(v,c,iconAlpha,room);c.z=z;c.dx=dx;c.dy=dy;c.scale=scale;
    if(v.getTranslationZ()!=z)v.setTranslationZ(z);
    if(tx.getFloat(v)!=dx||ty.getFloat(v)!=dy||sx.getFloat(v)!=scale)transform.invoke(v,dx,dy,scale,scale);
    if(!logged && x<0 && d<1.6f){Log.i(TAG,"First stacked neighbor: alpha="+content.getFloat(r)+" page="+x+" adjusted="+(x+dx+taskOffset.getFloat(v))+" width="+w+" scale="+v.getScaleX());logged=true;}
   }
  }
 }
}


