# 声匣 (ShengXia) — 全离线声学取证与全天时间轴 产品需求文档 (PRD v1.1)

> **文档状态**：独立立项定稿（项目 A：国内/强隐私离线取证方向）  
> **目标平台**：Android 7.0 – Android 16 (minSdk 24 / targetSdk 36)  
> **核心原则**：100% 本地离线、零云端上传、合规明牌录制、时间轴诚实标注缺口

---

## 1. 核心业务流程（滚动缓冲录音 + 按需存证）

### 1.1 双模式录制模型
| 模式 | 默认状态 | 留存策略 | 适用场景 | 预估存储 |
| :--- | :--- | :--- | :--- | :--- |
| **滚动取证模式** (`ROLLING_BUFFER`) | **默认开启** | 循环保留最近 **30 分钟**（可选 15/30/60 分钟），超时自动清理未存证切片 | 维权取证、租房/劳动协商、防纠纷行车记录仪模式 | ~5.5 MB（30 分钟窗口） |
| **全天守护模式** (`ALL_DAY`) | 手动切换 | 本地循环保留 **7 天**（可选 3/7/14/30 天），支持每日回溯 | 个人记忆胶囊、灵感记录、全天复盘 | ~11 MB/小时，~260 MB/天，~1.8 GB/7 天 |

### 1.2 滚动缓冲与原子切片流程
```
[用户点击开始守护]
   │
   ▼
启动前台服务 (foregroundServiceType="microphone") + 常驻通知栏
   │
   ▼
创建原子切片文件 (16kHz / 单声道 / AAC-LC 24kbps / .m4a)
   │
   ├── 每 100ms 采样电平 dB ──► 更新 44 柱示波器 & 实时 VAD 人声计数
   │
   ├── 达到切片间隔 (默认 5 分钟，可选 1/5/10/15 分钟)
   │     ├── 安全封装落盘并计算文件 SHA-256 指纹
   │     ├── 写入 Room (audio_segments)
   │     ├── 执行滚动清理：仅删除超时且 isSealed = 0 且非通话导入的切片
   │     └── 无缝开启下一原子切片
   │
   └── 发生通话 / 微信语音抢占麦克风
         ├── 立即安全落盘当前切片（防止音频损坏）
         ├── 记录中断开始时间戳，通知栏切换为「中断待续录」
         └── 焦点恢复 / 静音解除后 ──► 写入 timeline_gaps 缺口记录 ──► 自动续录新切片
```

### 1.3 按需一键存证（SHA-256 证据固化）流程
1. **触发入口**：
   - 主控台「一键固化存证」大按钮；
   - 锁屏/下拉通知栏快捷按钮「一键存证」（无需解锁打开 App）；
   - 时间轴任意历史切片或导入通话的「存证」操作。
2. **固化执行**：
   - 若正在录制：立即刷盘当前进行中的切片，无缝续开下一切片保证不断录；
   - 将目标音频独立复制至受保护目录 `files/evidence/EV_<timestamp>_<id>.m4a`；
   - 流式计算 **SHA-256 哈希指纹**，写入本地时间与 UTC 时间戳，设置 `isSealed = true`；
   - 该记录永久免疫滚动覆盖清理与「清空未存证缓冲」操作。
3. **事后举证与防篡改校验**：
   - 在「存证箱」支持点击 **「校验完整性」**，实时重算磁盘音频字节的 SHA-256 并与数据库记录比对；
   - 支持 **「导出存证包」**，通过 `FileProvider` 一键分享原始 `.m4a` 音频 + 格式化《本地电子存证报告.txt》（含 SHA-256、起止 UTC/本地时间、VAD 人声占比、用户备注与转写正文）。

### 1.4 零风险系统通话归档流程
- **技术原则**：严禁使用违规 `AccessibilityService` 劫持内录，也不依赖易被系统静默的 `VOICE_CALL`。
- **落地流程**：引导用户开启手机自带拨号器「所有通话自动录音」→ 通过 Android SAF (`OpenDocumentTree`) 绑定系统录音目录（如小米 `MIUI/sound_recorder/call_rec`）或单文件选取 (`OpenDocument`) → App 读取音频修改时间、解码计算 VAD 与波形、计算 SHA-256 自动去重 → 合并进统一每日时间轴。

---

## 2. 关键技术方案

