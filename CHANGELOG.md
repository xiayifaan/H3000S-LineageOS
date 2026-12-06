BBK S3 Pro (H3000S) LineageOS 15.1 移植 —— 更新日志
========================================================
基底：@小六六 的 15.1（15.1-20260918-UNOFFICIAL-h3000s）system.img 原地打补丁
内核：@momeijintan 的修复内核（GitHub Actions 自编，关掉了 SOC 补丁）
说明：只改 system 与 boot，不动 recovery；所有镜像都在 D:\Deepseek\s15\out\

--------------------------------------------------------
一、版本台账
--------------------------------------------------------
v1   11-21  以原版 system.img 为底，把上一任补丁集（67 项：41 个汉化 APK、
             图形库、固件、音频、platform.xml）打进 system；冻结蓝牙；
             build.prop 改 MTK 蓝牙/关闭 AAL；补 Snap + Recorder
             → 能开机、中文界面、WiFi 可用

v2   11-21  去掉 Messaging（messaging.apk → .off）

v3   11-21  打开屏幕虚拟导航键（qemu.hw.mainkeys=0）

v4   11-21  去掉 FM 电台（FMRadio.apk → .off）

v5   11-21  去掉 Camera2（相机 HAL 不通，打开就黑）

v6   11-21  去掉 Snap（与 Camera2 重复，桌面上两个"相机"）
             —— 此后 v9~v26 都以 v6 为基座

v7   11-21  把 Google WebView 138 塞进 system（双 ABI）
             → 32 位 App 崩（lib/arm64 被优先加载），弃用

v9   11-22  音频：换 cappu 的 mixer_paths.xml + audio_policy.conf
v10  11-22  音频：加 cappu 的 audio.primary.mt8173.so（32/64 位）
v11  11-22  音频：递归补齐 167 个 MTK 音频依赖库
v12  11-22  音频：libaudioroute.so 用 BBK 版 → 卡开机循环
v13  11-22  音频：libaudioroute.so 改回 cappu 版 → 能开机，HAL 起来但仍无声
v14  11-22  音频：mixer_paths.xml 换回步步高原厂 2,854 B → 仍无声
             （以上 v9~v14 全部无效，真正原因见 v21）

v15  11-22  音频：步步高 HAL 32/64 双份 + 63/59 个依赖
             → audio_policy.conf 是 7.0 的，框架开不出输出

v17  11-22  只换两个文件（audio.primary 64 位 594,216 + libaudioroute 18,312）
v18  11-22  v17 + 8.1 的 audio_policy.conf（6,617）

v19  11-22  boot：加 firstboot 服务（ramdisk 里 /sbin/firstboot.sh +
             init.rc 的 service/on prop:sys.boot_completed=1）
             用于开机后自动执行 settings（时间同步、验证服务器等）

v20  11-22  boot：原厂 7.0 内核 + 15.1 ramdisk → 卡 fastboot，弃用

v21  11-23  ★重大修复：superblock 的 ro_compat 从 0x13 改成 0x3
             （去掉 ext4 的 GDT_CSUM 位）
             —— 之前所有镜像的 group descriptor 校验和都是错的，
                内核把 /system 判为损坏并强制只读，
                audioserver 写不了音频配置 → 全程无声
             结果：/system 可写、TWRP 能挂载、**声音正常**

v22  11-23  system：build.prop 优化版（284 行，去小米残留、去重、
             指纹保留 7.0）+ Acer 的 libstagefrighthw.so（32/64 位）
             → 录屏仍失败（见 v27）

v23  11-23  移植小猫咪包里 3 个关键文件：
             vendor/lib/hw/audio.primary.mt8173.so 523,716（32 位，原来放错成 64 位）
             vendor/lib64/libbt-vendor.so 68,840（唯一的 MTK 64 位 BT vendor）
             vendor/lib/libstagefrighthw.so 21,452

v24  11-23  关虚拟导航键（mainkeys=1）+ firstboot 加时间同步三条
             （后来用户要求改回，见 v31）

v25  11-23  开机向导换 cappu 完整版 LineageSetupWizard.apk 2,750,609 B
             （含中文，原是 102 KB 精简版）

