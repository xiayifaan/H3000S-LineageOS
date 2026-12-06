# 移植要点（LineageOS 15.1 / H3000S）

面向想复现或接手的人。只记方法与坑，不含任何厂商文件、镜像和刷机命令。

## 基本做法

基底是小米平板 3（`cappu`）的 LineageOS 15.1 `system.img`，**原地打补丁**而不是重建文件系统：

- 用 `tools/androidfs.py` 只读遍历镜像（`FsTree(SparseMap(path))` 或 `FsTree(RawFile(path))`）
- 用 `scripts/` 里的构建脚本按块就地改写 inode 数据；被替换的文件复用原 inode，新增文件另开 inode
- 好处：xattr / SELinux 标签 / 属主 / 时间戳全部保留，不需要跑 `mkfs`，也不需要 root 目录重建
- 代价：改完要自己维护 FAT / checksum，收尾时清 `GDT_CSUM`（`ro_compat` 由 `0x13` 改 `0x3`）

## 镜像层面的硬约束

- **system 必须 1536 MiB 的 sparse**（`TOTAL_BLOCKS = 393216`）。超过 1.5 GB 的非 sparse 镜像，32 位 `fastboot` 会 `std::bad_alloc`
- 大镜像优先走 TWRP 内的块设备写入，或用分区镜像直刷；`fastboot flash` 只在镜像足够小时可靠
- `boot.img` 头里 `id[8]` 是 32 字节字段：只写 20 字节会让后续所有字段左移 12 字节，表现为「刷完直接进 fastboot」
- boot 的 ramdisk 必须带 `ro.hardware.egl=mtk`。缺这一条 SurfaceFlinger 起不来，表现为卡开机动画 / init 反复重启 zygote
- `persist.sys.aal.function=0` 关闭 MTK AAL，否则背光会出现层级式乱跳

## 静态库与 HAL 的配对

- 8.1 的蓝牙栈是 64 位 HIDL 服务，需要 64 位 `libbt-vendor.so`；MTK 这一代只发布过 32 位版本 → 蓝牙无法启用，处理办法是把对应 `.rc` 改名 `.off` 冻结，避免开机崩溃
- Wi-Fi 的 `wpa_supplicant` 必须用与原厂同代的版本；用 cappu 的版本会向驱动发 MTK 私有 wext 命令，最终 `DRIVER-STATE HANGED`
- `libhardware_legacy.so` 里把固件路径常量指向可写位置（例如 `/data/local/tmp/...`），否则 netd 的 `softap fwreload` 返回 400
- 图形栈：gralloc / hwcomposer / memtrack 六件套必须整组来自同一代（8.1 cappu），不能和原厂 7.0 的混用；混用表现为 `eglSwapBuffers` 返回 `EGL_BAD_SURFACE`
- 音频：`audio.primary` 与 `mixer_paths.xml` / `audio_policy.conf` 必须同代；7.0 的 policy 会让 8.1 的输出通道打不开

## 步步高定制带来的坑

- `NotificationManagerService` 只放行 `android` / `com.android.*` / `com.bbk.*` / `com.eebbk.*` / `com.xtc.*` / `com.mediatek.*` 前缀，第三方通知直接丢弃；可用 `persist.sys.run_cts=true` 绕过
- 运行时权限界面被裁：`GrantPermissionsActivity` 被调起后静默授予，应用信息页没有「权限」入口；只能 root 后 `pm grant/revoke`
- 原厂 Settings 用平台签名并挂在 `android.uid.system`，换 AOSP Settings 会被 PackageManager 剔除
- `com.eebbk.parentsupport` 会联网同步云端限时规则，把应用判为「今日 0 秒」并反复弹窗；`pm disable-user` 后仍会被 PERSISTENT 拉起

## 验证顺序（省时间）

1. 能否进 fastboot / recovery（判断 boot 头是否写坏）
2. 能否过开机动画（判断 ramdisk 与 EGL 属性）
3. `sys.boot_completed=1` 后看 SurfaceFlinger 与音频服务是否起来
4. 再逐项验 Wi-Fi、声音、亮度、按键

## A10（已放弃）

同机试过 LineageOS 17.1，能开机进桌面，但 Wi-Fi/蓝牙（用户态是博通栈）、视频解码（OMX 一开就内核 data abort）、文件管理器（`vold` 只走 sdcardfs）都无法解决，脚本留在 `tools/a10/` 仅作存档。
