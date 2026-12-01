# 骑伴 C1 · C1 Ride

为 Keep C1 Lite 制作的独立安卓应用：一边看视频，一边查看踏频、单车功率和骑行用时，并把记录保存在本机。

当前 Android 测试包为 `0.4.1` / versionCode `9`，包名 `cn.c1ride.app`，GPL-3.0。
已将确认的蓝银座舱实现为原生 Android 界面：骑行、观影、记录、设置四页，记录可点击进入独立详情。
本版改进心率设备发现：区分未收到广播与名称筛选，支持展开全部 BLE 设备排查；连接后仍检查标准心率服务。
保留 **dev-tts 优先语音及诊断日志**；新声音的实际效果仍待实机验证。
本地交付包含匹配的完整应用源码、语音模型、sherpa SDK 与对应源码，以及用户提供的 dev-tts AAR；
不包含 dev-tts 内部源码。该可选 AAR 未放入 Git，见下方语音与编译说明。

新增记住单车的一键开骑、语音短句缓存、历史曲线与最近 8 周统计、悬浮条自定义、
目标与间歇提醒、全部记录 ZIP 备份恢复。当前源码编译和 41 项单元测试通过，
含 dev-tts 时 Lint 为 0 errors / 16 warnings。0.4.1 扫描弹窗在隔离模拟器检查；
四页、曲线、系统文件选择器往返、重复恢复、本地视频及悬浮条为 0.4.0 历史模拟器结果。
补充只读实机检查：Redmi Note 7 Pro / Android 14 上现有 0.4.0 已接收并显示持续变化的 GTR 4 心率。
0.4.1 尚未安装，实际心率记录、视频/悬浮条、超时重连、动态骑行与声音仍待验收，详见[当前验证](docs/verification-0.4.1.md)。

0.3.1补充关键运行日志，保留本机与离线使用方式。见[项目历程](docs/history.md)、[更新日志](CHANGELOG.md)、[日志获取说明](docs/logging.md)、[下次继续提示词](docs/continue.md)。

2026-12-02 按用户要求将独立手表工程、运行日志说明、测试和配图收录至 Git，
详见[本次开发记录](CHANGELOG.md)。提交与远端同步以实际 Git 状态为准；旧交付保留各自打包快照。

## GTR 4 手表独立版

新增 [watch/](watch/README.md) 子项目，面向 **Amazfit GTR 4 / Zepp OS 3.5**，
当前 `0.1.2` / code `3`。手表直接连接 C1 Lite，显示踏频、单车上报功率、阻力与自身实时心率，
支持手动记录和本机历史详情；手机或电视独立播放视频，无需 Android 应用中转。

用户已在 0.1.1 反馈：**连接正常，骑行有数据，包括心率**；随后反馈长时后整个手表系统变慢，
单车自带屏幕仍为“待开始”，并确认原 Keep 能让屏幕跟随开始。
0.1.2 减少重复文字刷新、慢任务后不追赶补跑，33 项电脑测试、Zeus 两模式编译及包检查通过。
**新版尚未安装，卡顿根因与实际改善待真机复验；单车屏幕联动仍未实现。**
“开始记录”、暂停、继续和保存仅控制手表本机，完整控制封包及回应仍在核对。
用户继续骑行，保存回看按要求留待下次。只支持前台亮屏记录，不写入 Zepp 官方运动历史，尚无手机同步或导出。
0.1.0 的服务检查失败及 0.1.1 修正分别保留验证事实，尚未确认具体根因。

