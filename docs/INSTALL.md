# 安装说明

> ⚠️ **会清空数据、可能变砖。操作者自行承担全部风险。**
> 本文档只描述已验证的顺序与判据，不提供任何镜像文件。命令中的 `<...>` 全部需要替换成你自己环境的真实值。

## 前置条件

| 项 | 要求 |
|---|---|
| 设备 | 步步高家教机 S3 Pro（H3000S）。**别的机型不要试** |
| bootloader | 已解锁（开机左上角出现 `Orange State` 即视为已解锁） |
| 主机 | 能跑 `adb` / `fastboot` 的系统；Windows 建议用 64 位工具链 |
| 镜像 | 自备 `system` 与 `boot` 两个分区镜像，并核对发布方给的 SHA256 |
| 备份 | `/data` 里所有有用的东西 |

## 分区布局（本机型）

| 分区 | 块设备 | 大小 |
|---|---|---|
| boot | `mmcblk0p7` | 16 MB |
| system | `mmcblk0p22` | 4959 MB |
| cache | `mmcblk0p23` | 387 MB |
| userdata | `mmcblk0p24` | 11.8 GB |
| recovery | `mmcblk0p8` | 16 MB |

`by-name` 在 recovery 里可能位于 `…/mtk-msdc.0/` 或 `…/soc/11230000.mmc/` 下，先 `ls` 确认再动手。

## 写入

```sh
# 1) 核对校验
sha256sum <SYSTEM_IMG> <BOOT_IMG>

# 2) 进 bootloader / recovery（二选一，视你的镜像大小与工具位数）
adb reboot bootloader
# 或
adb reboot recovery

# 3) 写 boot（16 MB，fastboot 也能写）
fastboot flash boot <BOOT_IMG>

# 4) 写 system —— 2.5 GB 级别的镜像，32 位 fastboot 会 std::bad_alloc
#    recovery 内：
dd if=<SYSTEM_IMG> of=/dev/block/platform/soc/11230000.mmc/by-name/system bs=4194304
sync
```

如果使用打包好的卡刷包，按其说明在 recovery 里安装即可；包内应自带头尾校验并回报 `RC=0`。

## 首次开机与会验

1. 第一次开机较慢（重建 dalvik + 首次初始化），耐心等，别反复断电
2. `adb shell getprop sys.boot_completed` 返回 `1` 表示框架起来
3. 逐项验证：Wi-Fi 连接 → 外放与录音 → 亮度调节 → 电源键 → 底部虚拟键
4. 出问题先看 `dmesg` 与 `logcat -b all`，再看 [`KNOWN_ISSUES.md`](KNOWN_ISSUES.md) 是否已有同类记录

## 回滚

刷回你自己的原厂 `system` / `boot` 备份即可。**注意**：原厂包与本移植包的 `system` 分区大小可能不同，回滚前先确认镜像尺寸与分区一致。

## 数据区损坏时

```sh
e2fsck -f -y /dev/block/platform/mtk-msdc.0/11230000.MSDC0/by-name/userdata
```
