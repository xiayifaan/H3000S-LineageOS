package com.tb.toolbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 权限管理：BBK 把设置里的权限界面整个删了，这里用 root 直接 pm grant / revoke，
 * 顺带能改「悬浮窗」这类 appops 权限。
 */
public class PermAct extends Activity {

    // 配色按白天/夜间在 onCreate 里取
    private int C_BG, C_CARD, C_MAIN, C_TEXT, C_SUB, C_OK, C_WARN;

    private final List<AppEntry> all = new ArrayList<AppEntry>();
    private final List<AppEntry> shown = new ArrayList<AppEntry>();
    private AppAdapter adapter;
    private EditText search;
    private CheckBox onlyUser;
    private TextView hint;

    static class AppEntry {
        String pkg;
        String label;
        boolean system;
        String[] perms = new String[0];
        int granted;
        boolean overlay;
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private void colors() {
        C_BG = Col.bg(this);
        C_CARD = Col.card(this);
        C_MAIN = Col.main(this);
        C_TEXT = Col.text(this);
        C_SUB = Col.sub(this);
        C_OK = Col.ok(this);
        C_WARN = Col.warn(this);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        colors();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));

        TextView title = new TextView(this);
        title.setText("权限管理");
        title.setTextSize(23);
        title.setTextColor(C_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        hint = new TextView(this);
        hint.setTextSize(12);
        hint.setTextColor(C_SUB);
        hint.setText("系统的权限界面被删了，这里用 root 直接改");
        hint.setPadding(0, dp(4), 0, dp(10));
        root.addView(hint);

        search = new EditText(this);
        search.setHint("搜索应用名或包名");
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(round(C_CARD, 10));
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                filter();
            }