[安装与使用](docs/watch-quick-start.md) · [0.1.2 验证](docs/verification-watch-0.1.2.md) ·
[0.1.1 历史验证](docs/verification-watch-0.1.1.md) ·
[圆屏电脑布局预览](docs/images/watch-0.1.2-preview.png)（非真机截图）。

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
├─ watch/                    # 独立 GTR 4 / Zepp OS 手表项目
├─ README.md / AGENTS.md / CHANGELOG.md
├─ docs/                     # 使用说明、接续提示词、验证记录和配图
├─ third_party/              # 依赖来源、模型清单和对应源码
├─ licenses/                 # 第三方许可证
└─ tools/                    # 开发校验工具
```

本工作区的 `deliverables/` 包含 Android `C1-Ride-0.4.1/` 和手表 `C1-Ride-Watch-0.1.2/`，
保留 Android `C1-Ride-0.4.0/`、`C1-Ride-0.3.2/` 及手表 `C1-Ride-Watch-0.1.1/` 原样；更早的旧版目录已按用户要求清理，
历程和各版变化见[项目历程](docs/history.md)。排查资料 `outputs/` 与临时工作目录 `work/` 仍保留在根目录。
这些本机目录均由 Git 忽略；`local.properties`、构建缓存和本机 dev-tts AAR 同样不进入 Git。
本机已在 `app/libs/speech-broadcast-1.0.0.aar` 备好用户提供的 SDK，Android Studio 默认构建会包含推荐语音；
从 Git 克隆到其他电脑时仍需按下方编译说明自行准备该 AAR。

## 界面预览

0.4.1 心率扫描新增广播/筛选区分、展开全部设备及连接检查提示；
见[扫描空态](docs/images/heart-empty-0.4.1.png)、[展开列表](docs/images/heart-all-0.4.1.png)与[验证范围](docs/verification-0.4.1.md)。
列表预览仅为临时合成候选，不能作为真实手表兼容证据。

2026-12-01，0.4.0 已实现确认的深靛蓝底、冰蓝读数、银蓝按钮、圆润仪表与疏朗刻度。
手机底部四项导航，宽屏左侧导航与双列座舱；历史详情支持三指标切换、样本查看、相邻记录与导出。
下面是 **0.4.0 / Android 13 隔离模拟器的原始截图**。主页未连接、未记录；
历史页使用三条明确隔离的合成记录检查缺失、零值和暂停，不代表真实骑行、心率设备或 C5 验收。

![0.4.0 原生 Android 蓝银座舱，未连接且未记录](docs/images/dashboard-0.4.0.png)

![0.4.0 原生记录详情，隔离模拟器中的合成测试记录](docs/images/detail-0.4.0.png)

[手机界面](docs/images/phone-0.4.0.png) · [记录列表](docs/images/history-0.4.0.png) ·
[视频与紧凑悬浮条](docs/images/overlay-video-0.4.0.png) · [截图来源](docs/images/README.md)

[HTML 交互原型](docs/prototype/index.html)与[用户确认截图](docs/prototype/reference-approved-blue.png)保留为设计依据。
原型中的数据仍全部为示例；Android 页面读取现有服务和本机记录，没有嵌入网页或内置演示记录。
旧版实机截图保留在[配图说明](docs/images/README.md)，不作为 0.4.0 的实机证据。

```mermaid
flowchart LR
    Bike[Keep C1 Lite] -->|蓝牙：踏频、功率、阻力| App[骑伴 C1]
    Heart[标准 BLE 心率设备] -.->|可选；GTR 4 实时显示初验通过| App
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
| 在 GTR 4 直接连接单车 | [手表使用说明](docs/watch-quick-start.md)、[手表源码](watch/README.md) |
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
- 标准 BLE 心率接收接口（180D / 2A37）。心率扫描可展开全部 BLE 设备排查；这台 GTR 4 的实时接收在手机现有 0.4.0 初验通过，保存、超时与重连待测。
- 点击记录进入独立详情：三指标曲线、有效样本均值和峰值、点选或滑条逐样本读数、数据完整性、相邻记录；最近 8 周用时与次数。
- 用户自定时长目标及轻松/稍快循环提醒；按有效骑行时间运行，暂停时停止推进。
- 通过系统文件选择器备份全部原始 CSV，校验后合并恢复；相同内容跳过，同名不同记录另存，已有记录保留。
- 蓝银仪表与骑行/观影/记录/设置四页；宽屏双列、手机底导航，大字体可滚动，短横屏把骑行操作纳入滚动区。
- 中文语音：优先 dev-tts，可选原有离线声音；30 秒 / 1 分钟 / 3 分钟 / 5 分钟间隔，可选踏频、功率、心率，
  始终播报用时；支持立即播报、停止播报及开始/暂停/继续/保存提示。

