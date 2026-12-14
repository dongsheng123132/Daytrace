# Daytrace 全球通用语音上下文底座与商业化架构蓝图（Android + iOS + WhisperX）

> **定位**：面向全球个人（AI 秘书）与垂直行业（如汽车 4S 店销售、房产、医疗顾问、外勤服务）的**同一套底层上下文引擎**。
> **核心理念**：前端极简、省电、免打字（录音 + 通话同步 + 一句语音 Pin + 声纹 ID）；后端识别引擎三层可插拔（云端多模态 / 私有 GPU WhisperX / 端侧轻量化模型），不锁死任何单一行业或模型供应商。

---

## 一、WhisperX 深度评估：能否装手机？接 Agent 哪些环节必须人把关？

### 1. WhisperX 能不能直接装在手机上？
**不能直接装。** `pip install whisperx` 依赖完整的 Python 运行时、PyTorch、CTranslate2（CUDA）、`wav2vec2` 词级强制对齐模型以及 `pyannote.audio` 说话人分离管道。在服务器上借助 NVIDIA GPU（如 T4 / L4 / RTX 4090）能跑到 70 倍实时速度，但手机既无 Python/CUDA 运行环境，内存（需 4~8GB 峰值显存/内存）与发热也无法承受。

### 2. 有没有手机端本地运行方案？（三层可插拔引擎对比）

为了同时覆盖**全球 C 端轻量用户**、**高隐私离线用户**与**4S 店/企业降本增效批量复盘**，Daytrace 采用「采集与转写解耦」的三层可插拔引擎：

| 层级 | 推荐引擎 | 运行位置 | 优势与局限 | 适用商业场景 |
| :--- | :--- | :--- | :--- | :--- |
| **Tier 1：默认云端多模态（已内置）** | **Gemini 2.5 Flash**（Firebase AI Logic / Vertex AI） | 全球云端 | 零 GPU 运维、直接理解音频情绪/多人说话/时间戳，一步输出「客户画像 + 爱好 + 下次跟进时间」JSON；全球低延迟，开箱即用。 | 全球 C 端个人 Pro 订阅、中小团队即开即用 |
| **Tier 2：私有/局域网 GPU Worker（已预留双向 API）** | **WhisperX** (`large-v3` + `pyannote 3.1`) | 门店一台 Mac Studio / 闲置 4060/4090 电脑 / 企业私有云 | 1 小时音频 < 1 分钟转完、词级毫秒对齐、多人声纹分离极准；**边际成本趋近于 0**，且敏感销售数据不出公司内网。 | 4S 店下班批量提交全天对话给店长复盘、销冠话术库沉淀、高合规企业 |
| **Tier 3：纯手机离线引擎（可选扩展模块）** | **whisper.cpp** (GGML Q5_K_M) + **Sherpa-ONNX** (SenseVoice + 3D-Speaker ECAPA-TDNN) | Android (NDK/Vulkan) & iOS (CoreML/Metal) | 100% 断网可跑；`SenseVoice` 在中英日韩粤混说下速度极快，配合 `3D-Speaker` 可在手机本地提取 192 维声纹向量（Embedding）。缺点是手机续航与精度弱于服务器 `large-v3`。 | 飞机/弱网外勤、极客隐私版、特定政府/医疗离线版 |

### 3. 把 WhisperX 接进 Agent 后，还有哪 4 个环节必须由「人」来把关？

即便 WhisperX 把转写和说话人分离做到 95%+ 准确率，进入业务闭环（如自动发客户总结、生成销冠复盘、视频剪辑）时，仍有 4 道关口不能完全无人值守：

1. **首次声纹认领（Cold-Start Identity Binding）**：
   WhisperX 只能分辨 `SPEAKER_00` 和 `SPEAKER_01`，并不知道谁是「杭州王总」。**解法**：Daytrace 已内置「声纹 ID 档案库（`VP-001`）+ 点击角色标签一键绑定」和「语音 Pin 速记」——人只需认领一次或嘴上说一句，后续即可自动关联历史对话。
