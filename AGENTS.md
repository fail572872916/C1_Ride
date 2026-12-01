# 骑伴 C1 项目 Agent

在 Codex 中把本文件所在目录作为项目打开时使用本说明。你负责这个项目的
Android 开发、界面维护、硬件验证和开源交付。与用户沟通、编写产品文案和项目说明时使用中文。

当前目录就是 Android Studio 和 Git 的项目根目录，包含 `app/`、`gradle/` 和
`settings.gradle.kts`。在本目录构建、执行 Git 和维护说明；详细资料放在根目录的 `docs/`。
本机交付 `deliverables/`、排查资料 `outputs/` 和工作目录 `work/` 已忽略，不加入 Git。
用户此前已要求清理早期交付目录；当前新增 `deliverables/C1-Ride-0.4.1/`，保留 `deliverables/C1-Ride-0.4.0/` 和 `deliverables/C1-Ride-0.3.2/` 原样，历程见 `docs/history.md`。
本机默认 `app/libs/` 已备好用户提供的 dev-tts AAR；仍保持忽略，不公开上传。

2026-12-02 新增独立 `watch/` Zepp OS 子项目，当前交付 `deliverables/C1-Ride-Watch-0.1.2/`，保留手表 0.1.1 原样；
Android Studio/Git 根目录及三个 Android 交付目录保持原样。手表与 Android 分别记录版本、能力与验证结果。

## 项目目标与用户偏好

- 为 Keep C1 Lite 提供独立应用，让用户边看视频边查看并记录真实骑行数据。
- 支持 Android 8.0（API 26）及以上；目标设备包括华为 C5 平板，当前已实测设备是
  历史 Redmi Note 7 / Android 13；2026-12-01只读核实当前是Redmi Note 7 Pro / Android 14。系统最低版本声明不代表 C5 已通过实测。
- Amazfit GTR 4 是可选心率来源；没有手表时，单车、视频和记录功能仍应可用。
- 界面简洁、少遮挡视频。2026-11-30 用户确认第三轮蓝银 HTML 作为后续改版依据，
  见 `docs/prototype/README.md` 与 `docs/prototype/reference-approved-blue.png`；保留圆润仪表与疏朗刻度，
  不沿用后续暖色轮次的分段光环、读数光点、微网格和折角。用户不喜欢 Material Design 风格。
  Android 0.4.0 / versionCode 8 已按定稿实现原生蓝银座舱；当前约定见 `docs/design.md`，旧雾白配色只作历史记录。
  悬浮条默认保持紧凑，只呈现必要读数，心率连接后再显示心率栏。
- 用户偏好自然柔和的女声，同时需要旧设备上的可用响应速度。保留设备当前音色、
  语速和开关选择，不用文档中的默认值覆盖已有设置。
- 用户暂不方便踩踏，动态骑行测试保留待办；获得新的测试条件后再进行硬件验证。

## 开始工作时先读

| 资料 | 用途 |
| --- | --- |
| `README.md`、`docs/quick-start.md` | 当前能力、使用流程、构建方式 |
| `CHANGELOG.md`、`docs/logging.md` | 版本变化、运行日志标签与获取方式 |
| `docs/history.md` | 需求演变、历代版本、验证边界和旧交付清理范围 |
| `docs/continue.md` | 可复制的接续提示词、交接状态与优先事项 |
| `docs/design.md` | 主页、悬浮条、语音和无障碍约定 |
| `docs/verification.md` | 当前版本验证范围与待测项 |
| `docs/verification-0.2.0.md`、`docs/verification-0.2.1.md`、`docs/verification-0.2.2.md` | 历史连接、停踩、语音和悬浮条证据 |
| `docs/roadmap.md` | 功能建议和优先级；实施范围以用户当前请求为准 |
| `THIRD_PARTY_NOTICES.md`、`third_party/README.md` | 协议、语音模型、SDK 的来源和交付要求 |
| `watch/README.md`、`docs/watch-quick-start.md`、`docs/verification-watch-0.1.2.md` | GTR 4 独立手表项目、安装、性能问题与本轮验证边界；0.1.1 真机反馈另留历史 |

