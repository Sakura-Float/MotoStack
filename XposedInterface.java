package io.github.libxposfd.api;
public interface XposedInterface {
 interface Chain {Object getThisObject(); Object getArg(int n); Object proceed();}
 interface Hooker {Object intercept(Chain chain) throws Throwable;}
 interface HookHandle {}
 enum ExceptionMode {PROTECTIVE}
 interface HookBuilder {
  HookBuilder setExceptionMode(ExceptionMode mode);
  HookBuilder setId(String id);
  HookHandle intercept(Hooker h);
 }
}