2. **高风险业务事实核验（数字、报价、口头承诺）**：
   同音字/方言/嘈杂展厅下，金额（“十八万” vs “四十八万”）、赠品、交付日期极易错听。**解法**：AI 摘要中所有关键结论都绑定到**精确时间戳（点击原文直接跳到那一秒原声回放）**，人花 5 秒听原声复核即可确认。
3. **语义潜台词与“有效废话”界定**：
   4S 店销售闲聊（如聊越野露营、孩子上学）在视频剪辑里可能是“废话”，在客户关系管理里却是**破冰金矿**。必须由业务模板（Prompt Profile）或人工标记来定义哪些保留、哪些过滤。
4. **合规告知与隐私脱敏边界（尤其海外欧美市场）**：
   美国加州/欧洲等地区存在「双方同意录音法（Two-Party Consent）」。是否开启录音提示音、对外分享/提交主管前是否脱敏客户手机号和家庭隐私，必须由用户明确授权确认。

---

## 二、全球通用底层数据模型（一套架构通吃 Personal + 4S 销售/B2B）

不把 App 写死成「4S 店专用软件」，而是抽象为 **5 张底层标准实体表**，上层仅通过 **AI 角色 Prompt 模板**（个人秘书 / 汽车销售教练 / 医疗随访 / 律师纪要）切换商业场景：

1. **`audio_segments`（滚动音频切片表）**
   - 底层由两阶段软件 VAD 零写入省电采集（静音不编码、不唤醒闪存），按 15 分钟切片，支持自动接入系统通话录音文件夹同步。
   - 字段包含：精确起止时间戳、地点标签、AI 摘要、客户洞察（`customerInsights`）、跟进计划（`followUpPlan`）、结构化分句时间轴 JSON（`utterancesJson`）、涉及声纹 ID 列表（`speakerIdsCsv`）。
2. **`speaker_profiles`（声纹 ID 档案库：`VP-001`, `VP-002`...）**
   - 每个对话对象拥有全局唯一的稳定 `voiceprintId`（如 `VP-001`）。
   - 存储：姓名/称呼、身份标签（客户/老板/家人）、**声纹特征备注或未来的 192 维 ECAPA-TDNN Embedding 向量**、兴趣爱好/忌口（如“喜欢露营越野、预算 30 万”）、下次跟进时间、历史接触次数。
3. **`life_events`（语音 Pin 与人生/工作事件流）**
   - **免打字核心交互（Voice-Pin）**：用户随时按住/点击“语音 Pin”，直接说：*“刚才聊的是杭州王总，他喜欢露营越野，下周三下午提醒我发新款报价。”*
   - AI 零打字自动拆解为：创建/更新 `VP-xxx` 档案 + 挂接到当前最近一段录音 + 生成待办跟进提醒。
4. **`location_trails`（低功耗 GPS 地点轨迹表）**
   - 与录音时间戳自动交叉对齐，回答「周二下午在杭州 4S 展厅和谁聊了什么」。
5. **留存与 AI 调取窗口策略：默认 7 天 vs 进阶 30 天**
   - **默认 7 天（推荐出厂默认）**：
     - 配合两阶段 VAD 省电编码（32kbps AAC + 静音跳过），全天有效录音仅约 150~250MB，7 天滚动循环本地仅占 **1.0~1.8GB**，低端安卓机/iPhone 毫无存储压力，且极大降低普通用户的隐私顾虑。
     - 覆盖个人每周复盘与常规高频日程。
   - **一键切换 30 天（Pro 订阅 / 销售团队默认推荐）**：
     - 汽车 4S 店、房产、B2B 大客户成交周期通常在 2~4 周；30 天窗口让 AI 秘书能够横向对比「月初初次看车聊的顾虑 vs 月底二进店时的价格博弈」。
     - **冷热分层（商业化关键设计）**：本地只滚动保留最近 7 天**原始音频**（或用户勾选 Pin 永久锁定）；**结构化文本 + 声纹记忆 + 关键时间点索引**几乎不占空间（30 天纯文本不到 5MB），可长期留存 30 天甚至全年供 AI 随时跨月检索。

