package com.tb.toolbox;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsAct extends Activity {

    private static final String S = "com.android.settings";
    private static final String A = S + ".Settings$";

    // {显示名称, 完整组件名}；顺序按 AOSP 原生「设置」的分组与先后排列
    private static final String[][] ITEMS = new String[][] {
        // 网络和互联网
        { "无线和网络",        A + "WirelessSettingsActivity" },
        { "WiFi 信息",         A + "WifiInfoActivity" },
        { "流量使用",          A + "DataUsageSummaryActivity" },
        { "VPN",               A + "VpnSettingsActivity" },
        { "热点与网络共享",    A + "TetherSettingsActivity" },
        { "无线显示",          A + "WifiDisplaySettingsActivity" },
        { "无线电信息",        S + ".RadioInfo" },

        // 应用和通知
        { "应用管理",          A + "ManageApplicationsActivity" },
        { "全部应用",          A + "AllApplicationsActivity" },
        { "正在运行的服务",    A + "RunningServicesActivity" },
        { "使用情况访问",      A + "UsageAccessSettingsActivity" },
        { "应用通知",          A + "NotificationAppListActivity" },
        { "通知访问",          A + "NotificationAccessSettingsActivity" },
        { "修改系统设置",      A + "WriteSettingsActivity" },
        { "WebView 实现",      S + ".WebViewImplementation" },

        // 电池
        { "电池",              A + "PowerUsageSummaryActivity" },
        { "电池优化",          A + "HighPowerApplicationsActivity" },
        { "省电模式",          A + "BatterySaverSettingsActivity" },

        // 显示
        { "显示",              A + "DisplaySettingsActivity" },
        { "亮度与壁纸",        A + "BrightnessAndWallpaperSettingsActivity" },
        { "息屏手势",          A + "ScreenOffGesturesActivity" },

        // 声音
        { "声音",              A + "SoundSettingsActivity" },

        // 存储
        { "存储",              A + "StorageSettingsActivity" },
        { "存储用量",          A + "StorageUseActivity" },
        { "内存",              A + "MemorySettingsActivity" },

        // 安全和位置
        { "安全",              A + "SecuritySettingsActivity" },
        { "屏幕锁定",          S + ".ChooseLockGeneric" },
        { "加密",              A + "EncryptionSettingsActivity" },
        { "受信任证书",        A + "TrustedCredentialsSettingsActivity" },
        { "设备管理器",        A + "DeviceAdminSettingsActivity" },
        { "位置信息",          A + "LocationSettingsActivity" },

        // 用户和账户
        { "多用户",            A + "UserSettingsActivity" },
        { "账户",              A + "AccountSettingsActivity" },

        // 无障碍
        { "无障碍",            A + "AccessibilitySettingsActivity" },
        { "无障碍色彩校正",    A + "AccessibilityDaltonizerSettingsActivity" },
        { "字幕",              A + "CaptioningSettingsActivity" },

        // 系统
        { "语言与输入法",      A + "InputMethodAndLanguageSettingsActivity" },
        { "语言选择",          A + "LocalePickerActivity" },
        { "用户词典",          A + "UserDictionarySettingsActivity" },
        { "文字转语音",        A + "TextToSpeechSettingsActivity" },
        { "日期与时间",        A + "DateTimeSettingsActivity" },
        { "打印",              A + "PrintSettingsActivity" },
        // BBK 把这个类改成了「重置网络设置 / 恢复出厂设置」，不是 AOSP 的隐私页
        { "备份和重置(危险)",  A + "PrivacySettingsActivity" },
        // 这个 Activity 没导出，必须以 root 身份调起
        { "开发者选项(root)",  "ROOT:am start -n 'com.android.settings/.Settings$DevelopmentSettingsActivity'" },
        { "设备测试",          A + "TestingSettingsActivity" },

        // 关于本机
        { "关于本机",          A + "DeviceInfoSettingsActivity" },
        { "关于本机（扩展）",  A + "AboutSettingsExActivity" },
        { "法律信息",          A + "LegalInfoActivity" },
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 别一进来就弹输入法
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        int pad = (int) (getResources().getDisplayMetrics().density * 12);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Col.bg(this));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("设置快捷方式");
        title.setTextSize(22);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(Col.text(this));
        root.addView(title);

        int okCount = 0;
        final int[] st = new int[ITEMS.length];
        for (int i = 0; i < ITEMS.length; i++) {
            st[i] = probe(ITEMS[i][1]);
            if (st[i] == 0) okCount++;
        }

        TextView sub = new TextView(this);
        sub.setText("共 " + ITEMS.length + " 项 · 本机可用 " + okCount + " 项"
                + (okCount == ITEMS.length ? " · 点击直接跳到对应面板" : " · 灰掉的这台机器上没有"));
        sub.setTextSize(12);
        sub.setTextColor(Col.sub(this));
        sub.setPadding(0, (int) (2 * getResources().getDisplayMetrics().density), 0, pad);
        root.addView(sub);

        // ---------------- 主题色 ----------------
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout colorWrap = new LinearLayout(this);
        colorWrap.setOrientation(LinearLayout.VERTICAL);
        colorWrap.setPadding(0, 0, 0, (int) (10 * d));

        TextView colorLabel = new TextView(this);
        colorLabel.setText("主题色");
        colorLabel.setTextSize(12);
        colorLabel.setTextColor(Col.sub(this));
        colorLabel.setPadding(0, 0, 0, (int) (6 * d));
        colorWrap.addView(colorLabel);

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        final int[] palette = {0, 0xFF00796B, 0xFF1976D2, 0xFF3F51B5, 0xFF7B1FA2,
                0xFFC2185B, 0xFFD32F2F, 0xFFEF6C00, 0xFF2E7D32, 0xFF455A64};
        int curAccent = Col.accent(this);
        for (final int col : palette) {
            boolean sel = (col == curAccent);
            View sw = new View(this);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(col == 0 ? Col.sub(this) : col);
            if (sel) {
                g.setStroke((int) (2 * d), Col.text(this));
            }
            sw.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d));
            lp.setMargins(0, 0, (int) (8 * d), 0);
            sw.setLayoutParams(lp);
            sw.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Col.setAccent(SettingsAct.this, col);
                    recreate();
                }
            });
            if (colorRow.getChildCount() == 5) {
                colorWrap.addView(colorRow);
                colorRow = new LinearLayout(this);
                colorRow.setOrientation(LinearLayout.HORIZONTAL);
                colorRow.setPadding(0, (int) (6 * d), 0, 0);
            }
            colorRow.addView(sw);
        }
        if (colorRow.getChildCount() > 0) colorWrap.addView(colorRow);
        root.addView(colorWrap);

        final android.widget.EditText search = new android.widget.EditText(this);
        search.setHint("搜索设置项，如 电池 / 存储 / 显示");
        search.setHintTextColor(Col.sub(this));
        search.setTextColor(Col.text(this));
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setBackground(rounded(Col.card(this), 12));
        search.setPadding(pad, (int) (10 * getResources().getDisplayMetrics().density),
                pad, (int) (10 * getResources().getDisplayMetrics().density));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, 0, 0, (int) (8 * getResources().getDisplayMetrics().density));
        search.setLayoutParams(slp);
        root.addView(search);

        final TextView empty = new TextView(this);
        empty.setText("没有匹配的设置项");
        empty.setTextSize(13);
        empty.setTextColor(Col.sub(this));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, pad, 0, pad);
        empty.setVisibility(View.GONE);
        root.addView(empty);

        final java.util.List<Button> rows = new java.util.ArrayList<Button>();
        final java.util.List<String> names = new java.util.ArrayList<String>();

        for (int i = 0; i < ITEMS.length; i++) {
            final String name = ITEMS[i][0];
            final String comp = ITEMS[i][1];
            final int status = st[i];
            Button b = new Button(this);
            b.setText(status == 0 ? name
                    : (status == 2 ? name + "（未导出，需 root）" : name + "（本机无此项）"));
            b.setAllCaps(false);
            b.setTextSize(16);
            b.setTextColor(status == 0 ? Col.text(this) : Col.sub(this));
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setBackground(rounded(Col.card(this), 12));
            b.setPadding(pad + pad / 2, 0, pad, 0);
            b.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, (int) (6 * getResources().getDisplayMetrics().density));
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (status != 0 && !hasSu()) {
                        Toast.makeText(SettingsAct.this,
                                name + (status == 2
                                        ? "：这个面板没导出，只有 root 能打开"
                                        : "：这台机器上没有这个面板"),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    open(name, comp);
                }
            });
            root.addView(b);
            rows.add(b);
            names.add(name);
        }

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void afterTextChanged(android.text.Editable e) {
                String q = e.toString().trim();
                int shown = 0;
                for (int i = 0; i < rows.size(); i++) {
                    boolean hit = q.length() == 0 || names.get(i).toLowerCase().contains(q.toLowerCase());
                    rows.get(i).setVisibility(hit ? View.VISIBLE : View.GONE);
                    if (hit) shown++;
                }
                empty.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
            }

            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }
        });

        setContentView(Ui.wrap(this, 4, scroll));

        Col.statusBar(this);
    }


    /** 白底圆角背景 */
    private static android.graphics.drawable.GradientDrawable rounded(int color, float radiusDp) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusDp * 2f);
        return g;
    }


    /**
     * 0=本机可用；1=组件不存在；2=存在但没导出（外部应用调不动）
     * 用 PackageManager 问，比发出去撞墙靠谱，换机型也能自动降级。
     */
    private int probe(String comp) {
        if (comp.startsWith("ROOT:")) return 0;
        if (comp.indexOf('.') < 0) {
            // 只有包名：看有没有启动入口
            return getPackageManager().getLaunchIntentForPackage(comp) != null ? 0 : 1;
        }
        try {
            android.content.pm.ActivityInfo ai = getPackageManager().getActivityInfo(
                    new android.content.ComponentName("com.android.settings", comp), 0);
            return ai.exported ? 0 : 2;
        } catch (Throwable t) {
            return 1;
        }
    }

    private void open(String name, String comp) {
        if (comp.startsWith("ROOT:")) {
            runRoot(name, comp.substring(5));
            return;
        }
        // 优先走 root：BBK 把一部分面板（如「全部应用」）对普通应用封了，
        // 非 root 打开只会弹「不允许操作该界面」。有 su 就让 uid 0 去调。
        if (hasSu()) {
            runRoot(name, "am start -n '" + rootTarget(comp) + "'");
            return;
        }
        try {
            Intent it;
            if (comp.indexOf('.') < 0) {
                // 只有包名：启动其启动器入口
                it = getPackageManager().getLaunchIntentForPackage(comp);
                if (it == null) {
                    Toast.makeText(this, name + "：找不到入口", Toast.LENGTH_SHORT).show();
                    return;
                }
            } else {
                it = new Intent(Intent.ACTION_MAIN);
                // 必须用 setClassName(包名, 类名)，用 Context 版本会把包名替换成自身
                it.setClassName("com.android.settings", comp);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            startActivity(it);
        } catch (Exception e) {
            Toast.makeText(this, name + "：打不开\n" + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
        }
    }

    /** 把 "com.android.settings.Settings$X" 变成 am 认的 "com.android.settings/.Settings$X" */
    private static String rootTarget(String comp) {
        String pkg = "com.android.settings";
        if (comp.startsWith(pkg + ".")) {
            return pkg + "/." + comp.substring(pkg.length() + 1);
        }
        return comp;
    }

    /** 判断设备上有没有 su（Magisk / SuperSU 都可能放在这几个位置） */
    private static boolean hasSu() {
        String[] paths = {"/sbin/su", "/system/bin/su", "/system/xbin/su", "/su/bin/su"};
        for (String p : paths) {
            try {
                if (new java.io.File(p).exists()) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    /**
     * 用 su 执行 shell 命令（需要 Magisk 授权）。
     * 静默执行：成功不弹任何提示，只有失败才用 Toast 说明原因。
     */
    private void runRoot(final String name, final String cmd) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                    String out = readAll(p.getInputStream()).trim();
                    String errOut = readAll(p.getErrorStream()).trim();
                    int rc = p.waitFor();
                    String bad = out.length() > 0 ? out : errOut;
                    if (rc != 0 || bad.startsWith("Error") || bad.startsWith("Exception")) {
                        err = bad.length() > 0 ? bad : ("exit " + rc);
                    }
                } catch (Exception e) {
                    err = e.getClass().getSimpleName();
                }
                if (err == null || err.length() == 0) {
                    return;
                }
                final String msg = name + "：" + err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SettingsAct.this, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private static String readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.BufferedReader br =
                new java.io.BufferedReader(new java.io.InputStreamReader(in));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
