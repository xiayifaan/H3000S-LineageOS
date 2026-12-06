package com.tb.toolbox;

import android.app.Activity;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** 测试：手电筒 + 麦克风实时分贝 */
public class TestAct extends Activity {

    private int cBg, cCard, cMain, cText, cSub, cOk, cWarn;
    private TextView state;
    private Switch sw;
    private String torchId;
    private boolean on;

    // 麦克风
    private TextView micVal, micSub;
    private Switch micSw;
    private AudioRecord rec;
    private Thread micThread;
    private volatile boolean micRunning;
    private boolean micAskPending;
    /** 依次尝试的采集源：默认 / 语音识别 / 通话 / 录像 / 未处理 */
    private static final int[] SOURCES = {
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.CAMCORDER,
            9 /* UNPROCESSED, API 24+ */
    };
    private static final String[] SOURCE_NAMES = {
            "MIC", "VOICE_RECOGNITION", "VOICE_COMMUNICATION", "CAMCORDER", "UNPROCESSED"
    };
    private int srcIndex;

    private static final int REQ_MIC = 41;
    /** 这台机 HAL 原生就是 48 kHz，用 44.1 k 会被重采样，采出来只有底噪 */
    private static final int RATE = 48000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        colors();
        Col.statusBar(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(cBg);
        page.setPadding(dp(16), dp(14), dp(16), dp(18));
        page.setClipChildren(false);
        page.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText("测试");
        title.setTextSize(24);
        title.setTextColor(cText);
        page.addView(title);

        TextView sub = new TextView(this);
        sub.setText("直接操作硬件的开关，出错会告诉你原因");
        sub.setTextSize(12.5f);
        sub.setTextColor(cSub);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        slp.bottomMargin = dp(14);
        page.addView(sub, slp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(cCard, 14));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(10);
        page.addView(card, clp);

        TextView name = new TextView(this);
        name.setText("手电筒");
        name.setTextSize(13);
        name.setTextColor(cMain);
        card.addView(name);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        card.addView(row, rlp);

        state = new TextView(this);
        state.setText("读取中…");
        state.setTextSize(15);
        state.setTextColor(cText);
        state.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(state);

        sw = new Switch(this);
        sw.setEnabled(false);
        row.addView(sw);

        TextView hint = new TextView(this);
        hint.setText("走 Camera2 的 setTorchMode，需要这台机的相机 HAL 支持闪光灯；\n"
                + "CCD 拍不了照的凑数 id 一般也能点灯。");
        hint.setTextSize(11.5f);
        hint.setTextColor(cSub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(4);
        card.addView(hint, hlp);

        page.addView(micCard());

        ScrollView sc = new ScrollView(this);
        sc.addView(page);
        setContentView(Ui.wrap(this, 2, sc));

        page.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
            }
        });

        sw.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                apply(sw.isChecked());
            }
        });

        findTorch();
    }

    /** 麦克风卡片：开关一开就实时读数（约 10 次/秒） */
    private View micCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(cCard, 14));
        card.setElevation(dp(2));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(10);
        card.setLayoutParams(clp);

        TextView name = new TextView(this);
        name.setText("麦克风");
        name.setTextSize(13);
        name.setTextColor(cMain);
        card.addView(name);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        card.addView(row, rlp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(col);

        micVal = new TextView(this);
        micVal.setText("— dB");
        micVal.setTextSize(22);
        micVal.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        micVal.setTextColor(cText);
        col.addView(micVal);

        micSub = new TextView(this);
        micSub.setText("未开始");
        micSub.setTextSize(11.5f);
        micSub.setTextColor(cSub);
        col.addView(micSub);

        micSw = new Switch(this);
        row.addView(micSw);

        // 换采集源（不同 source 在 MTK HAL 上走的路由可能不同）
        TextView srcBtn = new TextView(this);
        srcBtn.setText("换采集源（当前 " + SOURCE_NAMES[srcIndex] + "）");
        srcBtn.setTextSize(12);
        srcBtn.setTextColor(cMain);
        srcBtn.setPadding(0, dp(8), 0, dp(2));
        card.addView(srcBtn);
        srcBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                srcIndex = (srcIndex + 1) % SOURCES.length;
                ((TextView) v).setText("换采集源（当前 " + SOURCE_NAMES[srcIndex] + "）");
                if (micRunning) {
                    stopMic("已停止");
                    micSw.setChecked(true);
                    startMic();
                }
            }
        });

        TextView hint = new TextView(this);
        hint.setText("用 AudioRecord 直接读麦克风原始 PCM，算出 RMS 后换算成声压级；\n"
                + "安静房间大约 30~40 dB，正常说话 60~70 dB。");
        hint.setTextSize(11.5f);
        hint.setTextColor(cSub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(4);
        card.addView(hint, hlp);

        micSw.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (micSw.isChecked()) startMic();
                else stopMic("已停止");
            }
        });
        return card;
    }

    private void startMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            // 这台机的权限确认界面是坏的（反复重启、永不回调），先试 root 直接授予
            micSub.setText("正在申请录音权限…");
            if (rootGrantMic()) {
                micSub.setTextColor(cSub);
            } else {
                micAskPending = true;
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            micSw.setChecked(false);
            micSub.setText("没有录音权限（权限界面被删了，root 也没给上）");
            micSub.setTextColor(cWarn);
            return;
        }
        try {
            int min = AudioRecord.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufBytes = Math.max(min, RATE / 5 * 2); // 约 200ms
            rec = new AudioRecord(SOURCES[srcIndex], RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioRecord 初始化失败");
            }
            rec.startRecording();
            micRunning = true;
            micSub.setText("录音中…（" + SOURCE_NAMES[srcIndex] + " @ " + RATE / 1000 + " kHz）");
            micSub.setTextColor(cSub);
            micThread = new Thread(new Runnable() {
                public void run() {
                    short[] buf = new short[2048];
                    long last = 0;
                    while (micRunning) {
                        int n = rec.read(buf, 0, buf.length);
                        if (n <= 0) continue;
                        double sum = 0;
                        int peak = 0;
                        for (int i = 0; i < n; i++) {
                            int v = buf[i];
                            sum += (double) v * v;
                            int a = Math.abs(v);
                            if (a > peak) peak = a;
                        }
                        double rms = Math.sqrt(sum / n);
                        final double dbfs = rms <= 1e-9 ? -120.0
                                : 20.0 * Math.log10(rms / 32768.0);
                        // 用满量程约 94 dB SPL 的经验校准，只作参考
                        final double spl = Math.max(0, Math.min(130, dbfs + 94));
                        long now = System.currentTimeMillis();
                        if (now - last >= 90) {
                            last = now;
                            final double pk = peak <= 0 ? -120.0
                                    : 20.0 * Math.log10(peak / 32768.0) + 94;
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    // 已经在 stopMic 里关掉了，别把旧读数刷回来
                                    if (!micRunning || micVal == null) return;
                                    micVal.setText(String.format(java.util.Locale.US,
                                            "%.0f dB", spl));
                                    micVal.setTextColor(spl >= 85 ? cWarn
                                            : (spl >= 45 ? cOk : cText));
                                    micSub.setText(String.format(java.util.Locale.US,
                                            "%.1f dBFS · 峰值 %.0f dB", dbfs, pk));
                                    micSub.setTextColor(cSub);
                                }
                            });
                        }
                    }
                }
            }, "mic-meter");
            micThread.start();
            micSw.setChecked(true);
            micSw.setEnabled(true);
        } catch (Throwable t) {
            micSw.setChecked(false);
            stopMic("打开失败：" + t.getClass().getSimpleName());
        }
    }

    /** 用 root 直接 pm grant（BBK 7.0 的权限确认界面不可用，只能这样补） */
    private boolean rootGrantMic() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                    "pm grant " + getPackageName() + " android.permission.RECORD_AUDIO"});
            p.waitFor();
        } catch (Throwable ignored) {
            return false;
        }
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void stopMic(String why) {
        micRunning = false;
        try {
            if (micThread != null) micThread.join(400);
        } catch (Throwable ignored) {
        }
        micThread = null;
        try {
            if (rec != null) {
                if (rec.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) rec.stop();
                rec.release();
            }
        } catch (Throwable ignored) {
        }
        rec = null;
        if (micSw != null) micSw.setChecked(false);
        if (micVal != null) {
            micVal.setText("— dB");
            micVal.setTextColor(cText);
        }
        if (micSub != null) {
            micSub.setText(why);
            micSub.setTextColor(cSub);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_MIC) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            micAskPending = false;
            if (ok) {
                micSw.setChecked(true);
                startMic();
            } else {
                micSw.setChecked(false);
                micSub.setText("没有录音权限（这个系统的权限界面被删了，可用 root 的 pm grant 补）");
                micSub.setTextColor(cWarn);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.tickTheme(this);
        // 回来时按系统真实状态同步（可能在相机里关掉了）
        if (torchId != null) {
            try {
                boolean cur = ((CameraManager) getSystemService(CAMERA_SERVICE))
                        .getCameraCharacteristics(torchId).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (!cur) reset("这颗相机没有闪光灯");
            } catch (Throwable ignored) {
            }
        }
        // 权限回调有时不回来，回前台自己补一次
        if (micSw != null && micSw.isChecked() && !micRunning) startMic();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (micRunning) stopMic("已停止（页面切走）");
    }

    private void findTorch() {
        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        if (cm == null) {
            reset("系统没有 CameraManager");
            return;
        }
        try {
            String fallback = null;
            for (String id : cm.getCameraIdList()) {
                try {
                    Boolean has = cm.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (has != null && has) {
                        Integer facing = cm.getCameraCharacteristics(id)
                                .get(CameraCharacteristics.LENS_FACING);
                        if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                            torchId = id;
                            break;
                        }
                        if (fallback == null) fallback = id;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (torchId == null) torchId = fallback;
        } catch (Throwable t) {
            reset("读不到相机列表：" + t.getClass().getSimpleName());
            return;
        }
        if (torchId == null) {
            reset("这台机没有带闪光灯的相机");
            return;
        }
        state.setText("关（用相机 ID " + torchId + "）");
        state.setTextColor(cText);
        sw.setEnabled(true);
        sw.setChecked(false);
    }

    private void apply(boolean want) {
        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            cm.setTorchMode(torchId, want);
            on = want;
            state.setText((want ? "开" : "关") + "（用相机 ID " + torchId + "）");
            state.setTextColor(want ? cOk : cText);
        } catch (Throwable t) {
            sw.setChecked(!want);
            state.setText("切换失败：" + t.getClass().getSimpleName());
            state.setTextColor(cWarn);
            Toast.makeText(this, "点灯失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void reset(String why) {
        state.setText(why);
        state.setTextColor(cWarn);
        sw.setChecked(false);
        sw.setEnabled(false);
    }

    private void colors() {
        cBg = Col.bg(this);
        cCard = Col.card(this);
        cMain = Col.main(this);
        cText = Col.text(this);
        cSub = Col.sub(this);
        cOk = Col.ok(this);
        cWarn = Col.warn(this);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private android.graphics.drawable.GradientDrawable rounded(int color, float radiusDp) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
}