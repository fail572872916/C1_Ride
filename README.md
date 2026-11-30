# 骑伴 C1 · C1 Ride

为 Keep C1 Lite 制作的独立安卓应用：一边看视频，一边查看踏频、单车功率和骑行用时，并把记录保存在本机。

当前测试包为 `0.3.2` / versionCode `7`，包名 `cn.c1ride.app`，GPL-3.0。
已打包 **dev-tts 优先语音及诊断日志**，尚未安装或实机验证新声音。
本地交付包含匹配的完整应用源码、语音模型、sherpa SDK 与对应源码，以及用户提供的 dev-tts AAR；
不包含 dev-tts 内部源码。该可选 AAR 未放入 Git，见下方语音与编译说明。

新增记住单车的一键开骑、语音短句缓存、历史曲线与最近 8 周统计、悬浮条自定义、
目标与间歇提醒、全部记录 ZIP 备份恢复。当前源码编译和 35 项单元测试通过，
含 dev-tts 时 Lint 为 0 errors / 18 warnings；完整实机验收按用户安排留待下次，语音实际提速幅度尚未测量。

0.3.1补充关键运行日志，保留本机与离线使用方式。见[项目历程](docs/history.md)、[更新日志](CHANGELOG.md)、[日志获取说明](docs/logging.md)、[下次继续提示词](docs/continue.md)。

## 在 Android Studio 中打开

打开包含 `settings.gradle.kts` 的项目根目录，等待 Gradle 同步后选择 `app` 运行。
Android 工程、Git 和说明资料现已集中在这一层：

```text
项目根目录/
├─ app/                      # Android 应用、测试和本机 SDK
├─ gradle/                   # Gradle Wrapper
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
├─ gradlew / gradlew.bat
├─ README.md / AGENTS.md / CHANGELOG.md
├─ docs/                     # 使用说明、接续提示词、验证记录和配图
├─ third_party/              # 依赖来源、模型清单和对应源码
├─ licenses/                 # 第三方许可证
└─ tools/                    # 开发校验工具
```

本工作区的 `deliverables/` 仅保留当前 `C1-Ride-0.3.2/` 交付，旧版目录已按用户要求清理，
历程和各版变化见[项目历程](docs/history.md)。排查资料 `outputs/` 与临时工作目录 `work/` 仍保留在根目录。
这些本机目录均由 Git 忽略；`local.properties`、构建缓存和本机 dev-tts AAR 同样不进入 Git。
本机已在 `app/libs/speech-broadcast-1.0.0.aar` 备好用户提供的 SDK，Android Studio 默认构建会包含推荐语音；
从 Git 克隆到其他电脑时仍需按下方编译说明自行准备该 AAR。

## 界面预览

![0.3.0 预备构建的目标与间歇设置](docs/images/targets-0.3.0.png)

Redmi Note 7 / Android 13，0.3.0 预备构建实机截图，仅展示设置界面，不代表提醒已完成实测。

![红米 Note 7 上播放本地测试视频时的单行骑行悬浮条](docs/images/overlay-video-0.2.2.png)

上图为 0.2.2 的历史实机画面，保留作悬浮条样式参考。背景是自制测试视频，悬浮条显示踏频、功率和用时；
截图时未连接单车、未开始记录，“—”表示缺失读数。心率接入后才显示心率栏。

```mermaid
flowchart LR
    Bike[Keep C1 Lite] -->|蓝牙：踏频、功率、阻力| App[骑伴 C1]
    Heart[标准 BLE 心率设备] -.->|可选；GTR 4 待测| App
    App --> Overlay[视频上方的紧凑悬浮条]
    App --> Voice[中文播报与离线备用声音]
    App --> Files[本机 CSV 与 FIT 记录]
    Files --> History[三项历史曲线与最近 8 周统计]
    Files --> Backup[全部记录 ZIP 备份与恢复]
```

## 文档导航

| 想做什么 | 看这里 |
| --- | --- |
| 回顾从 QZ 试验到当前版本的变化 | [项目历程与版本变动](docs/history.md)、[更新日志](CHANGELOG.md) |
| 连接单车、看视频、保存记录 | [使用说明](docs/quick-start.md) |
| 下次让 Agent 接着开发 | [继续开发提示词与交接状态](docs/continue.md) |
| 了解开发规则和用户偏好 | [项目 Agent 说明](AGENTS.md) |
| 选择接下来要做的功能 | [功能路线图](docs/roadmap.md) |
| 查看哪些已经实测 | [验证记录](docs/verification.md) |
| 了解界面和配图 | [设计说明](docs/design.md)、[配图来源](docs/images/README.md) |
| 核对开源许可和语音资源 | [第三方声明](THIRD_PARTY_NOTICES.md)、[语音依赖来源](third_party/README.md) |

## 目前支持

