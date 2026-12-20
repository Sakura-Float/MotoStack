package local.motostack.lsp;
import android.animation.ValueAnimator;
import android.content.*;
import android.content.pm.LauncherApps;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.UserHandle;
import android.util.Log;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.lang.reflect.*;
import java.util.List;
import de.robv.android.xposed.XC_MethodHook;

// All task actions are bound to the pressed TaskView and checked again on release.
final class Actions extends XC_MethodHook {
 final Entry.Deck deck;
 final Field actions,buttons,top,bottom,clear;
 final Method lockApp;
 final Object normal,golden,unlocked;
 final Method current,select,containers,overlay,real,lockState;
 final Constructor<?> callbacks;
 final Class<?> callbackType;
 ViewGroup host;
 FrameLayout frame;
 View oldTop,oldBottom,original;
 Disc cross;
 int topBefore,bottomBefore;
 View pending,selected,consumed;
 Object identity;
 float progress,x,y;
 int scroll,slop;
 PopupWindow popup;
 ValueAnimator anim;
 boolean sendingCancel,disabled;
 Actions(Entry.Deck d,Class<?> rec,Class<?> task)throws Exception{
  deck=d;
  actions=Entry.field(rec,"mActionsView");
  Class<?> a=actions.getType();
  buttons=Entry.field(a,"mActionButtons");top=Entry.field(a,"mActionsButtonsTop");
  bottom=Entry.field(a,"mClearAllContainer");clear=Entry.field(a,"mClearAll");
  current=rec.getMethod("getCurrentPageTaskView");select=rec.getMethod("setCurrentPage",int.class);
  containers=task.getMethod("getTaskContainers");lockState=task.getMethod("getLockState");
  Class<?> state=lockState.getReturnType();
  normal=Entry.field(state,"LOCKED").get(null);
  golden=Entry.field(state,"GOLDEN_LOCKED").get(null);
  unlocked=Entry.field(state,"UNLOCKED").get(null);
  lockApp=rec.getMethod("lockApp",String.class,state,d.key.getType(),task);
  ClassLoader l=rec.getClassLoader();
  overlay=Entry.method(Class.forName(task.getName()+"$TaskContainer",false,l),"getOverlay");
  real=Entry.method(Class.forName("com.android.quickstep.views.TaskThumbnailView",false,l),"isRealSnapshot");
  callbackType=Class.forName("com.android.quickstep.TaskOverlayFactory$TaskOverlay$OverlayUICallbacksImpl",false,l);
  callbacks=callbackType.getDeclaredConstructor(overlay.getReturnType(),boolean.class,d.getTask.getReturnType());
  callbacks.setAccessible(true);
 }
 void cancel(){
  if(pending!=null)pending.removeCallbacks(show);
  pending=null;
 }
 void closeHidden(ViewGroup r){
  if(host!=r)return; memory.clear();
  if(moving!=null)stopPull();
  dragging=null;dragInfo=null;armed=false;
  cancel();consumed=null;
  if(selected!=null)finish();
 }
 void leaveOverview(ViewGroup r){
  if(host!=r)return; memory.clear();
  cancel();
  if(moving!=null)stopPull();
  dragging=null;dragInfo=null;armed=false;consumed=null;
  if(selected!=null||popup!=null||anim!=null){Log.i(Entry.TAG,"Menu closed on leaving overview");finish();}
 }
 int state(View v)throws Exception{
  Object s=lockState.invoke(v);
  return s==golden?2:s==normal?1:0;
 }
 boolean toggle(View v,Object info,boolean ai)throws Exception{
  if(host==null||v.getParent()!=host||deck.getTask.invoke(v)!=info||!deck.accepts(host))return false;
  Object key=deck.key.get(info);
  String pkg=(String)deck.packageName.invoke(key);
  Intent intent=(Intent)Entry.field(key.getClass(),"baseIntent").get(key);
  if(pkg==null||intent==null||(intent.getFlags()&Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)!=0
      ||(boolean)deck.task.getMethod("isCloneLockDisabled").invoke(v)){
   Toast.makeText(v.getContext(),"此任务无法锁定",Toast.LENGTH_SHORT).show();return false;
  }
  int before=state(v);
  Object target=ai?(before==2?unlocked:golden):(before==0?normal:unlocked);
  boolean applied=(boolean)lockApp.invoke(host,pkg,target,key,v);
  host.invalidate();
  Log.i(Entry.TAG,"Lock "+before+" -> "+state(v)+" applied="+applied);
  return applied;
 }
 View dragging;
 View moving;
 float travel,hide;
 ValueAnimator spring,exit;
 View anchor;
 void removeAnchor(){
  if(anchor!=null&&anchor.getParent() instanceof ViewGroup)((ViewGroup)anchor.getParent()).removeView(anchor);
  anchor=null;
 }
 final Rect empty=new Rect();
 Rect priorTop,priorBottom;
 void stopPull(){
  if(spring!=null){spring.cancel();spring=null;}
  travel=0;moving=null;
  if(host!=null)host.invalidate();
 }
 void rebound(){
  if(moving==null)return;
  spring=ValueAnimator.ofFloat(travel,0);
  spring.setDuration(335);
  spring.setInterpolator(t->1-(float)(Math.exp(-7*t)*(Math.cos(9*t)+.78*Math.sin(9*t))));
  spring.addUpdateListener(a->{travel=(float)a.getAnimatedValue();if(host!=null)host.invalidate();});
  spring.addListener(new android.animation.AnimatorListenerAdapter(){
   public void onAnimationEnd(android.animation.Animator a){travel=0;moving=null;if(host!=null)host.invalidate();}
  });
  spring.start();
 }
 long pressTime; float pressX,pressY;int pressScroll;
 Object dragInfo;
 boolean aborted,armed;
 // Intercept only a clearly downward first movement, before Quickstep's
 // parent controller can turn it into a task launch. Cancel its stream once.
 final XC_MethodHook pull=new XC_MethodHook(){
  protected void beforeHookedMethod(MethodHookParam p){
   if(disabled||sendingCancel||host==null||deck.failed)return;
   View layer=(View)p.thisObject;
   if(layer.getRootView()!=host.getRootView())return;
   MotionEvent e=(MotionEvent)p.args[0];int a=e.getActionMasked();
   try{
    if(a==MotionEvent.ACTION_DOWN){pressTime=e.getDownTime();pressX=e.getRawX();pressY=e.getRawY();pressScroll=deck.arrival.press(host,pressTime);if(moving!=null)stopPull();dragging=null;dragInfo=null;aborted=false;armed=false;return;}
    if(dragging==null&&pending!=null&&a==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1){
     float dx=e.getRawX()-x,dy=e.getRawY()-y;
     if(dy<slop*.8f||dy<=Math.abs(dx)*1.3f||deck.filling||Math.abs(host.getScrollX()-scroll)>slop||!deck.accepts(host))return;
     Object info=deck.getTask.invoke(pending);
     if(info==null)return;
     dragging=pending;dragInfo=info;cancel();
     moving=dragging;
     try{host.getClass().getMethod("switchToScreenshot",Runnable.class).invoke(host,(Runnable)()->{});}
     catch(Exception ignored){}
     MotionEvent stop=MotionEvent.obtain(e);stop.setAction(MotionEvent.ACTION_CANCEL);
     sendingCancel=true;
     try{layer.dispatchTouchEvent(stop);}finally{sendingCancel=false;stop.recycle();}
    }
    if(dragging==null)return;
    p.setResult(true);
    if(e.getPointerCount()!=1||a==MotionEvent.ACTION_CANCEL)aborted=true;
    if(a==MotionEvent.ACTION_MOVE&&!aborted){
     float range=host.getWidth()*.245f;
     travel=range*(1-(float)Math.exp(-Math.max(0,e.getRawY()-y-slop*.8f)/range));
     float distance=e.getRawY()-y;
     boolean past=distance>=Math.max(3*slop,host.getWidth()*.125f)
        &&distance>Math.abs(e.getRawX()-x)*1.2f;
     if(past!=armed){armed=past;if(past)dragging.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
     host.invalidate();
    }
    if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
     View v=dragging;Object info=dragInfo;dragging=null;dragInfo=null;armed=false;
     rebound();
     float distance=e.getRawY()-y;
     if(!aborted&&distance>=Math.max(3*slop,host.getWidth()*.125f)
        &&distance>Math.abs(e.getRawX()-x)*1.2f){
      boolean ok=toggle(v,info,false);
      v.performHapticFeedback(ok?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.REJECT);
     }
    }
   }catch(Throwable t){stopPull();dragging=null;dragInfo=null;Log.w(Entry.TAG,"Pull lock",t);}
  }
 };
 boolean menuLeft; int selectedIndex; final MemoryLabel memory=new MemoryLabel();
 void reset(ViewGroup r){
  if(host!=r)return; memory.clear();
  closeHidden(r);
  if(oldTop!=null)oldTop.setClipBounds(priorTop);
  if(oldBottom!=null)oldBottom.setClipBounds(priorBottom);
  if(cross!=null&&frame!=null)frame.removeView(cross);
  if(oldTop!=null&&oldTop.getVisibility()==4)oldTop.setVisibility(topBefore);
  if(oldBottom!=null&&oldBottom.getVisibility()==4)oldBottom.setVisibility(bottomBefore);
  cross=null;frame=null;host=null;oldTop=oldBottom=original=null;
 }
 void update(ViewGroup r){
  if(disabled)return;
  try{
   if(host!=null&&host!=r)reset(host);
   if(selected!=null&&(selected.getParent()!=r||deck.getTask.invoke(selected)!=identity))finish();
   Object a=actions.get(r);if(a==null)return;
   FrameLayout f=(FrameLayout)buttons.get(a);
   if(f==null)return;
   if(frame!=f){
    if(host!=null)reset(host);
    host=r;frame=f;
    oldTop=(View)top.get(a);oldBottom=(View)bottom.get(a);original=(View)clear.get(a);
    if(oldTop==null||oldBottom==null||original==null)throw new IllegalStateException("missing controls");
    topBefore=oldTop.getVisibility();bottomBefore=oldBottom.getVisibility();
    priorTop=oldTop.getClipBounds();priorBottom=oldBottom.getClipBounds();
    // Visibility may be reset by Moto after pre-draw when scrolling settles.
    oldTop.setClipBounds(empty);oldBottom.setClipBounds(empty);
    cross=new Disc(r.getContext(),0,"全部清除");
    int size=Math.round(.13f*r.getWidth());
    FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(size,size,Gravity.CENTER);
    frame.addView(cross,params);
    cross.setOnClickListener(v->{
     try{
      if(host==r&&selected==null&&deck.accepts(r)&&original.isEnabled()&&original.getVisibility()==0
          &&cross.isShown()&&cross.getAlpha()>.95f)original.performClick();
     }catch(Exception e){Log.w(Entry.TAG,"Clear unavailable",e);}
    });
   }
   if(oldTop.getVisibility()!=4){topBefore=oldTop.getVisibility();oldTop.setVisibility(4);}
   if(oldBottom.getVisibility()!=4){bottomBefore=oldBottom.getVisibility();oldBottom.setVisibility(4);}
   boolean showClear=bottomBefore==0&&original.getVisibility()==0&&deck.modal.getFloat(r)==0;
   int vis=showClear?0:4;
   if(cross.getVisibility()!=vis)cross.setVisibility(vis);
   float alpha=(1-progress)*(1-Geometry.smooth(travel/(r.getWidth()*.12f)));
   if(deck.app!=null)alpha*=1-deck.app.weight(r,android.os.SystemClock.uptimeMillis());
   if(!Sens.memory)memory.clear();else memory.frame(r,alpha*(1-hide)*deck.content.getFloat(r)*(1-deck.arrival.weight(android.os.SystemClock.uptimeMillis())));
   if(cross.getAlpha()!=alpha)cross.setAlpha(alpha);
   cross.setEnabled(showClear&&original.isEnabled()&&selected==null&&moving==null);
  }catch(Throwable e){
   Log.w(Entry.TAG,"Controls disabled",e);disabled=true;reset(r);
  }
 }
 protected void beforeHookedMethod(MethodHookParam p){
  if(disabled||sendingCancel)return;
  View v=(View)p.thisObject;MotionEvent e=(MotionEvent)p.args[0];
  int a=e.getActionMasked();
  try{
   if(a==MotionEvent.ACTION_DOWN){
    cancel();consumed=null;
    if(host==null||v.getParent()!=host||selected!=null||v.getClass()!=deck.task||!deck.accepts(host))return;
    Entry.Card card=deck.states.get(v);
    if(card!=null&&card.ours&&v.getTransitionAlpha()*v.getAlpha()<.06f){p.setResult(false);return;}
    View image=(View)deck.image.get(v);
    if(image==null||e.getY()<image.getTop()||e.getY()>image.getBottom())return;
    pending=v;scroll=host.getScrollX();x=e.getRawX();y=e.getRawY();
    slop=ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
    v.postDelayed(show,ViewConfiguration.getLongPressTimeout());
   }else if(consumed==v){
    p.setResult(true);
    if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)consumed=null;
   }else if(pending==v&&(a!=MotionEvent.ACTION_MOVE||e.getPointerCount()!=1||
      Math.hypot(e.getRawX()-x,e.getRawY()-y)>slop))cancel();
  }catch(Throwable ignored){cancel();}
 }
 final Runnable show=this::open;
 float header(long now){
  if(selected==null)return 1;
  return 1-Geometry.smooth(phase/.30f);
 }
 boolean closing;
 void open(){
  View v=pending;pending=null;
  try{
   if(v==null||host==null||!v.isShown()||!v.hasWindowFocus()||v.getParent()!=host||
     Math.abs(scroll-host.getScrollX())>slop||!deck.accepts(host)||deck.filling)return;
   Object info=deck.getTask.invoke(v);if(info==null)return;
   selected=v;identity=info;consumed=v;closing=false;host.postInvalidateOnAnimation();
   long now=android.os.SystemClock.uptimeMillis();
   MotionEvent end=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0,0,0);
   sendingCancel=true;
   try{v.dispatchTouchEvent(end);}finally{sendingCancel=false;end.recycle();}
   v.cancelLongPress();v.setPressed(false);
   // Live tiles are separate surfaces. Ask Quickstep to use the normal task
   // thumbnail before moving the view so its content follows the card.
   Object container=((List<?>)containers.invoke(v)).get(0);
   Object ov=overlay.invoke(container);
   Runnable ready=()->{
    if(selected!=v||identity!=info||host==null)return;
    try{
     if(v.getParent()!=host||!v.isShown()||!deck.accepts(host)){finish();return;}
     buildMenu(v);
     boolean haptic=v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
     Log.i(Entry.TAG,"Long press haptic="+haptic);
     animate(1);
    }catch(Throwable e){Log.w(Entry.TAG,"Open menu",e);finish();}
   };
   Method freeze=overlay.getReturnType().getDeclaredMethod("endLiveTileMode",Runnable.class);
   freeze.setAccessible(true);freeze.invoke(ov,ready);
   v.postDelayed(()->{if(selected==v&&popup==null&&anim==null)finish();},800);
  }catch(Throwable e){Log.w(Entry.TAG,"Card menu",e);finish();}
 }
 Runnable afterClose;
 // A single reversible playhead keeps the deck, captions and buttons in sync.
 float phase;
 void renderMenu(){
  progress=Geometry.settle(phase);
  if(host==null)return;
  host.invalidate();
  if(popup==null)return;
  ViewGroup items=(ViewGroup)popup.getContentView();
  float w=host.getWidth(),h=host.getHeight();
  for(int i=0;i<items.getChildCount();i++){
   Disc d=(Disc)items.getChildAt(i);
   float t=Geometry.menuItem(phase,i),k=Geometry.settle(t);
   d.setAlpha(Geometry.smooth(t*2.1f));
   d.setTranslationX((menuLeft?1:-1)*(.13f+.012f*i)*w*(1-k));
   d.setTranslationY(Geometry.row(i,items.getChildCount())*w*.166f*(.55f+.45f*k)+h*.016f*k);
   float scale=Geometry.menuScale(t);
   d.setScaleX(scale);d.setScaleY(scale);
   d.setEnabled(!closing&&t>.27f);
  }
 }
 void animate(float to){
  if(closing&&to==0)return;
  closing=to==0;
  if(to==1)afterClose=null;
  if(anim!=null){anim.removeAllListeners();anim.cancel();}
  anim=ValueAnimator.ofFloat(phase,to);
  anim.setDuration(Math.round((to==1?330:225)*Math.abs(to-phase)));
  anim.setInterpolator(to==1?new android.view.animation.LinearInterpolator():new DecelerateInterpolator(.95f));
  anim.addUpdateListener(a->{phase=(float)a.getAnimatedValue();renderMenu();});
  if(to==0)anim.addListener(new android.animation.AnimatorListenerAdapter(){
   public void onAnimationEnd(android.animation.Animator a){
    if(a!=anim)return;
    anim=null;
    Runnable next=afterClose;afterClose=null;
    finish();
    if(next!=null)next.run();
   }
  });
  anim.start();
 }
 void finish(){
  if(exit!=null){exit.removeAllListeners();exit.cancel();exit=null;}
  hide=0;
  afterClose=null;
  removeAnchor();
  if(anim!=null){anim.removeAllListeners();anim.cancel();anim=null;}
  if(popup!=null){popup.setOnDismissListener(null);popup.dismiss();popup=null;}
  progress=phase=0;closing=false;selected=null;identity=null;
  if(host!=null)host.invalidate();
 }
 void buildMenu(View v)throws Exception{
  Context c=v.getContext();int w=host.getWidth(),h=host.getHeight();
  int[] pos=new int[2];v.getLocationOnScreen(pos);
  selectedIndex=host.indexOfChild(v);
  menuLeft=pos[0]+v.getWidth()*v.getScaleX()*host.getScaleX()*.5f>w*.53f;
  FrameLayout layer=new FrameLayout(c){
   android.window.OnBackInvokedDispatcher back;
   final android.window.OnBackInvokedCallback dismiss=()->{
    if(popup!=null&&popup.getContentView()==this)Actions.this.animate(0);
   };
   protected void onAttachedToWindow(){
    super.onAttachedToWindow();
    try{
     back=findOnBackInvokedDispatcher();
     if(back!=null)back.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,dismiss);
    }catch(RuntimeException ignored){back=null;}
   }
   protected void onDetachedFromWindow(){
    try{if(back!=null)back.unregisterOnBackInvokedCallback(dismiss);}catch(RuntimeException ignored){}
    back=null;
    super.onDetachedFromWindow();
   }
  };
  PopupWindow pw=new PopupWindow(layer,-1,-1,true);
  pw.setBackgroundDrawable(new ColorDrawable(0));pw.setAnimationStyle(0);
  pw.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
  pw.setClippingEnabled(false);
  popup=pw;
  // A touch-focusable backdrop can consume the first tap to take focus.
  layer.setFocusableInTouchMode(false);
  layer.setOnClickListener(b->{if(popup==pw){b.setEnabled(false);animate(0);}});
  pw.setOnDismissListener(()->{popup=null;animate(0);});
  boolean ai=state(v)==2;
  String[] names={ai?"关闭 AI 保活":"AI 保活","分屏","小窗","应用管理"};
  int size=Math.round(w*.138f);
  int[] order=Sens.actions;
  int count=Geometry.count(order);
  for(final int id:order){
   if(id<0)continue;
   float row=Geometry.row(layer.getChildCount(),count);
   Disc d=new Disc(c,id,names[id-2]);d.active=ai&&id==2;
   FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(size,size,Gravity.LEFT|Gravity.CENTER_VERTICAL);
   lp.leftMargin=Math.round(w*(.76f+.074f*(1-row*row/2.25f)));
   if(menuLeft)lp.leftMargin=w-size-lp.leftMargin;
   layer.addView(d,lp);
   d.setAlpha(0);d.setEnabled(false);
   d.setOnClickListener(btn->{
    if(selected!=v||identity==null||popup!=pw||closing)return;
    Object saved=identity;
    if(id==5){
     pw.setOnDismissListener(null);
     pw.dismiss();
     popup=null;
     if(anim!=null)anim.cancel();
     exit=ValueAnimator.ofFloat(0,1);
     exit.setDuration(145);
     exit.addUpdateListener(a->{hide=(float)a.getAnimatedValue();if(host!=null)host.invalidate();});
     exit.addListener(new android.animation.AnimatorListenerAdapter(){
      public void onAnimationEnd(android.animation.Animator a){
       v.postOnAnimation(()->{
        if(exit!=a||identity!=saved)return;
        perform(v,saved,id);
        v.postDelayed(()->{if(exit==a)finish();},750);
       });
      }
     });
     exit.start();
     return;
    }
    if(id==2||id==4){
     afterClose=()->perform(v,saved,id);
     animate(0);
     return;
    }
    finish();
    perform(v,saved,id);
   });
   d.setOnLongClickListener(btn->{Toast.makeText(c,btn.getContentDescription(),Toast.LENGTH_SHORT).show();return true;});

  }
  renderMenu();
  pw.showAtLocation(host,Gravity.NO_GRAVITY,0,0);
  Log.i(Entry.TAG,"Card menu opened "+java.util.Arrays.toString(order));
 }
 void perform(View v,Object info,int id){
  Context c=v.getContext();
  try{
   ViewGroup r=host;
   if(r==null||v.getParent()!=r||deck.getTask.invoke(v)!=info||!deck.accepts(r))return;
   if(id==5){
    Object key=deck.key.get(info);
    ComponentName component=(ComponentName)info.getClass().getMethod("getTopComponent").invoke(info);
    int user=Entry.field(key.getClass(),"userId").getInt(key);

    View root=r.getRootView();
    int rw=root.getWidth(),rh=root.getHeight();
    int size=Math.max(1,Math.min(rw,rh)/10);
    int left=(rw-size)/2,top=(rh-size)/2;
    Rect bounds=new Rect(left,top,left+size,top+size);
    android.app.ActivityOptions options;
    try{
     Object launcher=deck.task.getMethod("getContainer").invoke(v);
     ViewGroup layer=(ViewGroup)launcher.getClass().getMethod("getDragLayer").invoke(launcher);
     int lw=layer.getWidth(),lh=layer.getHeight();
     if(lw<1||lh<1){lw=rw;lh=rh;}
     int l=(lw-size)/2,t=(lh-size)/2;
     anchor=new View(c);
     anchor.setAlpha(0);anchor.setImportantForAccessibility(2);
     FrameLayout.LayoutParams alp=new FrameLayout.LayoutParams(size,size,Gravity.TOP|Gravity.LEFT);
     alp.leftMargin=l;alp.topMargin=t;
     layer.addView(anchor,alp);
     try{
      // DragLayer re-lays its children on the next frame; pin the anchor there.
      Object lp=anchor.getLayoutParams();
      Entry.field(lp.getClass(),"customPosition").setBoolean(lp,true);
      Entry.field(lp.getClass(),"x").setInt(lp,l);
      Entry.field(lp.getClass(),"y").setInt(lp,t);
     }catch(Throwable e){Log.w(Entry.TAG,"Anchor position",e);}
     anchor.measure(View.MeasureSpec.makeMeasureSpec(size,1073741824),View.MeasureSpec.makeMeasureSpec(size,1073741824));
     anchor.layout(l,t,l+size,t+size);
     int[] al=new int[2];anchor.getLocationOnScreen(al);
     Log.i(Entry.TAG,"App info anchor="+al[0]+","+al[1]+" size="+size+" layer="+lw+"x"+lh+" root="+rw+"x"+rh);
     Class<?> item=Class.forName("com.android.launcher3.model.data.ItemInfo",false,v.getClass().getClassLoader());
     Object wrapper=launcher.getClass().getMethod("getActivityLaunchOptions",View.class,item).invoke(launcher,anchor,null);
     options=(android.app.ActivityOptions)Entry.field(wrapper.getClass(),"options").get(wrapper);
    }catch(Exception ex){
     Log.w(Entry.TAG,"Fallback transition",ex);
     options=android.app.ActivityOptions.makeScaleUpAnimation(root,left,top,size,size);
    }
    c.getSystemService(LauncherApps.class).startAppDetailsActivity(component,UserHandle.getUserHandleForUid(user*100000),bounds,options.toBundle());
    return;
   }
   if(id==2){toggle(v,info,true);return;}
   if(id==3&&!Entry.field(info.getClass(),"isDockable").getBoolean(info)){
    Toast.makeText(c,"该应用不支持分屏",Toast.LENGTH_SHORT).show();return;
   }
   if(current.invoke(r)!=v){
    select.invoke(r,r.indexOfChild(v));
    if(current.invoke(r)!=v)throw new IllegalStateException("page switched");
   }
   if(id==4){
    // Use Moto's own freeform button state as the support check; the window
    // itself is created by the stock callbacks below, nothing is drawn by us.
    try{
     Object a=actions.get(r);
     View button=(View)Entry.field(a.getClass(),"mFreeform").get(a);
     if(button!=null&&(!button.isEnabled()||button.getVisibility()!=0)){
      Toast.makeText(c,"该应用不支持小窗",Toast.LENGTH_SHORT).show();return;
     }
    }catch(Throwable ignored){}
   }
   List<?> list=(List<?>)containers.invoke(v);
   if(list.size()!=1)throw new IllegalStateException("grouped task");
   Object ov=overlay.invoke(list.get(0));
   Object cb=callbacks.newInstance(ov,real.invoke(deck.image.get(v)),info);
   Entry.method(callbackType,id==3?"onSplit":"onFreeform").invoke(cb);
   Log.i(Entry.TAG,"Native action "+id);
  }catch(Throwable e){
   Log.w(Entry.TAG,"Cannot invoke action "+id,e);
   Toast.makeText(c,"当前任务暂不支持此操作",Toast.LENGTH_SHORT).show();
  }
 }
 static final class Disc extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  final int type;
  boolean active;
  Disc(Context c,int i,String name){
   super(c);type=i;setContentDescription(name);setClickable(true);setFocusable(true);
   setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
   setTooltipText(name);
   setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){o.setOval(0,0,getWidth(),getHeight());o.setAlpha(.36f);}});
   setElevation(5*c.getResources().getDisplayMetrics().density);
   p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
  }
  public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
  float depression=1;ValueAnimator tap;
  public void setPressed(boolean pressed){
   if(isPressed()!=pressed&&isAttachedToWindow()){
    if(tap!=null)tap.cancel();
    tap=ValueAnimator.ofFloat(depression,pressed?.91f:1);
    tap.setDuration(pressed?85:135);
    tap.addUpdateListener(a->{depression=(float)a.getAnimatedValue();invalidate();});tap.start();
   }
   super.setPressed(pressed);
  }
  protected void onDraw(Canvas c){
   c.save();c.scale(getWidth()/56f,getHeight()/56f);c.scale(depression,depression,28,28);
   p.setStyle(Paint.Style.FILL);p.setColor(active&&type>=3?0xff98ecd8:type==0?0xfff8f6ff:0xfffdfcfe);c.drawCircle(28,28,28,p);
   p.setColor(type==0?0xff514f59:0xff292a31);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(type==0?2.55f:2f);
   switch(type){
    case 0:c.drawLine(20,20,36,36,p);c.drawLine(20,36,36,20,p);break;
    case 2:
     if(active)p.setColor(0xffba7900);
     p.setStyle(Paint.Style.FILL);p.setTextSize(17);p.setTypeface(Typeface.DEFAULT_BOLD);
     c.drawText("AI",17,35,p);
     c.drawRoundRect(36,16,38,24,1,1,p);c.drawRoundRect(33,19,41,21,1,1,p);break;
    case 3:c.drawRoundRect(19,18,37,26,2,2,p);c.drawRoundRect(19,30,37,38,2,2,p);break;
    case 4:c.drawRoundRect(19,18,37,38,3,3,p);c.drawRoundRect(26,21.5f,33.5f,31,1.4f,1.4f,p);break;
    case 5:
     Path path=new Path();
     for(int i=0;i<6;i++){double a=i*Math.PI/3;float x=28+(float)Math.sin(a)*11,y=28-(float)Math.cos(a)*11;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
     path.close();c.drawPath(path,p);c.drawCircle(28,28,3.9f,p);break;
   }
   c.restore();
  }
 }
}


