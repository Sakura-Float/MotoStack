package local.motostack.lsp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;

/**
 * 前台服务只做界面代理：通过广播通知桌面进程里的 LSPosed 模块开启/关闭刷新率控制，
 * 再从 Settings.System 的 motostack_rate_state 读取模块回报的目标档位。
 * 动画检测单独只读帧提交时间，授权失败时保留普通调度。
 */
public final class RateService extends Service {
    static volatile boolean alive, stopping;
    static volatile String message = "";
    static volatile int target = -1;
    static final String STOP = "local.motostack.lsp.STOP";
    static final String HOST = "com.motorola.launcher3";

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closing;
    private volatile boolean ready;
    private volatile long lastSend;
    private volatile int lastPace = -1;
    static volatile String detector="";
    private volatile Process reader;
    private volatile Thread sampler;
    private long retryAfter;
    private int failures;
    private void startFrames(){
        detector="正在连接帧计数器";
        sampler=new Thread(this::sample,"stack-frames");
        sampler.start();
    }
    private void stopFrames(){
        Thread t=sampler;sampler=null;
        if(t!=null)t.interrupt();
        Process p=reader;
        if(p!=null)p.destroy();
        detector="";
    }
    private void sample(){
        Thread me=Thread.currentThread();
        Process child=null;
        try{
            // One fixed command. stdin is only a wake-up signal. EOF terminates the reader.
            String command="while read -r tick; do read -r frame < "+RateCore.FRAME+
                " || exit 1; echo \"$frame\"; done";
            String binary=new java.io.File("/system/bin/su").canExecute()?"/system/bin/su":"su";
            child=new ProcessBuilder(binary,"-c",command).start();
            if(me!=sampler)return;
            reader=child;
            java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(child.getInputStream()));
            java.io.OutputStream out=child.getOutputStream();
            RateAgent.Motion motion=new RateAgent.Motion();
            int prior=-1;
            long sent=-1000;
            boolean first=true;
            while(me==sampler){
                String state=RateCore.state(this);
                int hz=state!=null&&state.startsWith("on ")?Integer.parseInt(state.substring(3).trim()):0;
                long now=SystemClock.uptimeMillis();
                if(hz!=prior){motion.switched(now);prior=hz;}
                if(!first&&(hz<=0||hz>60)){Thread.sleep(hz<=0?400:160);continue;}
                out.write(10);out.flush();
                long stamp=RateCore.stamp(in.readLine());
                if(me!=sampler)return;
                if(stamp<=0)throw new java.io.IOException("No frame timestamp");
                if(first){failures=0;detector="动画检测已连接";first=false;android.util.Log.i("MotoStack","Frame counter ready");}
                now=SystemClock.uptimeMillis();
                if(motion.active(now,stamp)&&now-sent>=360){
                    sendBroadcast(new Intent(RateCore.ACTION).setPackage(HOST).putExtra("motion",true)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
                    sent=now;
                }
                Thread.sleep(58);
            }
        }catch(Exception e){
            if(me==sampler){
                detector=e.getMessage()!=null&&e.getMessage().contains("error=2")
                    ?"未找到 su，请在 KernelSU 授权叠影后重新打开高刷"
                    :"帧计数器不可用，请检查授权，已保留聊天与媒体保护";
                retryAfter=SystemClock.uptimeMillis()+Math.min(120000,5000L<<Math.min(5,failures++));
                android.util.Log.w("MotoStack","Frame counter unavailable",e);
            }
        }finally{
            if(child!=null){try{child.getOutputStream().close();}catch(Exception ignored){}child.destroy();}
            if(reader==child)reader=null;
            if(me==sampler)sampler=null;
        }
    }

    static boolean capable(android.content.Context c) {
        Display d = c.getSystemService(DisplayManager.class).getDisplay(0);
        if (d == null || android.os.Process.myUid() >= 100000
                || !android.os.Build.MODEL.replace('_', '-').equalsIgnoreCase("XT2611-1")) return false;
        for (int hz : RateAgent.rates) {
            boolean found = false;
            for (Display.Mode m : d.getSupportedModes())
                if (m.getPhysicalWidth() == 1440 && m.getPhysicalHeight() == 3168
                        && Math.abs(m.getRefreshRate() - hz) < .1f) found = true;
            if (!found) return false;
        }
        return true;
    }