            public void afterTextChanged(Editable s) {
            }
        });
        root.addView(search, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        onlyUser = new CheckBox(this);
        onlyUser.setText("只显示第三方应用");
        onlyUser.setTextSize(13);
        onlyUser.setTextColor(C_SUB);
        onlyUser.setChecked(true);
        onlyUser.setPadding(dp(4), dp(6), 0, dp(2));
        onlyUser.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                filter();
            }
        });
        root.addView(onlyUser);

        Button testDlg = new Button(this);
        testDlg.setText("测试：请求一个系统权限（看弹窗出不出来）");
        testDlg.setTextSize(13);
        testDlg.setAllCaps(false);
        testDlg.setBackground(round(C_CARD, 10));
        testDlg.setTextColor(C_MAIN);
        testDlg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 1);
            }
        });
        root.addView(testDlg, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(8));
        list.setPadding(0, dp(6), 0, 0);
        list.setClipToPadding(false);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                openDialog(shown.get(pos));
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(Ui.wrap(this, 3, root));

        // 别一进来就弹键盘
        getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        load();
    }

    // ---------------- 数据 ----------------

    private void load() {
        new Thread(new Runnable() {
            public void run() {
                final List<AppEntry> out = new ArrayList<AppEntry>();
                PackageManager pm = getPackageManager();
                List<ApplicationInfo> apps = pm.getInstalledApplications(0);
                for (ApplicationInfo ai : apps) {
                    AppEntry e = new AppEntry();
                    e.pkg = ai.packageName;
                    e.label = String.valueOf(ai.loadLabel(pm));
                    e.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    List<String> ds = new ArrayList<String>();
                    try {
                        PackageInfo pi = pm.getPackageInfo(e.pkg, PackageManager.GET_PERMISSIONS);
                        if (pi.requestedPermissions != null) {
                            for (String p : pi.requestedPermissions) {
                                try {
                                    PermissionInfo info = pm.getPermissionInfo(p, 0);
                                    int base = info.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE;
                                    if (base == PermissionInfo.PROTECTION_DANGEROUS) {
                                        ds.add(p);
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    Collections.sort(ds);
                    e.perms = ds.toArray(new String[0]);
                    int g = 0;
                    for (String p : e.perms) {
                        if (pm.checkPermission(p, e.pkg) == PackageManager.PERMISSION_GRANTED) g++;
                    }
                    e.granted = g;
                    out.add(e);
                }
                Collections.sort(out, new Comparator<AppEntry>() {
                    public int compare(AppEntry a, AppEntry b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });
                runOnUiThread(new Runnable() {
                    public void run() {
                        all.clear();
                        all.addAll(out);
                        filter();
                        hint.setText("系统的权限界面被删了，这里用 root 直接改（共 "
                                + all.size() + " 个应用）");
                    }
                });
            }
        }).start();
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase();
        boolean u = onlyUser.isChecked();
        shown.clear();
        for (AppEntry e : all) {
            if (u && e.system) continue;
            if (q.length() > 0
                    && !e.label.toLowerCase().contains(q)
                    && !e.pkg.toLowerCase().contains(q)) continue;
            shown.add(e);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    // ---------------- root ----------------

    /** 执行一条 root 命令，返回输出（失败返回 null） */
    private String su(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            p.waitFor();
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean overlayAllowed(String pkg) {
        String out = su("appops get " + pkg + " SYSTEM_ALERT_WINDOW");
        return out != null && out.contains("allow");
    }

    // ---------------- 界面对话框 ----------------

    private void openDialog(final AppEntry e) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(6));

        TextView head = new TextView(this);
        head.setText(e.label + "\n" + e.pkg);
        head.setTextSize(13);
        head.setTextColor(C_SUB);
        head.setPadding(0, 0, 0, dp(10));
        box.addView(head);

        // 悬浮窗（appops，不是运行时权限）；状态要问 root，放后台线程读
        final CheckBox ov = new CheckBox(this);
        ov.setText("悬浮窗（允许出现在其他应用上）");
        ov.setTextSize(14);
        ov.setChecked(e.overlay);
        ov.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = ov.isChecked();
                final String pkg = e.pkg;
                final boolean want = on;
                new Thread(new Runnable() {
                    public void run() {
                        su("appops set " + pkg + " SYSTEM_ALERT_WINDOW " + (want ? "allow" : "deny"));
                        final boolean real = overlayAllowed(pkg);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                ov.setChecked(real);
                            }
                        });
                    }
                }).start();
            }
        });
        box.addView(ov);
        new Thread(new Runnable() {
            public void run() {
                final boolean a = overlayAllowed(e.pkg);
                runOnUiThread(new Runnable() {
                    public void run() {
                        e.overlay = a;
                        ov.setChecked(a);
                    }
                });
            }
        }).start();

        // 各危险权限
        final List<CheckBox> boxes = new ArrayList<CheckBox>();
        if (e.perms.length == 0) {
            TextView none = new TextView(this);
            none.setText("这个应用没有申请运行时权限");
            none.setTextSize(13);
            none.setTextColor(C_SUB);
            none.setPadding(0, dp(12), 0, dp(12));
            box.addView(none);
        }
        for (final String p : e.perms) {
            final CheckBox cb = new CheckBox(this);
            cb.setText(shortName(p));
            cb.setTextSize(14);
            cb.setChecked(checkPermission(p, e.pkg) == PackageManager.PERMISSION_GRANTED);
            cb.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    boolean on = cb.isChecked();
                    su("pm " + (on ? "grant" : "revoke") + " " + e.pkg + " " + p);
                    // 回读真实状态，失败就翻回去
                    boolean real = checkPermission(p, e.pkg) == PackageManager.PERMISSION_GRANTED;
                    if (real != on) {
                        cb.setChecked(real);
                        Toast.makeText(PermAct.this, "改不动：" + shortName(p),
                                Toast.LENGTH_SHORT).show();
                    }
                    int g = 0;
                    for (String q : e.perms) {
                        if (checkPermission(q, e.pkg) == PackageManager.PERMISSION_GRANTED) g++;
                    }
                    e.granted = g;
                    adapter.notifyDataSetChanged();
                }
            });
            boxes.add(cb);
            box.addView(cb);
        }

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("权限")
                .setView(sv)
                .setPositiveButton("全部开启", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        StringBuilder sb = new StringBuilder();
                        for (String p : e.perms) {
                            sb.append("pm grant ").append(e.pkg).append(' ').append(p).append("; ");
                        }
                        sb.append("appops set ").append(e.pkg).append(" SYSTEM_ALERT_WINDOW allow");
                        su(sb.toString());
                        toastRefresh(e);
                        d.dismiss();
                    }
                })
                .setNegativeButton("全部关闭", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        StringBuilder sb = new StringBuilder();
                        for (String p : e.perms) {
                            sb.append("pm revoke ").append(e.pkg).append(' ').append(p).append("; ");
                        }
                        sb.append("appops set ").append(e.pkg).append(" SYSTEM_ALERT_WINDOW deny");
                        su(sb.toString());
                        toastRefresh(e);
                        d.dismiss();
                    }
                })
                .setNeutralButton("关闭", null)
                .show();
    }

    private void toastRefresh(AppEntry e) {
        int g = 0;
        for (String q : e.perms) {
            if (checkPermission(q, e.pkg) == PackageManager.PERMISSION_GRANTED) g++;
        }
        e.granted = g;
        e.overlay = overlayAllowed(e.pkg);
        adapter.notifyDataSetChanged();
        Toast.makeText(this, "已修改 " + e.label + "（" + g + "/" + e.perms.length + "）",
                Toast.LENGTH_SHORT).show();
    }

    private int checkPermission(String perm, String pkg) {
        return getPackageManager().checkPermission(perm, pkg);
    }

    /** android.permission.* 去掉前缀，看着短一点 */
    private String shortName(String p) {
        String s = p.startsWith("android.permission.") ? p.substring(19) : p;
        return s.replace('_', ' ').toLowerCase();
    }

    // ---------------- 列表 ----------------

    private class AppAdapter extends BaseAdapter {
        public int getCount() {
            return shown.size();
        }

        public Object getItem(int i) {
            return shown.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int pos, View cv, ViewGroup parent) {
            LinearLayout row;
            if (cv == null) {
                row = new LinearLayout(PermAct.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setBackground(round(C_CARD, 12));
                row.setPadding(dp(14), dp(12), dp(14), dp(12));
            } else {
                row = (LinearLayout) cv;
                row.removeAllViews();
            }
            final AppEntry e = shown.get(pos);

            LinearLayout line1 = new LinearLayout(PermAct.this);
            line1.setOrientation(LinearLayout.HORIZONTAL);
            line1.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(PermAct.this);
            name.setText(e.label);
            name.setTextSize(16);
            name.setTextColor(C_TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            line1.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView cnt = new TextView(PermAct.this);
            int total = e.perms.length;
            // 每次绘制都回读真实状态，避免在弹窗里改完以后右边数字还是旧的
            int ok = 0;
            for (String q : e.perms) {
                if (checkPermission(q, e.pkg) == PackageManager.PERMISSION_GRANTED) ok++;
            }
            e.granted = ok;
            cnt.setText(ok + "/" + total);
            cnt.setTextSize(14);
            cnt.setTypeface(Typeface.DEFAULT_BOLD);
            cnt.setTextColor(ok == total ? C_OK : (ok == 0 ? C_WARN : C_SUB));
            line1.addView(cnt);
            row.addView(line1);

            TextView pkg = new TextView(PermAct.this);
            pkg.setText(e.pkg + (e.system ? "  · 系统" : ""));
            pkg.setTextSize(12);
            pkg.setTextColor(C_SUB);
            pkg.setPadding(0, dp(3), 0, 0);
            row.addView(pkg);

            return row;
        }
    }
}