---

## 三、开箱即用：WhisperX 局域网 / 企业 GPU Worker 对接协议

Daytrace Android 端已内置 `LanSyncServer`（默认端口 `8765`），支持 **双向同步**：
1. Worker 拉取待转写录音列表：`GET http://<手机IP>:8765/api/context.json`
2. Worker 下载原始音频切片：`GET http://<手机IP>:8765/download/<segment_id>`
3. Worker 跑完 WhisperX 后，把分角色时间戳 JSON 直接回推写入手机 Room 数据库：`POST http://<手机IP>:8765/api/segments/<segment_id>/whisperx`

### 极简 Python WhisperX Worker 参考脚本（门店主机 / Mac / Linux GPU 直接可跑）

```python
import os
import requests
import whisperx

PHONE_BASE = "http://192.168.1.100:8765"  # 从手机「工作台 -> 本地上下文接口」查看
HF_TOKEN = os.environ.get("HF_TOKEN", "") # pyannote 说话人分离需要 HuggingFace Token
DEVICE = "cuda"                           # NVIDIA GPU 用 cuda，Mac 可用 cpu / mlx-whisper
COMPUTE_TYPE = "float16" if DEVICE == "cuda" else "int8"

model = whisperx.load_model("large-v3", DEVICE, compute_type=COMPUTE_TYPE)
diarize_model = whisperx.DiarizationPipeline(use_auth_token=HF_TOKEN, device=DEVICE)

def sync_once():
    ctx = requests.get(f"{PHONE_BASE}/api/context.json", timeout=15).json()
    for seg in ctx.get("segments", []):
        # 仅处理尚未完成转写的切片
        if seg.get("transcript"):
            continue
        seg_id = seg["id"]
        audio_path = f"/tmp/daytrace_seg_{seg_id}.m4a"
        with requests.get(f"{PHONE_BASE}{seg['downloadPath']}", stream=True, timeout=60) as r:
            r.raise_for_status()
            with open(audio_path, "wb") as f:
                for chunk in r.iter_content(8192):
                    f.write(chunk)

        # 1. 70x 高速转写 + 词级时间戳对齐
        audio = whisperx.load_audio(audio_path)
        result = model.transcribe(audio, batch_size=16)
        align_model, metadata = whisperx.load_align_model(
            language_code=result["language"], device=DEVICE
        )
        result = whisperx.align(result["segments"], align_model, metadata, audio, DEVICE)

        # 2. 说话人分离 (SPEAKER_00 / SPEAKER_01...)
        diarize_segments = diarize_model(audio)
        result = whisperx.assign_word_speakers(diarize_segments, result)

        # 3. 回推写入 Daytrace 手机端（点击每一句即可直接跳播该秒原声）
        payload = {
            "segments": [
                {
                    "start": s.get("start", 0.0),
                    "end": s.get("end", 0.0),
                    "speaker": s.get("speaker", "SPEAKER_00"),
                    "text": s.get("text", "").strip(),
                }
                for s in result.get("segments", [])
                if s.get("text", "").strip()
            ]
        }
        resp = requests.post(
            f"{PHONE_BASE}{seg['whisperxPostPath']}",
            json=payload,
            timeout=30,
        )
        print(f"Synced segment {seg_id}: {resp.status_code} {resp.text}")

if __name__ == "__main__":
    sync_once()
```

---

## 四、Android + iOS 跨端同步开发蓝图（本地拉代码路线图）

拉取本仓库到本地后，可按以下模块映射表同步推进 Android 原生与 iOS（Swift / SwiftUI）开发，共享同一套 JSON 协议与云端/WhisperX 后端：

