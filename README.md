# 骑伴 C1 · C1 Ride

为 Keep C1 Lite 制作的独立安卓应用：一边看视频，一边查看踏频、单车功率和骑行用时，并把记录保存在本机。

版本 `0.2.2`，包名 `cn.c1ride.app`，GPL-3.0。应用 Java 源码、语音模型、SDK 与匹配的 SDK 源码随 APK 提供。

## 实机画面

![红米 Note 7 上播放本地测试视频时的单行骑行悬浮条](docs/images/overlay-video-0.2.2.png)

Redmi Note 7 / Android 13，0.2.2 实机截图。画面为自制测试视频，悬浮条显示踏频、功率和用时；
截图时未连接单车、未开始记录，“—”表示缺失读数。心率接入后才显示心率栏。

```mermaid
flowchart LR
    Bike[Keep C1 Lite] -->|蓝牙：踏频、功率、阻力| App[骑伴 C1]
    Heart[标准 BLE 心率设备] -.->|可选；GTR 4 待测| App
    App --> Overlay[视频上方的紧凑悬浮条]
    App --> Voice[离线中文播报]
    App --> Files[本机 CSV 与 FIT 记录]
```

## 文档导航

| 想做什么 | 看这里 |
| --- | --- |
| 连接单车、看视频、保存记录 | [使用说明](docs/quick-start.md) |
| 下次让 Agent 接着开发 | [继续开发提示词与交接状态](docs/continue.md) |
| 了解开发规则和用户偏好 | [项目 Agent 说明](AGENTS.md) |
| 选择接下来要做的功能 | [功能路线图](docs/roadmap.md) |
| 查看哪些已经实测 | [验证记录](docs/verification.md) |
| 了解界面和配图 | [设计说明](docs/design.md)、[配图来源](docs/images/README.md) |
| 核对开源许可和语音资源 | [第三方声明](THIRD_PARTY_NOTICES.md)、[语音依赖来源](third_party/README.md) |

## 目前支持

- 通过蓝牙连接名称以 `Keep_C1_Lite` 开头的单车，读取踏频、功率、阻力。
- 手动开始、暂停、继续、结束骑行。暂停时间不计入骑行用时。
- 单行胶囊悬浮条：踏频、功率、用时；接入心率设备后再显示心率。可拖动、关闭，点击读数返回骑行页；大字体自动换行。
- 系统文件选择器选择单个本地视频，或打开浏览器及已安装的常见视频应用。
- CSV 持续写入本机；结束后生成 FIT，可从骑行记录中选择导出位置。
- 标准 BLE 心率接收接口（180D / 2A37）。GTR 4 当前没电，实际广播能力及连接效果待测。
- 新版仪表主页，骑行操作固定在底部，宽屏四列读数，大字体自动换列。
- 离线中文语音：30 秒 / 1 分钟 / 3 分钟 / 5 分钟间隔，可选踏频、功率、心率，
  始终播报用时；支持立即播报、停止播报及开始/暂停/继续/保存提示。

最低系统为 Android 8.0（API 26），目标 API 35。当前实测设备为 Redmi Note 7 / Android 13；华为 C5 尚未实测。

## 按这一条线使用

1. 安装 APK，打开图标 **骑伴 C1**。
2. 给单车通电，退出其他设备上的 Keep 和 QZ。点 **连接单车**，允许蓝牙权限，选择自己的 C1 Lite，等到页面出现读数。
3. 点 **开始骑行**。此后停止踩踏仍会继续计时；需要休息时点 **暂停骑行**。
4. 点 **显示悬浮条**，按提示在系统设置中允许“显示在其他应用上层”，返回应用。
5. 点 **打开视频**，选择本地视频，或进入自己的视频应用/浏览器。悬浮条可以拖开，点击指标可返回骑行页；主页自动隐藏悬浮条，切到视频或其他应用后再显示。
6. 骑完点 **结束并保存**，等到提示“已保存 CSV 和 FIT”。
7. 点页头 **骑行记录**，选中记录，再选择 FIT 或 CSV，并在系统选择器中保存到需要的位置。

## 语音播报

主页点 **语音播报：关闭**，先点 **试听声音**。默认内置中文女声 01（Kokoro zf_001）、
自然语速 0.95 倍；还可选女声 02/03、系统离线中文，以及舒缓/自然/轻快三档语速。
声音和语速只对本应用生效，自动记住。**立即播报骑行数据** 读取当前真实状态。
开启 **定时语音播报** 后选择
间隔和项目，设置立即保存在本机。默认关闭；立即试听不会自动开启定时播报。

内置 Kokoro v1.1 中文模型和 sherpa-onnx 2.0.2，安装后无需联网下载女声，也无需麦克风权限。
女声在后台线程本机合成；模型不可用时明确提示并尝试已有系统离线中文。
可手动切回系统声音，并打开 **系统语音设置** 检查。应用不更改全局引擎或系统音量。
内置模型使安装包变大；Android 8 的声明兼容性仍需在 C5 上实测。
红米 Note 7 合成一段约 7 秒的固定试听需约 30–34 秒，每次合成均有等待；
骑行播报使用触发时快照，读数可能在生成期间变化。合成/播放忙时跳过新的定时触发。
可手动选择系统离线中文以缩短等待。
应用内视频在播报时降为原播放器音量的 22%，结束/停止/关闭后恢复。外部播放器
通过短暂音频焦点协调，可能降低音量或自行暂停，需按具体视频应用测试。

