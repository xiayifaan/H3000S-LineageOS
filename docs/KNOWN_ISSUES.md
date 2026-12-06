# 已知问题（LineageOS 15.1）

按「能不能修」分类，方便后来的人少走弯路。

## 一、系统层可修（有明确方向，未做完）

| 问题 | 原因 | 方向 |
|---|---|---|
| 录屏 / 部分视频黑屏 | 软编码器只有 32 位，`persist.media.treble_omx=false` 时 64 位框架加载不到 | 打开 `treble_omx` 或改用 `OMX.google.h264.encoder`（需在 `media_codecs.xml` 补条目） |
| 浏览器 / WebView 崩溃 | `/system/app/webview` 里只放了 APK，缺 `/lib/{arm,arm64}` 解包目录（约 209 MB） | 把 APK 内的 `lib/*/libwebviewchromium.so` 解出来放到 `app/webview/lib/` |
| 图库/相册软重启 | sensors HAL 上报了不存在的 handle | 过滤 sensors 列表或换 HAL |
| 输入法没有拼音 | AOSP LatinIME 本就没有中文词库 | 装第三方输入法（如谷歌拼音） |
| `ro.product.name` 仍显示 Mi Pad | 移植自 cappu | 改 `build.prop`（注意别破坏指纹一致性） |

## 二、需要改内核（没有源码，基本做不了）

- 自动亮度：内核没有光感驱动
- 指纹：无驱动
- 手电筒：LM3644 无驱动
- 有线耳机检测：`/sys/class/switch/h2w/state` 恒 0，驱动不上报
- 电池温度显示 ×10（内核上报 `t=29` 而非 `290`，healthd 按规范除以 10）

## 三、真的没有（缺厂商库）

- **蓝牙**：8.1 的蓝牙栈是 64 位 HIDL 服务，需要 64 位 `libbt-vendor.so`；MTK 只给过 32 位（13,844 B）。同代 Acer A3-A50、BBK 原厂包都一样，说明厂商从未发布。
- **相机**：7.0 的 camera blob 与 8.1 framework 的 ABI 对不上；cappu 的 8.1 camera 又依赖不同 sensor。
- **GPS**：`config_gpsHardwareSupport` 在 framework 里被写死为 false，且没有 GNSS HAL。

## 四、步步高定制导致的坑

- **通知**：`NotificationManagerService` 只放行 `android` / `com.android.*` / `com.bbk.*` / `com.eebbk.*` / `com.xtc.*` / `com.mediatek.*` 前缀，第三方 App 的通知被直接丢弃。绕法：`persist.sys.run_cts=true`。
- **运行时权限界面被删**：`GrantPermissionsActivity` 被调起后会**静默授予**，应用信息页也没有「权限」入口。只能 root 用 `pm grant/revoke`。
- **Settings 不可替换**：原厂 Settings 用平台签名 + `android.uid.system`，换 AOSP 版本会被 PackageManager 剔除。
- **家长管控**：`com.eebbk.parentsupport` 会联网同步云端限时规则，把应用判成「今日 0 秒」并每帧弹窗。`pm disable-user` 后仍会被 `PERSISTENT` 拉起。
