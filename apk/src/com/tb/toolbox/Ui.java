package com.tb.toolbox;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 底部分页条：首页 / 工具 / 设置捷径 / 电量角标（权限管理暂时下线，代码保留） */
final class Ui {

    private Ui() {
    }

    /** 把内容包一层：上面是内容，底部是分页条 */
    /** 每个页面建视图时用的主题色，键用 Activity 实例（重建后是新实例，自动失效） */
    private static final java.util.WeakHashMap<Context, Integer> BUILT =
            new java.util.WeakHashMap<Context, Integer>();

    /** onResume 里调用：主题色被改过就重建，让所有页面一起换色 */
    static void tickTheme(android.app.Activity a) {
        int now = Col.accent(a);
        Integer built = BUILT.get(a);
        if (built == null) {
            BUILT.put(a, now);
            return;
        }
        if (built.intValue() != now) {
            BUILT.put(a, now);
            a.recreate();
        }
    }

    static View wrap(final Context c, int index, View content) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Col.bg(c));
        root.setFitsSystemWindows(true);

        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Col.bar(c));

        String[] names = {"首页", "硬件", "测试", "工具", "设置", "电池"};
        Class<?>[] acts = {HomeAct.class, HardwareAct.class, TestAct.class, ToolAct.class,
                SettingsAct.class, BattAct.class};

        // 传进来的 index 可能来自已下线的页面（如 PermAct=3），越界时按首页处理
        if (index < 0 || index >= names.length) index = 0;

        final int cur = index;
        for (int i = 0; i < names.length; i++) {
            final Class<?> target = acts[i];
            boolean on = (i == cur);

            TextView t = new TextView(c);
            t.setText(names[i]);
            t.setTextSize(12.5f);
            t.setSingleLine(true);          // 五个页签，长名字（设置快捷方式）不许折行
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(on ? 0xFFFFFFFF : Col.sub(c));
            t.setPadding(0, dp(c, 10), 0, dp(c, 10));
            if (on) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(Col.main(c));
                g.setCornerRadius(dp(c, 18));
                t.setBackground(g);
            }
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            int m = dp(c, 4);
            lp.setMargins(m, dp(c, 5), m, dp(c, 7));
            bar.addView(t, lp);

            if (!on) {
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Intent it = new Intent(c, target);
                        it.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        c.startActivity(it);
                        // 页面切换不做动画（用户要求去掉过渡动画）
                        if (c instanceof android.app.Activity) {
                            ((android.app.Activity) c).overridePendingTransition(0, 0);
                        }
                    }
                });
            }
        }
        root.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        BUILT.put(c, Col.accent(c));
        tintAll(root, Col.main(c));
        return root;
    }

    /** 把系统控件的强调色也改成主题色：勾选框 / 单选 / 开关 / 进度条 / 拖块 */
    static void tintAll(View v, int color) {
        android.content.res.ColorStateList cs = android.content.res.ColorStateList.valueOf(color);
        if (v instanceof android.widget.CheckBox) {
            ((android.widget.CheckBox) v).setButtonTintList(cs);
        } else if (v instanceof android.widget.RadioButton) {
            ((android.widget.RadioButton) v).setButtonTintList(cs);
        } else if (v instanceof android.widget.Switch) {
            android.widget.Switch sw = (android.widget.Switch) v;
            try {
                sw.setThumbTintList(cs);
                sw.setTrackTintList(cs);
            } catch (Throwable ignored) {
            }
        } else if (v instanceof android.widget.SeekBar) {
            android.widget.SeekBar sb = (android.widget.SeekBar) v;
            try {
                sb.setProgressTintList(cs);
                sb.setThumbTintList(cs);
                sb.setProgressBackgroundTintList(
                        android.content.res.ColorStateList.valueOf(Col.line(v.getContext())));
            } catch (Throwable ignored) {
            }
        } else if (v instanceof android.widget.ProgressBar) {
            try {
                ((android.widget.ProgressBar) v).setProgressTintList(cs);
            } catch (Throwable ignored) {
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                tintAll(g.getChildAt(i), color);
            }
        }
    }

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
