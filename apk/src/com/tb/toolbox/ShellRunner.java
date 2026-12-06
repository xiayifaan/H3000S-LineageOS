package com.tb.toolbox;

import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 统一的特权执行入口，三级回退：
 *   1) root（su -c，Magisk/KernelSU 打过补丁的机器）
 *   2) Shizuku（用户用 root 或 adb 启动过 Shizuku 服务并授权本应用）
 *   3) 都没有 → 返回失败，由调用方提示
 */
public final class ShellRunner {

    public static final int NONE = 0;
    public static final int ROOT = 1;
    public static final int SHIZUKU = 2;

    private static int sMode = -1;
    private static boolean sSuBroken = false;

    private ShellRunner() {
    }

    public static synchronized int mode() {
        if (sMode >= 0) return sMode;
        if (!sSuBroken && probeSu()) {
            sMode = ROOT;
            return sMode;
        }
        if (ShizukuShell.ready()) {
            sMode = SHIZUKU;
            return sMode;
        }
        sMode = NONE;
        return sMode;
    }

    /** 让缓存失效，比如用户刚在 Shizuku 里点了允许 */
    public static synchronized void reset() {
        sMode = -1;
    }

    private static boolean probeSu() {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"su", "-c", "echo tb_ok"});
            String out = drain(p.getInputStream(), 2000);
            int code = p.waitFor();
            if (code == 0 && out != null && out.indexOf("tb_ok") >= 0) return true;
            sSuBroken = true;
        } catch (Throwable ignored) {
            sSuBroken = true;
        } finally {
            close(p);
        }
        return false;
    }

    public static String modeName() {
        switch (mode()) {
            case ROOT:
                return "root（su）";
            case SHIZUKU:
                return "Shizuku";
            default:
                return "无特权";
        }
    }

    /**
     * 执行一条 shell 命令。
     * 成功返回输出（可能为空串），失败返回 null。
     */
    public static String exec(String cmd) {
        int m = mode();
        if (m == ROOT) return execSu(cmd);
        if (m == SHIZUKU) return ShizukuShell.exec(cmd);
        return null;
    }

    /** 只判断成败 */
    public static boolean ok(String cmd) {
        return exec(cmd) != null;
    }

    private static String execSu(String cmd) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            String out = drain(p.getInputStream(), 20000);
            String err = drain(p.getErrorStream(), 2000);
            int code = p.waitFor();
            if (code == 0) return out == null ? "" : out;
            return null;
        } catch (Throwable t) {
            sSuBroken = true;
            sMode = -1;
            return null;
        } finally {
            close(p);
        }
    }

    private static String drain(InputStream in, int maxBytes) {
        if (in == null) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() >= maxBytes) break;
            }
        } catch (Throwable ignored) {
        }
        return new String(bos.toByteArray());
    }

    private static void close(Process p) {
        if (p == null) return;
        try {
            p.getInputStream().close();
        } catch (Throwable ignored) {
        }
        try {
            p.getErrorStream().close();
        } catch (Throwable ignored) {
        }
        try {
            p.destroy();
        } catch (Throwable ignored) {
        }
    }

    /** API 24 以下（Shizuku 自身也不支持）直接视为不可用 */
    static boolean shizukuSupported() {
        return Build.VERSION.SDK_INT >= 24;
    }
}
