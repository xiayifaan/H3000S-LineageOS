<p align="center">
  <img src="screenshots/01-desktop.jpg" width="180">
  <img src="screenshots/04-toolbox.jpg" width="180">
  <img src="screenshots/03-cpu.jpg" width="180">
  <img src="screenshots/02-battery.jpg" width="180">
</p>

<h1 align="center">把步步高家教机刷成 LineageOS</h1>

<p align="center">
一台 2018 年的学习平板，原厂系统什么都不能装。<br>
现在它跑 Android 8.1，能装 APK、能上网、能用触屏手势。
</p>

---

## 一句话

**设备**：步步高 S3 Pro（H3000S），联发科 MT8176 + PowerVR GX6250，2 GB 内存，9.7 寸 2048×1536。
**系统**：LineageOS 15.1（Android 8.1），底子是小米平板 3（`cappu`）的移植包，我把它搬到这台机器上并逐个修硬件。

## 现在什么能用

| 能用 | 不能用 |
|---|---|
| 开机、中文、装 App | Wi-Fi 热点 / 蓝牙 |
| 声音（外放 + 麦克风） | 3.5 mm 耳机检测 |
| 屏幕亮度、息屏不睡死 | 自动亮度、指纹、手电筒 |
| 电源键、底部手势 | 指纹支付 / 部分银行 App |
| 电量与充电显示 | 录屏、部分视频硬解 |
| 相机（部分） | GPS |

后面那列的「不能用」我基本都查清了原因，也都写在该不该修、要改哪一层里——在 [`docs/已知问题.md`](docs/已知问题.md)。

## 想自己刷一台？

**需要**：Windows、一根数据线、一份原厂救砖包（7.0）、一份小米平板 3 的 LineageOS 15.1 移植包。**约两小时**，中途会失败几次，但刷坏了能救回来（救砖包能救）。

**大致流程**：

1. 解包原厂 `system.img`（sparse），用 `tools/androidfs.py` 只读遍历、按块就地改，不重建文件系统
2. 按 `docs/` 里的清单替换 / 新增文件（图形、音频、按键、Wi-Fi 相关）
3. 用 `scripts/` 重打包 `boot.img`（只换 ramdisk，内核不动）
4. `mk_sparse.py` 转 sparse（**必须 1536 MiB**，否则 32 位 fastboot 会 bad_alloc）
5. `fastboot flash boot / recovery / system`

细节在 [`docs/移植日志.txt`](docs/移植日志.txt) 和 [`docs/STATE.md`](docs/STATE.md)，两篇都是当时边做边记的，比较啰嗦，但坑都在里面。

## 这堆脚本都在干嘛

| 目录 | 内容 |
|---|---|
| `tools/` | 通用工具：ext4/sparse 读写、boot 打包、ARSC、MTK logo。跟这台机器无关，别的移植也能用 |
| `scripts/` | 15.1 实际在用的制作脚本（造 system.img、改 boot、逐版补丁、校验） |
| `patches/` | 精简版 `build.prop`、蓝牙冻结、开机自愈脚本 |
| `apk/` | 「系统工具箱」源码（显示电池/CPU/相机信息、权限管理、手势开关），Java，手工 `aapt2 + d8` 构建 |
| `tools/a10/` | **已放弃**的 Android 10 尝试，只作为存档（为什么放弃写在 README 末尾） |
| `docs/` | 移植日志、状态、更新记录、已知问题 |

## 几个最坑的点（提前说，省你半天）

- **刷完直接进 fastboot** → boot 镜像 header 的 `id` 字段是 32 字节，只写 20 字节会让整个镜像左移 12 字节
- **system 分区刷不进** → 镜像必须是 1536 MiB 的 sparse
- **蓝牙一开就崩** → 8.1 要 64 位 `libbt-vendor.so`，联发科只给过 32 位
- **屏幕亮度乱跳** → MTK 的 AAL 服务要关掉
- **步步高的通知全被吞** → framework 里只放行自家包名

## 顺便说一句 Android 10

我试过把这台机器升到 Android 10（小米平板 3 的 LineageOS 17.1）。**能开机、能进桌面、能装 App**，但：

- 文件管理器打不开（这版 `vold` 硬走 sdcardfs，没有 FUSE）
- Wi-Fi 和蓝牙都点不亮（系统里是博通驱动，硬件是联发科）
- 一播视频就内核崩溃重启（TEE 安全内存申请失败）

所以 `tools/a10/` 里的脚本只当存档，别指望能用。

## 致谢

- [rainbow-popsicle/bbk_h3000s_fixed-kernel](https://github.com/rainbow-popsicle/bbk_h3000s_fixed-kernel)：内核补丁和面板黑屏的分析
- 小六六、momeijintan：基于 cappu 的 15.1 移植包
- Abobo7：小米平板 3 的 LineageOS 17.1
- LineageOS / AOSP

## 许可

脚本和文档 MIT。文中提到的厂商固件、ROM、镜像版权都归原厂，本仓库不包含。