最低系统为 Android 8.0（API 26），目标 API 35。历史设备验证为 Redmi Note 7 / Android 13；
本次只读核实连接的是 Redmi Note 7 Pro / Android 14，已安装 0.4.0 并显示变化的心率。
0.4.1 仅在 Android 13 模拟器验扫描 UI；华为 C5 与当前测试包实机安装仍待测。

## 按这一条线使用

1. 安装 APK，打开图标 **骑伴 C1**。
2. 给单车通电，退出其他设备上的 Keep 和 QZ。点 **一键开骑**，允许蓝牙权限，首次选择自己的 C1 Lite。收到有效读数后开始记录，以后记住单车。
3. 查看页面是否显示 **正在记录**。停止踩踏仍会继续计时；需要休息时点 **暂停骑行**。连不上可取消重试或点设备行换设备。
4. 进入 **观影**，点 **显示悬浮条**，按提示在系统设置中允许“显示在其他应用上层”，返回应用。
5. 点 **选择视频** 或山水入口，选择本地视频，或进入自己的视频应用/浏览器。悬浮条可以拖开，点击指标可返回骑行页；骑伴页面自动隐藏悬浮条，切到视频或其他应用后再显示。
6. 骑完点 **结束并保存**，确认结束；CSV 和 FIT 保存完成后打开本次详情。
7. 点导航 **记录**，查看周统计，选中记录进入详情；可单条导出 FIT / CSV，或在列表底部备份和恢复 ZIP。

在 **设置 → 骑行偏好** 中选择开骑后开启悬浮条、自定义指标与位置，或设置目标与间歇。
上次本地视频入口会重开该文件，尚不保证跨进程恢复播放进度。

## 语音播报

