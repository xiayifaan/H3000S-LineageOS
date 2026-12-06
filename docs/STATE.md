# 15.1 现状与版本台账（S3 Pro / H3000S）

最后更新：2026-11-21

## 一分钟结论

- **能日用的是 14.1**（`D:\Deepseek\out\flash14\`）：WiFi、蓝牙、亮度、电源键都通
- **15.1 能开机进桌面**，但声音不通（原因在内核设备树，见下）；相机/FM/蓝牙已按你的要求关掉
- 15.1 当前基线 = **第 6 版**（`system15-fix6.img`）

## 15.1 版本台账

| 版本 | 文件 | sha256 | 改了什么 | 结果 |
|---|---|---|---|---|
| v1 | `system15-fix1.img` | `B5BC6DF1…FE1882` | 以 `out\restore\system.img` 为基底原地打补丁：67 项汉化/图形/固件/音频 + BT 冻结 + build.prop + Snap/Recorder | 能开机，中文、WiFi 正常 |
| v2 | `system15-fix2.img` | `6AD29022…003635` | 去 Messaging | 正常 |
| v3 | `system15-fix3.img` | `9AD5B2B2…D31EB8` | `qemu.hw.mainkeys=0`（屏幕虚拟导航键） | 正常 |
| v4 | `system15-fix4.img` | `0BECC79F…72AEF6` | 去 FM 电台 | 正常 |
| v5 | `system15-fix5.img` | `DACFB3C4…72154A` | 去 Camera2（雷霆相机） | 正常 |
| **v6** | **`system15-fix6.img`** | **`7FC08E99DE17B5CD51B71FA401A5A107D594C1A4AAF79FA4DDCB396B21A43E7B`** | 去 Snap（相机） | **当前基线** |
| v7 | `system15-fix7.img` | `F4E410EE…6CE42A55` | 塞入 Google WebView 138（双 ABI） | 32 位 App 崩，已弃用 |
| v9–v14 | — | — | 音频各种尝试（换 cappu HAL、补依赖、换 mixer/policy） | 均无声 |
| v15 | `system15-fix15.img` | `FB9B1451…4FFED32B8` | 步步高音频 HAL + 63/59 个依赖 + 步步高 mixer/policy | 无声，且 policy 是 7.0 的导致输出通道打不开 |
| v17 | `system15-fix17.img` | `1CD3EE63…F996068956` | v6 + 只加第一窗口那两件：`vendor/lib64/hw/audio.primary.mt8173.so` 594,216 + `vendor/lib64/libaudioroute.so` 18,312 | 仍无声（见“声音”一节） |
| v18 | `system15-fix18.img` | `4CEC0FF7…C04C3227B` | v17 + 8.1 的 `audio_policy.conf` 6,617 | 未刷（用户暂停） |

boot 一律用 `s15\out\boot15-v15.img`（8,871,938 B，sha `92DC7639…26404964B`）：
= `out\boot-h3000s-btclean.img` + `default.prop` 补 `ro.hardware.egl=mtk` 与 `persist.sys.aal.function=0`。

## 声音为什么不通（唯一卡点）

内核日志（每次开机都有）：

```
mt8173_ariel_dev_probe: Can't find spk amps default pinctrl
```

- 喇叭功放驱动在 probe 时找不到 `spk amps` 的 pinctrl 定义 → 功放从不使能
- 两条 64 位 HAL 路都被这一层挡住：
  - cappu 的 679,896 要 `spk_left_amp_gpio`/`spk_right_amp_gpio`（本机设备树没有）
  - 步步高的 594,216 要 `mt8173_ariel` 的 `spk amps` pinctrl（本机设备树也没有）
- 14.1 能出声是因为它的 `audioserver` 是 32 位，走 mt6397 codec 的 `speaker_gpio`，不碰 ariel 功放
- **要修只能改 DTB**：从 boot 里取设备树，给 `mt8173_ariel` 补 pinctrl，再重打包 boot（不需要完整内核源码）

## 其它已知状态（15.1）

| 项 | 状态 |
|---|---|
| 中文界面 | ✅ 已汉化（framework-res / Settings / SystemUI 等 41 个包） |
| “吉字节” | 保留（ICU 本地化 + BBK 资源；改回 GB 需重编 `resources.arsc`） |
| WiFi | ✅ 可用（连上能 ping 外网） |
| WiFi 验证服务器 | MIUI（`connect.rom.miui.com`）——存在 `/data`，清 data 会失效 |
| 蓝牙 | 已冻结（HAL 的 `.rc` 改名 `.off`），不崩但不可用：缺 64 位 MTK `libbt-vendor.so` |
| 亮度 | 手动可调（AAL 已关：`persist.sys.aal.function=0`） |
| 自动亮度 | 缺 AP3220 驱动（内核层） |
| 相机 | 应用已移除（HAL 不通） |
| FM 电台 | 应用已移除 |
| 物理三键 / 双击唤醒 | 触摸驱动未上报（内核层） |
| 手电筒 | 依赖相机闪光灯（内核层） |
| 电池实时容量 | 内核未导出 `charge_full` |
| WebView | 用户自装 Google WebView 到 `/data` 可用；系统内置那份是坏的（缺 lib 目录） |

## 工具与工作区

- `D:\Deepseek\s15\ext4patch.py`：原地改 ext4 镜像（`replace` / `add` / `mkdir` / `rename`，收尾 `close()`）
  - `replace` 目标不存在时抛 `SystemExit`，要 `except BaseException` 后转 `add(path, data, 0o100644)`
- `D:\Deepseek\s15\mk_v17.py`、`mk_v18.py`：版本构建脚本（可重放）
- `D:\Deepseek\tools\androidfs.py`：读镜像（`A.FsTree(A.SparseMap(p))` 或 `A.RawFile(p)`）
- `D:\Deepseek\tools\elfneeded.py`：解析 ELF 的 DT_NEEDED（DT_STRTAB 是虚拟地址，要用 PT_LOAD 换算）

## 刷机方式

```
fastboot flash boot   D:\Deepseek\s15\out\boot15-v15.img
fastboot flash system D:\Deepseek\s15\out\system15-fix6.img
```

- 2.5 GB 以上的镜像 32 位 fastboot 会 `std::bad_alloc`；需要用 TWRP 里 `dd if=... of=/dev/block/mmcblk0p22 bs=4194304`
- `/data` 的 ext4 若坏位图：`e2fsck -f -y /dev/block/platform/mtk-msdc.0/11230000.MSDC0/by-name/userdata`

## 下一步（等你决定）

1. 声音：改 DTB 补 `mt8173_ariel` 的 pinctrl（唯一路径）
2. 或用 14.1 当主力，15.1 只做版本收藏
