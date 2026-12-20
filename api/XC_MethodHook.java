package de.robv.android.xposed;
public abstract class XC_MethodHook {
 public static final class MethodHookParam {public Object thisObject; public Object[] args; public native boolean hasThrowable();public native Object getResult(); public native void setResult(Object result);}
 public class Unhook {}
 protected void afterHookedMethod(MethodHookParam p)throws Throwable{} protected void beforeHookedMethod(MethodHookParam p)throws Throwable{}
}