    public IBinder onBind(Intent i) { return null; }

    static int pace(android.content.Context c) {
        return Math.max(0, Math.min(2, c.getSharedPreferences("panel", 0).getInt("pace", 1)));
    }

    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            if (!alive) {send(false,0);stopSelf();}
            else closeSession();
            return START_NOT_STICKY;
        }
        if (alive) return START_NOT_STICKY;
        alive = true;
        retryAfter=0;failures=0;
        stopping = false;
        ready = false;
        closing = false;
        message = "";
        target = -1;
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            NotificationChannel ch = new NotificationChannel("dynamic_rate", "动态刷新率", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
            try { nm.deleteNotificationChannel("dynamic"); } catch (Throwable ignored) {}
            PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, Panel.class), PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, RateService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
            startForeground(144, new Notification.Builder(this, "dynamic_rate")
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .setContentTitle("叠影多任务 · 动态刷新率")
                    .setContentText("触控最高 144 Hz，静置逐级降刷")
                    .setContentIntent(open)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .addAction(new Notification.Action.Builder(null, "恢复系统设置", stop).build())
                    .build());
            if (!capable(this)) throw new IllegalStateException();
            lastPace = pace(this);
            send(true, lastPace);
            main.postDelayed(this::poll, 400);
            main.postDelayed(() -> {
                if (!ready && !closing) {
                    message = "未连接桌面模块：请在 LSPosed 启用叠影多任务并重新加载桌面";
                    closeSession();
                }
            }, 25000);
        } catch (Exception e) {
            message = "无法启动，请检查设备支持和后台运行权限";
            closeSession();
        }
        return START_NOT_STICKY;
    }

    private void send(boolean on, int p) {
        lastSend = SystemClock.uptimeMillis();
        try {
            Intent i = new Intent(RateCore.ACTION).setPackage(HOST);
            i.putExtra("on", on);
            i.putExtra("pace", p);
            sendBroadcast(i);
        } catch (Throwable ignored) {}
    }

    private void poll() {
        if (closing || !alive) return;
        String st = RateCore.state(this);
        if (st != null && st.startsWith("on")) {
            try {
                target = Integer.parseInt(st.substring(3).trim());
            } catch (Throwable ignored) {}
            ready = true;
            if(sampler==null&&SystemClock.uptimeMillis()>=retryAfter)startFrames();
            message = "";
            int p = pace(this);
            if (p != lastPace) {
                lastPace = p;
                send(true, p);
            }
        } else if ("err".equals(st)) {
            message = "刷新率被系统设置改动，已停止控制";
            closeSession();
            return;
        } else if (!ready || SystemClock.uptimeMillis() - lastSend > 1500) {
            // 桌面进程尚未就绪或重启过：重发一次开启指令
            lastPace = pace(this);
            send(true, lastPace);
        }
        main.postDelayed(this::poll, 700);
    }

    private void closeSession() {
        if (closing) return;
        closing = true;
        stopping = true;
        stopFrames();
        send(false, 0);
        new Thread(() -> {
            long end = SystemClock.uptimeMillis() + 3000;
            while (SystemClock.uptimeMillis() < end) {
                String st = RateCore.state(RateService.this);
                if ("off".equals(st)) break;
                if(SystemClock.uptimeMillis()-lastSend>500)send(false,0);
                try {
                    Thread.sleep(120);
                } catch (InterruptedException e) {
                    break;
                }
            }
            main.post(this::finishSession);
        }, "rate-stop").start();
        main.postDelayed(this::finishSession, 3500);
    }

    private void finishSession() {
        if (!alive||!closing) return;
        main.removeCallbacksAndMessages(null);
        if(!"off".equals(RateCore.state(this)))message="恢复未确认，请检查系统刷新率设置";
        stopFrames();
        alive = false;
        stopping = false;
        target = -1;
        closing = false;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {}
        stopSelf();
    }

    public void onDestroy() {
        stopFrames();
        if (alive) {
            closing = true;
            send(false, 0);
            alive = false;
            stopping = false;
        }
        super.onDestroy();
    }
}
