# Daytrace · 每日痕迹

作者 / Author：He Fangsheng (贺方升 / 贺去病; also known as Dosen) · [hequbing.com](https://www.hequbing.com)

本项目在官网的专页：[Daytrace · 每日痕迹](https://www.hequbing.com/projects/daytrace)

> 你的一天，值得留一份本地档案。

Daytrace 是一个 Android（Kotlin）个人生活上下文引擎：把语音、通话、地点、见过的人、作息与步数先存在本机，再由 AI 秘书整理成每日简报与「Ask My Day」问答。详细定义见 [`PRD.md`](PRD.md)，全局架构见 [`ARCHITECTURE_GLOBAL_COMMERCIAL.md`](ARCHITECTURE_GLOBAL_COMMERCIAL.md)。

## 给谁用

想把一天留成可检索档案的人——开会、通话、待办和灵感散落在各个 App 里，事后找不到、也问不出来。

## 它做什么

- **记录**：前台服务持续录音（默认 30 分钟滚动缓冲，也可全天模式），兼容导入 Samsung One UI / Android 的通话录音；GPS 反向地理编码给每段记录标地点；起床/入睡/精力一键打卡，步数走硬件传感器
- **存储**：原始音频与上下文存在本机私有数据库（Room），结构化时间轴，缺口如实标注
- **秘书**：内置 Gemini 做转写、人物与待办提取、每日执行简报；本地 LAN API（`http://<手机IP>:8765/api/context.json`）开放给 Obsidian、本地 Whisper、Ollama 等工具组合
- **隐私边界**：默认只存本机；音频只在你主动点转写/简报/提问时才发送；权限走最小化（前台定位、无广泛存储权限）

## 声匣（ShengXia）：全离线版

同一套采集底子下的离线方向，见 [`PRD_ShengXia.md`](PRD_ShengXia.md)：100% 本地、零云端上传；滚动取证模式（默认保留最近 30 分钟、按需存证）或全天守护模式（本地循环 7 天），时间轴诚实标注缺口。

## 状态

公开仓库，建设中。暂无 LICENSE 文件——许可确定后在本页补上，在此之前请按「保留所有权利」对待代码。

<!-- xlink:related -->

## 相关项目

- [Reclaim 钱包自救](https://github.com/dongsheng123132/reclaim-wallet-rescue): 全本地运行：助记词碎片扫描、多链盘点与撤离预演，报告只出指纹。
- [BTC 量子雷达](https://github.com/{{SECRET_wqwsuse7}}/btc-quantum-radar): 零私钥、纯前端只读的比特币公钥量子暴露体检。
- [个人科学 · Personal Science](https://github.com/dongsheng123132/personal-science): 一个人在家就能动手的实验清单，内容 CC0。

全部项目见[官网项目目录](https://www.hequbing.com/projects)。
