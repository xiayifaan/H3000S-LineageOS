package com.tb.toolbox;

import android.content.Context;
import android.content.res.Configuration;

/** 白天 / 夜间两套配色，跟随系统 uiMode */
final class Col {

    private static final String PREF = "tb_prefs";
    private static final String K_ACCENT = "accent";

    private Col() {
    }

    /** 0 表示跟随默认（白天墨绿 / 夜间亮青） */
    static int accent(Context c) {
        return c.getSharedPreferences(PREF, 0).getInt(K_ACCENT, 0);
    }

    static void setAccent(Context c, int color) {
        c.getSharedPreferences(PREF, 0).edit().putInt(K_ACCENT, color).apply();
    }

    static boolean night(Context c) {
        int m = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    static int bg(Context c) {
        return night(c) ? 0xFF101413 : 0xFFF1F4F3;
    }

    static int card(Context c) {
        return night(c) ? 0xFF1C2221 : 0xFFFFFFFF;
    }

    static int bar(Context c) {
        return night(c) ? 0xFF161C1B : 0xFFFFFFFF;
    }

    static int text(Context c) {
        return night(c) ? 0xFFECF2F1 : 0xFF1C2B2A;
    }

    static int sub(Context c) {
        return night(c) ? 0xFF93A5A3 : 0xFF7A8B89;
    }

    static int main(Context c) {
        int a = accent(c);
        if (a != 0) return a;
        return night(c) ? 0xFF4DD0C4 : 0xFF00796B;
    }

    static int ok(Context c) {
        return night(c) ? 0xFF6BD68A : 0xFF1E8E3E;
    }

    static int warn(Context c) {
        return night(c) ? 0xFFEF6C60 : 0xFFD32F2F;
    }

    static int line(Context c) {
        return night(c) ? 0x33FFFFFF : 0x1A000000;
    }

    /** 状态栏底色 + 图标明暗（白天白底黑图标，夜间深底白图标） */
    static void statusBar(android.app.Activity a) {
        a.getWindow().setStatusBarColor(bar(a));
        android.view.View dv = a.getWindow().getDecorView();
        int f = dv.getSystemUiVisibility();
        if (night(a)) {
            f &= ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        } else {
            f |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        dv.setSystemUiVisibility(f);
    }

    /** 卡片上按钮的次要底色 */
    static int soft(Context c) {
        return night(c) ? 0xFF23302E : 0xFFF6F8F7;
    }
}
