package com.tb.toolbox;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 处理器详情：按大小核分组，显示每个核心的实时频率与负载，底部是 GPU。
 * 数据全部来自 sysfs / proc，读不到就显示「—」，不猜。
 */
public class CpuAct extends Activity {

    private int cBg, cCard, cText, cSub, cMain, cOk, cLine;

    private final Handler handler = new Handler();
    private final List<TextView> coreRows = new ArrayList<TextView>();
    private final List<TextView> groupTitles = new ArrayList<TextView>();
    private final List<int[]> groups = new ArrayList<int[]>();   // 每组：{起始核, 结束核}

    private TextView gpuModel, gpuFreq, gpuLoad;

    private long[] prevBusy, prevTotal;
    private int[] maxCache = new int[0];
    private int[] minCache = new int[0];
    private static final int N = 8;

    private Runnable ticker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cBg = Col.bg(this);
        cCard = Col.card(this);
        cText = Col.text(this);
        cSub = Col.sub(this);
        cMain = Col.main(this);
        cOk = Col.ok(this);
        cLine = Col.line(this);
        Col.statusBar(this);
        setContentView(build());
        startTick();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopTick();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        if (ticker != null) startTick();
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private View build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(cBg);
        sv.setClipChildren(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(18));
        root.setClipChildren(false);
        sv.addView(root);

        // 顶部：返回 + 标题
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(cMain);
        back.setPadding(0, 0, dp(12), 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);

