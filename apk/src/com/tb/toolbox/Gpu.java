package com.tb.toolbox;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;

import java.io.BufferedReader;
import java.io.FileReader;

/**
 * 取 GPU 型号。
 * 优先用 EGL 现开一个 1x1 的离屏上下文问 GL_RENDERER（跨机型最靠得住），
 * 失败再退回各家 sysfs 节点。结果缓存，避免每次刷新都建上下文。
 */
final class Gpu {

    private static String cached;

    static synchronized String name() {
        if (cached != null) return cached;
        String s = fromEgl();
        if (s == null || s.length() == 0) s = fromSysfs();
        if (s == null || s.length() == 0) s = "GPU 未知";
        cached = s;
        return s;
    }

    private static String fromEgl() {
        EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
        EGLContext ctx = EGL14.EGL_NO_CONTEXT;
        EGLSurface surf = EGL14.EGL_NO_SURFACE;
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (dpy == EGL14.EGL_NO_DISPLAY) return null;
            int[] ver = new int[2];
            if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return null;

            int[] cfgAttr = {
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 0,
                    EGL14.EGL_NONE
            };
            EGLConfig[] cfgs = new EGLConfig[1];
            int[] n = new int[1];
            if (!EGL14.eglChooseConfig(dpy, cfgAttr, 0, cfgs, 0, 1, n, 0) || n[0] == 0) {
                return null;
            }
            int[] ctxAttr = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, ctxAttr, 0);
            if (ctx == EGL14.EGL_NO_CONTEXT) return null;

            int[] sAttr = {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE};
            surf = EGL14.eglCreatePbufferSurface(dpy, cfgs[0], sAttr, 0);
            if (surf == EGL14.EGL_NO_SURFACE) return null;
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return null;

            String r = GLES20.glGetString(GLES20.GL_RENDERER);
            if (r == null) return null;
            r = r.trim();
            // 常见前缀清理
            if (r.startsWith("OpenGL ES-")) r = r.substring("OpenGL ES-".length()).trim();
            return r.length() == 0 ? null : r;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (dpy != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_CONTEXT);
                    if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf);
                    if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx);
                    EGL14.eglTerminate(dpy);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static String fromSysfs() {
        String[] nodes = {
                "/sys/module/pvrsrvkm/version",       // PowerVR
                "/sys/class/kgsl/kgsl-3d0/gpu_model", // Adreno
                "/sys/kernel/gpu/gpu_model",          // 部分三星/联发科
                "/proc/gpuinfo"
        };
        for (String p : nodes) {
            String v = read(p);
            if (v == null || v.length() == 0) continue;
            if (p.contains("pvrsrvkm")) return "PowerVR";
            String first = v.split("\n")[0].trim();
            if (first.length() > 0) return first;
        }
        return null;
    }

    private static String read(String path) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(path));
            return r.readLine();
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

    private Gpu() {
    }
}
