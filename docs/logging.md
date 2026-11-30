# 运行日志

从0.3.1开始，关键操作写入Android系统Logcat，供下次实机排查。应用不上传日志，
不新增网络权限，不在骑行目录保存日志文件；系统环形缓冲区会轮换，重启后不能保证保留。
目前没有应用内日志导出按钮，开发时通过ADB获取。版本变化见[更新日志](../CHANGELOG.md)。

## 获取方法

先按项目README准备Android SDK Platform Tools并允许USB调试。以下是PowerShell示例，
把DEVICE_SERIAL替换为自己设备的序列号；多设备时始终明确选择目标。

```powershell
adb devices -l
adb -s DEVICE_SERIAL logcat -v threadtime C1Ride:I C1Ble:I C1History:I C1Overlay:I C1Voice:I C1Video:I '*:S'
```

开始抓取后，在骑伴中重现一次问题，再按Ctrl+C停止。也可只导出当前已保留的缓冲区：

```powershell
adb -s DEVICE_SERIAL logcat -d -v threadtime C1Ride:I C1Ble:I C1History:I C1Overlay:I C1Voice:I C1Video:I '*:S' > c1ride-log.txt
```

不要使用清除缓冲区命令。筛选仅保留本项目标签；分享前仍检查文件，不提交个人日志到仓库。
系统自身崩溃日志与其他标签不在上述筛选内，需要排查时另行定向获取。

## 看哪些事件

| 标签 | 主要内容 |
| --- | --- |
| C1Ride | 应用版本、服务、开骑请求/取消/45秒超时/有效帧就绪、记录开始/暂停/继续、CSV/FIT保存、目标提醒触发 |
| C1Ble | 扫描请求/停止/失败码、连接状态变化、GATT状态码、重试等待；连续相同状态不重复输出 |
| C1History | 历史读取条数、备份创建/校验、选择器返回时服务是否绑定、恢复新增/重复/冲突数、导出结果 |
| C1Overlay | 显示/隐藏、指标掩码、不透明度、位置锁定和显示失败 |
| C1Voice | 请求/开始/完成/取消、过期跳过、音频焦点、模型准备、缓存命中数与合成耗时 |
| C1Video | 本地视频准备/错误码、语音降音量及播放器进度 |

## dev-tts 语音诊断（0.3.2）

以下事件使用 `C1Voice` 标签；0.3.2 测试包已包含，旧 0.3.1 APK 不含这些事件。

| 事件 | 含义与字段 |
| --- | --- |
| `dev_tts_enabled` | 已调用 SDK 初始化并启用适配；SDK 没有就绪回调，不表示声音已可播放 |
| `dev_tts_not_included` | 构建未包含可选 SDK，使用原有声音 |
| `dev_tts_initialization_failed` | 初始化失败，仅附异常类型，随后尝试原有声音 |
| `dev_tts_requested c1-N` | 已取得音频焦点，准备向 SDK 提交一次请求 |
| `dev_tts_started c1-N waitMs=…` | 收到本次有效开始回调；耗时从提交前计时，不含此前同步适配器创建时间 |
| `dev_tts_completed c1-N totalMs=… started=…` | 从提交前到完成回调的总耗时，以及是否收到过开始回调 |
| `dev_tts_request_failed` | 请求同步抛出异常，只附异常类型，不输出 SDK 错误正文 |
| `dev_tts_utterance_expired c1-N` | 在开始播放前已经过期，本次取消，不补播 |
| `dev_tts_fallback c1-N reason=… started=… retry=…` | 本次请求失败后切换备用引擎；`retry` 仅表示准备重试，后续仍受有效期限与取消约束 |
| `dev_tts_cleanup_failed` | 移除监听、停止或释放失败，仅附异常类型 |

`reason` 只使用代码内固定值：`start_timeout`（开始前等待 15 秒）、`playback_timeout`
（开始后 35 秒仍无完成回调）、`sdk_error`（SDK 错误回调）、`request_failed`（同步调用异常）。
更短的定时/目标期限先到时记为过期；已开始的请求不重复播报。旧回调在停止、替换和释放后被忽略。
手动停止继续使用 `utterance cancelled c1-N`，音频焦点拒绝使用 `audio_focus_denied`。

这些耗时反映 SDK 回调，不等于用户实际听到的延迟。应在实机同步核对声音与视频音量；
原有 Kokoro 的 `cacheHits`、`synthesisMs` 不用于推断 dev-tts 的内部缓存或合成时间。

备份创建成功只表示应用私有缓存已生成ZIP；后续document_export_finished且success=true，
才表示系统文件提供方的写入流已完成。它不能替代重新读取备份和恢复验证。

## 字段与数据边界

- 不打印蓝牙地址、设备序列号、设备名称、视频/备份URI、文件路径、记录文件名或语音正文。
- 不逐帧输出踏频、功率、阻力或心率；只记录操作状态、条数、开关、错误码和技术耗时。
- 异常仅写Java异常类型，省略可能含私有路径的message、cause和堆栈；SDK 的错误正文也不转发。需要进一步定位时结合操作步骤和源码。
- 语音c1-N是当前播报序号，不是用户或设备标识；视频进度是播放器位置，不是影片名称。
- Logcat时间和操作次数仍可能反映使用时间，请按需自行保留，备份ZIP不包含日志。

## 下次验收

本轮不安装或操作手机。下次验证 dev-tts 需先提供本机 AAR 并构建匹配 APK；旧交付 0.3.1 不含新适配。
确认设备空闲、保留原有数据后覆盖安装，再抓取上述标签。其余基线验收包括开骑、暂停/继续/保存和备份往返。
关注backup_selected、service_bound、backup_validation_started的先后关系，以及恢复相同ZIP时
restore_completed的imported=0、duplicates与原CSV一致，之后核对旧文件SHA-256。

先测推荐声音的请求/开始/完成、取消、备用回退和视频音量恢复；再对原有声音用同文、同音色、同语速分别测冷缓存和重复请求，
通过相同c1-N的请求/开始/完成时间及cacheHits、synthesisMs区分等待和播放。当前没有新声音或新版缓存的实测延迟，日志与单测不代表性能验收通过。
实机测试按用户安排延期，不自动连接、安装或操作手机。
