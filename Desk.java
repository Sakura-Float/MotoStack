package local.motostack.lsp;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.*;
import java.util.*;
import java.lang.reflect.Method;
import de.robv.android.xposed.*;

final class Desk extends XC_MethodHook {
 static void install(ClassLoader loader){
  try{new Desk(loader);}catch(Throwable t){Log.w(Entry.TAG,"Workspace gestures unavailable",t);}
 }
 Class<?> launcher,cell,shortcut;
 Method enter,exit,normal,editing,top,launch,begin,shrink,grow;
 final ArrayList<Tile> tiles=new ArrayList<>();
 Class<?> cls(String name)throws Exception{return launcher.getClassLoader().loadClass("com.android.launcher3."+name);}
 Desk(ClassLoader loader)throws Exception{
  launcher=loader.loadClass("com.android.launcher3.Launcher");
  enter=Entry.method(launcher,"enterEditMode");exit=Entry.method(launcher,"exitEditMode");
  normal=Entry.method(launcher,"isInNormalState");editing=Entry.method(launcher,"isInEditMode");
  top=cls("AbstractFloatingView").getDeclaredMethod("getTopOpenView",cls("views.ActivityContext"));top.setAccessible(true);
  XposedBridge.hookMethod(launcher.getDeclaredMethod("dispatchTouchEvent",MotionEvent.class),this);
  cell=cls("CellLayout");shortcut=cls("model.data.WorkspaceItemInfo");
  launch=cls("touch.ItemClickHandler").getDeclaredMethod("onClickAppShortcut",View.class,shortcut,launcher);launch.setAccessible(true);
  begin=cls("touch.ItemLongClickListener").getDeclaredMethod("onWorkspaceItemLongClick",View.class);begin.setAccessible(true);
  shrink=launcher.getDeclaredMethod("disableBigFolder",cls("model.data.ItemInfo"),View.class);shrink.setAccessible(true);
  grow=launcher.getDeclaredMethod("enableBigFolder",cls("model.data.ItemInfo"),View.class);grow.setAccessible(true);
  Class<?> folder=cls("folder.FolderIcon");
  XposedBridge.hookMethod(Entry.method(folder,"onDetachedFromWindow"),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){for(int i=tiles.size()-1;i>=0;i--)if(tiles.get(i).v==p.thisObject)tiles.remove(i).dispose();}
  });
  XposedBridge.hookMethod(Entry.method(folder,"onAttachedToWindow"),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    View v=(View)p.thisObject;v.post(()->{
     try{
      for(Tile t:tiles)if(t.v==v)return;
      Object info=v.getTag();
      if(!v.isAttachedToWindow()||info==null||num(info,"container")!=-100)return;
      ViewGroup parent=(ViewGroup)v.getParent();
      if(cell.isInstance(parent.getParent()))tiles.add(new Tile(v,parent,info));
     }catch(Throwable t){Log.w(Entry.TAG,"Folder skipped",t);}
    });
   }
  });
  try{
   java.lang.reflect.Field context=Entry.field(cls("folder.PreviewBackground"),"mContext");
   XposedBridge.hookMethod(Entry.method(cls("folder.PreviewBackground"),"getBgColor"),new XC_MethodHook(){
    protected void afterHookedMethod(MethodHookParam p){
     Object value=p.getResult();
     if(value instanceof Integer&&Color.alpha((Integer)value)>0)try{p.setResult(tint((Context)context.get(p.thisObject)));}catch(Throwable ignored){}
    }
   });
  }catch(Throwable t){Log.w(Entry.TAG,"Native folder tint",t);}
  try{bindDrop(folder);}catch(Throwable ex){Log.w(Entry.TAG,"Native folder drop only",ex);}
  try{bindDrag();}catch(Throwable ex){Log.w(Entry.TAG,"Native folder drag",ex);}
  try{bindReturnTargets(loader);}catch(Throwable ex){Log.w(Entry.TAG,"Default return bounds",ex);}
  try{bindPreviews(folder);}catch(Throwable ex){Log.w(Entry.TAG,"Using system previews",ex);}
  Log.i(Entry.TAG,"Workspace pinch and folder handles ready");
 }

 static int tint(Context context){
  return (context.getResources().getConfiguration().uiMode&48)==32?0x80151a24:0x58f3f7ff;
 }
 Object movingInfo;
 Object draggedApp;
 void bindDrop(Class<?> folder)throws Exception{
  Class<?> obj=cls("DropTarget$DragObject"),app=cls("model.data.AppInfo"),ws=cls("Workspace");
  Method center=Entry.method(cell,"getWorkspaceCellVisualCenter",int.class,int.class,int[].class);
  java.lang.reflect.Field info=Entry.field(obj,"dragInfo");
  for(String name:new String[]{"onDragOver","onDrop","acceptDrop"})for(Method m:ws.getDeclaredMethods()){
   if(!m.getName().equals(name)||m.getParameterCount()<1||m.getParameterTypes()[0]!=obj)continue;
   XposedBridge.hookMethod(m,new XC_MethodHook(){
    protected void beforeHookedMethod(MethodHookParam p)throws Exception{
     Object item=info.get(p.args[0]);draggedApp=shortcut.isInstance(item)||app.isInstance(item)?item:null;
    }
   });
  }
  Method accept=folder.getDeclaredMethod("acceptDrop",cls("model.data.ItemInfo"));accept.setAccessible(true);
  XposedBridge.hookMethod(obj.getDeclaredMethod("getVisualCenter",float[].class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p)throws Exception{
    Object item=info.get(p.thisObject);draggedApp=shortcut.isInstance(item)||app.isInstance(item)?item:null;
   }
  });
  XposedBridge.hookMethod(cls("Workspace").getDeclaredMethod("mapPointFromDropLayout",cell,float[].class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p)throws Exception{
    if(draggedApp==null||movingInfo!=null)return;
    float[] point=(float[])p.args[1];
    for(Tile t:tiles){
     if((t.saved==0&&!t.big)||t.grid!=p.args[0]||!t.v.isShown())continue;
     int x=t.parent.getLeft(),y=t.parent.getTop();
     RectF rect=t.big?new RectF(t.anchor):t.surface();
     if(rect.contains(point[0]-x,point[1]-y)&&(boolean)accept.invoke(t.v,draggedApp)){
      int[] out=new int[2];
      center.invoke(t.grid,num(t.info,"cellX"),num(t.info,"cellY"),out);
      point[0]=out[0];point[1]=out[1];return;
     }
    }
   }
  });
  XposedBridge.hookMethod(folder.getDeclaredMethod("onDrop",obj,boolean.class,cell),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);if(t!=null&&t.saved!=0)t.v.postDelayed(()->{t.refresh();t.invalidateSelf();Log.i(Entry.TAG,"Strip drop refreshed");},380);
   }
  });
 }
 Method dragController,dispatchDrag;
 java.lang.reflect.Field driver;
 boolean delivered;
 protected void afterHookedMethod(MethodHookParam p){
  if(nested||movingInfo==null||delivered||driver==null)return;
  MotionEvent e=(MotionEvent)p.args[0];int action=e.getActionMasked();
  if(action!=1&&action!=2&&action!=3)return;
  try{
   Object controller=dragController.invoke(p.thisObject);
   if(driver.get(controller)==null)return;
   dispatchDrag.invoke(controller,e);
   if(action!=2)Log.i(Entry.TAG,"Forwarded folder release "+action);
  }catch(Throwable ex){Log.w(Entry.TAG,"Folder delivery",ex);}
 }
 void bindDrag()throws Exception{
  Class<?> controller=cls("dragndrop.LauncherDragController");
  Class<?> dc=cls("dragndrop.DragController");
  dragController=Entry.method(launcher,"getDragController");
  dispatchDrag=dc.getDeclaredMethod("onControllerTouchEvent",MotionEvent.class);dispatchDrag.setAccessible(true);
  driver=Entry.field(dc,"mDragDriver");
  XposedBridge.hookMethod(dispatchDrag,new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){if(movingInfo!=null)delivered=true;}
  });
  Method start=controller.getDeclaredMethod("startDrag",Drawable.class,View.class,cls("dragndrop.DraggableView"),int.class,int.class,cls("DragSource"),cls("model.data.ItemInfo"),Rect.class,float.class,float.class,cls("dragndrop.DragOptions"));
  XposedBridge.hookMethod(Entry.method(cls("Workspace"),"onDragEnd"),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    movingInfo=null;draggedApp=null;
    ((View)p.thisObject).postInvalidateOnAnimation();
   }
  });
  XposedBridge.hookMethod(start,new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){
    try{
     Tile t=tile(p.args[2]);
     if(t==null||t.saved==0||t.big||t.info!=p.args[6]||t.box.isEmpty()||p.args[0]==null)return;
     t.prepareDrag(p.args);
    }catch(Throwable ex){Log.w(Entry.TAG,"Folder drag preview",ex);}
   }
  });
 }
 Tile tile(Object v){
  for(int i=0;i<tiles.size();i++)if(tiles.get(i).v==v)return tiles.get(i);
  return null;
 }
 // Scope each return rect to the actual animation being built.
 final ThreadLocal<ArrayDeque<RectF>> pendingReturn=ThreadLocal.withInitial(ArrayDeque::new);
 final WeakHashMap<Object,RectF> homes=new WeakHashMap<>();
 void bindReturnTargets(ClassLoader loader)throws Exception{
  Class<?> manager=cls("QuickstepTransitionManager");
  Class<?> swipe=loader.loadClass("com.android.quickstep.LauncherSwipeHandlerV2");
  Class<?> home=loader.loadClass("com.android.quickstep.SwipeUpAnimationLogic$HomeAnimationFactory");
  XC_MethodHook scope=new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){pendingReturn.get().push(new RectF());}
   protected void afterHookedMethod(MethodHookParam p){
    ArrayDeque<RectF> stack=pendingReturn.get();if(stack.isEmpty())return;
    RectF rect=stack.pop();if(rect.isEmpty())return;
    Object result=p.getResult();
    if(home.isInstance(result))homes.put(result,rect);
   }
  };
  for(Method m:manager.getDeclaredMethods())if(m.getName().equals("createWallpaperOpenAnimations"))XposedBridge.hookMethod(m,scope);
  for(Method m:swipe.getDeclaredMethods())if(m.getName().equals("createHomeAnimationFactory"))XposedBridge.hookMethod(m,scope);
  XC_MethodHook bounds=new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    RectF rect=home.isInstance(p.thisObject)?homes.get(p.thisObject):pendingReturn.get().peek();
    if(rect!=null&&!rect.isEmpty()){p.setResult(new RectF(rect));Log.d(Entry.TAG,"Strip return target");}
   }
  };
  for(Method m:manager.getDeclaredMethods())if(m.getName().startsWith("getDefaultWindowTargetRect")&&m.getReturnType()==RectF.class)XposedBridge.hookMethod(m,bounds);
  for(Method m:home.getDeclaredMethods())if(m.getName().startsWith("getWindowTargetRect")&&m.getReturnType()==RectF.class)XposedBridge.hookMethod(m,bounds);
 }
 void bindPreviews(Class<?> folder)throws Exception{
  XposedBridge.hookMethod(folder.getDeclaredMethod("getBlurBounds",Rect.class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);
    if(t!=null&&t.hidden&&!t.box.isEmpty()){
     RectF r=t.surface();r.offset(-t.v.getLeft(),-t.v.getTop());r.round((Rect)p.args[0]);
    }
   }
  });
  XposedBridge.hookMethod(Entry.method(folder,"getBlurCornerRadius"),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);if(t!=null&&t.hidden)p.setResult(Math.round(t.corner(t.surface())));
   }
  });
  // Let the launcher use its normal fallback close animation rather than
  // building an adaptive icon from the single-cell folder beneath the strip.
  XposedBridge.hookMethod(launcher.getDeclaredMethod("getFirstMatchForAppClose",int.class,String.class,android.os.UserHandle.class,boolean.class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    Tile t=tile(p.getResult());
    if(t!=null&&t.saved!=0&&!t.big){
     RectF target=pendingReturn.get().peek();
     if(target!=null){
      RectF r=t.surface();Matrix matrix=new Matrix();t.parent.transformMatrixToGlobal(matrix);matrix.mapRect(r);
      float side=Math.min(r.width(),r.height())*.65f;
      float cx=r.centerX(),cy=r.centerY();
      for(int i=0;i<Math.min(t.items.size(),2);i++){
       Object item=t.items.get(i);
       try{
        ComponentName app=(ComponentName)item.getClass().getMethod("getTargetComponent").invoke(item);
        if(app==null||!app.getPackageName().equals(p.args[1]))continue;
        if(Math.abs(t.saved)<10)cx=r.left+(i+.5f)*r.width()/3;else cy=r.top+(i+.5f)*r.height()/3;
        break;
       }catch(Exception ignored){}
      }
      if(cx>0&&cy>0&&cx<t.v.getRootView().getWidth()&&cy<t.v.getRootView().getHeight())
       target.set(cx-side/2,cy-side/2,cx+side/2,cy+side/2);
     }
     p.setResult(null);
    }
   }
  });
  XposedBridge.hookMethod(folder.getDeclaredMethod("dispatchDraw",Canvas.class),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);if(t!=null&&!t.big&&t.saved!=0)p.setResult(null);
   }
  });
  XposedBridge.hookMethod(Entry.method(folder,"startLongPressAction"),new XC_MethodHook(){
   protected void beforeHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);if(t!=null&&t.saved!=0&&!t.big)p.setResult(null);
   }
  });
  XposedBridge.hookMethod(folder.getDeclaredMethod("updatePreviewItems",boolean.class),new XC_MethodHook(){
   protected void afterHookedMethod(MethodHookParam p){
    Tile t=tile(p.thisObject);if(t!=null&&t.hidden)t.v.post(()->{if(t.v.isAttachedToWindow()){t.refresh();t.v.invalidate();t.invalidateSelf();}});
   }
  });

 }
 static int num(Object o,String key)throws Exception{
  for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{return Entry.field(c,key).getInt(o);}catch(NoSuchFieldException ignored){}
  throw new NoSuchFieldException(key);
 }
 java.lang.ref.WeakReference<Activity> current=new java.lang.ref.WeakReference<>(null);
 boolean nested,consume,resize,hold,moved,editMode;
 float x,y,span,slop;
 Tile hit,active;Runnable timer;
 void cancelTimer(){if(timer!=null&&hit!=null)hit.v.removeCallbacks(timer);timer=null;}
 void cancel(Activity a,MotionEvent e){
  MotionEvent c=MotionEvent.obtain(e);c.setAction(MotionEvent.ACTION_CANCEL);nested=true;
  try{a.dispatchTouchEvent(c);}finally{nested=false;c.recycle();}
 }
 void select(Tile t){
  if(active!=null&&!active.pending){active.preview(active.saved);active.invalidateSelf();active.parent.invalidate();}
  active=t;if(t!=null){t.refresh();t.invalidateSelf();}
 }
 protected void beforeHookedMethod(MethodHookParam p){
  if(nested)return;
  if(current.get()!=p.thisObject)current=new java.lang.ref.WeakReference<>((Activity)p.thisObject);
  delivered=false;
  try{if(handle((Activity)p.thisObject,(MotionEvent)p.args[0]))p.setResult(true);}
  catch(Throwable t){cancelTimer();consume=false;span=0;Log.w(Entry.TAG,"Desktop gesture skipped",t);}
 }
 boolean handle(Activity a,MotionEvent e)throws Exception{
  int action=e.getActionMasked();float px=e.getRawX(),py=e.getRawY();
  if(action==0){
   cancelTimer();hit=null;consume=resize=hold=moved=false;span=0;
   editMode=(boolean)editing.invoke(a);
   if(!editMode&&(!(boolean)normal.invoke(a)||top.invoke(null,a)!=null)){select(null);return false;}
   x=px;y=py;slop=ViewConfiguration.get(a).getScaledTouchSlop();
   for(Tile t:tiles)if(t.v.getRootView()==a.getWindow().getDecorView()&&t.contains(x,y)){hit=t;break;}
   if(editMode){
    select(null);
    for(Tile t:tiles)if(t.handles&&t.v.getRootView()==a.getWindow().getDecorView()&&t.corner(px,py)){
     hit=t;select(t);t.cornerMode=true;resize=consume=true;return true;
    }
    if(hit==null||hit.saved==0){hit=null;return false;}
   }
   if(active!=null&&active.corner(px,py)){hit=active;hit.cornerMode=true;resize=consume=true;return true;}

   boolean second=active!=null&&active==hit;select(null);
   if(hit==null||second&&hit.saved==0){hit=null;return false;}
   Tile t=hit;

   timer=()->{
    if(hit!=t||moved||!t.v.isShown()||!a.hasWindowFocus())return;
    try{
     if(editMode?!(boolean)editing.invoke(a):(!(boolean)normal.invoke(a)||top.invoke(null,a)!=null))return;
     t.v.cancelLongPress();
     hold=true;t.v.performHapticFeedback(0);
     if(editMode){hold=false;hit=null;begin.invoke(null,t.v);}
     else select(t);
    }catch(Throwable ex){Log.w(Entry.TAG,"Folder press",ex);}
   };
   t.v.postDelayed(timer,Math.max(180,ViewConfiguration.getLongPressTimeout()-85));
   return false;
  }
  if(action==5||action==6||action==3){cancelTimer();hold=false;}
  if(hold&&hit!=null){
   if(action==2&&Math.hypot(px-x,py-y)>slop){
    Tile t=hit;hold=false;hit=null;select(null);

    begin.invoke(null,t.v);
    return false;
   }
   if(action==1){cancel(a,e);hold=false;hit=null;return true;}
   if(action==2)return true;
  }
  if(action==5&&!consume&&e.getPointerCount()==2&&((boolean)editing.invoke(a)||top.invoke(null,a)==null)){
   hit=null;span=distance(e);return false;
  }
  if(!consume&&span>0&&action==2&&e.getPointerCount()==2){
   float d=distance(e)-span;
   if(Math.abs(d)>Math.max(slop*3,span*.16f)){
    span=0;
    boolean out=d>0;
    if((boolean)(out?editing:normal).invoke(a)&&(out||top.invoke(null,a)==null)){
     cancel(a,e);consume=true;select(null);(out?exit:enter).invoke(a);
     Log.i(Entry.TAG,out?"Pinch exit":"Pinch edit");
    }
   }
  }
  if(action==6||e.getPointerCount()>2)span=0;
  if(hit!=null&&e.getPointerCount()==1&&Math.hypot(px-x,py-y)>slop){moved=true;cancelTimer();}
  if(resize&&hit!=null&&action==2)hit.drag(px,py);
  if(action==1||action==3){
   cancelTimer();span=0;
   if(resize&&hit!=null){hit.commit(a,action==1);if(editMode)select(null);}
   else if(!editMode&&!consume&&!moved&&hit!=null&&action==1&&hit.saved!=0&&hit.contains(px,py)){
    cancel(a,e);consume=true;hit.open(a,px,py);
   }
   hit=null;resize=false;
  }
  return consume;
 }
 float distance(MotionEvent e){return (float)Math.hypot(e.getX(1)-e.getX(),e.getY(1)-e.getY());}
 final class Tile extends Drawable implements ViewTreeObserver.OnPreDrawListener {
  final View v;final ViewGroup parent,grid;final Object info;
  final SharedPreferences prefs;final String key;
  final Paint paint=new Paint(3);final RectF box=new RectF(),anchor=new RectF();
  final int[] pos=new int[2];final Rect visible=new Rect();
  final ArrayList<Drawable> icons=new ArrayList<>();final ArrayList<Object> items=new ArrayList<>();
  boolean big,hidden,handles,pending;
  float lastY,lastScale=1;
  float editScale=1;
  final RectF grip=new RectF();
  RectF gripBox(){
   if(big&&shape==0&&!nativeRect.isEmpty()){grip.set(nativeRect);grip.offset(anchor.left,anchor.top);}
   else grip.set(surface());
   return grip;
  }int glass=0x58f3f7ff;
  android.widget.TextView title;
  final Rect nativeRect=new Rect();
  RectF surface(){
   RectF r=new RectF(box);
   for(int i=0;i<tiles.size();i++){
    Tile t=tiles.get(i);
    if(t.big&&!t.nativeRect.isEmpty()&&t.v.getWidth()>0){
     Rect b=t.nativeRect;
     r.left+=b.left;r.right-=t.v.getWidth()-b.right;
     r.top+=b.top;r.bottom-=t.v.getHeight()-b.bottom;
     if(r.width()>density*20&&r.height()>density*20)return r;
     r.set(box);break;
    }
   }
   r.inset(5*density,6*density);r.bottom-=density*11;return r;
  }
  float corner(RectF r){return Math.min(21*density,Math.min(r.width(),r.height())*.255f);}
  int saved,shape;float density;ValueAnimator anim;boolean attached;
  Tile(View view,ViewGroup p,Object tag)throws Exception{
   v=view;parent=p;grid=(ViewGroup)p.getParent();info=tag;
   density=v.getResources().getDisplayMetrics().density;
   prefs=v.getContext().getSharedPreferences("motostack_sizes",0);key="folder_"+num(info,"id");
   big=(boolean)info.getClass().getMethod("isBigFolder").invoke(info);

   saved=big?0:prefs.getInt(key,0);v.getViewTreeObserver().addOnPreDrawListener(this);onPreDraw();
  }
  void prepareDrag(Object[] args)throws Exception{
   if(anim!=null)anim.cancel();
   shape=saved;box.set(area(saved));refresh();
   int w=Math.round(box.width()),h=Math.round(box.height());
   if(w<=0||h<=0||w>parent.getWidth()+2||h>parent.getHeight()+2)return;
   Picture pic=new Picture();
   Canvas canvas=pic.beginRecording(w,h);
   int prior=glass;
   try{
    canvas.translate(-box.left,-box.top);
    glass=(glass&0xffffff)|0xcf000000;
    draw(canvas);
   }finally{glass=prior;pic.endRecording();}
   Bitmap bitmap=Bitmap.createBitmap(pic);
   bitmap.setDensity(v.getResources().getDisplayMetrics().densityDpi);
   Drawable preview=new android.graphics.drawable.BitmapDrawable(v.getResources(),bitmap);
   global.reset();parent.transformMatrixToGlobal(global);
   RectF scaled=new RectF();global.mapRect(scaled,box);
   int left=Math.round(scaled.centerX()-w*.5f),top=Math.round(scaled.centerY()-h*.5f);
   Rect region=args[7]==null?new Rect(0,0,v.getWidth(),v.getHeight()):new Rect((Rect)args[7]);
   // Keep the original anchor cell in launcher coordinates even for left/up expansion.
   region.offset((int)args[3]-left,(int)args[4]-top);
   args[0]=preview;args[3]=left;args[4]=top;args[7]=region;
   movingInfo=info;
   parent.invalidate();
   Log.i(Entry.TAG,"Strip drag "+w+"x"+h+" anchor "+v.getWidth()+"x"+v.getHeight());
  }
  void dispose(){
   if(hidden){hidden=false;v.setTransitionAlpha(1);}
   if(hit==this){cancelTimer();hit=null;}if(active==this)active=null;
   if(anim!=null)anim.cancel();parent.getOverlay().remove(this);
   if(v.getViewTreeObserver().isAlive())v.getViewTreeObserver().removeOnPreDrawListener(this);
  }
  float pitch(boolean horizontal)throws Exception{
   Point b=(Point)Entry.field(cell,"mBorderSpace").get(grid);
   return Entry.field(cell,horizontal?"mCellWidth":"mCellHeight").getInt(grid)+(horizontal?b.x:b.y);
  }
  RectF area(int s)throws Exception{
   RectF r=new RectF(anchor);
   if(s==20){
    float w=pitch(true),h=pitch(false);
    if(r.right+w>parent.getWidth()+1)r.left-=w;else r.right+=w;
    if(r.bottom+h>parent.getHeight()+1)r.top-=h;else r.bottom+=h;
    return r;
   }
   if(s==21){r.right=r.left+anchor.width()*.5f;r.bottom=r.top+anchor.height()*.5f;return r;}
   if(big&&s!=0){r.right-=pitch(true);r.bottom-=pitch(false);}
   if(s!=0){float d=(Math.abs(s)%10)*pitch(Math.abs(s)<10);
    if(s>10)r.bottom+=d;else if(s< -10)r.top-=d;else if(s>0)r.right+=d;else r.left-=d;
   }return r;
  }
  boolean free(int s)throws Exception{
   if(s==0)return true;
   RectF r=area(s);
   if(r.left< -1||r.top< -1||r.right>parent.getWidth()+1||r.bottom>parent.getHeight()+1)return false;
   r.inset(2,2);
   for(int i=0;i<parent.getChildCount();i++){
    View u=parent.getChildAt(i);if(u!=v&&r.intersects(u.getLeft(),u.getTop(),u.getRight(),u.getBottom()))return false;
   }
   for(Tile t:tiles)if(t!=this&&t.parent==parent&&t.saved!=0&&RectF.intersects(t.box,r))return false;
   return true;
  }
  public boolean onPreDraw(){
   try{
    if(v.getWidth()==0)return true;
    int tone=tint(v.getContext());
    if(glass!=tone){glass=tone;invalidateSelf();v.invalidate();}
    boolean changed=anchor.left!=v.getLeft()||anchor.top!=v.getTop()||anchor.width()!=v.getWidth()||anchor.height()!=v.getHeight();
    if(changed)big=(boolean)info.getClass().getMethod("isBigFolder").invoke(info);
    if(big&&(changed||nativeRect.isEmpty())){
     nativeRect.set((Rect)v.getClass().getMethod("getBigFolderRect").invoke(v));

    }
    if(changed)anchor.set(v.getLeft(),v.getTop(),v.getRight(),v.getBottom());
    if(saved!=0&&draggedApp==null&&movingInfo==null&&v.getVisibility()==View.VISIBLE&&!grid.isLayoutRequested()){
     if(big||v.getTag()!=info){saved=0;changed=true;}
     else if(!free(saved)){
      if(free(-saved))saved=-saved;else saved=0;
      changed=true;
     }
    }
    if(changed){if(anim!=null)anim.cancel();shape=saved;box.set(area(saved));if(saved!=0)refresh();}
    Activity a=current.get();
    boolean edit=a!=null&&a.getWindow().getDecorView()==v.getRootView()&&(boolean)editing.invoke(a);
    if(edit!=handles){handles=edit;invalidateSelf();if(!edit&&editMode&&active==this&&!resize)select(null);}
    // A returning app briefly hides its single-cell launch source. The strip
    // belongs to the workspace and must stay attached through that handoff.
    boolean show=movingInfo!=info&&(saved!=0||((handles||active==this||anim!=null&&anim.isRunning())&&v.isShown()&&v.getAlpha()>.5f));
    boolean mask=(show||movingInfo==info)&&(big?shape!=0:shape!=0||saved!=0);
    float ty=v.getTranslationY(),scale=v.getScaleY();
    if(show&&(lastY!=ty||lastScale!=scale)){lastY=ty;lastScale=scale;invalidateSelf();}
    if(mask!=hidden||mask&&v.getTransitionAlpha()!=0){v.setTransitionAlpha(mask?0:1);hidden=mask;v.invalidate();}
    if(show!=attached){
     attached=show;if(show){if(saved!=0||active==this)refresh();parent.getOverlay().add(this);}else parent.getOverlay().remove(this);
    }
    if(show)setBounds(0,0,parent.getWidth(),parent.getHeight());
   }catch(Throwable t){saved=0;dispose();Log.w(Entry.TAG,"Folder overlay disabled",t);}
   return true;
  }
  void refresh(){
   icons.clear();items.clear();
   try{
    title=(android.widget.TextView)v.getClass().getMethod("getFolderName").invoke(v);
    Object bg=v.getClass().getMethod("getFolderBackground").invoke(v);
    if(bg!=null){int col=(int)bg.getClass().getMethod("getBgColor").invoke(bg);glass=Color.alpha(col)>0?col:0x58f3f7ff;}
    List<?> list=(List<?>)info.getClass().getMethod("getContents").invoke(info);
    for(Object item:list){
     if(icons.size()>=(big||shape==20?12:6))break;
     Drawable d=(Drawable)item.getClass().getMethod("newIcon",Context.class).invoke(item,v.getContext());
     icons.add(d);items.add(item);
    }
   }catch(Throwable ignored){}
   parent.invalidate();
  }
  final Matrix global=new Matrix(),inverse=new Matrix();
  final float[] point=new float[2];
  boolean contains(float px,float py){
   if(!v.isShown()||!v.getGlobalVisibleRect(visible)||v.getAlpha()<.5f)return false;
   global.reset();parent.transformMatrixToGlobal(global);
   if(!global.invert(inverse))return false;
   point[0]=px;point[1]=py;inverse.mapPoints(point);
   parent.getLocationOnScreen(pos);
   return box.contains(point[0],point[1]);
  }
  boolean cornerMode;
  boolean corner(float px,float py){
   if(!v.isShown()||!v.getGlobalVisibleRect(visible))return false;
   parent.getLocationOnScreen(pos);
   if(handles){
    global.reset();parent.transformMatrixToGlobal(global);
    if(!global.invert(inverse))return false;
    editScale=Math.max(.4f,global.mapRadius(1));
    point[0]=px;point[1]=py;inverse.mapPoints(point);
    RectF g=gripBox();
    float reach=21*density/editScale;
    return Math.abs(point[0]-g.right+6*density)<reach&&Math.abs(point[1]-g.bottom+6*density)<reach;
   }
   editScale=1;
   float d=32*density;
   return Math.abs(px-pos[0]-box.right+8*density)<d&&Math.abs(py-pos[1]-box.bottom+8*density)<d;
  }
  boolean edge(float px,float py){
   RectF inner=new RectF(box);inner.inset(16*density,16*density);return !inner.contains(px-pos[0],py-pos[1]);
  }
  void drag(float px,float py)throws Exception{
   float dx=(px-pos[0]-anchor.centerX())/pitch(true),dy=(py-pos[1]-anchor.centerY())/pitch(false);
   if(cornerMode){
    float w=pitch(true),h=pitch(false);
    RectF start=area(saved);
    int candidate=Geometry.sizeFor(1+(start.width()-(big?anchor.width()-w:anchor.width())+(px-x)/editScale)/w,1+(start.height()-(big?anchor.height()-h:anchor.height())+(py-y)/editScale)/h);
    if(big&&candidate==20)candidate=0;
    else if(big&&candidate==0)candidate=21;
    if(!big&&candidate!=20&&candidate!=0&&!free(candidate)){
     if(free(-candidate))candidate=-candidate;
     else if(Math.abs(candidate)%10==2&&free(candidate-1))candidate--;
     else return;
    }
    if(candidate!=shape){preview(candidate);v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
    return;
   }
   if(big){float toward=(px-x)*(x-pos[0]<anchor.centerX()?1:-1)/pitch(true);
    float down=(py-y)*(y-pos[1]<anchor.centerY()?1:-1)/pitch(false);
    preview(Math.max(toward,down)>.48f?21:0);return;}
   // Drag across the short side of a strip, or diagonally from any corner.
   float across=Math.abs(saved)<10?Math.abs(px-x)/pitch(true):Math.abs(py-y)/pitch(false);
   float cross=Math.abs(saved)<10?Math.abs(py-y)/pitch(false):Math.abs(px-x)/pitch(true);
   boolean diagonal=Math.abs(dx)>.72f&&Math.abs(dy)>.72f;
   if(diagonal||saved!=0&&cross>.48f&&cross>across*1.1f){
    if(shape!=20){preview(20);v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
    return;
   }
   boolean h=Math.abs(dx)>=Math.abs(dy);float d=h?dx:dy;
   int n=Math.min(2,Math.max(0,Math.round(Math.abs(d)-.42f)));
   int s=0;
   while(n>0){int test=(h?n:10+n)*(d<0?-1:1);if(free(test)){s=test;break;}n--;}
   if(shape!=s){preview(s);v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
  }
  void preview(int s){
   if(shape==s)return;
   try{
    RectF start=new RectF(box),end=area(s);shape=s;
    if(s==20||s==21)refresh();
    if(anim!=null)anim.cancel();anim=ValueAnimator.ofFloat(0,1);anim.setDuration(195);
    anim.setInterpolator(new android.view.animation.PathInterpolator(.2f,.8f,.23f,1));
    anim.addUpdateListener(a->{float t=(float)a.getAnimatedValue();
     box.set(start.left+(end.left-start.left)*t,start.top+(end.top-start.top)*t,start.right+(end.right-start.right)*t,start.bottom+(end.bottom-start.bottom)*t);invalidateSelf();});
    anim.start();
   }catch(Exception ignored){}
  }
  void commit(Activity a,boolean ok)throws Exception{
   if(ok&&!pending&&anim!=null&&anim.isRunning()&&(shape==20||shape==21||big&&shape!=0)){
    final int target=shape;pending=true;
    anim.addListener(new android.animation.AnimatorListenerAdapter(){
     boolean cancelled;
     public void onAnimationCancel(android.animation.Animator a){cancelled=true;}
     public void onAnimationEnd(android.animation.Animator animation){
      pending=false;if(animation==anim)anim=null;
      if(cancelled||target!=shape||!v.isAttachedToWindow())return;
      try{commit(a,true);}catch(Throwable t){preview(saved);Log.w(Entry.TAG,"Folder settle",t);}
     }
    });
    return;
   }
   if(ok&&big&&shape!=0&&shape!=21&&shape!=20){
    if(!free(shape)){preview(0);android.widget.Toast.makeText(a,"相邻空间不足",0).show();return;}
    int after=shape;
    if(anim!=null)anim.cancel();shape=saved=0;box.set(anchor);select(null);
    prefs.edit().putInt(key,after).apply();
    shrink.invoke(a,info,v);
    parent.postDelayed(()->{for(Tile t:tiles)if(t.key.equals(key)&&!t.big&&t.v.isAttachedToWindow()){
     try{if(t.free(after)){t.saved=after;t.preview(after);t.refresh();t.parent.invalidate();}}catch(Exception ignored){}
    }},600);
    return;
   }
   if(shape==20||shape==21){
    boolean small=shape==21;
    if(ok&&small==big&&v.getTag()==info&&v.isAttachedToWindow()){
     // Keep the last preview in parent coordinates while Moto replaces FolderIcon.
     if(active==this)active=null;
     RectF end=new RectF(box);
     if(end.width()>0&&end.height()>0&&end.width()*end.height()<2400000){
      Bitmap frame=Bitmap.createBitmap((int)end.width(),(int)end.height(),Bitmap.Config.ARGB_8888);
      Canvas canvas=new Canvas(frame);canvas.translate(-end.left,-end.top);draw(canvas);
      Drawable cover=new android.graphics.drawable.BitmapDrawable(v.getResources(),frame);
      Rect bounds=new Rect();end.round(bounds);cover.setBounds(bounds);parent.getOverlay().add(cover);
      ValueAnimator fade=ValueAnimator.ofInt(255,0);fade.setStartDelay(32);fade.setDuration(175);
      fade.addUpdateListener(t->cover.setAlpha((Integer)t.getAnimatedValue()));
      fade.addListener(new android.animation.AnimatorListenerAdapter(){public void onAnimationEnd(android.animation.Animator t){parent.getOverlay().remove(cover);}});
      fade.start();
     }
     if(anim!=null)anim.cancel();shape=saved=0;box.set(anchor);prefs.edit().remove(key).apply();parent.getOverlay().remove(this);attached=false;v.invalidate();
     if(hidden){v.setTransitionAlpha(1);hidden=false;}
     (small?shrink:grow).invoke(a,info,v);
    }else preview(saved);
    return;
   }
   if(ok&&free(shape)){invalidateSelf();saved=shape;prefs.edit().putInt(key,saved).apply();}
   else preview(saved);
  }
  void open(Activity a,float px,float py)throws Exception{
   refresh();int n=3;
   RectF r=surface();
   int i=(int)Math.floor(n*(Math.abs(saved)<10?(px-pos[0]-r.left)/r.width():(py-pos[1]-r.top)/r.height()));
   if(i>=0&&i<n-1&&i<items.size()&&shortcut.isInstance(items.get(i))){
    launch.invoke(null,v,items.get(i),a);
   }else v.performClick();
  }
  public void draw(Canvas c){
   if(box.isEmpty())return;
   float u=density;RectF r=new RectF(box);r.inset(3*u,3*u);
   int canvasState=c.save();
   if(saved!=0&&active!=this&&!handles){
    c.translate(v.getTranslationX(),v.getTranslationY());
    c.scale(v.getScaleX(),v.getScaleY(),box.centerX(),box.centerY());
   }
   if(shape!=0||saved!=0){
    r=surface();
    paint.setStyle(Paint.Style.FILL);paint.setColor(glass);
    float radius=corner(r);
    c.drawRoundRect(r,radius,radius,paint);
    paint.setColor(0x4cffffff);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.65f*u);
    c.drawRoundRect(r,radius,radius,paint);

    paint.setStyle(Paint.Style.FILL);
    if(shape==20||shape==21){
     for(int i=0;i<Math.min(12,icons.size());i++){
      int cell=Math.min(i,8);
      float cx=r.left+(cell%3+.5f)*r.width()/3,cy=r.top+(cell/3+.5f)*r.height()/3,z=Math.min(r.width(),r.height())*.128f;
      if(i>=8&&icons.size()>9){cx+=((i-8)%2-.5f)*z;cy+=((i-8)/2-.5f)*z;z*=.46f;}
      Drawable d=icons.get(i);d.setBounds((int)(cx-z),(int)(cy-z),(int)(cx+z),(int)(cy+z));d.draw(c);
     }
    }else{
    boolean h=box.width()/anchor.width()>box.height()/anchor.height();
    int count=3;
    float w=r.width()/(h?count:1),height=r.height()/(h?1:count),size=Math.min(Math.min(w,height)*.9f,44*u);
    for(int i=0;i<icons.size();i++){
     int slot=Math.min(count-1,i),k=i-slot;if(k>3)break;
     float cx=r.left+(h?slot+.5f:.5f)*w,cy=r.top+(h?.5f:slot+.5f)*height,z=size*.5f;
     if(slot==count-1){cx+=(k%2-.5f)*size*.53f;cy+=(k/2-.5f)*size*.53f;z*=.46f;}
     Drawable d=icons.get(i);d.setBounds((int)(cx-z),(int)(cy-z),(int)(cx+z),(int)(cy+z));d.draw(c);
    }
    int remain=Math.max(0,icons.size()-count+1);
    paint.setColor(0x26000000);
    for(int k=remain;k<4;k++){
     float cx=r.right-w*.5f+(k%2-.5f)*size*.53f,cy=r.bottom-height*.5f+(k/2-.5f)*size*.53f,z=size*.19f;
     c.drawRoundRect(cx-z,cy-z,cx+z,cy+z,z*.5f,z*.5f,paint);
    }
   }
   }
   if(hidden&&title!=null&&title.getWidth()>0&&title.getHeight()>0){
    int save=c.save();
    c.translate(r.centerX()-title.getWidth()*.5f,box.bottom-anchor.height()+title.getY());
    title.draw(c);c.restoreToCount(save);
   }
   c.restoreToCount(canvasState);
   if(handles&&active!=this){
    r.set(gripBox());
    float length=Math.min(36*u,Math.min(r.width(),r.height())*.91f);
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeWidth(8*u);paint.setColor(0x33000000);
    c.drawArc(r.right-length,r.bottom-length,r.right,r.bottom,0,90,false,paint);
    paint.setStrokeWidth(6*u);paint.setColor(Color.WHITE);
    c.drawArc(r.right-length,r.bottom-length,r.right,r.bottom,0,90,false,paint);
   }
   if(active==this){
    r.set(box);r.inset(3*u,3*u);
    paint.setColor(Color.WHITE);paint.setStrokeWidth(2*u);paint.setStyle(Paint.Style.STROKE);c.drawRoundRect(r,18*u,18*u,paint);
    paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(5*u);

    paint.setStrokeWidth(8*u);paint.setColor(0x46000000);
    c.drawArc(r.right-37*u,r.bottom-37*u,r.right,r.bottom,0,90,false,paint);
    paint.setStrokeWidth(5*u);paint.setColor(Color.WHITE);
    c.drawArc(r.right-37*u,r.bottom-37*u,r.right,r.bottom,0,90,false,paint);
    if(resize&&hit==this){
     String size=shape==20||big&&shape==0?"2 × 2":shape==21||shape==0?"1 × 1":Math.abs(shape)>10?"1 × "+(1+Math.abs(shape)%10):(1+Math.abs(shape))+" × 1";
     float cx=r.centerX(),cy=r.centerY();
     paint.setStyle(Paint.Style.FILL);paint.setColor(0xd427303b);c.drawRoundRect(cx-29*u,cy-13*u,cx+29*u,cy+13*u,13*u,13*u,paint);
     paint.setColor(Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(12*u);c.drawText(size,cx,cy-(paint.ascent()+paint.descent())/2,paint);
    }
   }
  }
  public void setAlpha(int a){} public void setColorFilter(ColorFilter f){} public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
}