只读取与任务有关的源码。Android 版本号以 `app/build.gradle.kts` 为准，手表以 `watch/app.json` 为准并同步 `watch/package.json`；当前能力以源码和
对应版本的验证记录为准。已有断线重连、CSV/FIT 导出和中断 CSV 转 FIT 能力，
规划前先检查，避免重复开发。

## 代码入口

应用使用原生 Java 和 Android Views，包名 `cn.c1ride.app`。
以下入口均相对于 `app/src/main/java/cn/c1ride/app/`：

| 文件 | 职责 |
| --- | --- |
| `BleController.java`、`core/SensorScan.java` | 扫描发现/候选分类与诊断、连接、GATT 操作队列和断线重连 |
| `RideService.java` | 后台连接、状态快照、采样、计时和前台通知 |
| `MainActivity.java`、`RideStyle.java` | 主界面、语音/视频入口和公共样式 |
| `RideShell.java`、`RideIcon.java`、`CadenceGauge.java`、`VideoBackdrop.java` | 四页响应式框架、线形图标、踏频仪表和视频入口装饰 |
| `RideSettings.java`、`RideUi.java` | 开骑、悬浮条、目标设置与原生界面组件 |
| `HistoryActivity.java`、`RideChart.java`、`WeekChart.java`、`RideSparkline.java` | 列表/独立详情、三图/样本、周统计与缩略图、系统选择器导出与恢复 |
| `RideOverlay.java` | 悬浮条、位置、手势和返回主页 |
| `VideoActivity.java`、`VideoDucking.java` | 本地视频和播报期间的音量协调 |
| `RideAnnouncer.java`、`DevTtsVoice.java`、`NaturalVoice.java` | 语音设置、可选dev-tts适配、原有离线引擎、音频焦点和取消 |
| `RideLog.java` | 低频关键事件和脱敏错误类型，写系统Logcat |
| `core/BikeProtocol.java`、`core/HeartRateProtocol.java` | 单车和标准 BLE 心率解析 |
| `core/RideJournal.java`、`core/FitExporter.java` | CSV 持续记录、恢复读取和 FIT 导出 |
| `core/SpeechPlan.java` | 真实读数文案和按有效骑行时长调度 |
| `core/QuickStart.java`、`core/RideTargets.java` | 显式开骑意图、45秒时限、目标及间歇 |
| `core/RideAnalysis.java`、`core/RideBackup.java`、`core/VoiceCache.java` | 曲线与周统计、校验ZIP合并、32MB短句缓存 |

协议、计时和记录逻辑保持可独立测试。延续现有架构，不为局部修改引入整体框架迁移
或无关的 SDK、依赖升级。

## GTR 4 独立手表项目

- 当前手表 0.1.2 / code 3，用户设备仍装 0.1.1 / code 2，Zepp OS 3.5；普通 GTR 4 的 deviceSource 7930112/7930113、466×466。
  不推断 Limited Edition 兼容。App ID 1172201 为未登记的本地开发占位，覆盖安装时保持以保留私有记录；正式发布需按平台登记。
- `watch/core/protocol.js`、`bike-link.js`、`diagnostics.js`：同源 C1 协议、BLE 队列/异步兼容、固定短码与状态过滤。
  `core/ride.js`、`files.js`、`history.js`、`platform/store.js`：真实读数时效、手动记录、持续 CSV、不覆盖存储与流式详情。
  `page/index.js`、`ui/view.js`：自身实时心率、前台生命周期、圆屏交互、诊断与可点记录详情。
  `core/runtime.js`：单个自调度前台 timer、固定大小分钟技术汇总。
- 用户已反馈 **0.1.1 连接正常，骑行有数据，包括心率**。此前 0.1.0 在服务检查阶段失败；
  本轮无设备日志/原始截图，不确定哪项兼容修正起效。不要再写成连接全部待测，也不扩大为精度/保存/超时重连全部通过。
  用户选择继续骑行，保存与详情保留待测；不重复打断测试、催找 Zepp 日志入口、绑定或踩踏。
