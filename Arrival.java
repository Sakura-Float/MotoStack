package local.motostack.lsp;
import android.view.*;
import android.util.Log;
import java.lang.reflect.*;
import de.robv.android.xposed.*;

final class Arrival {
 long entered,released,settle;
 int destination,children;
 boolean chain;
 int press(ViewGroup r,long time){
  chain=settle>0&&time>=settle&&time-settle<455&&children==r.getChildCount()
       &&Math.abs(destination-r.getScrollX())<r.getWidth()*.88f;
  settle=0;
  return chain?destination:r.getScrollX();
 }
 float amount,horizontal,vertical;
 boolean tracking,visible;
 void state(boolean on){
  if(on&&!visible)entered=android.os.SystemClock.uptimeMillis();
  visible=on;
  if(!on){tracking=false;amount=0;settle=0;}
 }
 void release(ViewGroup r){
  if(tracking){tracking=false;released=android.os.SystemClock.uptimeMillis();r.invalidate();}
 }
 float weight(long now){
  if(tracking)return amount;
  return amount*(1-Geometry.smooth((now-released)/310f));
 }

 void install(ClassLoader loader){
  try{
   Class<?> c=loader.loadClass("com.android.launcher3.uioverrides.touchcontrollers.NoButtonNavbarToOverviewTouchController");
   Field view=Entry.field(c,"mRecentsView"),started=Entry.field(c,"mStartedOverview"),detector=Entry.field(c,"mMotionPauseDetector");
   Class<?> reason=loader.loadClass("com.android.quickstep.util.ActiveGestureLog$CompoundString");
   Constructor<?> note=reason.getDeclaredConstructor(String.class);note.setAccessible(true);
   Method allowed=Entry.method(c,"handlingOverviewAnim");
   Method pause=detector.getType().getDeclaredMethod("updatePaused",boolean.class,reason);pause.setAccessible(true);
   XposedBridge.hookMethod(c.getDeclaredMethod("onDragEnd",float.class),new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p)throws Exception{if(tracking)release((ViewGroup)view.get(p.thisObject));}
   });
   XposedBridge.hookMethod(c.getDeclaredMethod("onDrag",float.class,float.class,MotionEvent.class),new XC_MethodHook(){
    protected void afterHookedMethod(MethodHookParam p){
     try{
      Object o=p.thisObject;ViewGroup r=(ViewGroup)view.get(o);
      MotionEvent e=(MotionEvent)p.args[2];
      if(r==null||r.getWidth()<=0||r.getHeight()<=r.getWidth()||e.getPointerCount()!=1||e.getActionMasked()!=2)return;
      float up=-(float)p.args[0],dx=(float)p.args[1],h=r.getHeight(),w=r.getWidth();
      if(!started.getBoolean(o)&&up>h*.113f&&up>Math.abs(dx)*1.3f&&(boolean)allowed.invoke(o)){
       pause.invoke(detector.get(o),true,note.newInstance("Stack gesture threshold"));
      }
      if(!started.getBoolean(o))return;
      if(!tracking){tracking=true;entered=e.getEventTime();Log.i(Entry.TAG,"Overview follow");}
      amount=Geometry.smooth((up/h-.04f)/.19f);
      horizontal=Math.max(-w*.45f,Math.min(w*.45f,dx*.64f));
      vertical=Math.max(-h*.35f,Math.min(h*.19f,h*.34f-up*.88f));
      r.invalidate();
     }catch(Exception ex){Log.w(Entry.TAG,"Overview drag",ex);}
    }
   });
   Log.i(Entry.TAG,"Overview drag ready");
  }catch(Throwable t){Log.w(Entry.TAG,"Native overview gesture retained",t);}
 }
}
