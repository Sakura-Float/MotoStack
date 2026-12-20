package de.robv.android.xposed;
public final class XposedBridge {
 public static native XC_MethodHook.Unhook hookMethod(java.lang.reflect.Member m,XC_MethodHook hook);
 public static java.util.Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass,String methodName,XC_MethodHook callback){return null;}
}
