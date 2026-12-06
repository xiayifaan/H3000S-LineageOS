# HAL 对照表（LineageOS 15.1 / H3000S）

记录「这一层用的是哪一代的厂商库、为什么不能混」。换库前先看这张表，混代是这台机器上最常见的变砖原因。

| 层 | 使用 | 来源 | 关键约束 |
|---|---|---|---|
| 图形：gralloc / hwcomposer / memtrack | 8.1 版整组 | cappu（小米平板 3）8.1 | 必须六件套同代。混入原厂 7.0 版本会 `eglSwapBuffers` 返回 `EGL_BAD_SURFACE`（`0x0000300d`），表现为开机动画后黑屏 |
| EGL / GPU | PowerVR DDK 1.7（`@4167538`） | cappu 8.1 | 不升不降。boot 的 ramdisk 必须有 `ro.hardware.egl=mtk`，否则 SurfaceFlinger 起不来 |
| 音频 HAL | `audio.primary.mt8173.so`（8.1，64 位） | cappu 8.1 | 与 `mixer_paths.xml`、`audio_policy.conf` 必须同代；用 7.0 的 policy 会让输出通道打不开。`audioserver` 位数变了要整组换 |
| Wi-Fi `wpa_supplicant` | 原厂 7.0 版 | 同机型原厂包 | 用 cappu 版会向驱动发 MTK 私有 wext 命令，最终 `DRIVER-STATE HANGED`。固件路径常量改指可写位置（如 `/data/local/tmp/...`），否则 netd `softap fwreload` 返回 400 |
| 蓝牙 | 冻结（HAL `.rc` → `.off`） | — | 8.1 要 64 位 `libbt-vendor.so`，MTK 只发布过 32 位（13,844 B）。同代 Acer/原厂包都一样 |
| 传感器 HAL | cappu 8.1 `sensors.mt8173.so` | cappu 8.1 | 上报的 handle 比实际硬件多，图库曾因此软重启；自动旋转可用，光感需要内核驱动（本机没有） |
| 相机 / FM | 应用已移除 | — | 7.0 的 camera blob 与 8.1 framework ABI 不符；FM 依赖同一套 audio HAL |
| 内核 | 第三方修复内核（MTK 3.18.x，Actions 自编） | rainbow-popsicle | 非完整源码；`persist.sys.aal.function=0` 必须留在 boot 属性里 |
| 显示面板参数 | 无厂商名暴露 | — | `dmesg` 里没有面板厂商标识，检测类 App 显示的「夏普」来自其机型库猜测 |

## 换库自检

1. 先确认新库的 ELF 位数与调用方一致（`file` / 读 ELF header 的 `EI_CLASS`）
2. 用依赖解析工具看 `DT_NEEDED` 是否都能在 `/system/lib` 与 `/system/lib64` 找到
3. 只换一组，刷完立刻验 SurfaceFlinger / audioserver / `wpa_supplicant` 三者状态，别一次换两层