当前源码默认优先 **推荐中文语音**，接入 [dev-tts / SpeechBroadcastKit 1.0.0](https://gitee.com/Weli572872916/dev-tts)。
它是应用内 Android SDK，优先系统中文语音，系统不可用时在 ARM64 设备上尝试内置语音；
没有公开音色或语速设置接口，不保证固定女声或所选系统音色离线。界面中的 **备用语速** 只用于原有声音。
SDK 未包含、初始化或请求失败、开始播放前等待超过 15 秒时，尝试原有声音；
只重试尚未开始且未过期的请求，不重复已经开始的语句。

在骑行、观影或设置页点 **语音陪伴**，先点 **试听声音**。仍可手动选择三种内置离线女声
（Kokoro zf_001 / 002 / 003）或系统离线中文，并设置舒缓/自然/轻快三档备用语速。
已有原音色、语速与开关保留；新语音优先开关另行保存，原音色用作自动备用。
从 0.3.2 起的本机测试包已包含推荐声音；旧 0.3.1 APK 默认内置女声 01、自然语速 0.95 倍。**立即播报骑行数据** 读取当前真实状态。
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

GTR 4 首次使用时先打开手机蓝牙，在 Zepp 添加并扫描手表二维码，按手机和手表提示确认绑定，见[官方配对说明](https://support.amazfit.com/en/amazfit_gtr_4/docs/PauZdb3jmoHY0Ax7rWwcdIR6nBg)。
随后需确认手表能否开启对外心率广播；当前尚未确认该固件的开关位置或标准心率兼容性。
普通配对成功不等于骑伴能收到心率，本应用只接收标准心率服务。

骑行页点 **蓝牙心率** 后等待最多 20 秒。若已发现 BLE 设备但没有心率候选，可勾选
**显示全部 BLE 设备（排查用）**；它直接展开本次已发现设备，不重启扫描。
列表标明广播/名称匹配的依据；未确认的设备需要再次确认，连接后必须提供 180D / 2A37 才能接收。
只选择自己的设备。没找到时按弹窗检查蓝牙、权限或广播，不需要先到系统蓝牙页单独配对。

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
0.4.1 已使用真实 AAR 完成 APK 打包、41 项单测及 Lint，签名与保留的 0.3.2 证据一致（该证据此前已与 0.3.1 核对）。
本地源码交付 ZIP 已在默认位置附上用户提供的 AAR，Git 克隆仍需单独准备。

如果用命令行并需要 HTTP 代理，可给 Gradle 添加自己代理的 `-Dhttps.proxyHost`、`-Dhttps.proxyPort`、`-Dhttp.proxyHost`、`-Dhttp.proxyPort` 参数，无需改系统代理。

## 验证

41 项 JUnit 测试涵盖原有协议、记录、语音规则和 JNI 回调、开骑意图、目标时序、
曲线断点与周统计、语音缓存、备份校验、10 项 SDK 绑定/取消/释放、2 项统计边界与新增 4 项扫描分类/提示测试。
0.4.1 含 AAR 的完整构建、单测及 Lint 通过；APK 内 SDK 类、Voice.zip、22 项原有模型资源、权限和签名检查通过。
0.3.2 曾通过不含 AAR 的编译与单测；本轮未重复该变体。
147 条先前真实单车帧回放
最高为 32 rpm；心率与 FIT 边界数据为合成样例，均不能代替本应用动态踩踏实测。
当前含 AAR 时 Lint 为 0 errors / 16 warnings，含上游原生库 16 KB 对齐警告。
0.4.1 隔离 Android 13 模拟器检查扫描关闭/空态、候选和全部设备、确认提示、375dp/横竖屏/字体 2.0，
详见[0.4.1 验证](docs/verification-0.4.1.md)。合成候选只用于界面测试，不是实际发现的手表。
四页、历史合成样本、CSV 导出、ZIP 备份重复恢复、本地视频与悬浮条手势为[0.4.0 历史结果](docs/verification-0.4.0.md)，本轮未重跑。
本轮只读核对真实手机已装 0.4.0、旧扫描零候选日志与当前画面；用户连接后，已观察到 GTR 4 心率持续更新。
没有安装新版或代操作手机界面。心率保存/超时/视频悬浮条、BLE 动态骑行、声音和目标提醒仍待实机；
未改 FIT 导出器，未重跑独立 FIT 解析。
已交付 0.3.1 基线为 25 项测试和 15 项 Lint 警告，具体范围见验证记录。

还可用独立 Python 解析器检查 FIT：

```powershell
python -m pip install -r tools/requirements-dev.txt
python tools/verify_fit.py app/build/test-evidence/paused-heart.fit app/build/test-evidence/interrupted.fit
```

完整的设备验证范围见 `docs/verification.md`。旧 QZ 测试和本应用实测分别记录。

## 源码结构与来源

- `BleController` / `core/SensorScan`：扫描发现与候选诊断、连接、GATT 队列及断线重连。
- `RideService`：后台连接、采样、状态和通知。
- `RideOverlay` / `MainActivity` / `VideoActivity`：悬浮条、骑行页面和本地视频。
- `RideShell` / `RideIcon` / `CadenceGauge` / `VideoBackdrop`：响应式四页框架、蓝银导航、实时仪表与观影入口。
- `RideAnnouncer` / `DevTtsVoice` / `NaturalVoice` / `core/SpeechPlan`：dev-tts 适配、原有离线声音、音频焦点、播报文案和有效时长调度。
- `HistoryActivity` / `RideChart` / `WeekChart` / `RideSparkline` / `core/RideAnalysis`：独立详情、逐样本曲线、周统计及单条导出。
- `RideSettings` / `core/QuickStart` / `core/RideTargets`：开骑、自定义悬浮条和目标提醒。
- `core/VoiceCache` / `core/RideBackup`：有容量限制的音频缓存及带校验的本地备份。
- `core/`：C1 协议、标准心率、CSV 日志和 FIT 导出。
- `app/src/test/`：协议回放和记录测试。
- `tools/verify_fit.py`：使用独立 fitdecode 库验证导出文件。

C1 旧版协议参考 [qdomyos-zwift](https://github.com/cagnulein/qdomyos-zwift)，所用提交及适配点见 `THIRD_PARTY_NOTICES.md`。本应用独立编写，没有打包或修改 QZ APK。

本仓库保存项目源码、原有离线依赖、文档和配图；可选 dev-tts AAR、APK 与构建缓存不纳入 Git。
目前提供源码构建流程，不把尚未创建的 GitHub Release 当作可用下载入口。
