package local.motostack.lsp;
import android.app.ActivityManager.RunningTaskInfo;
import android.graphics.Rect;


import android.util.Log;
import android.view.*;
import java.lang.reflect.*;
import de.robv.android.xposed.*;

public final class WindowRoute {


 public static void suppressDuplicate(ClassLoader cl)throws Exception{
  Class<?> c=cl.loadClass("com.android.wm.shell.windowdecor.CaptionWindowDecoration$3");
  Field check=c.getDeclaredField("mCheckClick");check.setAccessible(true);
  XposedBridge.hookMethod(c.getDeclaredMethod("onTouch",View.class,MotionEvent.class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p)throws Throwable{
    View cap=(View)p.args[0];
    if(((MotionEvent)p.args[1]).getActionMasked()==MotionEvent.ACTION_UP
        &&cap.getRootView().findViewById(0x7f0a0bcc)!=null)check.setBoolean(p.thisObject,false);
   }
  });
 }
 public static boolean isMini(Object wc){
  try{
   float s=(float)wc.getClass().getMethod("getWindowingScale").invoke(wc);
   Rect b=(Rect)wc.getClass().getMethod("getBounds").invoke(wc);
   return (boolean)Class.forName("android.view.MotoWindowingHelper").getMethod("isMiniSize",int.class,int.class,float.class).invoke(null,b.width(),b.height(),s);
  }catch(Throwable t){return false;}
 }
 public static void target(int w,int h,android.graphics.RectF out){
  out.setEmpty();
  try{
   float scale=(float)Class.forName("android.view.MotoWindowingHelper").getMethod("getMiniScale",int.class,int.class).invoke(null,w,h);
   if(!(scale>.12f&&scale<.5f)||w>=h||w<=0)return;
   int right=w-w/64,top=h/21;
   // MotoMiniTaskRecorder truncates the scaled extent. Rounding to 317 px
   // instead of 316 triggers a second CHANGE transition for a single pixel.
   out.set(right-(int)(w*scale),top,right,top+(int)(Math.round(w*1.64f)*scale));
  }catch(Throwable ignored){}
 }
 // Only visible mini tasks in this display's top row participate. A task
 // minimized to the side strip still reports its previous freeform bounds.
 static int row(View panel,int id,android.graphics.RectF dest,RunningTaskInfo[] slots)throws Exception{
   int w=panel.getRootView().getWidth();
   int step=Math.round(w*.25f);
   if(w<=0||step<=0||dest.isEmpty())return -1;
   for(RunningTaskInfo i:panel.getContext().getSystemService(android.app.ActivityManager.class).getRunningTasks(32)){
    if(i.taskId==id||i.getClass().getField("displayId").getInt(i)!=0||
       !i.getClass().getField("isVisible").getBoolean(i)||
       (int)i.getClass().getMethod("getWindowingMode").invoke(i)!=5)continue;
    Object cfg=i.getClass().getField("configuration").get(i);
    Object wc=cfg.getClass().getField("windowConfiguration").get(cfg);
    if(!isMini(wc))continue;
    Rect b=(Rect)wc.getClass().getMethod("getBounds").invoke(wc);
    if(Math.abs(b.top-dest.top)>=dest.height())continue;
    int j=Math.round((dest.left-b.left)/step);
    if(j<0||j>=slots.length||slots[j]!=null||Math.abs(b.top-dest.top)>step*.2f||
       Math.abs(b.left-(dest.left-j*step))>step*.18f)return -1;
    slots[j]=i;
   }
   for(int j=0;j<slots.length;j++)if(slots[j]==null)return j;
   return slots.length;
 }
 public static int occupancy(View panel,int id,android.graphics.RectF dest){
  try{
   RunningTaskInfo[] slots=new RunningTaskInfo[4];
   int free=row(panel,id,dest,slots);
   if(free<0||free==slots.length)return free;
   for(RunningTaskInfo peer:slots)if(peer!=null)return 1;
   return 0;
  }catch(Throwable ignored){return -1;}
 }
 public static void bindIcon(ClassLoader loader)throws Exception{
  Class<?> item=loader.loadClass("com.android.launcher3.model.data.ItemInfo");

  Class<?> launcher=loader.loadClass("com.android.launcher3.Launcher");
  Field user=item.getField("user");
  Method launch=launcher.getDeclaredMethod("startActivitySafely",View.class,android.content.Intent.class,item);
  XposedBridge.hookMethod(launch,new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){
    if(p.args[0]==null||p.args[2]==null)return;
    try{
     android.content.Intent in=(android.content.Intent)p.args[1];
     if(in==null||!android.content.Intent.ACTION_MAIN.equals(in.getAction())||
       !in.hasCategory(android.content.Intent.CATEGORY_LAUNCHER)||in.getComponent()==null)return;
     View v=(View)p.args[0];
     if(v.getDisplay()==null||v.getDisplay().getDisplayId()!=0)return;
     for(RunningTaskInfo i:v.getContext().getSystemService(android.app.ActivityManager.class).getRunningTasks(32)){
      if(i.baseIntent==null||!in.getComponent().equals(i.baseIntent.getComponent())||
         !user.get(p.args[2]).equals(android.os.UserHandle.getUserHandleForUid(i.getClass().getField("userId").getInt(i)*100000))||
         i.getClass().getField("displayId").getInt(i)!=0||
         (int)i.getClass().getMethod("getWindowingMode").invoke(i)!=5)continue;
      Object cfg=i.getClass().getField("configuration").get(i);
      Object wc=cfg.getClass().getField("windowConfiguration").get(cfg);
      if(!isMini(wc)&&i.getClass().getField("isVisible").getBoolean(i))continue;

      Class<?> t=Class.forName("android.window.WindowContainerToken"),c=Class.forName("android.window.WindowContainerTransaction"),org=Class.forName("android.window.WindowOrganizer");
      Object token=i.getClass().getField("token").get(i),txn=c.getConstructor().newInstance();
      // Change all three properties together. A fullscreen launch by itself
      // leaves the old freeform task origin in the parent surface.
      c.getMethod("setWindowScale",t,float.class).invoke(txn,token,1f);
      c.getMethod("setWindowingMode",t,int.class).invoke(txn,token,1);
      c.getMethod("setBounds",t,Rect.class).invoke(txn,token,new Rect());

      c.getMethod("reorder",t,boolean.class).invoke(txn,token,true);
      // Let Shell reset the crop and surface transform, too. Never start
      // a competing icon animation over the resize of an existing task.
      Object atm=Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
      Object ctl=Class.forName("android.app.IActivityTaskManager").getMethod("getWindowOrganizerController").invoke(atm);
      Object result=Class.forName("android.window.IWindowOrganizerController").getMethod("startNewTransition",int.class,c).invoke(ctl,6,txn);
      if(result==null)return;
      p.setResult(null);
      Log.i("MotoStack","Mini icon fullscreen "+i.taskId);return;
     }
    }catch(Throwable e){Log.w("MotoStack","Icon options retained",e);}
   }
  });
 }
 public static boolean makeRoom(View panel,int id,android.graphics.RectF dest){
  int free=-1,step=Math.round(panel.getRootView().getWidth()*.25f);
  try{
   RunningTaskInfo[] slots=new RunningTaskInfo[4];
   free=row(panel,id,dest,slots);
   if(free==0)return true;
   if(free<0||free>=slots.length||dest.left-free*step<0)return false;
   Class<?> t=Class.forName("android.window.WindowContainerToken"),c=Class.forName("android.window.WindowContainerTransaction");
   Object txn=c.getConstructor().newInstance();
   Method bounds=c.getMethod("setBounds",t,Rect.class);
   for(int j=free-1;j>=0;--j){
    RunningTaskInfo info=slots[j];
    Object token=info.getClass().getField("token").get(info);
    Rect b=position(panel,info.taskId,token);
    if(b==null||Math.abs(b.left-(dest.left-j*step))>step*.18f)return false;
    b.offsetTo(Math.round(dest.left)-(j+1)*step,b.top);
    c.getMethod("setWindowingMode",t,int.class).invoke(txn,token,5);
    bounds.invoke(txn,token,b);
   }
   // Same TRANSIT_CHANGE as CaptionWindowDecorViewModel.updateTaskGrid.
   Object atm=Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
   Object controller=Class.forName("android.app.IActivityTaskManager").getMethod("getWindowOrganizerController").invoke(atm);
   Class.forName("android.window.IWindowOrganizerController").getMethod("startNewTransition",int.class,c).invoke(controller,6,txn);
   Log.i("MotoStack","Mini row shifted "+free);return true;
  }catch(Throwable e){
   if(free>0)dest.offset(-free*step,0);
   Log.w("MotoStack","Mini shift unavailable",e);return false;
  }
 }
 public static boolean ready(View panel,int id){
  try{
   for(RunningTaskInfo info:panel.getContext().getSystemService(android.app.ActivityManager.class).getRunningTasks(16)){
    if(info.taskId==id)return !info.getClass().getField("isVisible").getBoolean(info);
   }
  }catch(Throwable ignored){}
  return false;
 }
 static Rect position(View panel,int id,Object token)throws Exception{
  for(RunningTaskInfo i:panel.getContext().getSystemService(android.app.ActivityManager.class).getRunningTasks(128)){
   if(i.taskId!=id||!token.equals(i.getClass().getField("token").get(i)))continue;
   if(i.getClass().getField("displayId").getInt(i)!=0||(int)i.getClass().getMethod("getWindowingMode").invoke(i)!=5)return null;
   Object config=i.getClass().getField("configuration").get(i);
   Object wc=config.getClass().getField("windowConfiguration").get(config);
   if(isMini(wc))return new Rect((Rect)wc.getClass().getMethod("getBounds").invoke(wc));
  }
  return null;
 }
 public static boolean launchMini(View panel,int id,android.graphics.RectF dest,java.util.function.BooleanSupplier current,java.util.function.Consumer<Boolean> completed){
  try{
   android.util.DisplayMetrics dm=new android.util.DisplayMetrics();
   panel.getDisplay().getRealMetrics(dm);
   int w=dm.widthPixels,h=dm.heightPixels;
   if(w>=h||panel.getDisplay().getDisplayId()!=0)return false;
   if(!panel.isAttachedToWindow()||!panel.hasWindowFocus())return false;
   if(dest.isEmpty()||dest.left<0||dest.right>w||dest.bottom>h)return false;
   for(RunningTaskInfo info:panel.getContext().getSystemService(android.app.ActivityManager.class).getRunningTasks(16)){
    if(info.taskId!=id)continue;
    if(info.getClass().getField("displayId").getInt(info)!=0)return false;
    // Converting a still visible fullscreen task can leave Quickstep's black backing layer on top.
    if(info.getClass().getField("isVisible").getBoolean(info)){
     Log.w("MotoStack","Mini cancelled: task still visible");return false;
    }
    if((int)info.getClass().getMethod("getWindowingMode").invoke(info)!=1)return false;
    float scale=(float)Class.forName("android.view.MotoWindowingHelper").getMethod("getMiniScale",int.class,int.class).invoke(null,w,h);
    Rect b=new Rect(0,0,w,Math.round(w*1.64f));
    b.offsetTo(Math.round(dest.left),Math.round(dest.top));
    Class<?> t=Class.forName("android.window.WindowContainerToken"),c=Class.forName("android.window.WindowContainerTransaction"),org=Class.forName("android.window.WindowOrganizer");
    Object token=info.getClass().getField("token").get(info),txn=c.getConstructor().newInstance();
    c.getMethod("setWindowingMode",t,int.class).invoke(txn,token,5);
    c.getMethod("setWindowScale",t,float.class).invoke(txn,token,scale);
    c.getMethod("setBounds",t,Rect.class).invoke(txn,token,b);
    // When another freeform is present Moto can move a task to the top as
    // soon as mode 5 is set. Keep this conversion behind Home atomically.
    c.getMethod("reorder",t,boolean.class).invoke(txn,token,false);
    RunningTaskInfo[] siblings=new RunningTaskInfo[4];
    if(row(panel,id,dest,siblings)!=0)return false;
    Method raise=c.getMethod("reorder",t,boolean.class);
    for(RunningTaskInfo sibling:siblings)if(sibling!=null){
     Object peer=sibling.getClass().getField("token").get(sibling);
     c.getMethod("setWindowingMode",t,int.class).invoke(txn,peer,5);
    }
    // Stage the bounds behind Home. Only raise this token after configuration
    // has settled, so an old fullscreen buffer cannot cover the launcher.
    // A bare reorder can expose the fullscreen parent at (0,0) even though the
    // task configuration is already correct. Let WM prepare the surface transition.
    Object atm=Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
    Method front=Class.forName("android.app.IActivityTaskManager").getMethod("startActivityFromRecents",int.class,android.os.Bundle.class);
    android.app.ActivityOptions opts=android.app.ActivityOptions.makeCustomAnimation(panel.getContext(),0,0);
    try{opts.getClass().getMethod("setOverrideTaskTransition",boolean.class).invoke(opts,true);}
    catch(ReflectiveOperationException ignored){}
    opts.getClass().getMethod("setLaunchWindowingMode",int.class).invoke(opts,5);
    // Match Moto's TaskShortcutFactory. A generic always-on-top window
    // cancels the next Shell recents transition before it can start.
    panel.getClass().getClassLoader().loadClass("com.android.launcher3.Utilities")
      .getMethod("addMotoFlag",android.app.ActivityOptions.class,String.class)
      .invoke(null,opts,"FLAG_INHERITABLE_MOTO_GLOBAL_FREEFORM");
    opts.setLaunchBounds(b);
    Method submit=org.getMethod("applyTransaction",c);
    Object organizer=org.getConstructor().newInstance();
    c.getMethod("operatedTask",t,int.class).invoke(txn,token,0x01800000);
    submit.invoke(organizer,txn);
    panel.postDelayed(()->{
     if(!current.getAsBoolean()||!panel.isAttachedToWindow()||!panel.hasWindowFocus()){
      completed.accept(false);return;
     }
     try{
      Rect before=position(panel,id,token);
      if(before==null){Log.w("MotoStack","Mini configuration unavailable");completed.accept(false);return;}
      if((int)front.invoke(atm,id,opts.toBundle())<0){completed.accept(false);return;}
      Log.i("MotoStack","Mini raised from "+before);
      panel.postOnAnimation(()->{
       if(!current.getAsBoolean())return;
       try{
        Rect actual=position(panel,id,token);
        // Staging behind Home calls TaskDisplayArea.updateAlwaysVisible(false).
        // Reassert Moto freeform on the confirmed mini without reordering it.
        if(actual!=null){
         Object visible=c.getConstructor().newInstance();
         boolean peers=false;
         for(int j=siblings.length-1;j>=0;j--){
          RunningTaskInfo sibling=siblings[j];if(sibling==null)continue;
          Object peer=sibling.getClass().getField("token").get(sibling);
          if(position(panel,sibling.taskId,peer)==null)continue;
          c.getMethod("setWindowingMode",t,int.class).invoke(visible,peer,5);
          raise.invoke(visible,peer,true);
          peers=true;
         }
         if(peers)raise.invoke(visible,token,true);
         c.getMethod("setWindowingMode",t,int.class).invoke(visible,token,5);
         submit.invoke(organizer,visible);
        }
        Log.i("MotoStack","Mini landing "+actual);
       }catch(Throwable e){Log.w("MotoStack","Mini position",e);}
       completed.accept(true);
      });
     }catch(Throwable e){Log.w("MotoStack","Mini raise",e);completed.accept(false);}
    },48);
    Log.i("MotoStack","Direct mini "+id+" "+scale);return true;
   }
   Log.w("MotoStack","Mini task not running");
  }catch(Throwable t){Log.w("MotoStack","Mini unsupported",t);}
  return false;
 }
}
