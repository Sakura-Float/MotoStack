package local.motostack.lsp;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.InputChannel;
import android.view.InputEvent;
import android.view.InputEventReceiver;
import android.view.MotionEvent;

import java.lang.reflect.Method;

/**
 * 刷新率控制在 LSPosed 模块侧完成。
 * 模块运行在 com.motorola.launcher3 进程内，该应用已持有 WRITE_SECURE_SETTINGS，
 * 可直接读写 Settings.System 的 min_refresh_rate / peak_refresh_rate；
 * 触屏脉冲来自 MONITOR_INPUT 权限的全局触控监视通道（monitorGestureInput），
 * 只记录触摸时间，不拦截、不消费事件。动画信号由前台服务提供。
 */
final class RateCore {
    static final String TAG = "MotoStack";
    static final String MIN = "min_refresh_rate", MAX = "peak_refresh_rate";
    static final String K_STATE = "motostack_rate_state";
    static final String K_BASE = "motostack_rate_base";
    static final String ACTION = "local.motostack.lsp.RATE";
    static final String AOD = "local.motostack.lsp.AOD";
    static final int OFF = -2, ERR = -3;

    private static final Object lock = new Object();
    private static Context app;
    private static BroadcastReceiver rx;
    private static Thread worker;
    private static volatile boolean running;
    private static volatile int pace = 1;
    private static volatile int current = -1;
    private static volatile String origMin, origMax, ownMin, ownMax;

    private static volatile boolean touchStarted;
    private static volatile InputEventReceiver touchReceiver;
    private static volatile Object touchMonitor;
    private static volatile long lastTouchAt;
    private static volatile long animationUntil;

    private RateCore() {}

    static void init(Context c) {
        if (c == null) return;
        synchronized (lock) {
            if (app != null) return;
            app = c.getApplicationContext();
            if (app == null) app = c;
            recover();
            try {
                rx = new BroadcastReceiver() {
                    public void onReceive(Context ctx, Intent it) {
                        if (it == null) return;
                        if(AOD.equals(it.getAction())){
                            if(it.hasExtra("signal")){
                                int mode=it.getIntExtra("signal",-1);
                                try{if(mode>=0&&mode<=2)Settings.Secure.putInt(ctx.getContentResolver(),SignalStack.KEY,mode);}
                                catch(Exception ex){Log.w(Entry.TAG,"Signal preference",ex);}
                                return;
                            }
                            if(it.hasExtra("on"))setAod(it.getBooleanExtra("on",false));
                            if(it.hasExtra("wallpaper"))setAodWallpaper(it.getBooleanExtra("wallpaper",true));
                            return;
                        }
                        if(it.getBooleanExtra("motion",false)){
                            if(running)animationUntil=SystemClock.uptimeMillis()+650;
                            return;
                        }
                        if (it.getBooleanExtra("on", false)) enable(it.getIntExtra("pace", 1));
                        else disable();
                    }
                };
                IntentFilter f = new IntentFilter(ACTION);
                f.addAction(AOD);
                app.registerReceiver(rx,f,"local.motostack.lsp.CONTROL",null,Context.RECEIVER_EXPORTED);
            } catch (Throwable t) {
                Log.w(TAG, "rate receiver failed", t);
            }
        }
    }

    static String state(Context c) {
        try {
            return Settings.System.getString(c.getContentResolver(), K_STATE);
        } catch (Throwable t) {
            return null;
        }
    }

    static final String K_AOD = "doze_always_on";
    static final String K_AOD_WALLPAPER = "motostack_aod_wallpaper";

    /** 桌面进程持有 WRITE_SECURE_SETTINGS，用它开关系统的全天候息屏显示。 */
    private static void setAod(boolean on) {
        try {
            Settings.Secure.putInt(app.getContentResolver(), K_AOD, on ? 1 : 0);
            Log.i(TAG, "aod " + (on ? 1 : 0));
        } catch (Throwable t) {
            Log.w(TAG, "aod write failed", t);
        }
    }

    /** 供系统界面进程的模块读取：AOD 时是否在时钟后显示暗化壁纸。 */
    private static void setAodWallpaper(boolean on) {
        try {
            Settings.Secure.putInt(app.getContentResolver(), K_AOD_WALLPAPER, on ? 1 : 0);
            Log.i(TAG, "aod wallpaper " + (on ? 1 : 0));
        } catch (Throwable t) {
            Log.w(TAG, "aod wallpaper write failed", t);
        }
    }

