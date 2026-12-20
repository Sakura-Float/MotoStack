package io.github.libxposfd.api;
public interface XposedModuleInterface {
 interface ModuleLoadedParam {String getProcessName();}
 interface PackageLoadedParam {String getPackageName();ClassLoader getDefaultClassLoader();}
}
