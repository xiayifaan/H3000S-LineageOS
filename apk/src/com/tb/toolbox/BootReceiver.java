package com.tb.toolbox;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!context.getSharedPreferences("batt", Context.MODE_PRIVATE).getBoolean("on", true)) return;
        Intent svc = new Intent(context, BattOverlay.class);
        try {
            // Android 8.0 起广播接收器里 startService 会抛
            // IllegalStateException: Not allowed to start service ... app is in background，
            // 直接把进程带崩、角标永远起不来（这就是 8+ 上角标「直接消失」的真因）。
            // 8+ 必须用 startForegroundService，服务里 5 秒内 startForeground 即可。
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc);
            else context.startService(svc);
        } catch (Throwable t) {
            Log.e("tbBatt", "start overlay failed: " + t);
        }
    }
}