定时器按有效骑行时间运行，暂停时不播报、不积压；恢复后继续剩余间隔。
未连接/超时的项目自动略过，真实的停踩零值仍会播报。所有内容均为状态提示，
不提供训练强度或健康判断。

Android 8–11 的蓝牙扫描需要位置权限及系统位置开关，这是该系统的蓝牙扫描要求；应用不读取经纬度。Android 12 及以上使用“附近设备”权限。通知用于后台骑行和暂停、保存入口。

## 心率和读数

手表不影响单车记录。没连接或心率数据超过 12 秒未更新时，心率显示“—”，CSV 留空，FIT 写标准缺失值。

GTR 4 充电后，再确认它能否提供标准蓝牙心率广播；普通蓝牙配对不能证明具备这个功能。本版本只接收标准心率服务，未加入 Zepp 私有协议或手表端程序。

单车读数超过 5 秒未更新时同样留空。单车明确上报的停踩零值会显示和保存为 0。功率是单车上报值，未作仪器校准。首版只读取阻力，不控制阻力；不估算速度、距离、GPS 或热量。

## 本机数据

- 无账号和云端，不申请互联网权限。
- 记录存在应用私有 `files/rides/` 目录，卸载或清除应用数据会删除记录，请先导出。
- CSV 每秒采样、逐行 flush，事件和每 5 秒执行一次文件同步。
- 意外中断的 CSV 可在历史中看到“中断记录”，重新导出 FIT；未写完的文件尾行会忽略，内部损坏行会报错。
- 退出入口在“使用说明与开源信息”内。结束保存后也可从骑行通知中断开并退出。

CSV 列为：

```text
kind,timestamp_ms,elapsed_ms,cadence_rpm,power_w,resistance,heart_bpm
```

`kind` 包括 start、sample、pause、resume、stop；`elapsed_ms` 为排除手动暂停的累计骑行时间。

## 编译

已验证的工具组合：JDK 21、Gradle 8.13、AGP 8.13.2、Android SDK Platform 35、Build Tools 35.0.0。

先安装 Git 和 Git LFS，再获取完整项目：

```powershell
git lfs install
git clone https://github.com/fail572872916/C1_Ride.git
cd C1_Ride
git lfs pull
git lfs fsck
```

离线语音模型、音色数据和 AAR 使用 Git LFS。请使用以上方式克隆；GitHub 的源码 ZIP
是否包含这些资源取决于仓库设置，仅有 LFS 指针文件时无法编译。资源版本和校验值见
`third_party/README.md` 与 `third_party/voice-assets-manifest.json`。

1. 在 Android Studio 打开本目录，或准备 JDK 和 Android SDK。
2. 在本目录创建自己的 `local.properties`，例如 `sdk.dir=D:/dev/Android/sdk`。该文件不随源码交付。
3. 使用 Gradle Wrapper：

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

输出为 `app/build/outputs/apk/debug/app-debug.apk`。这是测试签名版本。

如果用命令行并需要 HTTP 代理，可给 Gradle 添加自己代理的 `-Dhttps.proxyHost`、`-Dhttps.proxyPort`、`-Dhttp.proxyHost`、`-Dhttp.proxyPort` 参数，无需改系统代理。

## 验证

13 项 JUnit 测试涵盖 147 条先前真实单车帧回放、停踩、心率格式、暂停计时、中断数据、FIT CRC，以及语音的缺失值、真实零值、项目选择、暂停、间隔调度和 JNI 回调签名/取消。帧回放最高为 32 rpm；心率测试数据为合成样例。

还可用独立 Python 解析器检查 FIT：

```powershell
python -m pip install -r tools/requirements-dev.txt
python tools/verify_fit.py app/build/test-evidence/paused-heart.fit app/build/test-evidence/interrupted.fit
```

完整的设备验证范围见 `docs/verification.md`。旧 QZ 测试和本应用实测分别记录。

## 源码结构与来源

- `BleController`：扫描、连接、GATT 队列及断线重连。
- `RideService`：后台连接、采样、状态和通知。
- `RideOverlay` / `MainActivity` / `VideoActivity`：悬浮条、骑行页面和本地视频。
- `RideAnnouncer` / `NaturalVoice` / `core/SpeechPlan`：内置女声、系统离线回退、音频焦点、播报文案和有效时长调度。
- `core/`：C1 协议、标准心率、CSV 日志和 FIT 导出。
- `app/src/test/`：协议回放和记录测试。
- `tools/verify_fit.py`：使用独立 fitdecode 库验证导出文件。

C1 旧版协议参考 [qdomyos-zwift](https://github.com/cagnulein/qdomyos-zwift)，所用提交及适配点见 `THIRD_PARTY_NOTICES.md`。本应用独立编写，没有打包或修改 QZ APK。

本仓库保存项目源码、离线依赖、文档和配图；APK 与构建缓存不纳入 Git。
目前提供源码构建流程，不把尚未创建的 GitHub Release 当作可用下载入口。
