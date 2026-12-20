package io.github.libxposfd.api;
import android.util.Log;
import local.motostack.lsp.WindowRoute;
import android.view.*;
import android.app.ActivityManager.RunningTaskInfo;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
public abstract class XposedModule implements XposedInterface,XposedModuleInterface {
 public void log(int level,String tag,String msg){Log.println(level,tag,msg);}
 public HookBuilder hook(Executable m){
  if(!m.getDeclaringClass().getName().startsWith("com.android.wm.shell.windowdecor."))throw new IllegalArgumentException();
  return new HookBuilder(){
   public HookBuilder setExceptionMode(ExceptionMode mode){return this;}
   public HookBuilder setId(String id){return this;}
   public HookHandle intercept(Hooker h){
    // The six caption/geometry interceptors either process proceed()'s result or return zero.
    XposedBridge.hookMethod(m,new XC_MethodHook(){
     protected void afterHookedMethod(MethodHookParam p){
      if(p.hasThrowable())return;
      try{
       Object result=h.intercept(new Chain(){
        public Object getThisObject(){return p.thisObject;}
        public Object getArg(int n){return p.args[n];}
        public Object proceed(){return p.getResult();}
       });
       if(result instanceof Integer&&p.getResult() instanceof Integer)p.setResult(result);
      }catch(Throwable t){Log.w("MotoStack","Caption fallback "+m.getName(),t);}
     }
    });
    Log.i("MotoStack","Caption hook "+m.getName());
    return new HookHandle(){};
   }
  };
 }
 public static void bind(ClassLoader cl){
  try{
   String pkg="io.github.motofreeformenhance.";
   Class<?> main=Class.forName(pkg+"Main");
   try{WindowRoute.suppressDuplicate(cl);}catch(Throwable t){Log.w("MotoStack","Caption guard",t);}
   Method install=Class.forName(pkg+"CaptionHooks").getDeclaredMethod("install",main,ClassLoader.class);
   install.setAccessible(true);
   Object module=main.getConstructor().newInstance();
   Class<?> decor=cl.loadClass("com.android.wm.shell.windowdecor.CaptionWindowDecoration");
   Field result=decor.getDeclaredField("mResult"),listener=decor.getDeclaredField("mOnCaptionButtonClickListener");
   result.setAccessible(true);listener.setAccessible(true);
   Field root=result.getType().getDeclaredField("mRootView");root.setAccessible(true);
   Method action=Class.forName(pkg+"CaptionActions").getDeclaredMethod("taskOperation",Object.class,int.class);
   XposedBridge.hookMethod(action,new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p)throws Throwable{
     Object d=p.args[0];int op=(Integer)p.args[1];
     if(!decor.isInstance(d))return;
     android.view.View v=(android.view.View)root.get(result.get(d));
     String name=op==524288?"minimize_window":op==1048576?"maximize_window":op==2097152?"close_window":null;
     if(v==null||name==null)return;
     android.view.View b=v.findViewById(v.getResources().getIdentifier(name,"id","com.android.systemui"));
     if(b!=null&&listener.get(d)!=null){
      p.setResult(null);
      ((android.view.View.OnClickListener)listener.get(d)).onClick(b);
      Log.i("MotoStack","Window action "+name);
     }
    }
   });
   Method style=Class.forName(pkg+"CaptionStyle").getDeclaredMethod("restyle",main,Object.class,android.app.ActivityManager.RunningTaskInfo.class);
   style.setAccessible(true);
   Method overflow=Class.forName(pkg+"OverflowButton").getDeclaredMethod("installOverflow",main,Object.class,ViewGroup.class,RunningTaskInfo.class);
   overflow.setAccessible(true);
   for(Method m:decor.getDeclaredMethods()){
    if((m.getName().equals("relayout")&&m.getParameterCount()==8)||m.getName().equals("setupGlobalFreeformClickable")){
     XposedBridge.hookMethod(m,new XC_MethodHook(){
      protected void afterHookedMethod(MethodHookParam p){
       try{
        Object d=p.thisObject,info=p.args[0];
        View v=(View)root.get(result.get(d));
        if(v==null||info==null)return;
        Object cfg=info.getClass().getField("configuration").get(info);
        Object wc=cfg.getClass().getField("windowConfiguration").get(cfg);
        if((int)wc.getClass().getMethod("getWindowingMode").invoke(wc)!=5||WindowRoute.isMini(wc))return;
        ViewGroup cap=(ViewGroup)v.findViewById(0x7f0b020f);
        if(cap==null||cap.findViewById(0x7f0b02d3)==null)return;
        style.invoke(null,module,d,info);
        if(cap.findViewById(0x7f0a0bcc)==null){
         Log.i("MotoStack","Unscaled caption "+cap.getClass().getSimpleName());
         if(cap.findViewById(0x7f0b0c7d)==null){
          View spacer=new View(cap.getContext());spacer.setId(0x7f0b0c7d);
          cap.addView(spacer,0,0);
         }
         overflow.invoke(null,module,d,cap,info);
        }
        View dots=cap.findViewById(0x7f0a0bcc);
        if(dots!=null){
         Method color=dots.getClass().getDeclaredMethod("setColor",int.class);color.setAccessible(true);
         int bg=((RunningTaskInfo)info).taskDescription==null?0:((RunningTaskInfo)info).taskDescription.getBackgroundColor();
         color.invoke(dots,bg!=0&&android.graphics.Color.luminance(bg)<.4f?0xffeeeeee:0xff535353);
         dots.post(()->Log.i("MotoStack","Dots size "+dots.getWidth()+"x"+dots.getHeight()));
        }
       }
       catch(Throwable t){Log.w("MotoStack","Caption style",t);}
      }
     });
    }
   }
   install.invoke(null,module,cl);
  }catch(Throwable t){Log.w("MotoStack","Native caption retained",t);}
 }
}