- 通过蓝牙连接名称以 `Keep_C1_Lite` 开头的单车，读取踏频、功率、阻力。
- 一键开骑：首次选择并记住单车，以后点击连接，收到有效帧后开始记录；支持取消和 45 秒超时重试。打开应用不会自动开骑。
- 手动暂停、继续、结束骑行。暂停时间不计入骑行用时，停踩仍计时。
- 单行胶囊悬浮条：自选踏频、功率、心率、用时；接入心率设备后才显示心率。可调整背景不透明度（75–100%）、锁定位置；点击读数返回骑行页，大字体自动换行。
- 系统文件选择器选择本地视频，支持重新打开上次选中的视频；或打开浏览器及已安装的常见视频应用。
- CSV 持续写入本机；结束后生成 FIT，可从骑行记录中选择导出位置。
- 标准 BLE 心率接收接口（180D / 2A37）。GTR 4 当前没电，实际广播能力及连接效果待测。
- 单次踏频、功率和心率曲线、采样平均值；最近 8 周有效骑行用时与次数。
- 用户自定时长目标及轻松/稍快循环提醒；按有效骑行时间运行，暂停时停止推进。
- 通过系统文件选择器备份全部原始 CSV，校验后合并恢复；相同内容跳过，同名不同记录另存，已有记录保留。
- 新版仪表主页，骑行操作固定在底部，宽屏四列读数，大字体自动换列。
- 中文语音：优先 dev-tts，可选原有离线声音；30 秒 / 1 分钟 / 3 分钟 / 5 分钟间隔，可选踏频、功率、心率，
  始终播报用时；支持立即播报、停止播报及开始/暂停/继续/保存提示。

最低系统为 Android 8.0（API 26），目标 API 35。当前实测设备为 Redmi Note 7 / Android 13；华为 C5 尚未实测。

## 按这一条线使用

1. 安装 APK，打开图标 **骑伴 C1**。
2. 给单车通电，退出其他设备上的 Keep 和 QZ。点 **一键开骑**，允许蓝牙权限，首次选择自己的 C1 Lite。收到有效读数后开始记录，以后记住单车。
3. 查看页面是否显示 **正在记录**。停止踩踏仍会继续计时；需要休息时点 **暂停骑行**。连不上可取消重试或点 **选择单车** 换设备。
4. 点 **显示悬浮条**，按提示在系统设置中允许“显示在其他应用上层”，返回应用。
5. 点 **打开视频**，选择本地视频，或进入自己的视频应用/浏览器。悬浮条可以拖开，点击指标可返回骑行页；主页自动隐藏悬浮条，切到视频或其他应用后再显示。
6. 骑完点 **结束并保存**，等到提示“已保存 CSV 和 FIT”。
7. 点页头 **骑行记录**，查看周统计，选中记录查看三项曲线；可单条导出 FIT / CSV，或在全部记录页备份和恢复 ZIP。

在 **骑行设置** 中选择开骑后开启悬浮条、自定义指标与位置，或设置目标与间歇。
上次本地视频入口会重开该文件，尚不保证跨进程恢复播放进度。

## 语音播报