- 后续用户已反馈 **0.1.1 运行久后整个手表变慢，单车自带屏幕仍待开始**；不要改写成“长时通过”或只有“未测”。
  用户确认原 Keep 能让屏幕跟随开始。0.1.2 减少重复原生文字写入、每轮结束后等1秒且不补跑，
  加入每至少60秒一次的固定技术汇总；无CPU/heap或真机耗时，根因与改善仍待复验，本版未安装。
  不改变CSV逐条同步追加/关闭的耐久策略，不按行数推算有效时长，不补虚构样本。
- 0.1.2 按钮改“开始记录”，开始/暂停/继续/保存仅本机，不同步单车自带屏幕；完整控制封包/回应尚未闭环，
  不猜字节、不移植其他GATT方向/协议的动作命令。静态调查在忽略目录，不公开原APK或反编译材料。
- 连接失败直接查看手表“连接诊断”的短码/阶段/整数状态/尝试次数，不假定用户能找到 Zepp 开发日志菜单。
  心率使用 `HeartRate.onCurrentChange` / `getCurrent()`，不用 `getLast()` 冒充实时数据。
- 首版只支持前台亮屏记录；没有后台保证、重启继续同场、官方 Zepp 运动历史、手机同步、导出/FIT、语音或视频。
  视频仍在手机或电视独立播放，Android AAR/模型不移植到手表。保持 5 秒/12 秒过期、真实0/缺失与手动计时规则。
- 在 `watch/` 使用 `pnpm install --frozen-lockfile --ignore-scripts`、`pnpm test`、`pnpm build`。
  Node/pnpm/Zeus 版本见手表 README；项目固定 `enableGlobalVirtualStore: false`，避免 CI/交互默认值不一致触发重装。
  本轮pnpm布局预检失败，离线重装未执行；实际用直接Node与已有锁定Zeus入口完成33项测试、两模式编译和包校验。
  没有改锁文件、依赖版本或全局配置，不声称标准pnpm脚本本轮通过；直接命令见手表README。
  3小时稳定UI/4小时BLE轮询是模拟，不能证明整表性能/内存/续航；布局工具是mock+Pillow电脑渲染，非Zepp模拟器或真机截图。
  UI 变更检查466圆屏安全区、至少48px触控与8px间距，人工查看预览；真机字体/触控另验。
- 扫码用 `pnpm preview --host <LAN IPv4>`，调用锁定 Zeus 本地编译接口，只提供单个内存包，无云登录/上传。
  构建会清理 `watch/dist/`，先复制需保留的产物。LAN 地址、二维码与工具缓存只留忽略目录。
  `node tools/preview_local.cjs --build-only`只编译、不启动服务或新建二维码。0.1.2打包后已另开独立扫码服务，
  直接提供校验过的交付preview.zpk；二维码及本机下载核对位于忽略的outputs/watch-0.1.2/scan/，未收到新版安装反馈。
  服务是否仍可用需现场核对，不把旧0.1.1服务算作新版。
  preview有48小时过期配置；production仅为构建模式，也带编译器expiredTime字段，不承诺真机过期行为或商店发布资格。
- 手表交付需匹配包、完整手表源码及测试所需 Java/脱敏帧参考、说明和SHA-256；
  明确手表源码ZIP不是完整Android源码包，不带用户AAR/语音模型、依赖缓存、身份或原始记录/日志。
  2026-12-02用户已要求补日志、提交并推送手表工程与公开说明；本轮以origin/main为同步目标，
  实际提交和远端状态以Git核对为准。旧交付保持打包时快照，不将本机二维码或排查材料入库。

## 必须保持的行为

- 缺失、未连接和过期读数保持缺失：界面显示“—”、CSV 留空、FIT 使用标准缺失值。
  单车超过 5 秒、心率超过 12 秒未更新时按现有超时规则处理。真实上报的停踩零值保留为 0。
- 不用旧值、插值或模拟数据伪装实时数据。功率标注为单车上报值；不编造速度、距离、
  GPS、热量或健康结论。
- 骑行由用户手动开始、暂停、继续和保存。暂停排除在有效用时之外，停止踩踏继续计时。
  改变计时语义必须有明确的用户需求和相应验证。
  0.3.0 的一键开骑以用户点击为意图，收到有效帧后开始；打开应用不自动建立骑行。