| 核心能力 | Android 现状（本仓库已实现） | iOS 对应原生实现方案（Swift / SwiftUI） | 跨端统一契约 |
| :--- | :--- | :--- | :--- |
| **常驻后台省电录音** | `RecorderForegroundService` (`microphone`) + `VadAacSegmentWriter`（16kHz PCM → 静音截断 → MediaCodec AAC） | `AVAudioSession (.playAndRecord, .allowBluetooth)` + `UIBackgroundModes: audio` + `AVAudioEngine` Tap 实时 RMS VAD 静音跳过编码 | 统一 `.m4a` (AAC-LC 16kHz 32kbps)，15 分钟切片，静音不落盘 |
| **通话接入与打断恢复** | `TelephonyCallback` 自动暂停/恢复 + 监听三星/小米系统通话录音目录自动导入 | `CXCallObserver`（CallKit）监听来去电打断恢复 + **硬件扩展（MagSafe 骨传导/蓝牙录音卡片如 Plaud 形态）** 解决 iOS 通话双向录音限制 | 统一标记 `sourceType = CALL_SYNC / HARDWARE_BLE` |
| **低功耗轨迹定位** | Google Play Services `FusedLocationProviderClient` (`PRIORITY_BALANCED_POWER_ACCURACY`, 100m 位移触发) | `CLLocationManager` (`startMonitoringSignificantLocationChanges` + `CLVisit` 自动停留点检测，几乎零耗电) | 统一 `LocationTrail` JSON（lat/lng/placeName/timestamp） |
| **免打字语音 Pin** | `SpeechRecognizer` 实时转写 + `DaytraceAiSecretary.extractVoicePinMemo` 结构化入库 | `SFSpeechRecognizer` / Apple Watch 快捷操作按钮（Action Button 一键语音 Pin）+ 同一 AI 提取接口 | 统一 Voice-Pin JSON（speakerName / insights / followUpPlan） |
| **本地数据库与声纹库** | Room SQLite (`audio_segments`, `speaker_profiles`, `life_events`, `location_trails`) | `GRDB.swift`（SQLite）或 `SwiftData`（推荐 GRDB，便于 FTS5 全文搜索与向量扩展） | 表名、字段名、`VP-xxx` ID 规则完全一致 |
| **时间戳点击跳播** | `AudioPlayerController.playAt(segmentId, path, startMs)` + `SegmentDetailSheet` 分句列表 | `AVAudioPlayer.currentTime = startMs / 1000.0` + SwiftUI 点击行高亮跟随 | 统一 `DiarizedUtterance` JSON（`startMs`, `endMs`, `speakerLabel`, `voiceprintId`, `text`） |
| **硬件与手表延伸** | 兼容 Wear OS / 蓝牙耳机麦克风 | Apple Watch 独立表端录音（后台回传 iPhone）+ BLE 便携胸牌/工牌硬件（最适合 4S 店销售挂胸口全天录） | 统一通过 BLE / Wi-Fi Direct 导入 `audio_segments` |

---

## 五、全球商业化分层与变现路径建议

1. **Free（全球获客漏斗）**：
   - 全天候 VAD 省电录音 + 系统通话录音同步 + **7 天本地循环留存** + 无限量手写/语音 Pin + 局域网开放接口（极客与开发者口碑传播）。
2. **Personal Pro（$9.9 ~ $14.9 / 月，欧美日韩主力订阅）**：
   - **30 天 / 无限云端加密记忆** + 无限 AI 每日早晚报 + 声纹 ID 跨月客户/人脉记忆自动维护 + 多设备（手机 + 手表）同步。
3. **Sales & Team B2B SaaS（$29 ~ $49 / 席位 / 月，汽车 4S 店 / 房产 / 医美高客单）**：
   - **标准底座 + 行业 Agent 插件**：店员使用同一款 App（或配一枚 $25 蓝牙工牌硬件），下班一键同步到门店私有 WhisperX 节点或企业云；
   - **次日早会自动化面板**：自动统计昨日接待客户数、有效沟通时长、每单客户画像与异议点、**对比销冠话术库给出改进建议**，店长直接拿早会简报布置当天回访任务。
4. **合规护城河（出海必备）**：
   - 严格区分「个人私有本地优先」与「企业合规告知模式」（支持开启录前提示音、客户敏感 PII 自动打码、GDPR 一键彻底销毁 30 天前数据）。
