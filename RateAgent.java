package local.motostack.lsp;

/** 刷新率档位与各档静置时间表（秒）。 */
final class RateAgent {
    static final int[] rates = {144, 120, 90, 60, 30, 24};
    static final int[][] times = {
            {0, 1, 2, 4, 6, 8},
            {0, 2, 3, 5, 8, 12},
            {0, 4, 6, 10, 14, 20},
    };

    static boolean chat(String pkg) {
        return "com.tencent.mobileqq".equals(pkg) || "com.tencent.mm".equals(pkg)
            || "com.alibaba.android.rimet".equals(pkg) || "com.tencent.tim".equals(pkg)
            || "com.tencent.wework".equals(pkg) || "com.ss.android.lark".equals(pkg);
    }
    static int floor(long ms,int p,boolean paused,boolean media,boolean chat) {
        if(paused)return 0;
        int i=rates.length-1;
        while(i>0 && ms<times[p][i]*1000L)i--;
        return media||chat?Math.max(60,rates[i]):rates[i];
    }
    static final class Motion {
        private long lastStamp,previousChange=-1000,holdUntil,ignoreUntil;
        void switched(long now){
            // The mode switch itself can submit frames. Don't count them as animation.
            ignoreUntil=now+240;
            previousChange=-1000;
        }
        boolean active(long now,long stamp){
            if(stamp>0 && stamp!=lastStamp){
                if(lastStamp>0 && now>=ignoreUntil){
                    if(now-previousChange<=145)holdUntil=now+950;
                    previousChange=now;
                }
                lastStamp=stamp;
            }
            return now<holdUntil;
        }
    }
    private RateAgent() {}
}
