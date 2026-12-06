package com.tb.toolbox;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 电量角标的主界面。
 * 版本命名规则：versionName 用主线.修订（10.1），versionCode = 主线*100 + 修订*10（1010）。
 */
public class BattAct extends Activity {

    // 配色按白天/夜间在 onCreate 里取
    private int C_BG, C_CARD, C_MAIN, C_TEXT, C_SUB, C_OK, C_WARN, C_GOLD;


    public static final String VERSION = "10.1";

    private static final String PREF = "batt";
    private static final int C_MAIN_D = 0xFF00574B;
    private TextView bigPct;
    private TextView bigState;
    private GradientDrawable previewBg;
    private TextView permValue;
    private TextView stateValue;

    private BroadcastReceiver rx;

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundStroke(int color, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = round(color, radiusDp);
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    /** 白底圆角卡片 */
    private LinearLayout card(int padDp) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(C_CARD, 14));
        c.setElevation(dp(2));
        c.setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp));
        return c;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int topMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(topMarginDp);
        return p;
    }

    private SharedPreferences sp() {
        return getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private boolean canOverlay() {
        if (Build.VERSION.SDK_INT >= 23) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private Button btnOn, btnOff;

    private void colors() {
        C_BG = Col.bg(this);
        C_CARD = Col.card(this);
        C_MAIN = Col.main(this);
        C_TEXT = Col.text(this);
        C_SUB = Col.sub(this);
        C_OK = Col.ok(this);
        C_WARN = Col.warn(this);
        C_GOLD = 0xFFE0A100;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        colors();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));

        // ---- 标题 ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("电池");
        title.setTextSize(23);
        title.setTextColor(C_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(head, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0));

        // ---- 预览卡：跟状态栏角标同色同字 ----
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setGravity(Gravity.CENTER);
        previewBg = round(C_MAIN, 14);
        preview.setBackground(previewBg);
        preview.setPadding(dp(18), dp(20), dp(18), dp(20));

        bigPct = new TextView(this);
        bigPct.setTextSize(46);
        bigPct.setTextColor(Color.WHITE);
        bigPct.setTypeface(Typeface.DEFAULT_BOLD);
        bigPct.setGravity(Gravity.CENTER);
        preview.addView(bigPct);

        bigState = new TextView(this);
        bigState.setTextSize(14);
        bigState.setTextColor(0xE6FFFFFF);
        bigState.setGravity(Gravity.CENTER);
        preview.addView(bigState, lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 6));

        TextView cap = new TextView(this);
        cap.setText("状态栏右上角就是这个样式");
        cap.setTextSize(11);
        cap.setTextColor(0x99FFFFFF);
        cap.setGravity(Gravity.CENTER);
        preview.addView(cap, lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 10));

        root.addView(preview, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 16));

        // ---- 状态卡 ----
        LinearLayout info = card(16);
        info.addView(infoRow("悬浮窗权限", true), lp(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0));
        View div = new View(this);
        div.setBackgroundColor(0x1A000000);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(10);
        divLp.bottomMargin = dp(10);
        info.addView(div, divLp);
        info.addView(infoRow("角标状态", false), lp(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0));
        root.addView(info, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        // ---- 主按钮行 ----
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);

        Button on = new Button(this);
        on.setText("开启角标");
        on.setTextSize(15);
        on.setTextColor(Color.WHITE);
        on.setAllCaps(false);
        on.setBackground(round(C_MAIN, 12));
        btnOn = on;
        on.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                enable(true);
            }
        });
        LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(0,
                dp(46), 1f);
        onLp.rightMargin = dp(6);
        btns.addView(on, onLp);

        Button off = new Button(this);
        off.setText("关闭角标");
        off.setTextSize(15);
        off.setTextColor(C_MAIN);
        off.setAllCaps(false);
        off.setBackground(roundStroke(C_CARD, 12, 0xFFB9C9C6, 1));
        btnOff = off;
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                enable(false);
            }
        });
        LinearLayout.LayoutParams offLp = new LinearLayout.LayoutParams(0,
                dp(46), 1f);
        offLp.leftMargin = dp(6);
        btns.addView(off, offLp);

        root.addView(btns, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 16));

        // ---- 设置卡：充电来源开关 ----
        LinearLayout opts = card(16);

        CheckBox src = new CheckBox(this);
        src.setText("显示充电来源");
        src.setTextSize(15);
        src.setTextColor(C_TEXT);
        src.setChecked(sp().getBoolean("src", true));
        src.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = ((CheckBox) v).isChecked();
                sp().edit().putBoolean("src", on).apply();
                try {
                    startService(new Intent(BattAct.this, BattOverlay.class).setAction("refresh"));
                } catch (Throwable ignored) {
                }
                // 预览卡同步刷新
                try {
                    updatePreview(registerReceiver(null,
                            new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
                } catch (Throwable ignored) {
                }
                Toast.makeText(BattAct.this, on ? "已显示充电来源" : "只显示「充电中」",
                        Toast.LENGTH_SHORT).show();
            }
        });
        opts.addView(src);

        TextView srcHint = new TextView(this);
        srcHint.setText("开启后充电时显示「交流电源 / USB / 无线」，关闭只显示「充电中」。");
        srcHint.setTextSize(12);
        srcHint.setTextColor(C_SUB);
        srcHint.setPadding(dp(2), 0, dp(2), dp(12));
        opts.addView(srcHint);


        root.addView(opts, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        // ---- 位置卡 ----
        LinearLayout pos = card(16);

        TextView posTitle = new TextView(this);
        posTitle.setText("角标位置");
        posTitle.setTextSize(15);
        posTitle.setTextColor(C_TEXT);
        pos.setPadding(dp(16), dp(14), dp(16), dp(14));
        pos.addView(posTitle);

        final TextView posVal = new TextView(this);
        posVal.setTextSize(12);
        posVal.setTextColor(C_SUB);
        posVal.setPadding(dp(2), dp(2), dp(2), dp(8));
        pos.addView(posVal);

        android.widget.SeekBar sx = new android.widget.SeekBar(this);
        sx.setMax(220);
        sx.setProgress(sp().getInt("pos_x", BattOverlay.DEF_X_DP));
        pos.addView(sx);

        TextView labX = new TextView(this);
        labX.setText("距左边（越大越往右）");
        labX.setTextSize(12);
        labX.setTextColor(C_SUB);
        labX.setPadding(dp(2), 0, dp(2), dp(10));
        pos.addView(labX);

        android.widget.SeekBar sy = new android.widget.SeekBar(this);
        sy.setMax(40);
        sy.setProgress(sp().getInt("pos_y", BattOverlay.DEF_Y_DP));
        pos.addView(sy);

        TextView labY = new TextView(this);
        labY.setText("距顶部（越大越往下）");
        labY.setTextSize(12);
        labY.setTextColor(C_SUB);
        labY.setPadding(dp(2), 0, dp(2), dp(10));
        pos.addView(labY);

        TextView reset = new TextView(this);
        reset.setText("恢复默认位置");
        reset.setTextSize(14);
        reset.setTextColor(C_MAIN);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, dp(10), 0, dp(10));
        reset.setBackground(roundStroke(Col.soft(this), 10, Col.line(this), 1));
        pos.addView(reset);

        final Runnable apply = new Runnable() {
            public void run() {
                sp().edit()
                        .putInt("pos_x", sx.getProgress())
                        .putInt("pos_y", sy.getProgress())
                        .putBoolean("pos_left", true)
                        .apply();
                posVal.setText("当前位置：距左边 " + sx.getProgress() + "dp / 距顶部 "
                        + sy.getProgress() + "dp");
                try {
                    startService(new Intent(BattAct.this, BattOverlay.class).setAction("refresh"));
                } catch (Throwable ignored) {
                }
            }
        };
        posVal.setText("当前位置：距左边 " + sx.getProgress() + "dp / 距顶部 "
                + sy.getProgress() + "dp");

        android.widget.SeekBar.OnSeekBarChangeListener sl =
                new android.widget.SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(android.widget.SeekBar sb, int v, boolean fromUser) {
                        if (fromUser) apply.run();
                    }

                    public void onStartTrackingTouch(android.widget.SeekBar sb) {
                    }

                    public void onStopTrackingTouch(android.widget.SeekBar sb) {
                    }
                };
        sx.setOnSeekBarChangeListener(sl);
        sy.setOnSeekBarChangeListener(sl);

        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sx.setProgress(BattOverlay.DEF_X_DP);
                sy.setProgress(BattOverlay.DEF_Y_DP);
                apply.run();
                Toast.makeText(BattAct.this, "已恢复默认位置", Toast.LENGTH_SHORT).show();
            }
        });

        root.addView(pos, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        // ---- 页脚 ----
        TextView hint = new TextView(this);
        hint.setTextSize(12);
        hint.setTextColor(C_SUB);
        hint.setLineSpacing(dp(3), 1f);
        hint.setText((android.os.Build.VERSION.SDK_INT >= 26
                ? "Android 8+ 不允许第三方盖住状态栏，角标会自动落在状态栏下方，不可点击。\n"
                : "角标画在状态栏右上角，层级高于状态栏，不可点击。\n")
                + "开机后自动开启（需允许悬浮窗权限）。");
        root.addView(hint, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 18));

        // 小屏 / 大字号时内容可能超出，统一套一层 ScrollView
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        root.setBackgroundColor(Color.TRANSPARENT);
        sv.addView(root, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        setContentView(Ui.wrap(this, 5, sv));
        Col.statusBar(this);

        // 电池广播：刷新预览卡
        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updatePreview(intent);
            }
        };
        registerReceiver(rx, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        refresh();

        // 用 am start 触发时也能顺带把角标拉起来
        if (sp().getBoolean("on", true) && canOverlay()) {
            try {
                startService(new Intent(this, BattOverlay.class));
            } catch (Throwable ignored) {
            }
        }
    }

    /** 一行「标签 —— 值」，first=true 时创建权限行 */
    private LinearLayout infoRow(String label, boolean first) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextSize(15);
        k.setTextColor(C_TEXT);
        row.addView(k, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setTextSize(15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(v);
        if (first) {
            permValue = v;
        } else {
            stateValue = v;
        }
        return row;
    }

    private void updatePreview(Intent it) {
        if (it == null || bigPct == null) return;
        int level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int plugged = it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (level < 0 || scale <= 0) return;
        int pct = level * 100 / scale;

        bigPct.setText(pct + "%");

        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100;

        String src = "";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) src = "交流电源";
        else if ((plugged & BatteryManager.BATTERY_PLUGGED_USB) != 0) src = "USB";
        else if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) src = "无线";
        // 预览要和角标一致：关掉「显示充电来源」时只说「充电中」
        if (!sp().getBoolean("src", true)) src = "";

        if (full) {
            bigState.setText(src.length() > 0 ? src + " · 已充满" : "已充满");
            // 和状态栏角标保持一致：充满是黑底，不是绿
            previewBg.setColor(0xFF111111);
        } else if (charging) {
            bigState.setText(src.length() > 0 ? src + " 充电中" : "充电中");
            previewBg.setColor(C_OK);
        } else {
            bigState.setText(pct <= 10 ? "电量偏低" : (pct <= 20 ? "电量不足" : "正在使用电池"));
            previewBg.setColor(pct <= 10 ? C_WARN : (pct <= 20 ? C_GOLD : C_MAIN));
        }
    }

    /** 当前生效的那个按钮填色，另一个描边；否则关掉以后“开启”还是深色，看着像没关 */
    private void paintBtns() {
        if (btnOn == null || btnOff == null) return;
        boolean on = sp().getBoolean("on", true);
        tint(btnOn, on);
        tint(btnOff, !on);
    }

    private void tint(Button b, boolean active) {
        b.setBackground(active
                ? round(C_MAIN, 12)
                : roundStroke(C_CARD, 12, Col.line(this), 1));
        b.setTextColor(active ? Color.WHITE : C_MAIN);
    }

    private void enable(boolean on) {
        sp().edit().putBoolean("on", on).apply();
        if (on) {
            if (!canOverlay()) {
                Toast.makeText(this, "请先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable ignored) {
                }
                return;
            }
            startService(new Intent(this, BattOverlay.class));
            Toast.makeText(this, "角标已开启", Toast.LENGTH_SHORT).show();
        } else {
            stopService(new Intent(this, BattOverlay.class));
            Toast.makeText(this, "角标已关闭", Toast.LENGTH_SHORT).show();
        }
        refresh();
    }

    private void refresh() {
        boolean perm = canOverlay();
        boolean on = sp().getBoolean("on", true);
        if (permValue != null) {
            permValue.setText(perm ? "已允许" : "未授予");
            permValue.setTextColor(perm ? C_OK : C_WARN);
        }
        if (stateValue != null) {
            stateValue.setText(on ? "运行中" : "已关闭");
            stateValue.setTextColor(on ? C_OK : C_SUB);
        }
        paintBtns();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        refresh();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(rx);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