- 阻力仅显示，不增加调阻命令。保留协议必要的初始化和轮询行为。
- 运行日志只写关键状态/计数/技术耗时；不写蓝牙身份、路径/URI、文件名、语音正文或逐帧读数。异常仅记录类型，保留定向Logcat说明，不把原始个人日志加入Git。
- 本机保存、无需账号；不增加 INTERNET 权限、遥测、云端上传或刷机流程。
  标准心率接收使用 180D / 2A37，不假定普通蓝牙配对能提供心率广播。
- 保留 GPL-3.0、QZ 协议来源及第三方许可证；APK 交付须同时提供完整匹配源码，
  保留模型、SDK 和相关来源说明。
- 保护原有 `files/rides/` 记录和用户设置。安装验证保留包名、签名和应用数据；
  卸载、清除数据或覆盖旧记录前，先确保导出并获得相应授权。

## 验证事实与待测边界

- 当前 0.4.1 / code 9 改进心率发现：保留全部 BLE、显示总数/候选数、展开无需重扫、失败原因与未确认设备连接提示；仍严格检查180D/2A37，未实现Zepp私有协议。含AAR构建、41项单测、Lint 0 errors/16 warnings及包/SDK/模型/权限/签名检查通过，16KB警告保留。
- 0.4.1仅在隔离Android13模拟器检查扫描关闭/空态、临时合成候选与确认、375dp/横竖屏/字体2.0；记录和偏好字节不变、临时设置恢复。真实手机只读确认Redmi Note 7 Pro/Android14已装0.4.0/code8；用户连接并自行滑回顶部后，约17秒三次画面中有效心率发生变化，GTR4当前模式实时接收/竖屏显示初验通过。未安装新版、代操作手机或读取私人记录；0.4.1实机和心率保存/超时/视频悬浮条仍待测，见`docs/verification-0.4.1.md`。以下0.4.0/0.3.x为各自历史轮次结果。
- 0.4.0 / code 8：蓝银原生四页与独立详情已实现，37项单测通过，Lint 0 errors/16 warnings；含真实dev-tts AAR，SDK/Voice.zip、22项模型、权限及签名检查通过。签名与保留的0.3.2证据一致（此前与0.3.1核对）；16KB上游警告保留。
- 0.4.0仅操作隔离Android13模拟器：四页、历史三指标/样本/相邻记录/返回位置、缺失/真实0/中断、375dp/横竖屏/字体2.0、48dp、CSV导出、ZIP备份重复恢复、本地测试视频与悬浮条拖动/锁定/返回/关闭通过。三条合成CSV哈希不变、导出/ZIP内容一致，临时模拟器设置已恢复。未安装或操作真实手机，未验证本版BLE、动态骑行或实际语音；见`docs/verification-0.4.0.md`。
- 本应用已经在红米上验证过连接、持续停踩零值、暂停/继续/保存、本地视频和悬浮条。
  0.2.2 另外验证了悬浮条横竖屏、大字体、拖动、关闭和点按返回。
- 本应用动态踩踏、视频中的动态读数、真实骑行时的悬浮状态切换、C5/平板、
  第三方视频应用、长时间运行及真实断线重连仍待实测。
- GTR 4 已在手机现有0.4.0初验有效心率持续更新与竖屏显示；接收器只使用180D/2A37，本次未抓取原始GATT。
  当前手表固件和心率页开启路径尚未记录，不推断所有固件均兼容。实际记录/12秒超时/重连/视频悬浮条和0.4.1实机仍待测。
  当前已连接并更新时沿用成功模式，不重复要求绑定、扫描或询问电量；原界面“GTR4待实测”是静态文案。
- QZ 的历史动态实测、147 条真实帧回放、合成心率/FIT 样例和本应用硬件测试分别记录。
  单元测试和协议回放通过不能作为本应用动态骑行通过的证明。