    private static String raw(String k) {
        try {
            return Settings.System.getString(app.getContentResolver(), k);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String get(String k) {
        String s = raw(k);
        return s == null ? "null" : s;
    }

    private static void put(String k, String v) {
        try {
            Settings.System.putString(app.getContentResolver(), k, "null".equals(v) ? null : v);
        } catch (Throwable t) {
            Log.w(TAG, "put " + k + " failed", t);
        }
    }

    private static void del(String k) {
        try {
            Settings.System.putString(app.getContentResolver(), k, null);
        } catch (Throwable t) {
            Log.w(TAG, "del " + k + " failed", t);
        }
    }

    private static void publish(int rate) {
        if (rate == OFF) put(K_STATE, "off");
        else if (rate == ERR) put(K_STATE, "err");
        else put(K_STATE, "on " + rate);
    }

    /** 记录原始基线与当前自己写入的档位，进程意外退出后可按最近一次写入值还原。 */
    private static void base() {
        put(K_BASE, origMin + " " + origMax + " " + ownMin + " " + ownMax);
    }

    /** 上一次进程意外退出留下的会话：按记录还原基线，再清掉标记。 */
    private static void recover() {
        try {
            String base = raw(K_BASE);
            if (base != null) {
                String[] p = base.split(" ");
                if (p.length >= 4) {
                    if(!restore(p[0], p[1], p[2], p[3])){publish(ERR);return;}
                    Log.i(TAG, "rate baseline restored from " + base);
                }
                del(K_BASE);
            }
            if (raw(K_STATE) != null) put(K_STATE, "off");
        } catch (Throwable t) {
            Log.w(TAG, "rate recover", t);
        }
    }

    private static void enable(int p) {
        synchronized (lock) {
            if (app == null) return;
            pace = Math.max(0, Math.min(2, p));
            if (running) {
                publish(current);
                return;
            }
            if(raw(K_BASE)!=null){
                recover();
                if(raw(K_BASE)!=null){publish(ERR);return;}
            }
            animationUntil=0;
            origMin = get(MIN);
            origMax = get(MAX);
            ownMin = origMin;
            ownMax = origMax;
            base();
            running = true;
            current = -1;
            publish(-1);
            startTouch();
            worker = new Thread(new Runnable() {
                public void run() { loop(); }
            }, "motostack-rate");
            worker.setDaemon(true);
            worker.start();
        }
    }

    private static void disable() {
        synchronized(lock){
            running=false;
            if(worker!=null)worker.interrupt();
            worker=null;
            recover();
            origMin=origMax=ownMin=ownMax=null;
        }
    }

    private static boolean restore(String bMin, String bMax, String oMin, String oMax) {
        try {
            String mn = get(MIN), mx = get(MAX);
            boolean minOwned=mn.equals(oMin),maxOwned=mx.equals(oMax);
            if(minOwned&&!mn.equals(bMin))put(MIN,bMin);
            if(maxOwned&&!mx.equals(bMax))put(MAX,bMax);
            return (!minOwned||get(MIN).equals(bMin))&&(!maxOwned||get(MAX).equals(bMax));
        } catch (Throwable t) {
            Log.w(TAG, "rate restore", t);
            return false;
        }
    }

    /** 设置值可能为空（null），也可能被系统写成异常内容，统一按 0 处理，避免解析崩溃。 */
    private static float num(String s) {
        if (s == null || "null".equals(s)) return 0f;
        try {
            return Float.parseFloat(s.trim());
        } catch (NumberFormatException e) {
            return 0f;
        }
    }


    /** 与旧 RateAgent 一致的读写序：先上限后下限，仅当当前值仍是自己写的才改。 */
    private static boolean set(String lo, String hi) {
        if (!get(MIN).equals(ownMin) || !get(MAX).equals(ownMax)) return false;
        boolean up = "null".equals(hi) || "null".equals(lo)
                || num(hi) >= num(ownMin);
        if (up) {
            change(MAX, hi);
            change(MIN, lo);
        } else {
            change(MIN, lo);
            change(MAX, hi);
        }
        return true;
    }

    private static void change(String k, String v) {
        if (MIN.equals(k)) {
            if (!ownMin.equals(v)) {
                ownMin = v;
                put(k, v);
                base();
            }
        } else if (!ownMax.equals(v)) {
            ownMax = v;
            put(k, v);
            base();
        }
    }

    /** 申请全局触控监视通道：只用于获取触摸时间，不消费事件。 */
    private static void startTouch() {
        synchronized (lock) {
            if (touchStarted) return;
            touchStarted = true;
        }
        Thread t = new Thread(new Runnable() {
            public void run() { setupTouch(); }
        }, "motostack-touch");
        t.setDaemon(true);
        t.start();
    }

    private static void setupTouch() {
        try {
            Object svc = app.getSystemService(Context.INPUT_SERVICE);
            if (svc == null) throw new IllegalStateException("no input service");
            Method mon = null;
            for (Method m : svc.getClass().getDeclaredMethods()) {
                if ("monitorGestureInput".equals(m.getName()) && m.getParameterTypes().length == 2) {
                    mon = m;
                    break;
                }
            }
            if (mon == null) throw new NoSuchMethodException("monitorGestureInput");
            mon.setAccessible(true);
            Class<?>[] pt = mon.getParameterTypes();
            Object v = (pt[0] == String.class && pt[1] == int.class)
                    ? mon.invoke(svc, "motostack-touch", 0) : null;
            if (v == null) throw new IllegalStateException("monitor null");
            Method getCh = v.getClass().getMethod("getInputChannel");
            getCh.setAccessible(true);
            Object ch = getCh.invoke(v);
            if (!(ch instanceof InputChannel)) throw new IllegalStateException("no channel");
            Looper.prepare();
            touchMonitor = v;
            touchReceiver = new TouchReceiver((InputChannel) ch, Looper.myLooper());
            Log.i(TAG, "touch monitor ready");
            Looper.loop();
        } catch (Throwable t) {
            synchronized (lock) { touchStarted = false; }
            Log.w(TAG, "touch monitor unavailable", t);
        }
    }

    static final class TouchReceiver extends InputEventReceiver {
        TouchReceiver(InputChannel channel, Looper looper) {
            super(channel, looper);
        }

        @Override
        public void onInputEvent(InputEvent event) {
            try {
                if (event instanceof MotionEvent) lastTouchAt = SystemClock.uptimeMillis();
            } catch (Throwable ignored) {
            } finally {
                try { finishInputEvent(event, false); } catch (Throwable ignored) {}
            }
        }
    }

    // Only inspect the foreground component when the timer could drop below 60.
    // Do not persist task details or read notification contents.
    private static boolean protectChat(android.app.ActivityManager tasks) {
        try {
            java.util.List<android.app.ActivityManager.RunningTaskInfo> top=tasks.getRunningTasks(1);
            if (!top.isEmpty() && top.get(0).topActivity!=null)
                return RateAgent.chat(top.get(0).topActivity.getPackageName());
        } catch (RuntimeException ignored) {}
        // A transient missing task during an app switch should not force 24 Hz.
        return true;
    }

    static final String FRAME="/sys/class/drm/card0-sde-crtc-0/retire_frame_event";
    static long stamp(String line){
        if(line==null||!line.startsWith("RETIRE_FRAME_TIME="))return 0;
        try{return Long.parseLong(line.substring(18).trim());}
        catch(NumberFormatException ignored){return 0;}
    }
    private static void loop() {
        Context c = app;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        android.app.ActivityManager tasks=c.getSystemService(android.app.ActivityManager.class);
        long nextTaskCheck=0;
        boolean chat=false;
        long last = SystemClock.uptimeMillis();
        long touchSeen = 0;
        int active = -1;
        try {
            while (running) {
                long now = SystemClock.uptimeMillis();
                boolean pause = !pm.isInteractive() || pm.isPowerSaveMode() || km.isKeyguardLocked()
                        || pm.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE;
                int state = pause ? 0 : (am.isMusicActive() ? 2 : 1);
                if (state == 0 || active <= 0) last = now;
                long t = lastTouchAt;
                if (t != touchSeen) {
                    touchSeen = t;
                    if (t > last) last = t;
                }
                int profile=pace;
                if(state==1 && now-last>=RateAgent.times[profile][4]*1000L){
                    if(now>=nextTaskCheck){
                        chat=protectChat(tasks);
                        nextTaskCheck=now+1000;
                    }
                }else{
                    chat=false;
                    nextTaskCheck=0;
                }
                int rate = RateAgent.floor(now-last,profile,pause,state==2,chat);
                if(rate>0 && rate<60 && now<animationUntil)rate=60;
                if (rate != active) synchronized(lock) {
                    if(!running||worker!=Thread.currentThread())return;
                    boolean ok = rate == 0 ? set(origMin, origMax) : set(rate + ".0", rate + ".0");
                    if (!ok) {
                        running = false;
                        publish(ERR);
                        Log.w(TAG, "refresh rate changed externally");
                        return;
                    }
                    active = rate;
                    current = rate;
                    publish(rate);
                }
                Thread.sleep(active == 0 ? 400 : active == 144 ? 200 : 48);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable t) {
            Log.w(TAG, "rate loop", t);
            synchronized(lock){
                if(worker==Thread.currentThread()){
                    running = false;
                    publish(ERR);
                }
            }
        }
    }
}
