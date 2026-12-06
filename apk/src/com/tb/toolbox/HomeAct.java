package com.tb.toolbox;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MenuItem;
import android.widget.PopupMenu;
import android.widget.Toast;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.List;

/** 首页：设备概览 */
public class HomeAct extends Activity {

    // 配色按白天/夜间在 onCreate 里取
    private int C_BG, C_CARD, C_MAIN, C_TEXT, C_SUB, C_OK, C_WARN;

    private LinearLayout root;
    private final Handler h = new Handler();
    private boolean registered;

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            fill();
        }
    };

    private void colors() {
        C_BG = Col.bg(this);
        C_CARD = Col.card(this);
        C_MAIN = Col.main(this);
        C_TEXT = Col.text(this);
        C_SUB = Col.sub(this);
        C_OK = Col.ok(this);
        C_WARN = Col.warn(this);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        colors();
        ScrollView sc = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setPadding(dp(16), dp(14), dp(16), dp(18));
        // 卡片有圆角和阴影，父容器默认会把边角裁掉
        root.setClipChildren(false);
        root.setClipToPadding(false);
        sc.addView(root);
        setContentView(Ui.wrap(this, 0, sc));
        Col.statusBar(this);
        askLocation();
        registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        registered = true;
        fill();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        if (!registered) {
            registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            registered = true;
        }
        fill();
        h.postDelayed(tick, 2000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(tick);
        if (registered) {
            try {
                unregisterReceiver(battery);
            } catch (Throwable ignored) {
            }
            registered = false;
        }
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            fill();
            h.postDelayed(this, 2000);
        }
    };


    /** Android 10+ 没有定位权限就读不到 WLAN 名称，这里统一要一次 */
    private void askLocation() {
        if (android.os.Build.VERSION.SDK_INT < 23) return;
        try {
            if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            requestPermissions(new String[]{
                    android.Manifest.permission.ACCESS_FINE_LOCATION
            }, 1);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------

    private void fill() {
        root.removeAllViews();

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("系统工具箱");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        headRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // 电源键在左，版本号占最右
        PowerView power = new PowerView(this, C_TEXT);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(24), dp(24));
        plp.setMargins(0, 0, dp(10), 0);
        power.setLayoutParams(plp);
        power.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showPowerMenu(v);
            }
        });
        headRow.addView(power);

        TextView ver = new TextView(this);
        ver.setText("v" + verName());
        ver.setTextSize(12);
        ver.setTextColor(C_SUB);
        headRow.addView(ver);
        root.addView(headRow);

        TextView sub = new TextView(this);
        String manu = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String who;
        if (model.toUpperCase().startsWith(manu.toUpperCase()) || manu.length() == 0) {
            who = model;
        } else {
            who = (manu + " " + model).trim();
        }
        sub.setText(who + " · Android " + Build.VERSION.RELEASE
                + " · API " + android.os.Build.VERSION.SDK_INT);
        sub.setTextSize(12);
        sub.setTextColor(C_SUB);
        sub.setPadding(0, dp(2), 0, dp(12));
        root.addView(sub);

        // 电池 + CPU
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setClipChildren(false);
        r1.addView(card("电池", batteryLines()), weight());
        r1.addView(space(18));
        View cpuCard = card("处理器", cpuLines());
        cpuCard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(HomeAct.this, CpuAct.class));
                overridePendingTransition(R.anim.in_right, R.anim.out_left);
            }
        });
        r1.addView(cpuCard, weight());
        root.addView(r1);
        root.addView(gapV(20));

        // 内存 + 存储
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setClipChildren(false);
        r2.addView(card("内存", memLines()), weight());
        r2.addView(space(18));
        r2.addView(card("存储", storeLines()), weight());
        root.addView(r2);
        root.addView(gapV(20));

        // 屏幕 + 网络
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.setClipChildren(false);
        r3.addView(card("屏幕", screenLines()), weight());
        r3.addView(space(18));
        r3.addView(card("网络", netLines()), weight());
        root.addView(r3);
        root.addView(gapV(20));

        // 系统信息
        // 系统信息；「Android 版本」那一行可点，拉起安卓彩蛋
        View sysCard = cardList("系统", sysLines());
        root.addView(sysCard);

        // 环境检测：只在发现问题时出现
        String[] env = envLines();
        root.addView(gapV(20));
        root.addView(cardList("环境检测", env));
    }

    private String[] batteryLines() {
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return new String[]{"读不到电池信息"};
        int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int pl = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        int v = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        int pct = sc > 0 ? lv * 100 / sc : -1;
        String state;
        if (st == BatteryManager.BATTERY_STATUS_CHARGING) state = "充电中";
        else if (st == BatteryManager.BATTERY_STATUS_FULL) state = "已充满";
        else if (st == BatteryManager.BATTERY_STATUS_DISCHARGING) state = "放电中";
        else if (st == BatteryManager.BATTERY_STATUS_NOT_CHARGING) state = "未充电";
        else state = "未知";
        String src = pl == 0 ? "" : (pl == 2 ? " · USB" : (pl == 1 ? " · 交流" : " · 无线"));
        return new String[]{
                big(pct + "%"),
                state + src,
                "温度 " + (t / 10.0f) + "℃ · "
                        + String.format(java.util.Locale.US, "%.2fV", v / 1000f)
        };
    }

    private String[] cpuLines() {
        int cores = Runtime.getRuntime().availableProcessors();
        return new String[]{
                big(cores + " 核"),
                cpuName(),
                "点击查看每核频率与负载 ›"
        };
    }

    /** 处理器型号：优先 /proc/cpuinfo 的 Hardware/model name，退 Build 字段，最后频率上限 */
    static String cpuName() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"));
            String line;
            String hw = null, model = null;
            while ((line = r.readLine()) != null) {
                int i = line.indexOf(':');
                if (i < 0) continue;
                String k = line.substring(0, i).trim().toLowerCase();
                String val = line.substring(i + 1).trim();
                if (val.length() == 0) continue;
                if (k.equals("hardware")) hw = val;
                else if (k.equals("model name")) model = val;
            }
            r.close();
            if (hw != null && hw.length() > 0) return titleChip(hw);
            if (model != null && model.length() > 0) return titleChip(model);
        } catch (Throwable ignored) {
        }
        String board = (Build.BOARD + " " + Build.HARDWARE).trim();
        if (board.length() > 0) return titleChip(board);
        return "未知处理器";
    }

    /** 电源键菜单：关机 / 重启（都要 root） */
    private void showPowerMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "关机");
        m.getMenu().add(0, 2, 1, "重启");
        m.getMenu().add(0, 3, 2, "重启到 Recovery");
        m.getMenu().add(0, 4, 3, "重启到 Bootloader");
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem item) {
                String c, w;
                switch (item.getItemId()) {
                    case 1:
                        c = "reboot -p";
                        w = "关机";
                        break;
                    case 3:
                        c = "reboot recovery";
                        w = "重启到 Recovery";
                        break;
                    case 4:
                        c = "reboot bootloader";
                        w = "重启到 Bootloader";
                        break;
                    default:
                        c = "reboot";
                        w = "重启";
                        break;
                }
                final String cmd = c;
                final String what = w;
                new AlertDialog.Builder(HomeAct.this)
                        .setTitle("确认" + what)
                        .setMessage("马上" + what + "，没保存的东西会丢。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton(what, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                runSu(cmd, what);
                            }
                        })
                        .show();
                return true;
            }
        });
        m.show();
    }

    private boolean hasSu() {
        String[] paths = {"/sbin/su", "/system/bin/su", "/system/xbin/su", "/su/bin/su"};
        for (String p : paths) {
            if (new java.io.File(p).exists()) return true;
        }
        return false;
    }

    private void runSu(String cmd, String what) {
        if (!hasSu()) {
            Toast.makeText(this, "本机没有 su，" + what + "需要 root", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            Toast.makeText(this, what + "…", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, what + "失败：" + t.getClass().getSimpleName(), Toast.LENGTH_SHORT).show();
        }
    }

    /** 给其他页面复用的静态入口 */
    static String cpuNameOf() {
        return cpuName();
    }

    static String bitsOf() {
        return bits();
    }

    /** 主 ABI 是 64 位就显示「64 位」，否则「32 位」 */
    /** 版本名（manifest 的 versionName） */
    private String verName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    /** 把 2018-05-05 变成 2018年05月05日 */
    private String patchDate() {
        String raw = Build.VERSION.SDK_INT >= 23 ? Build.VERSION.SECURITY_PATCH : "";
        if (raw == null || raw.length() == 0) return "未知";
        String[] p = raw.split("-");
        if (p.length != 3) return raw;
        try {
            return p[0] + "年" + p[1] + "月" + p[2] + "日";
        } catch (Throwable t) {
            return raw;
        }
    }

    /**
     * SELinux 当前模式。取数顺序（越靠前越准）：
     * 1) /sys/fs/selinux/enforce —— selinuxfs 里的真值，但 Android 8+ 的 untrusted_app 常被策略挡住读不了；
     * 2) getenforce 命令 —— 少数 ROM 允许 app 执行；
     * 3) ro.boot.selinux —— 只有开机时的默认值，值是字符串 enforcing/permissive（不是 1/0），
     *    所以显示时标注「开机默认」，免得跟运行时状态混淆。
     *
     * 注意：不要用反射调 android.os.SELinux.isSELinuxEnforced()。
     * 在 EMUI 12 上它读不到 selinuxfs 时不抛异常而是返回 false，
     * 结果把 Enforcing 的机器误报成 Permissive（v1.1.1 就踩了这个坑）。
     */
    // ---------------- 环境检测 ----------------

    private static long sEnvAt = 0L;
    private static String[] sEnvCache = new String[0];

    /** 环境检测清单：每行前面带 ✓ 或 ✗，全部项目都列出来 */
    private String[] envLines() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (sEnvAt != 0L && now - sEnvAt < 30000L) return sEnvCache;

        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        try {
            // 1) su 二进制
            String[] suPaths = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
                    "/data/local/su", "/data/local/bin/su", "/data/local/tmp/su",
                    "/debug_ramdisk/su"};
            String suHit = null;
            for (int i = 0; i < suPaths.length; i++) {
                if (fileExists(suPaths[i])) {
                    suHit = suPaths[i];
                    break;
                }
            }
            // 1) 能不能真提权（有 su 文件也可能调用失败：SELinux 拦了 / su 是假货）
            String probe = suHit == null ? null : ShellRunner.exec("id");
            boolean rootOk = probe != null && probe.indexOf("uid=0") >= 0;

            // 2) root 管理器：先查已安装的管理器应用，再查守护进程 / 模块目录
            String mgr = rootManagerApp();
            boolean magiskd = "running".equals(prop("init.svc.magiskd"));
            boolean ksud = "running".equals(prop("init.svc.ksud"));
            boolean modDir = fileExists("/data/adb/modules") || fileExists("/data/adb/magisk");
            boolean noMgr = mgr == null && !magiskd && !ksud && !modDir;
            StringBuilder bad2 = new StringBuilder();
            if (mgr != null) {
                bad2.append("已装 ").append(mgr).append(" App");
                if (suHit == null) bad2.append("（仅前端，未获 root）");
            }
            if (magiskd) bad2.append(bad2.length() > 0 ? "，" : "").append("magiskd 在运行");
            if (ksud) bad2.append(bad2.length() > 0 ? "，" : "").append("ksud 在运行");
            if (modDir) bad2.append(bad2.length() > 0 ? "，" : "").append("/data/adb 模块目录存在");

            // root 三态：有权限=绿勾；有管理器却没权限=红叉（配置异常）；本来就没 root=灰线（正常）
            if (rootOk) {
                line(out, true, "root 权限：可用（" + suHit + "）", "");
            } else if (mgr != null) {
                line(out, false, "", "root 权限：无（已装 " + mgr + "，但 su 调不起来）");
            } else {
                out.add("— root 权限：无（这台机器本来没 root，属正常）");
            }
            if (suHit != null && !rootOk) {
                out.add("— 发现 su 文件：" + suHit + "（调用拿不到 uid=0）");
            }
            line(out, noMgr, "未发现 root 管理器", "root 管理器：" + bad2.toString());

            // 3) SELinux
            boolean permissive = selinuxMode().indexOf("宽容") >= 0;
            line(out, !permissive, "SELinux 强制模式", "SELinux 宽容模式");

            // 4) 调试环境
            boolean dbg = "1".equals(prop("ro.debuggable"));
            line(out, !dbg, "系统为量产构建（ro.debuggable=0）",
                    "系统为可调试构建（ro.debuggable=1）");

            // 5) 构建标签
            String tags = prop("ro.build.tags");
            line(out, "release-keys".equals(tags), "release-keys 构建", "构建标签为 " + tags);

            // 6) 引导校验
            String vb = prop("ro.boot.verifiedbootstate");
            if (vb == null || vb.length() == 0) {
                line(out, false, "", "引导校验 无信息（系统未上报 verifiedbootstate）");
            } else {
                line(out, "green".equalsIgnoreCase(vb), "引导校验 green（已校验）",
                        "引导校验 " + vb + "（未通过校验）");
            }

            // 7) Bootloader 锁定：三个来源投票，避免单一 prop 缺失时误判
            //    ro.boot.flash.locked   1 锁 / 0 解
            //    ro.boot.verifiedbootstate  green 锁；orange/yellow/red 解
            //    ro.secureboot.lockstate  MTK 平台专有，locked / unlocked
            String flashLocked = prop("ro.boot.flash.locked");
            String mtkLock = prop("ro.secureboot.lockstate");
            String vbDevice = prop("ro.boot.vbmeta.device_state");
            int vote = 0;
            StringBuilder ev = new StringBuilder();
            if ("green".equalsIgnoreCase(vb)) {
                vote++;
                ev.append("verifiedbootstate=green ");
            } else if (vb != null && vb.length() > 0) {
                vote--;
                ev.append("verifiedbootstate=").append(vb).append(" ");
            }
            if ("1".equals(flashLocked)) {
                vote++;
                ev.append("flash.locked=1 ");
            } else if ("0".equals(flashLocked)) {
                vote--;
                ev.append("flash.locked=0 ");
            }
            if ("locked".equalsIgnoreCase(mtkLock)) {
                vote++;
                ev.append("secureboot=locked ");
            } else if ("unlocked".equalsIgnoreCase(mtkLock)) {
                vote--;
                ev.append("secureboot=unlocked ");
            }
            if ("locked".equalsIgnoreCase(vbDevice)) {
                vote++;
                ev.append("vbmeta=locked ");
            } else if ("unlocked".equalsIgnoreCase(vbDevice)) {
                vote--;
                ev.append("vbmeta=unlocked ");
            }
            if (vote > 0) {
                line(out, true, "Bootloader 已锁定（" + ev.toString().trim() + "）", "");
            } else if (vote < 0) {
                line(out, false, "", "Bootloader 已解锁（" + ev.toString().trim() + "）");
            } else {
                line(out, false, "", "Bootloader 状态未知：系统没导出 verifiedbootstate / "
                        + "flash.locked / secureboot / vbmeta（可用 fastboot getvar unlocked 确认）");
            }

            // 8) /system 只读
            boolean rw = mountRw("/system");
            line(out, !rw, "/system 只读挂载", "/system 可写挂载");

            // 9) 是否被调试器跟踪
            String tracer = procField("/proc/self/status", "TracerPid:");
            line(out, "0".equals(tracer) || tracer.length() == 0, "未被 ptrace 跟踪",
                    "被 ptrace 跟踪（TracerPid=" + tracer + "）");

            // 10) Seccomp
            String seccomp = procField("/proc/self/status", "Seccomp:");
            boolean secOff = "0".equals(seccomp);
            line(out, !secOff, "Seccomp 已启用", "Seccomp 未启用");

            // 11) Hook 框架
            boolean xposed = false;
            try {
                Class.forName("de.robv.android.xposed.XposedBridge");
                xposed = true;
            } catch (Throwable ignored) {
            }
            if (fileExists("/system/framework/XposedBridge.jar")) xposed = true;
            line(out, !xposed, "未检出 Xposed 类框架", "检出 Xposed / LSPosed");

            // 12) 可疑端口
            String tcp = readSys("/proc/net/tcp");
            boolean frida = tcp != null && tcp.indexOf(":69A2") >= 0;
            boolean netAdb = tcp != null && tcp.indexOf(":15B3") >= 0;
            String bad = (frida ? "Frida 27042 " : "") + (netAdb ? "网络 ADB 5555" : "");
            line(out, bad.length() == 0, "无暴露的调试端口", "端口在监听：" + bad.trim());
        } catch (Throwable ignored) {
        }

        sEnvCache = out.toArray(new String[0]);
        sEnvAt = android.os.SystemClock.elapsedRealtime();
        return sEnvCache;
    }

    /** 已安装的 root 管理器（显示成常用名）；没装返回 null
     *  这些包名必须在 manifest 的 <queries> 里声明，否则 Android 11+ 一律看不到 */
    private String rootManagerApp() {
        String[] pkgs = {"com.topjohnwu.magisk", "io.github.vvb2060.magisk",
                "com.sukisu.ultra", "com.sukisu.nova", "me.weishu.kernelsu", "com.rifsxd.ksunext",
                "me.bmax.apatch", "eu.chainfire.supersu", "com.noshufou.android.su",
                "com.koushikdutta.superuser", "com.thirdparty.superuser",
                "com.yellowes.su", "com.kingroot.kinguser"};
        String[] names = {"Magisk", "Magisk Alpha", "SukiSU Ultra", "KernelSU",
                "KernelSU Next", "APatch", "SuperSU", "Superuser（旧版）",
                "Superuser（Koush）", "Superuser（第三方）", "Superuser（Yellowes）",
                "KingRoot"};
        StringBuilder hit = new StringBuilder();
        for (int i = 0; i < pkgs.length; i++) {
            try {
                getPackageManager().getPackageInfo(pkgs[i], 0);
                if (hit.length() > 0) hit.append("、");
                hit.append(names[i]);
            } catch (Throwable ignored) {
            }
        }
        return hit.length() == 0 ? null : hit.toString();
    }

    /** 往清单里加一条：通过打勾，不通过打叉 */
    private void line(java.util.ArrayList<String> out, boolean ok, String good, String bad) {
        out.add(ok ? "✓ " + good : "✗ " + bad);
    }

    /** 读系统属性（走 getprop，Java 的 System.getProperty 在 API 26+ 只给白名单） */
    /** Project Treble：8.0 起把 vendor 从 system 里拆出来的那套架构 */
    private String treble() {
        String v = prop("ro.treble.enabled");
        if ("true".equalsIgnoreCase(v)) return "支持";
        if ("false".equalsIgnoreCase(v)) return "不支持";
        // 没有这个属性时看痕迹：有 VNDK 版本号，或者 /vendor 是真分区
        if (!prop("ro.vndk.version").isEmpty()) return "支持（VNDK " + prop("ro.vndk.version") + "）";
        // 注意：7.0 那些机器 /vendor 只是指向 /system/vendor 的软链，不能当证据
        try {
            java.io.File vf = new java.io.File("/vendor");
            if (vf.isDirectory() && !"/system/vendor".equals(vf.getCanonicalPath())) {
                return "支持（推断：vendor 是独立分区）";
            }
        } catch (Throwable ignored) {
        }
        return "不支持";
    }

    /** A/B 无缝升级：有 slot_suffix 或 ab_update 标记 */
    private String abPartition() {
        String slot = prop("ro.boot.slot_suffix");
        if (slot == null) slot = "";
        if (slot.trim().isEmpty()) slot = prop("ro.boot.slot");
        boolean ab = !slot.trim().isEmpty()
                || "true".equalsIgnoreCase(prop("ro.build.ab_update"));
        if (!ab) return "不支持（单分区 A-only）";
        return "支持（当前 " + (slot.trim().isEmpty() ? "?" : slot.trim()) + " 槽）";
    }

    /** 动态分区：10 起用 super 分区 + dm-linear 切块，不再写死 system/vendor 大小 */
    private String dynamicPartition() {
        String v = prop("ro.boot.dynamic_partitions");
        if ("true".equalsIgnoreCase(v)) return "支持";
        if ("false".equalsIgnoreCase(v)) return "不支持";
        if (fileExists("/dev/block/by-name/super")) return "支持（有 super 分区）";
        return "不支持";
    }

    /** system-as-root：/ 直接就是 system 镜像，没有单独的 ramdisk 根 */
    private String systemAsRoot() {
        // Android 10 起强制 system-as-root：rootdir 就是 system 镜像
        if (Build.VERSION.SDK_INT >= 29) return "是（Android 10+ 强制）";
        if ("true".equals(prop("ro.build.system_root_image").trim())) return "是";
        java.io.BufferedReader br = null;
        try {
            br = new java.io.BufferedReader(new java.io.FileReader("/proc/self/mountinfo"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] f = line.split(" ");
                if (f.length < 10) continue;
                if (!"/".equals(f[4])) continue;          // 只看挂在 / 上的那条
                int dash = -1;
                for (int i = 5; i < f.length; i++) if ("-".equals(f[i])) { dash = i; break; }
                if (dash < 0 || dash + 2 >= f.length) continue;
                String src = f[dash + 2];
                if (src.startsWith("/dev/block/dm-") || src.contains("system")) return "是";
                if ("rootfs".equals(src) || "tmpfs".equals(src)) return "否（rootfs + 独立 /system）";
                return "否";
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {
            }
        }
        return "未知";
    }

    private String prop(String key) {
        String v = execFirstLine(new String[]{"/system/bin/getprop", key});
        return v == null ? "" : v.trim();
    }

    private boolean fileExists(String path) {
        try {
            return new java.io.File(path).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 从 /proc/self/mountinfo 里看某个挂载点是不是 rw */
    private boolean mountRw(String point) {
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/mountinfo"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split(" ");
                if (f.length < 6) continue;
                if (!point.equals(f[4])) continue;
                String opts = f[5];
                r.close();
                return (" " + opts + ",").indexOf("rw") >= 0;
            }
            r.close();
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 读 /proc 文件里某个 "Key: value" 字段 */
    private String procField(String path, String key) {
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(path));
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith(key)) continue;
                String v = line.substring(key.length()).trim();
                r.close();
                return v;
            }
            r.close();
        } catch (Throwable ignored) {
        }
        return "";
    }

    private String selinuxMode() {
        // 1) selinuxfs
        String raw = readFile("/sys/fs/selinux/enforce");
        if ("1".equals(raw)) return "强制模式 (Enforcing)";
        if ("0".equals(raw)) return "宽容模式 (Permissive)";

        // 2) getenforce（有些 ROM 允许 app 执行）
        String ge = execFirstLine(new String[]{"getenforce"});
        if (ge != null) {
            String l = ge.toLowerCase();
            if (l.startsWith("enforcing")) return "强制模式 (Enforcing)";
            if (l.startsWith("permissive")) return "宽容模式 (Permissive)";
            if (l.startsWith("disabled")) return "已关闭 (Disabled)";
        }

        // 3) ro.boot.selinux——只能拿到开机时的默认值
        String boot = execFirstLine(new String[]{"/system/bin/getprop", "ro.boot.selinux"});
        if (boot != null) {
            String l = boot.toLowerCase();
            if (l.startsWith("enforcing")) return "强制模式 (Enforcing，开机默认)";
            if (l.startsWith("permissive")) return "宽容模式 (Permissive，开机默认)";
        }
        return "未知";
    }

    private String readFile(String path) {
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(path));
            String line = r.readLine();
            r.close();
            return line == null ? "" : line.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private String execFirstLine(String[] cmd) {
        try {
            Process p = Runtime.getRuntime().exec(cmd);
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            r.close();
            p.waitFor();
            return line == null ? null : line.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    static String bits() {
        try {
            String[] abis = Build.SUPPORTED_ABIS;
            if (abis == null || abis.length == 0) abis = Build.SUPPORTED_32_BIT_ABIS;
            if (abis == null || abis.length == 0) return "";
            String a = abis[0].toLowerCase();
            boolean is64 = a.contains("64") || a.equals("arm64-v8a");
            return is64 ? "64 位" : "32 位";
        } catch (Throwable t) {
            return "";
        }
    }

    static String titleChip(String s) {
        String t = s.trim();
        String up = t.toUpperCase();

        // 厂商名统一中文：MTK -> 联发科，Qualcomm/骁龙 -> 高通
        if (up.startsWith("MT") || up.startsWith("MTK")) {
            t = "联发科 " + t;
        } else if (up.startsWith("MSM") || up.startsWith("SDM") || up.startsWith("SM")
                || up.startsWith("APQ") || up.startsWith("QCOM")
                || up.contains("QUALCOMM") || up.contains("SNAPDRAGON")) {
            if (!up.contains("高通") && !t.startsWith("高通")) {
                t = "高通 " + t;
            }
        } else if (up.contains("EXYNOS")) {
            t = "三星 " + t;
        } else if (up.contains("KIRIN")) {
            t = "海思 " + t;
        }

        String bits = bits();
        return bits.length() == 0 ? t : t + " · " + bits;
    }

    private String[] memLines() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = mi.totalMem / 1048576L;
        long free = mi.availMem / 1048576L;
        long used = total - free;
        int p = total > 0 ? (int) (used * 100 / total) : 0;
        return new String[]{big(p + "%"), used + " MB 已用", "共 " + total + " MB"};
    }

    private String[] storeLines() {
        long total = 0, free = 0;
        try {
            StatFs s = new StatFs("/data");
            total = s.getBlockCountLong() * s.getBlockSizeLong() / 1048576L;
            free = s.getAvailableBlocksLong() * s.getBlockSizeLong() / 1048576L;
        } catch (Throwable ignored) {
        }
        long used = total - free;
        int p = total > 0 ? (int) (used * 100 / total) : 0;
        return new String[]{big(p + "%"), gb(used) + " 已用", "共 " + gb(total)};
    }

    private String[] screenLines() {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(dm);
        float rate = 60;
        try {
            rate = getWindowManager().getDefaultDisplay().getRefreshRate();
        } catch (Throwable ignored) {
        }
        return new String[]{
                dm.widthPixels + " × " + dm.heightPixels,
                Math.round(rate) + " Hz · " + dm.densityDpi + " dpi",
                Gpu.name()
        };
    }

    private String[] netLines() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        String type = "离线";
        try {
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni != null && ni.isConnected()) {
                type = ni.getType() == ConnectivityManager.TYPE_WIFI ? "WLAN" : "移动数据";
            }
        } catch (Throwable ignored) {
        }
        String ssid = "";
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            WifiInfo wi = wm.getConnectionInfo();
            if (wi != null && wi.getSSID() != null) {
                ssid = wi.getSSID().replace("\"", "");
                if ("<unknown ssid>".equals(ssid)) ssid = "";
            }
        } catch (Throwable ignored) {
        }
        String ip = localIp();
        return new String[]{
                type,
                ssid.length() == 0
                        ? ("WLAN".equals(type) ? "已连接（名称需定位权限）" : "未连接")
                        : ssid,
                ip.length() == 0 ? "没拿到 IPv4 地址" : "本机 " + ip
        };
    }

    private String[] sysLines() {
        int user = 0, sys = 0;
        try {
            List<android.content.pm.ApplicationInfo> all =
                    getPackageManager().getInstalledApplications(0);
            for (android.content.pm.ApplicationInfo a : all) {
                if ((a.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) sys++;
                else user++;
            }
        } catch (Throwable ignored) {
        }
        long up = SystemClock.elapsedRealtime() / 1000L;
        return new String[]{
                "内核 " + System.getProperty("os.version"),
                "安全补丁 " + patchDate(),
                "WebView " + webViewVersion(),
                "谷歌框架 " + gmsInfo(),
                "SELinux " + selinuxMode(),
                "应用 " + (user + sys) + " 个（用户 " + user + " / 系统 " + sys + "）",
                "运行时间 " + (up / 3600) + "h " + (up % 3600 / 60) + "m " + (up % 60) + "s",
                "Project Treble   " + treble(),
                "A/B 分区   " + abPartition(),
                "动态分区   " + dynamicPartition(),
                "system-as-root   " + systemAsRoot(),
                "指纹 " + Build.FINGERPRINT
        };
    }

    /**
     * 当前生效的 WebView 版本。API 26+ 有官方接口（能拿到真正在用的那个包，
     * 包括 Trichrome / 独立 com.google.android.webview / 系统 com.android.webview）；
     * 21~25 只能按包名试。
     */
    private String webViewVersion() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                android.content.pm.PackageInfo pi =
                        android.webkit.WebView.getCurrentWebViewPackage();
                if (pi == null) return "未安装（系统无可用 WebView）";
                return pi.versionName + "（" + pi.packageName + "）";
            }
        } catch (Throwable ignored) {
        }
        String[] guess = {"com.google.android.webview", "com.android.webview",
                "com.android.chrome"};
        for (String pkg : guess) {
            try {
                android.content.pm.PackageInfo pi =
                        getPackageManager().getPackageInfo(pkg, 0);
                if (pi != null) return pi.versionName + "（" + pkg + "）";
            } catch (Throwable ignored) {
            }
        }
        return "未安装（系统无可用 WebView）";
    }

    /**
     * 谷歌框架（GMS）是否存在。分三件：Play 服务、Play 商店、GSF 框架。
     * 有 Play 服务就算「装了」，商店/框架单独标出，便于判断是完整 GMS 还是只有半个。
     */
    private String gmsInfo() {
        String[] pkgs = {"com.google.android.gms", "com.android.vending",
                "com.google.android.gsf"};
        String[] names = {"Play 服务", "Play 商店", "GSF"};
        StringBuilder has = new StringBuilder();
        StringBuilder miss = new StringBuilder();
        String mainVer = null;
        for (int i = 0; i < pkgs.length; i++) {
            try {
                android.content.pm.PackageInfo pi =
                        getPackageManager().getPackageInfo(pkgs[i], 0);
                if (pi != null) {
                    if (has.length() > 0) has.append(" / ");
                    has.append(names[i]).append(" ").append(pi.versionName);
                    if (i == 0) mainVer = pi.versionName;
                }
            } catch (Throwable t) {
                if (miss.length() > 0) miss.append(" / ");
                miss.append(names[i]);
            }
        }
        if (mainVer != null) {
            return miss.length() == 0 ? "已装 " + has : "已装 " + has + "（缺 " + miss + "）";
        }
        return has.length() > 0 ? "不完整（只有 " + has + "）" : "未安装";
    }

    // ------------------------------------------------------------------

    private android.widget.LinearLayout.LayoutParams weight() {
        return new android.widget.LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private View gapV(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(dp)));
        return v;
    }

    private View space(int dp) {
        View v = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(dp),
                ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        v.setLayoutParams(lp);
        return v;
    }

    private View card(String name, String[] lines) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(C_CARD);
        g.setCornerRadius(dp(14));
        box.setBackground(g);
        box.setElevation(dp(2));

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(12);
        t.setTextColor(C_MAIN);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);

        for (int i = 0; i < lines.length; i++) {
            TextView v = new TextView(this);
            v.setText(lines[i]);
            boolean isBig = i == 0 && lines[i].length() <= 6
                    && (lines[i].endsWith("%") || lines[i].endsWith("核")
                    || lines[i].indexOf('×') > 0);
            v.setTextSize(isBig ? 22 : 13);
            v.setTextColor(i == 0 ? C_TEXT : (i == 1 ? C_TEXT : C_SUB));
            v.setTypeface(isBig ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            v.setPadding(0, dp(i == 0 ? 4 : 2), 0, 0);
            box.addView(v);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), 0, dp(2), 0);
        box.setLayoutParams(lp);
        return box;
    }

    /** 列表型卡片：标题 + 若干同级文字行，全部一个颜色（不像 card() 前两行深、后面浅） */
    private View cardList(String name, String[] lines) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(C_CARD);
        g.setCornerRadius(dp(14));
        box.setBackground(g);
        box.setElevation(dp(2));

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(12);
        t.setTextColor(C_MAIN);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);

        for (int i = 0; i < lines.length; i++) {
            TextView v = new TextView(this);
            v.setText(lines[i]);
            v.setTextSize(13);
            // 勾绿叉红，其余统一正文色
            v.setTextColor(lines[i].startsWith("✓") ? C_OK
                    : (lines[i].startsWith("✗") ? C_WARN : C_TEXT));
            v.setPadding(0, dp(3), 0, 0);
            box.addView(v);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), 0, dp(2), 0);
        box.setLayoutParams(lp);
        return box;
    }

    private String big(String s) {
        return s;
    }

    private String gb(long mb) {
        if (mb >= 1024) return String.format("%.1f GB", mb / 1024.0);
        return mb + " MB";
    }

    private String localIp() {
        // 1) 先问 WifiManager（最准，8.1 上只要连上就有地址）
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            WifiInfo wi = wm.getConnectionInfo();
            if (wi != null) {
                int ip = wi.getIpAddress();
                if (ip != 0) {
                    return (ip & 0xFF) + "." + ((ip >> 8) & 0xFF) + "."
                            + ((ip >> 16) & 0xFF) + "." + ((ip >> 24) & 0xFF);
                }
            }
        } catch (Throwable ignored) {
        }

        // 2) 再遍历网卡
        try {
            java.util.Enumeration<java.net.NetworkInterface> en =
                    java.net.NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                java.net.NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                java.util.Enumeration<java.net.InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    java.net.InetAddress a = as.nextElement();
                    String h = a.getHostAddress();
                    if (!a.isLoopbackAddress() && h.indexOf(':') < 0) return h;
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }


    private String load() {
        String s = readSys("/proc/loadavg");
        if (s == null) return "—";
        try {
            return s.split(" ")[0];
        } catch (Throwable t) {
            return "—";
        }
    }

    private String readSys(String path) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(path));
            String s = r.readLine();
            return s == null ? null : s.trim();
        } catch (Throwable t) {
            return null;
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Throwable t) {
            return 0;
        }
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 自绘电源符号：一个带缺口的圆 + 一条竖线，免得依赖字体里的 ⏻ */
    private static class PowerView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;

        PowerView(Context c, int color) {
            super(c);
            this.color = color;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = Math.min(w, h) * 0.30f;
            float cx = w / 2f;
            float cy = h * 0.58f;
            p.setColor(color);
            p.setStrokeWidth(Math.max(2f, Math.min(w, h) * 0.085f));
            RectF box = new RectF(cx - r, cy - r, cx + r, cy + r);
            cv.drawArc(box, -62, 304, false, p);
            cv.drawLine(cx, cy - r * 1.5f, cx, cy - r * 0.2f, p);
        }
    }
}
