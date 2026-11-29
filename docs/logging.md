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

备份创建成功只表示应用私有缓存已生成ZIP；后续document_export_finished且success=true，
才表示系统文件提供方的写入流已完成。它不能替代重新读取备份和恢复验证。

## 字段与数据边界

- 不打印蓝牙地址、设备序列号、设备名称、视频/备份URI、文件路径、记录文件名或语音正文。
- 不逐帧输出踏频、功率、阻力或心率；只记录操作状态、条数、开关、错误码和技术耗时。
- 异常仅写Java异常类型，省略可能含私有路径的message、cause和堆栈。需要进一步定位时结合操作步骤和源码。
- 语音c1-N是当前播报序号，不是用户或设备标识；视频进度是播放器位置，不是影片名称。
- Logcat时间和操作次数仍可能反映使用时间，请按需自行保留，备份ZIP不包含日志。

## 下次验收

先覆盖安装0.3.1最终APK，再抓取上述标签，验证开骑、暂停/继续/保存和备份往返。
关注backup_selected、service_bound、backup_validation_started的先后关系，以及恢复相同ZIP时
restore_completed的imported=0、duplicates与原CSV一致，之后核对旧文件SHA-256。

语音用同文、同音色、同语速分别测冷缓存和重复请求；通过相同c1-N的请求/开始/完成时间
及cacheHits、synthesisMs区分等待和播放。当前没有实测延迟，日志与缓存单测不代表性能验收通过。
实机测试按用户安排延期，不自动连接、安装或操作手机。
