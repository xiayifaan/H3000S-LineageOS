package com.tb.toolbox;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.DhcpInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Bundle;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 硬件：把相机能查到的信息列出来。
 * 用 Camera2 的 characteristics 查询，不打开相机、不需要 CAMERA 权限。
 */
public class HardwareAct extends Activity {

    private int cBg, cCard, cText, cSub, cMain, cLine;
    private LinearLayout screenCard, wifiCard, locCard;
    private final android.os.Handler ticker =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            fillRows(screenCard, screenLines());
            fillRows(wifiCard, wifiLines());
            fillRows(locCard, locLines());
            ticker.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cBg = Col.bg(this);
        cCard = Col.card(this);
        cText = Col.text(this);
        cSub = Col.sub(this);
        cMain = Col.main(this);
        cLine = Col.line(this);
        Col.statusBar(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(18));
        root.setClipChildren(false);
        root.setBackgroundColor(cBg);

        ScrollView sv = new ScrollView(this);
        sv.setClipChildren(false);
        sv.addView(root);

        TextView title = new TextView(this);
        title.setText("硬件");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cText);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("相机信息来自 Camera2 接口；屏幕、无线网络与定位每 2 秒刷新");
        sub.setTextSize(12);
        sub.setTextColor(cSub);
        sub.setPadding(0, dp(2), 0, dp(12));
        root.addView(sub);

        screenCard = cardList("屏幕", screenLines());
        root.addView(screenCard);
        root.addView(gapV(14));

        wifiCard = cardList("无线网络", wifiLines());
        root.addView(wifiCard);
        root.addView(gapV(14));
        locCard = cardList("定位", locLines());
        root.addView(locCard);
        root.addView(gapV(14));

        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            String[] ids = cm.getCameraIdList();
            if (ids == null || ids.length == 0) {
                root.addView(cardList("相机", new String[]{"本机没有可用的相机设备"}));
            } else {
                // 只按“能不能出 1 MP 以上的 JPEG”判断，其余一律保留
                java.util.HashMap<String, CameraCharacteristics> all =
                        new java.util.HashMap<String, CameraCharacteristics>();
                for (String id : ids) {
                    try {
                        all.put(id, cm.getCameraCharacteristics(id));
                    } catch (Throwable ignored) {
                    }
                }
                int hidden = 0;
                java.util.ArrayList<String> pool = new java.util.ArrayList<String>();
                for (String id : ids) {
                    CameraCharacteristics cc = all.get(id);
                    if (cc == null) continue;
                    if (!isMainCamera(cc)) {
                        hidden++;
                        continue;
                    }
                    pool.add(id);
                }
                // 像素多的排前面：合并后留下信息最全的那张卡
                java.util.Collections.sort(pool, new java.util.Comparator<String>() {
                    public int compare(String a, String b) {
                        long pa = maxJpegPixels(all.get(a));
                        long pb = maxJpegPixels(all.get(b));
                        return pa == pb ? a.compareTo(b) : (pa > pb ? -1 : 1);
                    }
                });
                java.util.ArrayList<String> keep = new java.util.ArrayList<String>();
                java.util.ArrayList<java.util.ArrayList<String>> groups =
                        new java.util.ArrayList<java.util.ArrayList<String>>();
                java.util.ArrayList<Integer> percents = new java.util.ArrayList<Integer>();
                for (String id : pool) {
                    int hit = -1;
                    int best = 0;
                    for (int k = 0; k < keep.size(); k++) {
                        int pc = overlap(all.get(keep.get(k)), all.get(id));
                        if (pc >= 85 && pc > best) {
                            best = pc;
                            hit = k;
                        }
                    }
                    if (hit >= 0) {
                        groups.get(hit).add(id);
                    } else {
                        keep.add(id);
                        groups.add(new java.util.ArrayList<String>());
                        percents.add(0);
                    }
                }
                for (int k = 0; k < keep.size(); k++) {
                    String id = keep.get(k);
                    CameraCharacteristics cc = all.get(id);
                    java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
                    java.util.Collections.addAll(lines, camLines(id, cc));
                    java.util.ArrayList<String> g = groups.get(k);
                    if (!g.isEmpty()) {
                        StringBuilder sb = new StringBuilder("合并同源 ID ");
                        for (int q = 0; q < g.size(); q++) {
                            if (q > 0) sb.append("、");
                            sb.append(g.get(q));
                        }
                        sb.append("（参数重合 ≥85%）");
                        lines.add(sb.toString());
                    }
                    root.addView(cardList(camTitle(id, cc), lines.toArray(new String[0])));
                    root.addView(gapV(14));
                }
                if (hidden > 0) {
                    root.addView(cardList("其它镜头", new String[]{
                            "另有 " + hidden + " 个凑数 id 已隐藏",
                            "判据：JPEG 最大尺寸不足 1 MP"
                    }));
                    root.addView(gapV(14));
                }
            }
        } catch (Throwable t) {
            root.addView(cardList("相机", new String[]{
                    "读取失败：" + t.getClass().getSimpleName(),
                    String.valueOf(t.getMessage())
            }));
        }

        setContentView(Ui.wrap(this, 1, sv));
        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        Col.statusBar(this);
        ticker.removeCallbacks(refresh);
        ticker.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ticker.removeCallbacks(refresh);
    }

    /** 唯一判据：JPEG 最大尺寸到不到 1 MP。够大就留，不够就是凑数的 */
    /** 两张卡片的参数重合率（0-100），达到 85 就并成一张 */
    private int overlap(CameraCharacteristics a, CameraCharacteristics b) {
        String[] x = tokens(a), y = tokens(b);
        int same = 0;
        for (int i = 0; i < x.length; i++) {
            if (x[i].equals(y[i])) same++;
        }
        return Math.round(same * 100f / x.length);
    }

    /** 参与比对的 10 个特征：只看"是不是同一颗模组"，刻意不含分辨率/帧率这类输出模式差异 */
    private String[] tokens(CameraCharacteristics c) {
        String facing = "?";
        try {
            Integer f = c.get(CameraCharacteristics.LENS_FACING);
            if (f != null) facing = String.valueOf(f);
        } catch (Throwable ignored) {
        }
        String w = "?", h = "?";
        try {
            SizeF sz = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            if (sz != null) {
                w = String.format(java.util.Locale.US, "%.2f", sz.getWidth());
                h = String.format(java.util.Locale.US, "%.2f", sz.getHeight());
            }
        } catch (Throwable ignored) {
        }
        String foc = "?", ap = "?", af = "?", iso = "?";
        try {
            float[] f1 = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if (f1 != null) foc = java.util.Arrays.toString(f1);
        } catch (Throwable ignored) {
        }
        try {
            float[] f2 = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
            if (f2 != null) ap = java.util.Arrays.toString(f2);
        } catch (Throwable ignored) {
        }
        try {
            int[] m = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (m != null) af = java.util.Arrays.toString(m);
        } catch (Throwable ignored) {
        }
        try {
            android.util.Range<Integer> r = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
            if (r != null) iso = r.getLower() + "-" + r.getUpper();
        } catch (Throwable ignored) {
        }
        String flash = "?", level = "?";
        try {
            Boolean f3 = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (f3 != null) flash = f3 ? "1" : "0";
        } catch (Throwable ignored) {
        }
        try {
            Integer lv = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
            if (lv != null) level = String.valueOf(lv);
        } catch (Throwable ignored) {
        }
        return new String[]{facing, w, h, foc, ap, af, iso, flash, level};
    }

    private boolean isMainCamera(CameraCharacteristics c) {
        return maxJpegPixels(c) >= 1000000;
    }

    private long maxJpegPixels(CameraCharacteristics c) {
        try {
            StreamConfigurationMap m = c.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (m == null) return 0;
            Size[] ss = m.getOutputSizes(android.graphics.ImageFormat.JPEG);
            if (ss == null) return 0;
            long best = 0;
            for (Size sz : ss) {
                long px = (long) sz.getWidth() * sz.getHeight();
                if (px > best) best = px;
            }
            return best;
        } catch (Throwable t) {
            return 0;
        }
    }

    private String[] screenLines() {
        ArrayList<String> out = new ArrayList<String>();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        boolean land = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        out.add("分辨率   " + w + " × " + h + "（" + (land ? "横向" : "竖向") + "）");
        out.add("屏幕密度   " + dm.densityDpi + " dpi（密度 "
                + String.format(Locale.US, "%.2f", dm.density) + "）");
        if (dm.xdpi > 0 && dm.ydpi > 0) {
            double in = Math.sqrt(Math.pow(w / dm.xdpi, 2) + Math.pow(h / dm.ydpi, 2));
            out.add("物理尺寸   约 " + String.format(Locale.US, "%.1f", in) + " 英寸（按系统 dpi 折算）");
        }
        android.view.Display d = getWindowManager().getDefaultDisplay();
        out.add("刷新率   " + fmtHz(d.getRefreshRate()));
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            android.view.Display.Mode[] ms = d.getSupportedModes();
            if (ms != null && ms.length > 1) {
                StringBuilder sb = new StringBuilder();
                for (android.view.Display.Mode m : ms) {
                    if (sb.length() > 0) sb.append("、");
                    sb.append(m.getPhysicalWidth()).append("×").append(m.getPhysicalHeight())
                            .append("@").append(fmtHz(m.getRefreshRate()));
                }
                out.add("支持模式   " + sb);
            }
        }
        int br = Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS, -1);
        if (br >= 0) {
            out.add("当前亮度   " + br + " / 255（约 " + (br * 100 / 255) + "%）");
        }
        out.add("触摸屏   " + (getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_TOUCHSCREEN) ? "支持" : "不支持"));
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            String hdr = "不支持";
            android.view.Display.HdrCapabilities hc = d.getHdrCapabilities();
            if (hc != null && hc.getSupportedHdrTypes() != null) {
                StringBuilder sb = new StringBuilder();
                for (int t : hc.getSupportedHdrTypes()) {
                    if (sb.length() > 0) sb.append("、");
                    sb.append(hdrName(t));
                }
                if (sb.length() > 0) hdr = sb.toString();
            }
            out.add("HDR   " + hdr);
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            out.add("广色域   " + (d.isWideColorGamut() ? "支持" : "不支持"));
        }
        return out.toArray(new String[0]);
    }

    private String fmtHz(float hz) {
        // 面板报 60.000004 这种值，别显示成 60.00
        boolean whole = Math.abs(hz - Math.round(hz)) < 0.05f;
        return String.format(Locale.US, whole ? "%.0f Hz" : "%.2f Hz", hz);
    }

    private String hdrName(int t) {
        switch (t) {
            case 1: return "Dolby Vision";
            case 2: return "HDR10";
            case 3: return "HLG";
            case 4: return "HDR10+";
            default: return "类型" + t;
        }
    }

    private String[] wifiLines() {
        ArrayList<String> out = new ArrayList<String>();
        WifiManager wm = (WifiManager) getApplicationContext()
                .getSystemService(WIFI_SERVICE);
        if (wm == null) {
            out.add("状态   本机没有 WLAN 模块");
            return out.toArray(new String[0]);
        }
        try {
            out.add("开关   " + (wm.isWifiEnabled() ? "已开启" : "已关闭"));
            WifiInfo wi = wm.getConnectionInfo();
            if (wi == null || wi.getNetworkId() < 0) {
                out.add("连接   未连接任何网络");
                return out.toArray(new String[0]);
            }

            String ssid = wi.getSSID();
            if (ssid != null && ssid.length() > 1 && ssid.startsWith("\"")
                    && ssid.endsWith("\"")) {
                ssid = ssid.substring(1, ssid.length() - 1);
            }
            if (ssid == null || ssid.equals("<unknown ssid>")) {
                ssid = "读不到（Android 12+ 需要定位权限）";
            }
            out.add("名称   " + ssid);

            String bssid = wi.getBSSID();
            out.add("接入点 MAC   " + (bssid == null ? "—" : bssid));

            int rssi = wi.getRssi();
            if (rssi > -200 && rssi < 0) {
                out.add("信号   " + rssi + " dBm（约 "
                        + WifiManager.calculateSignalLevel(rssi, 100) + "%）");
            }

            int freq = wi.getFrequency();
            if (freq > 0) {
                String band = freq >= 4900 ? "5 GHz" : (freq >= 2400 ? "2.4 GHz" : "—");
                int ch = freq >= 4900 ? (freq - 5000) / 5
                        : (freq >= 2400 ? (freq - 2407) / 5 : -1);
                out.add("频段   " + band + " · " + freq + " MHz"
                        + (ch > 0 ? " · 信道 " + ch : ""));
            }

            int speed = wi.getLinkSpeed();
            if (speed > 0) out.add("协商速率   " + speed + " Mbps");

            DhcpInfo dh = wm.getDhcpInfo();
            if (dh != null) {
                if (dh.ipAddress != 0) out.add("本机 IP   " + ipStr(dh.ipAddress));
                if (dh.gateway != 0) out.add("网关   " + ipStr(dh.gateway));
                StringBuilder dns = new StringBuilder();
                if (dh.dns1 != 0) dns.append(ipStr(dh.dns1));
                if (dh.dns2 != 0) {
                    if (dns.length() > 0) dns.append(" / ");
                    dns.append(ipStr(dh.dns2));
                }
                if (dns.length() > 0) out.add("DNS   " + dns);
            }

            String mac = wi.getMacAddress();
            out.add("本机 MAC   " + (mac == null || mac.equals("02:00:00:00:00:00")
                    ? "隐藏（Android 6+）" : mac));
        } catch (Throwable t) {
            out.add("读取失败：" + t.getClass().getSimpleName());
        }
        return out.toArray(new String[0]);
    }

    private String ipStr(int v) {
        return (v & 0xff) + "." + ((v >> 8) & 0xff) + "."
                + ((v >> 16) & 0xff) + "." + ((v >> 24) & 0xff);
    }

    private String[] locLines() {
        ArrayList<String> out = new ArrayList<String>();
        try {
            PackageManager pm = getPackageManager();
            out.add("GPS 硬件   "
                    + (pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
                    ? "有" : "无"));
            out.add("网络定位硬件   "
                    + (pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_NETWORK)
                    ? "有" : "无"));

            int mode = Settings.Secure.getInt(getContentResolver(), "location_mode", -1);
            String modeName;
            switch (mode) {
                case 3: modeName = "高精度（GPS + 网络）"; break;
                case 2: modeName = "省电（仅网络）"; break;
                case 1: modeName = "仅设备（仅 GPS）"; break;
                case 0: modeName = "已关闭"; break;
                default: modeName = "读不到"; break;
            }
            out.add("定位开关   " + modeName);

            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (lm != null) {
                java.util.List<String> all = lm.getProviders(false);
                boolean none = (all == null || all.isEmpty());
                out.add("已注册提供者   " + (none ? "无" : join(all)));
                out.add("GPS 提供者   " + provName(lm, LocationManager.GPS_PROVIDER));
                out.add("网络提供者   " + provName(lm, LocationManager.NETWORK_PROVIDER));
                out.add("被动提供者   " + provName(lm, LocationManager.PASSIVE_PROVIDER));
                if (none) {
                    out.add("结论   系统没注册任何位置提供者，定位实际不可用");
                }
            }
        } catch (Throwable t) {
            out.add("读取失败：" + t.getClass().getSimpleName());
        }
        return out.toArray(new String[0]);
    }

    private String join(java.util.List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append("、");
            sb.append(s);
        }
        return sb.toString();
    }

    private String provName(LocationManager lm, String p) {
        try {
            java.util.List<String> all = lm.getProviders(false);
            if (all == null || !all.contains(p)) return "本机不支持";
            return lm.isProviderEnabled(p) ? "已开启" : "已关闭";
        } catch (Throwable t) {
            return "—";
        }
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String camTitle(String id, CameraCharacteristics c) {
        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        String name;
        if (facing == null) name = "相机 " + id;
        else if (facing == CameraCharacteristics.LENS_FACING_BACK) name = "后置相机";
        else if (facing == CameraCharacteristics.LENS_FACING_FRONT) name = "前置相机";
        else name = "外接相机";
        return name + "（ID " + id + "）";
    }

    private String[] camLines(String id, CameraCharacteristics c) {
        ArrayList<String> out = new ArrayList<String>();

        Integer level = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
        out.add("硬件级别   " + levelName(level));

        Size px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        if (px != null) {
            String mp = mp(px.getWidth(), px.getHeight());
            out.add("传感器像素   " + px.getWidth() + " × " + px.getHeight()
                    + (mp.startsWith("不足") ? "（" + mp + " MP）" : "（约 " + mp + " MP）"));
        }

        SizeF phys = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        if (phys != null) {
            out.add("传感器尺寸   " + f2(phys.getWidth()) + " × " + f2(phys.getHeight()) + " mm"
                    + "（1/" + formatInch(phys) + "）");
        }

        float[] aps = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
        if (aps != null && aps.length > 0) {
            StringBuilder sb = new StringBuilder();
            for (float a : aps) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append("f/").append(f1(a));
            }
            out.add("光圈   " + sb);
        }

        float[] fls = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        if (fls != null && fls.length > 0) {
            StringBuilder sb = new StringBuilder();
            for (float f : fls) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(f1(f)).append(" mm");
            }
            if (phys != null) {
                float eq = equiv35(fls[0], phys);
                if (eq > 0) sb.append("（等效 ").append(Math.round(eq)).append(" mm）");
            }
            out.add("焦距   " + sb);
        }

        int[] af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        out.add("对焦   " + afName(af));

        StreamConfigurationMap map =
                c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map != null) {
            Size[] jpeg = map.getOutputSizes(android.graphics.ImageFormat.JPEG);
            if (jpeg != null && jpeg.length > 0) {
                Size best = jpeg[0];
                for (Size s : jpeg) {
                    if ((long) s.getWidth() * s.getHeight()
                            > (long) best.getWidth() * best.getHeight()) best = s;
                }
                out.add("最大拍照   " + best.getWidth() + " × " + best.getHeight());
                long ns = map.getOutputMinFrameDuration(
                        android.graphics.ImageFormat.JPEG, best);
                if (ns > 0 && div(ns) > 0) {
                    out.add("该尺寸最高   " + div(ns) + " fps");
                }
            }
        }

        Range<Integer> iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
        if (iso != null) {
            out.add("ISO 范围   " + iso.getLower() + " - " + iso.getUpper());
        }

        return out.toArray(new String[0]);
    }

    private int div(long v) {
        return v <= 0 ? 0 : (int) (1000000000L / v);
    }

    private float equiv35(float focal, SizeF phys) {
        double diag = Math.sqrt(phys.getWidth() * phys.getWidth()
                + phys.getHeight() * phys.getHeight());
        if (diag <= 0) return 0;
        double crop = 43.27 / diag;          // 全画幅对角 43.27mm
        return (float) (focal * crop);
    }

    private String formatInch(SizeF phys) {
        double diag = Math.sqrt(phys.getWidth() * phys.getWidth()
                + phys.getHeight() * phys.getHeight());
        if (diag <= 0) return "?";
        double inch = 16.0 / diag;           // 以 16mm 为 1" 的行业习惯
        return f1((float) inch);
    }

    private String levelName(Integer l) {
        if (l == null) return "—";
        switch (l) {
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY:
                return "LEGACY（走 Camera1 兼容层）";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED:
                return "LIMITED";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL:
                return "FULL";
            case CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3:
                return "LEVEL_3";
            default:
                return String.valueOf(l);
        }
    }

    private String afName(int[] modes) {
        if (modes == null || modes.length == 0) return "不支持";
        boolean af = false, caf = false, mf = false, fixed = false;
        for (int m : modes) {
            if (m == CameraCharacteristics.CONTROL_AF_MODE_AUTO
                    || m == CameraCharacteristics.CONTROL_AF_MODE_MACRO) af = true;
            if (m == CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                    || m == CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO) caf = true;
            if (m == CameraCharacteristics.CONTROL_AF_MODE_OFF) {
                fixed = true;
                mf = true;
            }
        }
        ArrayList<String> s = new ArrayList<String>();
        if (af) s.add("自动");
        if (caf) s.add("连续自动");
        if (mf) s.add("手动/固定");
        if (s.isEmpty()) return "无";
        StringBuilder sb = new StringBuilder();
        for (String x : s) {
            if (sb.length() > 0) sb.append("、");
            sb.append(x);
        }
        return sb.toString();
    }

    /** 像素数按"百万"四舍五入；小到不足 1MP 的直接给区间，免得显示 0 */
    private String mp(int w, int h) {
        long total = (long) w * h;
        long m = Math.round(total / 1000000.0);
        if (m <= 0) return "不足 1";
        return String.valueOf(m);
    }

    private String f1(float v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private String f2(float v) {
        return String.format(Locale.US, "%.2f", v);
    }

    /**
     * 只改卡片里的正文行。复用已有 TextView、内容没变就不动，
     * 免得每 2 秒造十来个 View 给 GC 添麻烦。
     */
    private void fillRows(LinearLayout box, String[] lines) {
        if (box == null) return;
        int have = box.getChildCount() - 1;
        for (int i = 0; i < lines.length; i++) {
            if (i < have) {
                TextView v = (TextView) box.getChildAt(i + 1);
                CharSequence old = v.getText();
                if (old == null || !old.toString().equals(lines[i])) {
                    v.setText(lines[i]);
                }
            } else {
                TextView v = new TextView(this);
                v.setTextSize(14);
                v.setTextColor(cText);
                v.setPadding(0, dp(8), 0, 0);
                v.setText(lines[i]);
                box.addView(v);
            }
        }
        if (have > lines.length) {
            box.removeViews(lines.length + 1, have - lines.length);
        }
    }

    private View gapV(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    private LinearLayout cardList(String name, String[] lines) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(cCard);
        g.setCornerRadius(dp(14));
        box.setBackground(g);
        box.setElevation(dp(2));

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(12);
        t.setTextColor(cMain);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);

        for (String line : lines) {
            TextView v = new TextView(this);
            v.setText(line);
            v.setTextSize(14);
            v.setTextColor(cText);
            v.setPadding(0, dp(8), 0, 0);
            box.addView(v);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), 0, dp(2), 0);
        box.setLayoutParams(lp);
        return box;
    }
}
