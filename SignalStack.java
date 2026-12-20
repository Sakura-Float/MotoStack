package local.motostack.lsp;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.provider.Settings;
import android.telephony.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import de.robv.android.xposed.*;
import java.lang.reflect.Method;
import java.util.*;

final class SignalStack extends XC_MethodHook {
 static final String KEY="motostack_signal_stack";
 static final Map<View,java.lang.ref.WeakReference<SignalStack>> bindings=new WeakHashMap<>();
 static void install(ClassLoader l){
  try{
   Class<?> c=l.loadClass("com.android.systemui.statusbar.pipeline.mobile.ui.binder.MotoDualMobileIconBinder");
   boolean bound=false;
   for(Method m:c.getDeclaredMethods())if(m.getName().equals("bind")&&m.getParameterCount()>=3&&ViewGroup.class.isAssignableFrom(m.getParameterTypes()[0])){
    XposedBridge.hookMethod(m,new XC_MethodHook(){
     protected void afterHookedMethod(MethodHookParam p){
      try{
       View v=(View)p.args[0];
       java.lang.ref.WeakReference<SignalStack> ref=bindings.remove(v);SignalStack old=ref==null?null:ref.get();if(old!=null)old.dispose();
       int a=sub(p.args[1]),b=sub(p.args[2]);
       if(a>=0&&b>=0&&a!=b)new SignalStack(v,a,b);
      }catch(Throwable t){Log.w(Entry.TAG,"Dual binding skipped",t);}
     }
    });
    bound=true;
   }
   if(bound)installLayout(l);
  }catch(Throwable t){Log.w(Entry.TAG,"Keeping Moto signal layout",t);}
 }
 // Moto normally only creates the dual binder under status bar space pressure.
 // Request its stock layout upstream. Never mutate individual icon slots here.
 static void installLayout(ClassLoader loader)throws Exception{
  Class<?> type=loader.loadClass("com.android.systemui.moto.DualSimIconController");
  java.lang.reflect.Field ctx=Entry.field(type,"context"),count=Entry.field(type,"activitySubsCount");
  Method check=type.getDeclaredMethod("isShowDualSimIcon"),refresh=type.getDeclaredMethod("updateDualSimState");
  if(check.getReturnType()!=boolean.class||count.getType()!=int.class)return;
  refresh.setAccessible(true);
  XposedBridge.hookMethod(check,new XC_MethodHook(){
   final Handler handler=new Handler(Looper.getMainLooper());
   volatile Object controller;
   final ContentObserver changes=new ContentObserver(handler){
    public void onChange(boolean self){
     Object current=controller;
     if(current!=null)try{refresh.invoke(current);}
     catch(Throwable t){Log.w(Entry.TAG,"Signal layout refresh skipped",t);}
    }
   };
   synchronized void observe(Object current,ContentResolver cr){
    if(controller==current)return;
    if(controller==null){
     cr.registerContentObserver(Settings.Secure.getUriFor(KEY),false,changes);
     cr.registerContentObserver(Settings.Global.getUriFor("airplane_mode_on"),false,changes);
    }
    controller=current;
   }
   protected void afterHookedMethod(MethodHookParam p){
    if(p.hasThrowable())return;
    try{
     Context context=(Context)ctx.get(p.thisObject);
     ContentResolver cr=context.getContentResolver();
     observe(p.thisObject,cr);
     int slots=count.getInt(p.thisObject);if(slots!=2||Boolean.TRUE.equals(p.getResult()))return;
     int mode=Settings.Secure.getInt(cr,KEY,0);
     if(SignalPolicy.compact(slots,mode,Settings.Global.getInt(cr,"airplane_mode_on",0)!=0)){
      p.setResult(true);
      Log.i(Entry.TAG,"Dual layout requested mode="+mode);
     }
    }catch(Throwable t){Log.w(Entry.TAG,"Native dual layout retained",t);}
   }
  });
 }
 static int sub(Object o)throws Exception{return (Integer)o.getClass().getMethod("getSubscriptionId").invoke(o);}
 final View root,first,second,group;
 final int[] ids;
 final Handler ui=new Handler(Looper.getMainLooper());
 final Bars bars=new Bars();
 final Context context;
 int mode,main=-1,top,bottom;
 boolean watching,drawn,valid;
 float alpha1,alpha2;
 View find(String id){return root.findViewById(root.getResources().getIdentifier(id,"id","com.android.systemui"));}
 final ContentObserver observer=new ContentObserver(ui){public void onChange(boolean self){change();}};
 final BroadcastReceiver switches=new BroadcastReceiver(){public void onReceive(Context c,Intent i){change();}};
 final ViewTreeObserver.OnPreDrawListener frame=()->{try{render();}catch(Throwable t){restore();}return true;};
 final View.OnAttachStateChangeListener life=new View.OnAttachStateChangeListener(){
  public void onViewAttachedToWindow(View v){start();}
  public void onViewDetachedFromWindow(View v){stop();}
 };
 SignalStack(View v,int a,int b){
  root=v;context=v.getContext();ids=new int[]{a,b};
  group=find("mobile_group");first=find("mobile_group_slot1");second=find("mobile_group_slot2");
  if(group==null||first==null||second==null)return;
  bindings.put(v,new java.lang.ref.WeakReference<>(this));v.addOnAttachStateChangeListener(life);if(v.isAttachedToWindow())start();
 }
 void start(){
  if(watching)return;
  try{
   watching=true;
   context.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(KEY),false,observer);
   IntentFilter f=new IntentFilter("android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED");
   f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);f.addAction("android.intent.action.SIM_STATE_CHANGED");f.addAction("android.intent.action.USER_SWITCHED");
   context.registerReceiver(switches,f,null,ui,Context.RECEIVER_NOT_EXPORTED);
   root.getViewTreeObserver().addOnPreDrawListener(frame);change();
  }catch(Throwable t){stop();Log.w(Entry.TAG,"Signal observer unavailable",t);}
 }
 void dispose(){stop();root.removeOnAttachStateChangeListener(life);}
 void stop(){
  watching=false;clear();restore();
  try{context.unregisterReceiver(switches);}catch(Throwable ignored){}
  try{context.getContentResolver().unregisterContentObserver(observer);}catch(Throwable ignored){}
  if(root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnPreDrawListener(frame);
 }
 final ArrayList<Watch> listeners=new ArrayList<>();
 int generation;
 void clear(){
  generation++;valid=false;
  for(Watch w:listeners)try{w.tel.unregisterTelephonyCallback(w);}catch(Throwable ignored){}
  listeners.clear();
 }
 final class Watch extends TelephonyCallback implements TelephonyCallback.SignalStrengthsListener,TelephonyCallback.ServiceStateListener{
  final TelephonyManager tel;final int token=generation;
  int level=-1;boolean service;
  Watch(int id){tel=context.getSystemService(TelephonyManager.class).createForSubscriptionId(id);}
  public void onSignalStrengthsChanged(SignalStrength s){if(token==generation){level=s==null?-1:s.getLevel();update();}}
  public void onServiceStateChanged(ServiceState s){if(token==generation){service=s!=null&&s.getState()==ServiceState.STATE_IN_SERVICE;update();}}
 }
 void change(){
  clear();restore();if(!watching)return;
  try{
   mode=Settings.Secure.getInt(context.getContentResolver(),KEY,0);
   if(mode<1||mode>2||Settings.Global.getInt(context.getContentResolver(),"airplane_mode_on",0)!=0)return;
   int data=SubscriptionManager.getDefaultDataSubscriptionId();
   main=data==ids[0]?0:data==ids[1]?1:-1;
   if(main<0||context.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoCount()!=2)return;
   for(int id:ids){
    Watch w=new Watch(id);listeners.add(w);
    w.tel.registerTelephonyCallback(context.getMainExecutor(),w);
   }
  }catch(Throwable t){clear();Log.w(Entry.TAG,"Native signal retained",t);}
 }
 void update(){
  if(listeners.size()!=2)return;
  Watch a=listeners.get(main),b=listeners.get(1-main);
  valid=a.service&&a.level>=0&&(mode==2||b.service&&b.level>=0);
  top=a.level;bottom=b.service?b.level:-1;group.invalidate();bars.invalidateSelf();
 }
 void restore(){
  if(!drawn)return;
  drawn=false;group.getOverlay().remove(bars);
  first.setTransitionAlpha(alpha1);second.setTransitionAlpha(alpha2);
 }

 void render(){
  if(!valid||!root.isShown()||!first.isShown()||!second.isShown()||group.getWidth()<8||group.getHeight()<8){restore();return;}
  int color=tint(first);
  if(color==0)color=tint(second);
  if(color==0){restore();return;}
  if(!drawn){
   alpha1=first.getTransitionAlpha();alpha2=second.getTransitionAlpha();
   group.getOverlay().add(bars);drawn=true;
   Log.i(Entry.TAG,"Stack active slot="+main+" mode="+mode);
  }
  if(first.getTransitionAlpha()!=0)first.setTransitionAlpha(0);if(second.getTransitionAlpha()!=0)second.setTransitionAlpha(0);
  if(bars.color!=color){bars.color=color;bars.invalidateSelf();}
  bars.setBounds(0,0,group.getWidth(),group.getHeight());
 }
 int tint(View v){
  if(v instanceof TextView)return ((TextView)v).getCurrentTextColor();
  if(v instanceof ImageView){
   ImageView im=(ImageView)v;
   if(im.getImageTintList()!=null)return im.getImageTintList().getColorForState(im.getDrawableState(),Color.WHITE);
   ColorFilter filter=im.getColorFilter();if(filter!=null)try{return (Integer)filter.getClass().getMethod("getColor").invoke(filter);}catch(Exception ignored){}
  }
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){int c=tint(g.getChildAt(i));if(c!=0)return c;}}
  return 0;
 }
 final class Bars extends Drawable{
  final Paint ink=new Paint(3);int color;
  public void draw(Canvas c){
   float w=getBounds().width(),h=getBounds().height(),s=Math.min(w/23f,h/23f);
   c.save();c.translate((w-18*s)/2,(h-15.5f*s)/2);c.scale(s,s);
   ink.setColor(color);
   for(int i=0;i<4;i++){
    float x=i*4.9f;
    ink.setAlpha(i<top?255:72);c.drawRoundRect(x,7.2f-2.4f*i,x+3.3f,10.6f,.86f,.86f,ink);
    ink.setAlpha(i<bottom?255:bottom<0?36:72);c.drawCircle(x+1.65f,13.9f,1.59f,ink);
   }
   c.restore();
  }
  public int getOpacity(){return PixelFormat.TRANSLUCENT;}
  public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}
 }
}

