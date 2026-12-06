# H3000S-LineageOS

步步高家教机 S3 Pro（**H3000S**，MediaTek MT8176 + PowerVR GX6250，2 GB RAM，9.7" 2048×1536）的移植记录与工具链。

原厂系统是 Android 7.0（StudyOS），本仓库记录把它换成 **LineageOS 15.1（Android 8.1）** 的过程、脚本，以及期间自写的系统信息 App。

> **本仓库不包含任何厂商固件、原厂 ROM、LineageOS 镜像或刷机包。**
> 所有 `.img` / `.zip` 都在 `.gitignore` 里；镜像本体通过 Releases 或外部网盘分发，附 SHA256。

## 状态

| | |
|---|---|
| 当前基线 | `system15-fix34.img`（2,684,354,560 B，sha256 `6767e6291b93fa6d0d57776681e5000b428b5d6b60cdf92ba3acf4d428c22b36`） |
| 引导镜像 | `boot15-v19.img`（8,860,458 B） |
| 内核 | 第三方修复内核（MTK 3.18.x，GitHub Actions 自编），非完整源码 |
| 能用 | 开机、中文界面、Wi-Fi、外放与麦克风、手动亮度、电源键、底部虚拟键、电量显示、第三方 App 安装与运行时权限 |
| 不能用 | 蓝牙（缺 64 位厂商库）、GPS（framework 写死 + 无 GNSS HAL）、相机、FM、录屏/部分硬解、自动亮度与光感、指纹、手电筒、有线耳机检测 |
| 已知问题 | 见 [`docs/KNOWN_ISSUES.md`](docs/KNOWN_ISSUES.md) |

`docs/STATE.md` 是 2026-11-21 的快照，里面写的「14.1 更适合日用 / 15.1 声音不通」是当时的结论；后续版本已经修掉声音，两个镜像都保留。

## 目录

| 目录 | 内容 |
|---|---|
| `tools/` | 通用工具：ext4 / sparse 读写、boot 重打包、ARSC、MTK logo。与具体机型无关 |
| `scripts/` | 15.1 实际使用的构建脚本（造 system.img、改 boot、逐版补丁、校验） |
| `patches/` | 精简 `build.prop`、蓝牙冻结、开机自愈脚本 |
| `apk/` | 自写「系统工具箱」源码（电池/CPU/相机信息、权限管理、手势与电源菜单），Java + 手工 `aapt2`/`d8` 构建 |
| `tools/a10/` | **已放弃**的 Android 10 尝试，仅存档 |
| `docs/` | 移植要点、HAL 对照、已知问题、变更记录、安装说明 |

## 文档

- [`docs/PORTING_NOTES.md`](docs/PORTING_NOTES.md) —— 移植方法与关键坑
- [`docs/HAL_MATRIX.md`](docs/HAL_MATRIX.md) —— 各层用了哪一版厂商库、为什么
- [`docs/KNOWN_ISSUES.md`](docs/KNOWN_ISSUES.md) —— 按「能修 / 要改内核 / 缺厂商库」分类
- [`CHANGELOG.md`](CHANGELOG.md) —— 逐版记录
- [`docs/INSTALL.md`](docs/INSTALL.md) —— 安装说明（**会清数据、可能变砖，风险自负**）

## 致谢

- [rainbow-popsicle/bbk_h3000s_fixed-kernel](https://github.com/rainbow-popsicle/bbk_h3000s_fixed-kernel)：内核补丁与面板分析
- 小六六、momeijintan：基于小米平板 3（`cappu`）的 15.1 移植
- Abobo7：小米平板 3 的 LineageOS 17.1
- LineageOS / AOSP / PowerVR DDK 1.7

## 许可

本仓库的脚本、文档与 `apk/` 源码为 MIT，见 [`LICENSE`](LICENSE)。
文中提到的厂商固件、ROM、镜像版权归各自所有者，本仓库不包含也不分发。