### 2.1 Foreground Service 保活与防断录架构
- **合规声明**：`AndroidManifest.xml` 显式声明 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MICROPHONE` 与 `android:foregroundServiceType="microphone"`，规避 Android 14/15 `dataSync` 6 小时超时限制。
- **防休眠机制**：可选持有 `PARTIAL_WAKE_LOCK`（单次上限 12 小时安全保护），防止息屏深度 Doze 导致采集停顿。
- **双通道中断检测**：同时监听 `AudioManager.OnAudioFocusChangeListener` 与 `AudioManager.AudioRecordingCallback`（API 29+ 检测 `isClientSilenced`），无需申请敏感权限 `READ_PHONE_STATE` 即可同时捕获运营商通话与微信/VoIP 语音抢占。
- **防崩溃落盘**：5 分钟级原子切片写盘；即便进程被厂商极端强杀，此前已完成的全部切片及数据库元数据均安全完整，绝不整天丢失。
- **诚实时间轴**：不在 UI 伪造无缝录制，时间轴顶部渲染「今日 24 小时诚实覆盖轨」，明确以不同色块标注：环境切片（翠绿）、已存证（琥珀金）、系统通话（天青）、中断缺口（玫红）。

### 2.2 VAD 静音处理与离线声学分析架构
- **采集期实时能量 VAD**：
  - 每 100ms 将 `MediaRecorder.maxAmplitude` 换算为分贝值（`-60 dB ~ 0 dB`），与用户可调阈值（默认 `-36 dB`，支持 `-52 dB ~ -18 dB` 滑块调节）实时比对；
  - 实时统计单切片有效人声时长（`vadSpeechDurationMs`）、人声活跃占比（`vadSpeechRatio`）及 48 柱归一化声波包络（`waveformPeaks`）。
- **事后批量离线 PCM 解码分析**：
  - 针对导入的系统通话或待分析切片，采用 Android 原生 `MediaExtractor` + `MediaCodec` 全离线解码为 16-bit PCM，计算帧级 RMS 能量与 VAD 占比，剔除静音估算可减少后续端侧 ASR 5–10 倍计算量；
  - 支持「仅在充电时批量分析」开关，避免白天耗电发热。
- **离线文本速记与电脑端深度转写桥接**：
  - 手机端内置 Android 原生设备端 `SpeechRecognizer`（API 31+ 优先 `createOnDeviceSpeechRecognizer`，附带 `EXTRA_PREFER_OFFLINE = true`）辅助语音速记与全文检索；
  - 内置纯本地 Wi-Fi `ServerSocket` 轻量 HTTP/1.1 服务（默认端口 `8765`），暴露 Web 控制台与 `/api/manifest.json` + `/download/{id}`，方便回家后电脑一键同步音频切片接入本地 **Faster-Whisper / SenseVoice / Ollama**。

### 2.3 Room 数据库与本地存储架构
所有用户录音与存证数据严格保存在应用私有目录及本地 SQLite（Room + KSP），设置 `android:allowBackup="false"` 防止未经授权的云端自动备份。

#### 表 1：`audio_segments`（录音切片 / 通话导入 / 固化存证）
| 字段名 | 类型 | 说明 |
| :--- | :--- | :--- |
| `id` | `Long` (PK, Auto) | 主键 ID |
| `filePath` | `String` | 本地音频绝对路径（`recordings/`、`evidence/`、`calls/`） |
| `displayName` | `String` | 展示名称（支持用户编辑） |
| `sourceType` | `String` | `ROLLING_BUFFER` / `ALL_DAY` / `CALL_IMPORT` / `EVIDENCE_SEALED` |
| `startTimeMs` / `endTimeMs` | `Long` | 录制或通话起止时间戳 (ms) |
| `durationMs` / `fileSizeBytes` | `Long` | 时长 (ms) 与文件字节大小 |
| `sha256Hash` | `String` | 音频文件完整 SHA-256 指纹（防篡改 & 导入去重键） |
| `isSealed` / `sealedAtMs` | `Boolean` / `Long?` | 是否已固化存证及固化时间戳 |
| `evidenceTag` | `String` | 场景标签（劳动维权/消费纠纷/租房协商/通话归档/通用存证等） |
| `note` / `transcript` | `String` | 事件备注与离线转写/速记文本 |
| `transcriptStatus` | `String` | `PENDING` / `ANALYZED` / `TRANSCRIBED` |
| `vadSpeechRatio` / `vadSpeechDurationMs` | `Float` / `Long` | VAD 有效人声占比与时长 |
| `peakDb` / `waveformPeaks` | `Float` / `String` | 峰值电平与 48 柱波形 CSV |
| `sampleRateHz` / `bitrateBps` | `Int` | 编码参数（默认 16000Hz / 24000bps） |

#### 表 2：`timeline_gaps`（诚实中断缺口日志）
| 字段名 | 类型 | 说明 |
| :--- | :--- | :--- |
| `id` | `Long` (PK, Auto) | 主键 ID |
| `startTimeMs` / `endTimeMs` | `Long` | 中断空档起止时间戳 |
| `reason` | `String` | `AUDIO_FOCUS_LOSS` / `MIC_SILENCED_CALL` / `SYSTEM_RECOVERY` / `USER_STOPPED` |
| `detail` | `String` | 中断原因与自动续录说明 |

#### 偏好配置：Jetpack DataStore (`shengxia_settings`)
存储录制模式、滚动窗口分钟数、切片间隔、全天保留天数、VAD 阈值、WakeLock 开关、仅充电分析开关、LAN 端口、已持久化授权的 SAF 通话目录 URI 及深浅主题。

---

## 3. Android 权限引导流程（最小权限 & 国产 ROM 适配）

### 3.1 权限清单与合规边界
| 权限 / 系统能力 | 类型 | 用途 | 申请时机 |
| :--- | :--- | :--- | :--- |
| `RECORD_AUDIO` | 运行时危险权限 | 前台守护录音、实时 VAD 检测、离线口述速记 | 首次点击开始录音或主控台提示卡片 |
| `POST_NOTIFICATIONS` (API 33+) | 运行时危险权限 | 展示前台守护常驻通知与锁屏「一键存证」按钮 | 与麦克风权限合并请求 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` | 安装时声明 | 合法持续使用麦克风前台服务 | Manifest 声明 |
| `WAKE_LOCK` | 安装时声明 | 防止息屏 CPU 深度休眠导致切片停滞 | Manifest 声明 |
| `INTERNET` / `ACCESS_WIFI_STATE` | 安装时声明 | **仅用于本地 Wi-Fi 局域网 HTTP 同步服务**，无云端请求 | Manifest 声明 |
| SAF (`OpenDocument` / `OpenDocumentTree`) | 零存储权限 | 导入系统通话录音文件或绑定通话目录 | 用户点击导入/绑定通话时触发 |
| **明确禁止申请** | — | `READ_EXTERNAL_STORAGE`、`READ_MEDIA_AUDIO`、`READ_PHONE_STATE`、`ACCESSIBILITY_SERVICE`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 规避应用商店拒审与隐私风险 |

