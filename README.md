# H3000S-LineageOS

步步高家教机 S3 Pro（**H3000S**，MediaTek MT8176 + PowerVR GX6250，2 GB RAM，9.7" 2048×1536）的移植记录与工具链。原厂系统是 Android 7.0（StudyOS）。

本仓库记录三个分支的尝试过程、脚本，以及期间自写的系统信息 App。

## 三个分支

| 分支 | 基座 | 结果 |
|---|---|---|
| **14.1**（Android 7.1） | 小米平板 3 的 LineageOS 14.1 | 最早做到日常可用的分支：Wi-Fi、蓝牙、亮度、电源键全通；输入法与部分应用的兼容性不如 15.1 |
| **15.1**（Android 8.1） | 小米平板 3 的 LineageOS 15.1 | **保留分支**。能开机进桌面；Wi-Fi、外放与麦克风、手动亮度、电源键、底部虚拟键、电量显示可用 |
| **Android 10**（17.1） | 小米平板 3 的 LineageOS 17.1 | **已放弃**。能开机进桌面，但 Wi-Fi 与蓝牙（用户态是博通栈）、视频解码（OMX 一开即内核 data abort）、文件管理（`vold` 只走 sdcardfs）都没有可行解 |

## 15.1 现状

| | |
|---|---|
| 基线 | `system15-fix34.img`（2,684,354,560 B，sha256 `6767e6291b93fa6d0d57776681e5000b428b5d6b60cdf92ba3acf4d428c22b36`） |
| 引导镜像 | `boot15-v19.img`（8,860,458 B） |
| 内核 | 第三方修复内核（MTK 3.18.x，GitHub Actions 自编），非完整源码 |
| 不能用 | 蓝牙（缺 64 位厂商库）、GPS（framework 写死 + 无 GNSS HAL）、相机、FM、录屏与部分硬解、自动亮度与光感、指纹、手电筒、有线耳机检测 |
| 已知问题 | 见 [`docs/KNOWN_ISSUES.md`](docs/KNOWN_ISSUES.md) |

## 14.1 与 Android 10 的产物

- 14.1：`out/flash14/` 下 `system14-v4-wpa.img`（1,610,612,736 B）与 4 个 `boot14-*`（`dyk` / `stock`，各带一个调试版）
- Android 10：镜像与构建脚本只作存档，见 `tools/a10/`；该分支已知缺陷（电量乱跳、偶发看门狗重启、相机单摄 13MP、温度显示 ×10 等）不再维护

`docs/STATE.md` 是 2026-11-21 的快照，其中「14.1 更适合日用」是当时结论，保留作历史记录。

## 目录

| 目录 | 内容 |
|---|---|
| `tools/` | 通用工具：ext4 / sparse 读写、boot 重打包、ARSC、MTK logo。与具体机型无关 |
| `scripts/` | 15.1 与 14.1 实际使用的构建脚本（造 `system.img`、改 boot、逐版补丁、校验） |
| `patches/` | 精简 `build.prop`、蓝牙冻结、开机自愈脚本 |
| `apk/` | 自写「系统工具箱」源码（电池/CPU/相机信息、权限管理、手势与电源菜单），Java + 手工 `aapt2`/`d8` 构建 |
| `tools/a10/` | Android 10 分支的脚本，仅存档 |
| `docs/` | 移植要点、HAL 对照、已知问题、变更记录、安装说明 |

## 文档

- [`docs/PORTING_NOTES.md`](docs/PORTING_NOTES.md) —— 移植方法与关键坑
- [`docs/HAL_MATRIX.md`](docs/HAL_MATRIX.md) —— 各层用了哪一版厂商库、为什么
- [`docs/KNOWN_ISSUES.md`](docs/KNOWN_ISSUES.md) —— 按「能修 / 要改内核 / 缺厂商库」分类
- [`CHANGELOG.md`](CHANGELOG.md) —— 逐版记录（主要是 15.1）
- [`docs/INSTALL.md`](docs/INSTALL.md) —— 安装说明（**会清数据、可能变砖，风险自负**）

## 致谢

- [Haoduo9/android_kernel_bbk_h3000s](https://github.com/Haoduo9/android_kernel_bbk_h3000s)：内核源码树
- [rainbow-popsicle/bbk_h3000s_fixed-kernel](https://github.com/rainbow-popsicle/bbk_h3000s_fixed-kernel)：修复内核与面板分析
- 酷安 @小六六：LineageOS 15.1 原包

## 许可

本仓库的脚本、文档与 `apk/` 源码为 MIT，见 [`LICENSE`](LICENSE)。
文中提到的厂商固件与 ROM 版权归各自所有者。