当前源码默认优先 **推荐中文语音**，接入 [dev-tts / SpeechBroadcastKit 1.0.0](https://gitee.com/Weli572872916/dev-tts)。
它是应用内 Android SDK，优先系统中文语音，系统不可用时在 ARM64 设备上尝试内置语音；
没有公开音色或语速设置接口，不保证固定女声或所选系统音色离线。界面中的 **备用语速** 只用于原有声音。
SDK 未包含、初始化或请求失败、开始播放前等待超过 15 秒时，尝试原有声音；
只重试尚未开始且未过期的请求，不重复已经开始的语句。

主页点 **语音播报：关闭**，先点 **试听声音**。仍可手动选择三种内置离线女声
（Kokoro zf_001 / 002 / 003）或系统离线中文，并设置舒缓/自然/轻快三档备用语速。
已有原音色、语速与开关保留；新语音优先开关另行保存，原音色用作自动备用。
0.3.2 测试包已包含推荐声音；旧 0.3.1 APK 默认内置女声 01、自然语速 0.95 倍。**立即播报骑行数据** 读取当前真实状态。
开启 **定时语音播报** 后选择
间隔和项目，设置立即保存在本机。默认关闭；立即试听不会自动开启定时播报。

原有内置女声使用 Kokoro v1.1 中文模型和 sherpa-onnx 2.0.2，安装后无需联网下载女声，也无需麦克风权限。
女声在后台线程本机合成；模型不可用时明确提示并尝试已有系统离线中文。
可手动切回系统声音，并打开 **系统语音设置** 检查。应用不更改全局引擎或系统音量。
内置模型使安装包变大；Android 8 的声明兼容性仍需在 C5 上实测。
0.3.0 默认使用精简播报，试听缩短为“放松肩膀，享受骑行。”。
原有内置女声按音色、语速和准确短句保存最多 32 MB 本机音频缓存，重复短句可复用；目标提醒会预热固定短句。
首次新句仍需合成；缓存命中也需要准备引擎，实际等待尚未在本轮实机测量。
0.2.1/0.2.2 红米历史基线是旧版约 7 秒试听合成需 30–34 秒，不能与新版短文案直接作同文性能对比。
骑行播报读取触发时快照；定时播报等待开始超过 10 秒、目标语音超过 5 秒即跳过，避免播出过时提醒。
手动试听和立即播报可等待；忙时不积压新定时触发。也可手动选择已有系统离线中文。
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
- 历史均值按有效样本作算术平均，包含真实零值、排除缺失；曲线在缺失、暂停和超过 5 秒的采样间隔处断开。
- 周统计按本地周一分组，整次记录归入开始日期所在周。中断记录只统计已写入用时。
- ZIP 备份含清单与全部原始 CSV，不含设置、蓝牙设备、语音缓存和 FIT；恢复后按需重新导出 FIT。
  单条记录上限 16 MB、全部 CSV 合计 256 MB、最多 2000 条；超过限制会拒绝备份/恢复，原记录保留。
- 音频缓存保存在应用私有缓存目录，系统可能清理；只用于本机复用，不上传、不放入记录备份。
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

要包含推荐语音，使用本机已取得的 `speech-broadcast-1.0.0.aar`，把以下示例路径替换为自己的路径：

```powershell
.\gradlew.bat "-PdevTtsAar=D:/local-sdk/speech-broadcast-1.0.0.aar" :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

也可将其放在 `app/libs/speech-broadcast-1.0.0.aar`，该文件已被 Git 忽略。明确指定不存在的路径会报错；
不提供 SDK 且默认位置不存在时，构建仍可用，推荐声音自动改用原有声音。
含 SDK 的构建会加入 Kotlin stdlib 2.0.21 和 coroutines-android 1.6.4；没有独立 TTS 应用或 HTTP 服务配置。
目前 SDK 的 `libbd_ettf.so` 仍有 16 KB 内存页对齐警告，见[验证记录](docs/verification.md)。
0.3.2 已使用真实 AAR 完成 APK 打包、35 项单测及 Lint，检查签名与 0.3.1 一致。
本地源码交付 ZIP 已在默认位置附上用户提供的 AAR，Git 克隆仍需单独准备。

如果用命令行并需要 HTTP 代理，可给 Gradle 添加自己代理的 `-Dhttps.proxyHost`、`-Dhttps.proxyPort`、`-Dhttp.proxyHost`、`-Dhttp.proxyPort` 参数，无需改系统代理。

## 验证

35 项 JUnit 测试涵盖原有 25 项协议、记录、语音规则和 JNI 回调、开骑意图、目标时序、
曲线断点与周统计、语音缓存、备份校验，以及 10 项新 SDK API 绑定、取消、旧回调失效和释放测试。
0.3.2 含 AAR 的完整构建、单测及 Lint 通过；APK 内 SDK 类、Voice.zip、22 项原有模型资源、权限和签名检查通过。
此前不含 AAR 的编译与单测也通过；本轮没有重复构建该变体。
147 条先前真实单车帧回放
最高为 32 rpm；心率与 FIT 边界数据为合成样例，均不能代替本应用动态踩踏实测。
当前含 AAR 时 Lint 为 0 errors / 18 warnings，新增上游原生库 16 KB 对齐警告。
已交付 0.3.1 基线为 25 项测试和 15 项 Lint 警告，具体范围见验证记录。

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
- `RideAnnouncer` / `DevTtsVoice` / `NaturalVoice` / `core/SpeechPlan`：dev-tts 适配、原有离线声音、音频焦点、播报文案和有效时长调度。
- `HistoryActivity` / `RideChart` / `core/RideAnalysis`：本机曲线、统计及单条导出。
- `RideSettings` / `core/QuickStart` / `core/RideTargets`：开骑、自定义悬浮条和目标提醒。
- `core/VoiceCache` / `core/RideBackup`：有容量限制的音频缓存及带校验的本地备份。
- `core/`：C1 协议、标准心率、CSV 日志和 FIT 导出。
- `app/src/test/`：协议回放和记录测试。
- `tools/verify_fit.py`：使用独立 fitdecode 库验证导出文件。

C1 旧版协议参考 [qdomyos-zwift](https://github.com/cagnulein/qdomyos-zwift)，所用提交及适配点见 `THIRD_PARTY_NOTICES.md`。本应用独立编写，没有打包或修改 QZ APK。

本仓库保存项目源码、原有离线依赖、文档和配图；可选 dev-tts AAR、APK 与构建缓存不纳入 Git。
目前提供源码构建流程，不把尚未创建的 GitHub Release 当作可用下载入口。