v26  11-23  补两个相机 HAL（vendor/lib(64)/hw/camera.mt8173.so）
             → 反而造成相机 5 秒一次的死循环（7.x ABI），建议弃用

v27  11-24  ★录屏修复：11 个 MTK 编解码库全部换成 8.1 版本
             （libMtkOmxVenc 120,892→145,736、libMtkOmxCore、libstagefrighthw、
               libvcodec_oal/utility/vcodecdrv、libMtkOmxVdecEx、libMtkOmxMp3Dec，
               32 位进 vendor/lib，64 位进 vendor/lib64）
             原因：旧的 7.0 blob 要 7.x 的 GraphicBuffer 构造函数，
                   8.1 的 libui 已改签名 → ComponentNotFound

v29  11-24  boot：GitHub Actions 自编内核（scripts/build.sh 里把 SOC 补丁
             那段 if 改成 if false，即关掉库仑计/电量补丁）
             → 拔线不再关机；代价是电量恒 1%

v30  11-24  boot：小猫咪 11-20 内核 + firstboot 关闭开机自动亮度
             （这颗内核带 SOC 补丁 → 拔线仍会关机，已被 v31 取代）

v31  11-24  ← 当前版本
             system：默认开启虚拟导航栏（qemu.hw.mainkeys=0）
                     + 开机向导换回中文完整版
             boot：GHA 内核（拔线不关机）+ firstboot 关闭自动亮度
             版本号从此统一：system15-fixNN + boot15-vNN

--------------------------------------------------------
二、已修好（实测确认）
--------------------------------------------------------
· 开机：能进桌面（卡开机动画的根因是 /cache 不是 ext4 + /data 位图损坏）
· 中文界面：framework-res / Settings / SystemUI / 桌面 等 41 个 APK
· 声音：外放正常（根因是 /system 只读，不是音频栈）
· WiFi：能扫到、能连、能 ping 通（验证服务器已改 MIUI）
· 电源键：短按息屏/亮屏可用
· 亮度：手动滑条可用；AAL 已禁用（不再被抢）
· 中文开机向导：v31 起恢复
· 录屏：v27 起改用 8.1 编解码库（待用户实测确认）
· 三大金刚键：随 GHA 内核可用（v31 boot）

--------------------------------------------------------
三、已知问题（未修 / 修不了）
--------------------------------------------------------
· 电量百分比不准：GHA 内核关掉 SOC 补丁后恒显 1%；
  开着补丁则"拔线瞬间断电"。要完全正确必须重写内核电量算法。
· 息屏睡死：上游（小猫咪）明确写了 lk 屏初始化未解，可能随时睡死。
· 蓝牙：MTK 从未发布这颗芯片的 8.1/64 位 vendor 库，
  现为"冻结"状态（不崩、不可用）。要通只能自编开源 BT vendor。
· 相册偶发崩溃：SensorService 遇到内核里不存在的传感器 handle 4 时 abort，
  需换 sensors HAL（待设备在线后处理）。
· 相机：7.0 的 camera HAL 与 8.1 libui 不兼容，打不开。
· 有线耳机、光感偶发无读数、双击亮屏、手电筒、物理键盘灯：均需改内核。
· 自动亮度曲线偏暗（能开，但不线性）。
· 银行/支付类 App：会因 su + SELinux permissive + TEE 缺失而拒绝运行。

--------------------------------------------------------
四、构建脚本（都在 D:\Deepseek\s15\）
--------------------------------------------------------
ext4patch.py     原地改 ext4 镜像（replace/add/rename/mkdir）
mk_vNN.py        生成 system15-fixNN.img
mk_boot_vNN.py   生成 boot15-vNN.img（换内核 / 改 ramdisk / 加 firstboot）
elfneeded.py     解析 ELF 的 DT_NEEDED（查依赖库用）

铁律：
1) 不能用"tar → 自制 ext4"重造镜像（会丢 SELinux xattr，刷了开不了机）
2) boot ramdisk 必须带 ro.hardware.egl=mtk，否则黑屏卡动画
3) 改完 system 必须清 superblock 的 GDT_CSUM 位（ro_compat 0x13→0x3）
4) 版本号 system 与 boot 必须同一个数字
