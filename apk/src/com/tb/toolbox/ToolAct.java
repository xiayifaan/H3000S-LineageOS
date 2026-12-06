package com.tb.toolbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;


/** 工具：adb 调试、重启到 recovery / bootloader */
public class ToolAct extends Activity {

    // 配色按白天/夜间在 onCreate 里取
    private int C_BG, C_CARD, C_MAIN, C_TEXT, C_SUB;

    private LinearLayout root;

    private void colors() {
        C_BG = Col.bg(this);
        C_CARD = Col.card(this);
        C_MAIN = Col.main(this);
        C_TEXT = Col.text(this);
        C_SUB = Col.sub(this);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        colors();
        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        ScrollView sc = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setPadding(dp(16), dp(14), dp(16), dp(18));
        sc.addView(root);
        setContentView(Ui.wrap(this, 3, sc));
        Col.statusBar(this);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        // 无障碍状态可能在外面被改过，回到页面就重画一次
        build();
    }

    private void build() {
        root.removeAllViews();

        TextView title = new TextView(this);
        title.setText("工具");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("特权操作与系统入口 · 当前通道：" + ShellRunner.modeName());
        sub.setTextSize(12);
        sub.setTextColor(C_SUB);
        sub.setPadding(0, dp(2), 0, dp(14));
        root.addView(sub);

        // ---------------- 特权通道 ----------------
        LinearLayout priv = card("特权通道");
        priv.addView(note("有 root 时直接用 su；没有 root 但装了 Shizuku 并能连上，"
                + "则借 Shizuku 的 shell 身份执行。两者都没有时下面的按钮会提示失败。"));
        final TextView privState = text("", 13, C_TEXT);
        privState.setText(privState());
        privState.setPadding(0, 0, 0, 0);
        priv.addView(privState);

        boolean szRunning = false, szNeed = false;
        try {
            szRunning = ShizukuShell.running();
            szNeed = ShizukuShell.needsPermission();
        } catch (Throwable ignored) {
        }

        if (ShellRunner.mode() != ShellRunner.ROOT) {
            Button szBtn = action(szNeed ? "向 Shizuku 授权" : "打开 Shizuku 管理器");
            szBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        if (ShizukuShell.needsPermission()) {
                            ShizukuShell.addResultListener(new Runnable() {
                                public void run() {
                                    refresh();
                                }
                            });
                            ShizukuShell.requestPermission(1001);
                            toast("已向 Shizuku 申请授权，请在弹出的对话框里点「允许」");
                        } else if (!ShizukuShell.openManager(ToolAct.this)) {
                            toast("没装 Shizuku（moe.shizuku.privileged.api）");
                        }
                    } catch (Throwable t) {
                        toast("Shizuku 不可用：" + t.getClass().getSimpleName());
                    }
                }
            });
            priv.addView(szBtn);

            Button selfTest = action("通道自检（执行 id）");
            selfTest.setBackground(rounded(0xFF3A4A48, 10));
            selfTest.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    new Thread(new Runnable() {
                        public void run() {
                            final String out = ShellRunner.exec("id");
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    new android.app.AlertDialog.Builder(ToolAct.this)
                                            .setTitle("通道自检")
                                            .setMessage(out == null
                                                    ? "执行失败：没有可用特权通道"
                                                    : "通道：" + ShellRunner.modeName() + "\n\n" + out.trim())
                                            .setPositiveButton("知道了", null)
                                            .show();
                                }
                            });
                        }
                    }).start();
                }
            });
            priv.addView(selfTest);

            Button recheck = action("重新检测通道");
            recheck.setBackground(rounded(0xFF3A4A48, 10));
            recheck.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    ShellRunner.reset();
                    refresh();
                }
            });
            priv.addView(recheck);
        } else {
            priv.addView(note("已有 root，不需要 Shizuku。"));
        }
        root.addView(priv);

        // ---------------- 系统电源菜单 ----------------
        LinearLayout power = card("系统电源菜单");
        power.addView(note("上面那个是系统原面板（无障碍 performGlobalAction，最正宗，不用任何特权）。\n"
                + "下面两个直连：关机 / 重启其实只要 shell 身份就够（adb 的 shell 用户带 REBOOT 权限），"
                + "所以 root 和 Shizuku 都能跑，不需要 root。"));
        final boolean a11yReady = PowerMenuService.ready();
        TextView a11yState = text(a11yReady ? "无障碍服务：已连接" : "无障碍服务：未启用",
                13, a11yReady ? 0xFF1E8E3E : 0xFFD32F2F);
        a11yState.setPadding(0, dp(4), 0, 0);
        power.addView(a11yState);

        Button showPower = action("调起系统电源菜单");
        showPower.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (PowerMenuService.showPowerDialog()) {
                    toast("已调起系统电源菜单");
                } else {
                    toast("无障碍服务未就绪，先去设置里开启「系统工具箱」");
                    openA11ySettings();
                }
            }
        });
        power.addView(showPower);

        Button a11yBtn = action("打开无障碍设置");
        a11yBtn.setBackground(rounded(0xFF3A4A48, 10));
        a11yBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openA11ySettings();
            }
        });
        power.addView(a11yBtn);

        Button offBtn = action("关机（特权通道 / shell 即可）");
        offBtn.setBackground(rounded(0xFF3A4A48, 10));
        offBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirm("确认关机", "马上关机，没保存的东西会丢。", "reboot -p");
            }
        });
        power.addView(offBtn);

        Button rebootBtn = action("重启（特权通道 / shell 即可）");
        rebootBtn.setBackground(rounded(0xFF3A4A48, 10));
        rebootBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirm("确认重启", "马上重启，没保存的东西会丢。", "reboot");
            }
        });
        power.addView(rebootBtn);
        root.addView(power);

        TextView tip = new TextView(this);
        tip.setText("特权命令走「特权通道」：有 root 用 su，没有则用 Shizuku（shell 身份）。\n"
                + "关机 / 重启两者都能做；只有写 /system、装模块这些才非 root 不可。");
        tip.setTextSize(12);
        tip.setTextColor(C_SUB);
        tip.setPadding(dp(4), dp(10), dp(4), 0);
        root.addView(tip);
    }

    private String privState() {
        StringBuilder sb = new StringBuilder();
        sb.append("当前通道：").append(ShellRunner.modeName());
        try {
            if (ShizukuShell.running()) {
                sb.append("\nShizuku：服务在运行");
                if (ShizukuShell.needsPermission()) sb.append("（本应用未授权）");
                else sb.append("（已授权本应用）");
            } else {
                sb.append("\nShizuku：未运行");
            }
        } catch (Throwable t) {
            sb.append("\nShizuku：不可用");
        }
        return sb.toString();
    }

    private void refresh() {
        build();
    }

    private void openA11ySettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable t) {
            toast("打不开无障碍设置：" + t.getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------------

    private void confirm(String title, String msg, final String cmd) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        new Thread(new Runnable() {
                            public void run() {
                                final String out = ShellRunner.exec(cmd);
                                if (out == null) {
                                    toast("执行失败：没有可用特权通道（root / Shizuku）");
                                } else {
                                    toast("已执行");
                                }
                            }
                        }).start();
                    }
                })
                .show();
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            public void run() {
                android.widget.Toast.makeText(ToolAct.this, s,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ------------------------------------------------------------------

    private LinearLayout card(String name) {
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

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        box.setLayoutParams(lp);
        return box;
    }

    private TextView note(String s) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(12);
        v.setTextColor(C_SUB);
        v.setPadding(0, dp(4), 0, dp(8));
        return v;
    }

    private TextView text(String s, float size, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(0, dp(8), 0, 0);
        v.setTextIsSelectable(true);
        return v;
    }

    private Button action(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(14);
        b.setBackground(rounded(C_MAIN, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        lp.setMargins(0, dp(6), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
