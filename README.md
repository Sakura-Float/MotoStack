<p align="center"><img width="96" height="96" alt="叠影多任务图标" src="./logo.svg"></p>

<h1 align="center">叠影多任务 · MotoStack</h1>

<p align="center">为 Moto 系统桌面打造的堆叠式最近任务与小窗手势</p>

<p align="center"><strong>3.8.5 公开版</strong>　·　LSPosed　·　Moto XT2611-1 / Android 17</p>

## 功能

| 功能 | 怎么用 |
| --- | --- |
| 堆叠多任务 | 从屏幕底部上滑并停留。左右浏览卡片，上划移除，下拉锁定或解锁。长按可打开操作菜单。 |
| 底边切换 | 沿屏幕底边横滑，快速切换最近的应用。 |
| 迷你小窗与分屏 | 从应用内上滑，拖到右上角挂起迷你窗，拖至左上角进入分屏。再次点桌面应用图标可恢复全屏。已有迷你窗会为新窗口让位。 |
| 桌面文件夹 | 双指捏合进入编辑。长按文件夹后松手，拖动右下角调整大小。 |
| 显示设置 | 可开启动态 144 Hz、壁纸 AOD 与双卡堆叠信号。刷新率和小窗能力取决于设备及系统状态。 |

公开版以 3.8.5 为基础。普通小窗的三点菜单从经授权的 MotoFreeformEnhance 源码构建。菜单动画改用 Java 实现，公开构建已通过编译与现有测试，小窗样式仍待装机复测。

## 启用

1. 安装已签名的 APK，在 LSPosed 中启用叠影多任务。
2. 勾选「系统桌面」和「系统界面」。前者用于堆叠和桌面手势，后者用于 AOD 与堆叠信号。
3. 重新加载对应进程。首次测试堆叠时使用竖屏、横向单排最近任务布局。

旧版更新或卸载前，请先关闭叠影的「全局 144 Hz」。自签名构建与已安装版本签名不一致时，无法直接覆盖安装。模块依赖 Moto 系统内部接口，其他机型与系统版本的行为可能不同。

## 从源码构建

需要 Windows、PowerShell 7、JDK 17 或更新版本，以及 Android SDK Platform 35 和 Build Tools 35.0.0。将 JDK 加入 PATH，并把 ANDROID_HOME 指向 SDK 目录，也可以传入 SDK 的绝对路径。

~~~powershell
pwsh -File ./build.ps1
~~~

脚本会运行手势几何、刷新率策略和信号显示测试，并在 build 目录内生成 MotoStack-unsigned.apk。安装前使用 Android SDK 的 apksigner 和自己的密钥签名。api 和 hidden 目录的声明只参与编译。

## 项目状态与鸣谢

叠影多任务在 3.8.5 后无限期停更。谢谢每一位参与试用、反馈和支持的朋友。

- 开发者 [落樱](https://www.coolapk.com/u/30033086)
- 特别感谢 [L3FeL](https://www.coolapk.com/u/3391677) 提供小窗和多任务参考
- 堆叠交互参考 [PixelLauncherEnhanced](https://github.com/Mahmud0808/PixelLauncherEnhanced)
- 界面设计参考 [miuix](https://github.com/compose-miuix-ui/miuix)

[MIT 许可证](./LICENSE) · [鸣谢与源码来源](./NOTICE.md)

