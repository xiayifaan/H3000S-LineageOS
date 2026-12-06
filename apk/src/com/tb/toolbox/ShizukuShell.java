package com.tb.toolbox;

import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuRemoteProcess;

/**
 * Shizuku 相关调用全部收在这里：低版本系统上不加载本类，避免类校验失败。
 * 依赖 libs/api/classes.jar 与 libs/provider/classes.jar。
 */
final class ShizukuShell {

    private ShizukuShell() {
    }

    private static boolean usable() {
        try {
            return android.os.Build.VERSION.SDK_INT >= 24 && Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean ready() {
        if (!usable()) return false;
        try {
            if (Shizuku.isPreV11()) return true; // 老版本没有细粒度运行时授权
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 服务在跑但还没授权 */
    static boolean needsPermission() {
        if (!usable()) return false;
        try {
            if (Shizuku.isPreV11()) return false;
            return Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    static String exec(String cmd) {
        ShizukuRemoteProcess p = null;
        try {
            p = newProcess(new String[]{"sh", "-c", cmd});
            if (p == null) return null;
            String out = drain(p.getInputStream(), 20000);
            drain(p.getErrorStream(), 2000);
            int code = p.waitFor();
            if (code == 0) return out == null ? "" : out;
            return null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (p != null) {
                try {
                    p.getInputStream().close();
                } catch (Throwable ignored) {
                }
                try {
                    p.getErrorStream().close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Shizuku 13.1.5 把 newProcess 收了 private（公开 API 只剩 binder 转发），
     * 这里用反射拿回来——反射的是我们自己的库类，不受 hidden API 限制。
     */
    private static ShizukuRemoteProcess newProcess(String[] cmd) throws Exception {
        java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod("newProcess",
                String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (ShizukuRemoteProcess) m.invoke(null, cmd, null, null);
    }

    private static String drain(InputStream in, int max) {
        if (in == null) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() >= max) break;
            }
        } catch (Throwable ignored) {
        }
        return new String(bos.toByteArray());
    }

    // ---------------- 授权相关 ----------------

    static boolean running() {
        return usable();
    }

    static void requestPermission(int code) {
        try {
            Shizuku.requestPermission(code);
        } catch (Throwable ignored) {
        }
    }

    /** 授权结果回调（用 Runnable 收口，避免把 Shizuku 类型暴露给调用方） */
    static void addResultListener(final Runnable after) {
        try {
            Shizuku.addRequestPermissionResultListener(
                    new Shizuku.OnRequestPermissionResultListener() {
                        public void onRequestPermissionResult(int requestCode, int grantResult) {
                            ShellRunner.reset();
                            if (after != null) after.run();
                        }
                    });
        } catch (Throwable ignored) {
        }
    }

    /** 打开 Shizuku 管理器；没装返回 false */
    static boolean openManager(android.content.Context ctx) {
        try {
            android.content.Intent i = ctx.getPackageManager()
                    .getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i == null) return false;
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
