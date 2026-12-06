# s15 —— 15.1（小六六 LOS 15.1）修复包

基底：`酷安@小六六_小小六的lineageos15.1，基于小米平板3\system.img`
做法：**原地打补丁**（不重造文件系统），所有 inode 的 xattr / SELinux 标签 / 属主 / 时间戳原样保留，
只有被替换的文件（复用原 inode）和新增的 76 个新 inode 是新的。

## 产物

| 文件 | 大小 | sha256 |
|---|---|---|
| `out\system15-fix1.img` | 2,684,354,560 | `B5BC6DF14BB4D96866109A6FA4E2018B442F49B218A4B735D9655F5380FE1882` |
| `out\boot15-egl.img` | 8,871,936 | `82D809E578388FE9200E9BB2ECD2336E118B722149CFCF0D81AAA4A7876A92B3` |

`boot15-egl.img` 就是之前实测能开机的 `out\boot-h3000s-btclean.img`，它的 ramdisk 里有
`ro.hardware.egl=mtk` —— **这一条是必需的**，缺了就会卡开机动画（SF 崩 → init 连带重启 zygote）。

## 刷入

fastboot（推荐，约 8 分钟）：

```
cd /d C:\Users\xiayi_h2\Desktop\platform-tools
fastboot flash system D:\Deepseek\s15\out\system15-fix1.img
fastboot flash boot   D:\Deepseek\s15\out\boot15-egl.img
fastboot -w
fastboot reboot
```

TWRP（system 未挂载时 dd）：

```
adb push D:\Deepseek\s15\out\system15-fix1.img /data/local/tmp/s.img
adb shell "dd if=/data/local/tmp/s.img of=/dev/block/mmcblk0p22 bs=4194304; sync"
adb push D:\Deepseek\s15\out\boot15-egl.img /data/local/tmp/b.img
adb shell "dd if=/data/local/tmp/b.img of=/dev/block/mmcblk0p7 bs=1048576; sync"
```

## 这个镜像里放了什么

1. **上一任窗口"直接推到平板"的那 67 个文件，全部烤进 system**（`out\restore\cache-mods.img` 的内容）：
   - 汉化：`framework/framework-res.apk`、`priv-app/Settings/Settings.apk`、`priv-app/SystemUI/SystemUI.apk` 等 41 个 APK + `etc/permissions/platform.xml`（加 sdcard_r/rw gid）
   - 图形：`vendor/lib(64)/hw/{gralloc.mt8173.img,hwcomposer.mt8173,memtrack.mt8173}.so`、`libgralloc_extra`、`libgui_ext`、`libmemtrack_GL`、`lib(64)/egl/libGLES_android.so`
   - 固件：`vendor/firmware/{rgx.fw.signed, WIFI_RAM_CODE_MT6630, WMT.cfg, mt6630_ant_m1.cfg, mt6630_patch_e1/e2/e3_0/e3_1, Shub.bin}`
   - 音频：`vendor/lib/hw/audio.primary.mt8173.so`、`lib/libaudioroute.so`
   - 其余：`lib(64)/libdrm.so`、一批 app
2. **蓝牙不崩**：`vendor/etc/init/android.hardware.bluetooth@1.0-service.rc` → `.rc.off`；补 `vendor/lib/libbt-vendor.so`（32 位，来自步步高 7.0）
3. **build.prop**：`ro.btconfig.{if,dev,vendor,chip}={stp,/dev/stpbt,mtk,MT6630}`、`persist.sys.aal.function=0`、`wifi.interface=wlan0`
4. **补回被删的 app**：`priv-app/Snap/Snap.apk`、`priv-app/Recorder/Recorder.apk`（取自 cappu 15.1 镜像）

`/cache` 不再是必需品，格式化 /cache 也不会丢任何东西。

## 刷完怎么验（adb）

```
adb shell getprop sys.boot_completed                 # 1
adb shell getprop ro.build.version.release           # 8.1.0
adb shell dumpsys wifi | head -1                     # Wi-Fi is enabled
adb shell ip addr show wlan0 | grep inet             # 有 192.168.x.x
adb shell ping -c 2 223.5.5.5                        # 0% packet loss
adb shell getprop init.svc.bluetooth                 # 空（蓝牙 HAL 已停用，不崩）
adb shell ls /system/priv-app/Snap /system/priv-app/Recorder
```

界面应该是中文；设置里看到的中文说明汉化 APK 生效。

## 还没修（需要改内核，本轮不做）

自动亮度（AP3220 光感）、物理电容键（GT9xx 上报）、手电筒（LM3644）、音量键、
真正的蓝牙（缺 64 位 MTK `libbt-vendor.so`，无解）。

## 目录

```
s15\
  ext4patch.py    原地 ext4 补丁器（replace/add/mkdir/rename，保留 xattr）
  apply15.py      把上面所有改动写进镜像
  verify15.py     回读校验：内容 sha256、新文件、build.prop、未改动文件的 inode 逐字节一致、位图/计数一致
  out\            产物
```

`verify15.py` 当前输出 `checks ok=186 bad=1`，唯一一条 FAIL 是 `priv-app/Trebuchet/Trebuchet.apk`
的 inode 变了 —— 那是正常的，它本身就在汉化清单里（被替换）。除它以外，
未改动的 9 个抽样文件 inode 全部逐字节一致。