        TextView title = new TextView(this);
        title.setText("处理器");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cText);
        head.addView(title);
        root.addView(head);

        TextView sub = new TextView(this);
        String name = HomeAct.cpuNameOf();
        sub.setText(name + " · " + Runtime.getRuntime().availableProcessors() + " 核");
        sub.setTextSize(13);
        sub.setTextColor(cSub);
        sub.setPadding(0, dp(4), 0, dp(12));
        root.addView(sub);

        // 分组
        int cores = Runtime.getRuntime().availableProcessors();
        int[] maxFreq = new int[cores];
        int[] minFreq = new int[cores];
        for (int i = 0; i < cores; i++) {
            maxFreq[i] = maxFreqOf(i);
            minFreq[i] = minFreqOf(i);
        }
        warmUpMax(cores, maxFreq);      // MTK 关核时读不到上下限，先压一下把它们叫醒
        for (int i = 0; i < cores; i++) if (minFreq[i] <= 0) minFreq[i] = minFreqOf(i);
        maxCache = maxFreq;
        minCache = minFreq;

        List<Integer> uniq = new ArrayList<Integer>();
        for (int i = 0; i < cores; i++) {
            if (maxFreq[i] <= 0) continue;
            if (!uniq.contains(maxFreq[i])) uniq.add(maxFreq[i]);
        }
        java.util.Collections.sort(uniq, java.util.Collections.reverseOrder());

        // 每个唯一 max 频点一组；读不到频点的核心归到最后一组
        for (int i = 0; i < uniq.size(); i++) {
            int m = uniq.get(i);
            List<Integer> members = new ArrayList<Integer>();
            for (int c = 0; c < cores; c++) if (maxFreq[c] == m) members.add(c);
            if (members.isEmpty()) continue;
            int[] g = new int[members.size()];
            for (int k = 0; k < g.length; k++) g[k] = members.get(k);
            groups.add(g);
        }
        List<Integer> rest = new ArrayList<Integer>();
        for (int c = 0; c < cores; c++) if (maxFreq[c] <= 0) rest.add(c);
        if (!rest.isEmpty() && !groups.isEmpty()) {
            int[] last = groups.get(groups.size() - 1);
            int[] merged = new int[last.length + rest.size()];
            System.arraycopy(last, 0, merged, 0, last.length);
            for (int k = 0; k < rest.size(); k++) merged[last.length + k] = rest.get(k);
            groups.set(groups.size() - 1, merged);
        } else if (!rest.isEmpty()) {
            int[] all = new int[rest.size()];
            for (int k = 0; k < all.length; k++) all[k] = rest.get(k);
            groups.add(all);
        }

        for (int gi = 0; gi < groups.size(); gi++) {
            int[] g = groups.get(gi);
            int max = maxFreq[g[0]];

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cCard);
            bg.setCornerRadius(dp(14));
            card.setBackground(bg);
            card.setElevation(dp(2));

            TextView t = new TextView(this);
            t.setText(groupName(gi, groups.size()) + " · " + g.length + " 核");
            t.setTextSize(12);
            t.setTextColor(cMain);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(t);
            groupTitles.add(t);

            for (int k = 0; k < g.length; k++) {
                TextView v = new TextView(this);
                v.setTextSize(14);
                v.setTextColor(cText);
                v.setPadding(0, dp(8), 0, 0);
                v.setText("核心 " + g[k] + "   —");
                card.addView(v);
                while (coreRows.size() <= g[k]) coreRows.add(null);
                coreRows.set(g[k], v);
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(2), 0, dp(2), dp(14));
            card.setLayoutParams(lp);
            root.addView(card);
        }

        // GPU
        LinearLayout gcard = new LinearLayout(this);
        gcard.setOrientation(LinearLayout.VERTICAL);
        gcard.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(cCard);
        gbg.setCornerRadius(dp(14));
        gcard.setBackground(gbg);
        gcard.setElevation(dp(2));

        TextView gt = new TextView(this);
        gt.setText("图形处理器");
        gt.setTextSize(12);
        gt.setTextColor(cMain);
        gt.setTypeface(Typeface.DEFAULT_BOLD);
        gcard.addView(gt);

        gpuModel = addLine(gcard, "型号", "—");
        gpuFreq = addLine(gcard, "频率", "—");
        gpuLoad = addLine(gcard, "负载", "—");

        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.setMargins(dp(2), 0, dp(2), dp(14));
        gcard.setLayoutParams(glp);
        root.addView(gcard);

        TextView tip = new TextView(this);
        tip.setText("每秒刷新一次；「—」表示本机不提供该数值（PowerVR 等闭源驱动常见）。");
        tip.setTextSize(12);
        tip.setTextColor(cSub);
        root.addView(tip);

        update(true);
        return sv;
    }

    private TextView addLine(LinearLayout parent, String label, String value) {
        TextView v = new TextView(this);
        v.setTextSize(14);
        v.setTextColor(cText);
        v.setPadding(0, dp(8), 0, 0);
        v.setText(label + "   " + value);
        parent.addView(v);
        return v;
    }

    /** 有核没上报上限时，短时压满所有核把它们叫醒，再补读一遍 */
    private void warmUpMax(int cores, int[] maxFreq) {
        int missing = 0;
        for (int i = 0; i < cores; i++) if (maxFreq[i] <= 0) missing++;
        if (missing == 0) return;
        final long until = System.currentTimeMillis() + 600;
        Thread[] ts = new Thread[cores];
        for (int i = 0; i < cores; i++) {
            ts[i] = new Thread(new Runnable() {
                public void run() {
                    long x = 0;
                    while (System.currentTimeMillis() < until) x += System.nanoTime();
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            try {
                t.join();
            } catch (Throwable ignored) {
            }
        }
        for (int i = 0; i < cores; i++) if (maxFreq[i] <= 0) maxFreq[i] = maxFreqOf(i);
    }

    /** 第 gi 组叫什么：两组就是大小核，三组再加超大核 */
    private String groupName(int gi, int total) {
        if (total <= 1) return "核心";
        if (total == 2) return gi == 0 ? "大核" : "小核";
        if (total == 3) return gi == 0 ? "超大核" : (gi == 1 ? "大核" : "小核");
        return "第 " + (gi + 1) + " 组";
    }

    private String ghz(int khz) {
        return String.format(java.util.Locale.US, "%.2f GHz", khz / 1000000f);
    }

    /** 小于 1GHz 用 MHz，读起来更像规格表 */
    private String freqText(int khz) {
        if (khz <= 0) return "—";
        if (khz >= 1000000) return String.format(java.util.Locale.US, "%.2f GHz", khz / 1000000f);
        return String.format(java.util.Locale.US, "%.0f MHz", khz / 1000f);
    }

    private String mhz(int khz) {
        if (khz <= 0) return "—";
        return String.format(java.util.Locale.US, "%.2f GHz", khz / 1000000f);
    }

    // ---------------- 数据源 ----------------

    /** cpuN/cpufreq 优先；没有就按 policy 的 affected_cpus 归属 */
    private int freqOf(int core) {
        int v = readInt("/sys/devices/system/cpu/cpu" + core + "/cpufreq/scaling_cur_freq");
        if (v > 0) return v;
        try {
            java.io.File[] ps = new java.io.File("/sys/devices/system/cpu/cpufreq").listFiles();
            if (ps == null) return 0;
            for (java.io.File p : ps) {
                if (!p.getName().startsWith("policy")) continue;
                String aff = readStr(p.getAbsolutePath() + "/affected_cpus");
                if (aff == null) continue;
                for (String s : aff.trim().split("\\s+")) {
                    if (s.equals(String.valueOf(core))) {
                        int f = readInt(p.getAbsolutePath() + "/scaling_cur_freq");
                        if (f > 0) return f;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private int maxFreqOf(int core) {
        int v = readInt("/sys/devices/system/cpu/cpu" + core + "/cpufreq/cpuinfo_max_freq");
        if (v > 0) return v;
        try {
            java.io.File[] ps = new java.io.File("/sys/devices/system/cpu/cpufreq").listFiles();
            if (ps == null) return 0;
            for (java.io.File p : ps) {
                if (!p.getName().startsWith("policy")) continue;
                String aff = readStr(p.getAbsolutePath() + "/affected_cpus");
                if (aff == null) continue;
                for (String s : aff.trim().split("\\s+")) {
                    if (s.equals(String.valueOf(core))) {
                        int f = readInt(p.getAbsolutePath() + "/cpuinfo_max_freq");
                        if (f > 0) return f;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private int minFreqOf(int core) {
        int v = readInt("/sys/devices/system/cpu/cpu" + core + "/cpufreq/cpuinfo_min_freq");
        if (v > 0) return v;
        try {
            java.io.File[] ps = new java.io.File("/sys/devices/system/cpu/cpufreq").listFiles();
            if (ps == null) return 0;
            for (java.io.File p : ps) {
                if (!p.getName().startsWith("policy")) continue;
                String aff = readStr(p.getAbsolutePath() + "/affected_cpus");
                if (aff == null) continue;
                for (String s : aff.trim().split("\\s+")) {
                    if (s.equals(String.valueOf(core))) {
                        int f = readInt(p.getAbsolutePath() + "/cpuinfo_min_freq");
                        if (f > 0) return f;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private boolean onlineOf(int core) {
        if (core == 0) return true;
        String s = readStr("/sys/devices/system/cpu/cpu" + core + "/online");
        return s == null || "1".equals(s.trim());
    }

    private int readInt(String path) {
        String s = readStr(path);
        if (s == null) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return 0;
        }
    }

    private String readStr(String path) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(path));
            String s = r.readLine();
            return s == null ? null : s.trim();
        } catch (Throwable t) {
            return null;
        } finally {
            if (r != null) try {
                r.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** /proc/stat 里每个核的 busy/total（两次采样差算占用率） */
    private long[][] readStat() {
        long[][] out = new long[N][2];
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader("/proc/stat"));
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith("cpu")) break;
                if (line.length() < 4 || !Character.isDigit(line.charAt(3))) continue;
                String[] p = line.trim().split("\\s+");
                int idx = Integer.parseInt(p[0].substring(3));
                if (idx < 0 || idx >= N) continue;
                long busy = 0, idle = 0;
                for (int i = 1; i < p.length && i <= 8; i++) {
                    long v = Long.parseLong(p[i]);
                    if (i == 4 || i == 5) idle += v;   // idle + iowait
                    else busy += v;
                }
                out[idx][0] = busy;
                out[idx][1] = busy + idle;
            }
        } catch (Throwable t) {
            return null;
        } finally {
            if (r != null) try {
                r.close();
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private void update(boolean first) {
        long[][] now = readStat();
        int[] usage = new int[N];
        boolean statOk = now != null;
        for (int i = 0; i < N; i++) usage[i] = -1;
        if (now != null && prevBusy != null && !first) {
            for (int i = 0; i < N; i++) {
                long db = now[i][0] - prevBusy[i];
                long dt = now[i][1] - prevTotal[i];
                usage[i] = dt > 0 ? (int) Math.max(0, Math.min(100, db * 100 / dt)) : 0;
            }
        }
        if (now != null) {
            prevBusy = new long[N];
            prevTotal = new long[N];
            for (int i = 0; i < N; i++) {
                prevBusy[i] = now[i][0];
                prevTotal[i] = now[i][1];
            }
        }

        // 这一轮先把频率/上限都采一次，行和标题用同一份数据，免得两处对不上
        int[] curF = new int[coreRows.size()];
        int[] maxF = new int[coreRows.size()];
        int[] miF = new int[coreRows.size()];
        int soCmin = 0;
        for (int i = 0; i < coreRows.size(); i++) {
            miF[i] = (i < minCache.length) ? minCache[i] : 0;
            if (miF[i] > 0 && (soCmin == 0 || miF[i] < soCmin)) soCmin = miF[i];
        }
        for (int i = 0; i < coreRows.size(); i++) {
            curF[i] = freqOf(i);
            int m = maxFreqOf(i);
            if (m <= 0 && i < maxCache.length) m = maxCache[i];
            maxF[i] = m;
        }

        for (int i = 0; i < coreRows.size(); i++) {
            TextView v = coreRows.get(i);
            if (v == null) continue;
            boolean on = onlineOf(i);
            if (!on) {
                v.setText("核心 " + i + "   离线");
                v.setTextColor(cSub);
                continue;
            }
            int f = curF[i];
            v.setText("核心 " + i + "   " + mhz(f) + "   "
                    + (usage[i] < 0 ? "负载 —" : usage[i] + "%"));
            v.setTextColor(usage[i] >= 80 ? cOk : cText);
        }

        // 组标题里的当前频率取该组最大值，方便一眼看出大核跑多快
        for (int gi = 0; gi < groups.size() && gi < groupTitles.size(); gi++) {
            int[] g = groups.get(gi);
            int max = 0, cur = 0;
            for (int c : g) {
                if (c < maxF.length) max = Math.max(max, maxF[c]);
                if (c < curF.length) cur = Math.max(cur, curF[c]);
            }
            String name = groupName(gi, groups.size());
            String range;
            if (soCmin > 0 && max > 0) range = ghz(soCmin) + " - " + ghz(max);
            else if (max > 0) range = "上限 " + ghz(max);
            else range = "频率未知";
            groupTitles.get(gi).setText(name + " · " + g.length + " 核 · " + range
                    + (cur <= 0 ? "（当前全部离线）" : ""));
        }

        // GPU
        gpuModel.setText("型号   " + Gpu.name());
        int gf = gpuFreqNow();
        gpuFreq.setText("频率   " + (gf > 0 ? freqText(gf) : "—（本机不提供）"));
        int gl = gpuLoadNow();
        gpuLoad.setText("负载   " + (gl >= 0 ? gl + "%" : "—（本机不提供）"));
    }

    private int gpuFreqNow() {
        String[] paths = {
                "/sys/class/devfreq/gpufreq/cur_freq",
                "/sys/kernel/gpu/gpu_clock",
                "/sys/class/kgsl/kgsl-3d0/gpuclk",
                "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq",
                "/sys/kernel/debug/pvr/status",
        };
        for (String p : paths) {
            int v = readInt(p);
            if (v > 0) return v / (v > 10000000 ? 1000 : 1);   // 有些节点给 Hz
        }
        return 0;
    }

    private int gpuLoadNow() {
        String[] paths = {
                "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
                "/sys/class/devfreq/gpufreq/gpu_load",
                "/sys/class/devfreq/gpufreq/load",
                "/sys/kernel/gpu/gpu_busy",
        };
        for (String p : paths) {
            String s = readStr(p);
            if (s == null) continue;
            try {
                return (int) Float.parseFloat(s.replaceAll("[^0-9.]", ""));
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private void startTick() {
        stopTick();
        ticker = new Runnable() {
            public void run() {
                update(false);
                handler.postDelayed(this, 1000);
            }
        };
        handler.postDelayed(ticker, 1000);
    }

    private void stopTick() {
        if (ticker != null) {
            handler.removeCallbacks(ticker);
            ticker = null;
        }
    }
}