### 3.2 四步渐进式引导流
1. **首屏权限前置说明**：未授权 `RECORD_AUDIO` 时，主控台顶部展示高对比度说明卡（「全部音频仅保存在本机，永不上传云端」），点击「授予麦克风权限」同时发起麦克风与通知权限申请。
2. **后台保活健康自检**：主控台底部与「工作台」实时读取 `PowerManager.isIgnoringBatteryOptimizations()`，按 `Build.MANUFACTURER` 自动识别厂商并展示对应步骤。
3. **小米 14 (HyperOS) 专属保活三步清单**：
   - 点击 App 内 **「电池无限制」** 按钮 → 将「声匣」省电策略设为「无限制」；
   - 点击 **「应用权限详情」** → 开启「自启动」权限，确保通知权限开启；
   - 多任务后台界面长按「声匣」卡片点击小锁图标锁定后台。
4. **系统通话目录绑定引导**：提示用户在小米拨号器设置中打开「通话自动录音」，随后在 App「时间轴」或「工作台」点击「绑定通话目录」，通过系统文件选择器授权 `MIUI/sound_recorder/call_rec`（或 `Recordings/Call`）。

---

## 4. 模块优先级看板（立项里程碑）

| 优先级 | 模块 | 核心功能点 | 状态规划 | 商业化归属 |
| :--- | :--- | :--- | :--- | :--- |
| **P0** | 前台守护录音引擎 | `microphone` FGS、16kHz 24kbps AAC 原子切片、滚动缓冲清理、WakeLock | v1.0 必做 | 免费版 |
| **P0** | 一键 SHA-256 存证箱 | 实时/通知栏一键固化、独立目录防覆盖、SHA-256 完整性重算校验、存证报告导出 | v1.0 必做 | 免费版 |
| **P0** | 中断恢复与诚实时间轴 | AudioFocus & 静音回调自动续录、24h 覆盖轨、红色缺口卡片、波形播放拖拽 | v1.0 必做 | 免费版 |
| **P0** | 合规权限与 ROM 保活向导 | 最小权限引导、电池优化状态检测、小米/华为/OPPO/vivo/三星定制清单 | v1.0 必做 | 免费版 |
| **P1** | 系统通话 SAF 归档 | 单文件导入 + 绑定通话目录一键扫描、时间戳合并、SHA-256 去重 | v1.0 必做 | 终身买断 (¥68/¥98) |
| **P1** | 离线 VAD 声学分析与速记 | 实时能量 VAD、MediaCodec 批量 PCM 声波分析、仅充电策略、设备端离线口述速记 | v1.0 必做 | 终身买断 |
| **P1** | 局域网电脑端 HTTP 同步 | 内置本地 Wi-Fi HTTP 服务、Web 下载页、`/api/manifest.json` 供 PC 转写拉取 | v1.0 必做 | 终身买断 |
| **P2** | 端侧离线 ASR 模型集成 | 按需集成 `sherpa-onnx` + 中文量化模型（SenseVoice-Small / Paraformer），夜间插电全自动转写 | v1.1 排期 | 终身买断 |
| **P2** | 电脑端配套 CLI / 纪要脚本 | 自动拉取手机局域网 manifest → Faster-Whisper + 本地 Ollama 生成《今日待办/复盘》 | v1.2 排期 | 开源配套 / Pro |
| **P2** | 声纹说话人分离 & 桌面微件 | 区分本人与他人声纹、桌面一键存证 Widget、可选端到端加密备份 | v2.0 排期 | 可选订阅 (¥18/月) |
