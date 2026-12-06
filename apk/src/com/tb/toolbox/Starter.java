package com.tb.toolbox;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * 无界面启动器：Theme.NoDisplay，进来自起服务后立刻 finish。
 * 作用是在应用被"强行停止"（一键清理 / 从最近任务划掉）后，
 * 让 root 看门狗能用一个不会闪界面的入口把服务重新拉起来。
 */
public class Starter extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            startService(new Intent(this, BattOverlay.class));
        } catch (Throwable ignored) {
        }
        finish();
    }
}