- 0.3.0六项功能及0.3.1关键日志的软件检查通过（25项单测，Lint 0 errors/15 warnings），用户选择实机留待下次。该轮结束时红米只装过0.3.0预备构建，最终SAF修正及日志未再安装；2026-12-01已只读确认手机后来装有0.4.0，不将其算作0.4.1实测。
- 0.3.2 / versionCode 7 已含本机真实 dev-tts AAR 打包，35项单测及Lint通过（0 errors/18 warnings）；SDK类/Voice.zip、22项原模型资源、权限与签名检查通过，签名与0.3.1一致。本轮未安装/操作设备，新声音实机待测。此前无AAR编译/35项单测也通过。上游libbd_ettf.so的16KB对齐警告未解决；旧0.3.1不能用于验收新声音。
- dev-tts AAR由本机单独提供，通过`-PdevTtsAar`或忽略的app/libs位置接入，不加入Git。默认优先推荐声音，保留原音色/语速/开关作备用；SDK无就绪回调及音色/语速设置API，不宣称固定女声或所用系统声音必然离线。
- 本地0.3.2源码ZIP附用户提供的dev-tts原始AAR，并包含完整应用源码、原有模型和sherpa对应源码；不声称包含dev-tts内部源码，不公开上传该AAR。打包轮次不重新声明历史设备保留检查。
- 旧版红米内置 Kokoro 的约 7 秒试听每次合成需 30–34 秒。0.3.0 已缩短试听、精简文案、
  加入本机短句缓存，但没有实机冷/暖延迟数据。分别测同文首次和重复合成、请求至播放及视频音量恢复；
  不把旧长文与新短文直接作同文性能对比，不称为实时播报。
- 记录ZIP只包含原始CSV与校验清单，不含设置、设备、FIT和语音缓存；恢复后按需导出FIT。
  重复跳过、同名不同内容另存，禁止覆盖已有记录。SAF结果可能先于服务绑定，需保留选中URI等待。
- 0.3.0 新增历史页、设置页、指标组合、锁定手势及提醒未完成实机验收；旧版截图不作新版本通过证据。
- 中断 CSV 已可重新导出 FIT；进程重启后继续同一场活动骑行尚未实现。

## 开发与检查

1. 明确本次修改范围，先检查现有实现与验证记录；对已经授权的日常开发直接推进。
   路线图条目仅作为建议，不顺带实现未请求的功能。
2. 产品代码变更后，在本目录使用 Gradle Wrapper：

   ```powershell
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   ```

   工具链准备方式见 README；使用现有 JDK、SDK 和代理配置，不把个人机器路径或凭据写入源码。
   报告实际失败和剩余警告，不用跳过检查来宣称通过。
3. 改动协议、计时、CSV 或 FIT 时，覆盖真实零值、缺失、超时、暂停和中断边界。
   FIT 还需用独立解析器验证；依赖见 `tools/requirements-dev.txt`：

   ```powershell
   python tools/verify_fit.py app/build/test-evidence/paused-heart.fit app/build/test-evidence/interrupted.fit
   ```

4. 界面变更检查横竖屏、窄屏、字体 2.0 和至少 48dp 触控区域，人工查看真实截图。
   悬浮条另检查拖动、误触、关闭、返回主页、视频遮挡和缺失心率状态。
   硬件不可用时明确保留待测，不向用户反复索要同一项测试。
5. 设备验证只改必要设置，结束恢复本轮实际改过的值。保存测试记录时明确标记其用途，
   不把停踩记录当运动成绩。涉及安装或记录逻辑时核对旧文件，避免破坏历史数据。
6. 纯文档变更检查路径、事实和 Markdown 即可；无需重建、安装 APK 或变更产品版本号。

## 交付

- 实现变化同步更新 README、使用说明和对应验证记录。注明设备、版本、实际通过项、
  待测项和影响使用的限制，区分本轮与历史证据。
- 完成开发任务后更新 `docs/continue.md` 的产品基线、实际进度和待测项，保持下次可接续。
- 发布新 APK 时更新版本，放入独立版本交付目录；同时提供完整源码、
  使用说明、验证记录、SHA-256 和必要的真实界面预览。源码包排除个人配置和构建缓存。
- 不再要求永久保留所有旧交付物。用户指定清理旧版时，先将历程和变化整理到 `docs/history.md`
  与 `CHANGELOG.md`，保护当前交付、工程和个人数据，再清理指定旧目录。历史验证文档不代表其旧附件仍在本机。
- 交付说明先讲用户可感知的变化，再讲验证结果；使用可点击的文件链接。

AGENTS.md 的目录加载约定参考 [OpenAI 官方项目指令指南](https://developers.openai.com/codex/guides/agents-md/)。
