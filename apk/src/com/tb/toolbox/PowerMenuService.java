package com.tb.toolbox;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/**
 * 只做一件事：让工具箱能呼出系统电源菜单。
 * 普通应用没有公开 API 打开展示 Global Actions 的窗口，唯一的正规途径就是
 * AccessibilityService.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)（API 21+）。
 * 本服务不读界面内容（配置里 canRetrieveWindowContent=false）。
 */
public class PowerMenuService extends AccessibilityService {

    private static PowerMenuService sInst;

    public static boolean ready() {
        return sInst != null;
    }

    /** 返回 true 表示已经让系统弹出了电源菜单 */
    public static boolean showPowerDialog() {
        PowerMenuService s = sInst;
        if (s == null) return false;
        try {
            boolean r = s.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
            android.util.Log.i("tbpower", "performGlobalAction -> " + r);
            return r;
        } catch (Throwable t) {
            android.util.Log.i("tbpower", "performGlobalAction failed: " + t);
            return false;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInst = this;
        android.util.Log.i("tbpower", "a11y connected");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sInst = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        sInst = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
