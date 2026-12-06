package com.tb.toolbox;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.IBinder;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 在状态栏右侧画一个「电量百分比」小角标。
 * 用 TYPE_SYSTEM_OVERLAY（层级高于状态栏），不可触摸、不抢焦点。
 */
public class BattOverlay extends Service {

    private static final String TAG = "BattOverlay";
    private static final String PREF = "batt";

    // 默认位置（可在应用里调，存 SharedPreferences 的 pos_x / pos_y / pos_left）
    static final int DEF_X_DP = 110;    // 短文本离边缘的距离（右边：避开电池图标）
    static final int DEF_Y_DP = 4;
    // 长文本往左多让出的距离（只有贴右边才需要）
    private static final int EXTRA_MID_DP = 68;
    private static final int EXTRA_LONG_DP = 86;
    private static final int TEXT_SIZE_SP = 11;

    private WindowManager wm;
    private TextView tv;
    private WindowManager.LayoutParams lp;
    private boolean added = false;
    private BroadcastReceiver batteryReceiver;

    private int pct = -1;
    private int status = -1;
    private int plugged = 0;

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable makeBg(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(4));
        return bg;
    }

    private int posX() {
        return getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("pos_x", DEF_X_DP);
    }

    private int posY() {
        return getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("pos_y", DEF_Y_DP);
    }

    private boolean posLeft() {
        // 角标固定贴在屏幕左侧，不再提供左右切换（v1.4.4）
        return true;
    }

    private boolean showSource() {
        SharedPreferences sp = getSharedPreferences(PREF, Context.MODE_PRIVATE);
        return sp.getBoolean("src", true);
    }

    /** 充电来源的中文名；识别不出就给空串（退化成「充电中」） */
    private String sourceName() {
        if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) return "交流电源";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_USB) != 0) return "USB";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) return "无线";
        return "";
    }

    private void render() {
        if (pct < 0) return;
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100;

        // 位置只由用户的 pos_x/pos_y 决定：充电和放电用同一个锚点，
        // 文字变长只朝远离屏幕边缘的方向长，不再额外补偿（否则切换状态会“跳”）。
        if (full) {
            // 满电不是"正在充电"，底色回到普通黑，免得 100% 还一片绿
            tv.setText(pct + "%-已充满");
            tv.setBackground(makeBg(0xCC000000));
            shiftX(0);
        } else if (charging) {
            String src = showSource() ? sourceName() : "";
            String label = (src.length() > 0 ? src + "充电中" : "充电中");
            tv.setText(pct + "%-" + label);
            tv.setBackground(makeBg(0xCC1E8E3E));
            shiftX(0);
        } else {
            // 用电池供电：≤10% 红、≤20% 黄（充电时永远走上面的绿）
            tv.setText(pct + "%");
            if (pct <= 10) {
                tv.setBackground(makeBg(0xCCD32F2F));
            } else if (pct <= 20) {
                tv.setBackground(makeBg(0xCCE0A100));
            } else {
                tv.setBackground(makeBg(0xCC000000));
            }
            shiftX(0);
        }
    }

    /** v1.0.1 之前默认 46dp，长文本会压到信号图标上；老用户一次性迁到 110dp */
    private void migratePos() {
        SharedPreferences p = getSharedPreferences("batt", MODE_PRIVATE);
        if (p.contains("pos_mig")) return;
        p.edit().putInt("pos_x", DEF_X_DP).putBoolean("pos_mig", true).apply();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        migratePos();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(5), dp(1), dp(5), dp(2));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC000000);
        bg.setCornerRadius(dp(4));
        tv.setBackground(bg);

        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (level < 0 || scale <= 0) return;
                pct = level * 100 / scale;
                render();
            }
        };
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        // 前台服务，避免被 BBK 的后台清理（OvumBackgroundKiller）杀掉
        try {
            android.app.Notification.Builder b = new android.app.Notification.Builder(this)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                    .setContentTitle("电量角标")
                    .setContentText("正在状态栏显示电量")
                    .setOngoing(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                nm.createNotificationChannel(new android.app.NotificationChannel(
                        "batt", "电量角标", android.app.NotificationManager.IMPORTANCE_MIN));
                b.setChannelId("batt");
            }
            startForeground(1, b.build());
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed: " + t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!added) addView();
        // 设置页改完开关后，发一个 refresh 让角标立刻按新格式重画
        if (intent != null && "refresh".equals(intent.getAction())) {
            render();
        }
        if (intent != null && "stop".equals(intent.getAction())) {
            stopSelf();
        }
        return START_STICKY;
    }

    private void shiftX(int extraDp) {
        if (lp == null || !added) return;
        boolean left = posLeft();
        int g = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
        int nx = dp(posX() + (left ? 0 : extraDp));
        int ny = baseY();
        // 三个都要比：原来只比 x，导致只拖「上下」时被这句 return 吃掉
        if (lp.gravity == g && lp.x == nx && lp.y == ny) return;
        lp.gravity = g;
        lp.x = nx;
        lp.y = ny;
        try {
            wm.updateViewLayout(tv, lp);
        } catch (Throwable t) {
            Log.e(TAG, "updateViewLayout failed: " + t);
        }
    }

    private void addView() {
        // Android 8.0 起 TYPE_SYSTEM_OVERLAY(2006) 被禁用（窗口加上去会被系统直接移除，
        // 表现为「角标直接消失」）。8.0+ 只能走 TYPE_APPLICATION_OVERLAY(2038)，
        // 而它永远在状态栏下面，所以往下让出一个状态栏高度，至少能看见数字。
        boolean legacy = android.os.Build.VERSION.SDK_INT < 26;
        int type = legacy ? WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (posLeft() ? Gravity.LEFT : Gravity.RIGHT);
        lp.x = dp(posX());
        lp.y = baseY();
        try {
            wm.addView(tv, lp);
            added = true;
            render();
        } catch (Throwable t) {
            Log.e(TAG, "addView failed: " + t);
        }
    }

    /** 8.0+ 的悬浮窗压在状态栏下面，需要整体下移一个状态栏高度才不被挡住。 */
    private int baseY() {
        if (android.os.Build.VERSION.SDK_INT < 26) return dp(posY());
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int sb = id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
        return dp(posY()) + sb;
    }

    private void removeView() {
        if (added) {
            try {
                wm.removeView(tv);
            } catch (Throwable t) {
                Log.e(TAG, "removeView failed: " + t);
            }
            added = false;
        }
    }

    @Override
    public void onDestroy() {
        removeView();
        try {
            unregisterReceiver(batteryReceiver);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
