# Daytrace — Personal Life-Context & AI Secretary (Global PRD v2.0)

> **Positioning**: AI-era Personal Context Engine & Executive AI Secretary for Android (Global market first: Samsung Galaxy One UI / Google Pixel).  
> **Core Value**: Captures the richest context of your daily life — **voice conversations, phone calls, GPS places, people met, wake/sleep schedule, energy, and step activity** — stores raw data privately on-device, and synthesizes actionable advice via Gemini AI.

---

## 1. Product Strategy: All-in-One Core vs. Composable Ecosystem
Instead of forcing users to juggle 4 disconnected apps, **Daytrace** acts as the **All-in-One Life-Context Spine** while remaining open to modular workflows:
1. **Primary Spine (Voice + Calls)**: Ambient foreground capture (Highlight Buffer 30m default or All-Day Memory 24/7) + compliant SAF import of Samsung One UI / Android `Recordings/Call`.
2. **Spatial & Social Layer (GPS + People)**: Foreground GPS reverse-geocoding auto-tags every voice slice and quick check-in with where you were and who you met.
3. **Health & Rhythm Layer (Sleep/Wake + Steps + Energy)**: One-tap Wake Up / Sleep / Energy check-ins + real hardware `TYPE_STEP_COUNTER` sensor (with v1.1 roadmap for **Android Health Connect / Samsung Health** sleep stages & heart rate sync).
4. **AI Secretary Brain (Built-in Gemini + Open Local API)**:
   - Built-in **Gemini 3.8 Flash (Firebase AI Logic)**: One-tap multimodal audio-to-transcript + people/action-item extraction, streaming Daily Executive Briefings, and interactive "Ask My Day" Q&A (bilingual English/Chinese).
   - Open **Local LAN Context API (`http://<phone-ip>:8765/api/context.json`)**: Lets power users compose Daytrace with Obsidian, local Faster-Whisper, or Ollama on Mac/PC anytime.

---

## 2. Core Technical Architecture
- **Foreground Capture (`foregroundServiceType="microphone"`)**: 16kHz mono AAC 24kbps (~11MB/hr, ~260MB/24h), atomic 5-min slicing, `PARTIAL_WAKE_LOCK`, dual call-interruption recovery (`AudioFocus` + `AudioRecordingCallback`), transparent gap logging.
- **On-Device Private Room Database (`daytrace_context.db`)**:
  - `audio_segments`: local `.m4a` slices & imported calls + `latitude`/`longitude`/`placeName`/`peopleMet`/`aiSummary`/`actionItems`/`transcript`/`vadSpeechRatio`/`waveformPeaks`.
  - `life_events`: Wake Up, Sleep, GPS Place Check-Ins, People Met, Energy (1–5), Hardware Steps snapshot.
  - `timeline_gaps`: transparent call/focus interruption intervals.
  - `ai_briefings`: saved daily executive summaries.
- **Gemini AI Secretary (`Firebase.ai` + App Check)**: No client-side API key required; zero cloud database storage of raw audio; audio/context is sent only when the user explicitly taps Transcribe, Generate Briefing, or Ask.

---

## 3. Global Market & Samsung Galaxy Permissions Flow
- **Play-Compliant Least-Privilege**:
  - `RECORD_AUDIO` + `POST_NOTIFICATIONS` (for visible foreground capture & Pin Moment notification action)
  - `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` (**foreground only**, never `ACCESS_BACKGROUND_LOCATION`)
  - `ACTIVITY_RECOGNITION` (for hardware step counter)
  - Zero broad storage permissions (`OpenDocumentTree` / `OpenDocument` SAF for Samsung `Recordings/Call`)
- **Samsung Galaxy One UI Keep-Alive Checklist**: App Info → Battery → Unrestricted; Device Care → Never auto sleeping apps; Samsung Phone app → Auto record calls → Link `Recordings/Call`.

---

## 4. Roadmap & Monetization (Overseas Market)
| Phase | Scope | Status |
| :--- | :--- | :--- |
| **v1.0 (MVP)** | Voice capture + Samsung SAF call sync + Foreground GPS places + Wake/Sleep/Steps rhythm + Gemini Audio Transcription, Daily Briefings & Ask-My-Day + LAN Context JSON API | **Built & Ready** |
| **v1.1** | **Android Health Connect** integration (auto-pull Samsung Health / Galaxy Watch sleep hours, resting HR, daily steps) + Wear OS Galaxy Watch companion quick-record tile | Next |
| **v1.2** | Optional on-device Sherpa-ONNX / Gemini Nano offline transcription + Weekly Life Pattern & Relationship CRM insights | Planned |
| **Pricing** | Free tier (local capture + basic rhythm + limited AI summaries) · **Pro $7.99/mo or $59/yr** (unlimited AI audio transcription, daily coaching, Health Connect insights) · Optional one-time **Local-Only Power Pack $14.99** | Recommended |
