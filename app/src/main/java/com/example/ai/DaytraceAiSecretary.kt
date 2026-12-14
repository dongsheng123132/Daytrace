package com.example.ai

import android.util.Log
import com.example.data.DiarizedUtterance
import com.example.data.SpeakerProfileEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "DaytraceAiSecretary"
private const val MODEL_DEFAULT = "gemini-3.8-flash"
private const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024 // < 20MB limit

data class AudioTranscriptionResult(
    val title: String,
    val transcript: String,
    val peopleMentioned: String,
    val summary: String,
    val actionItems: String,
    val customerInsights: String,
    val followUpPlan: String,
    val utterances: List<DiarizedUtterance>
)

data class VoicePinExtractionResult(
    val speakerName: String,
    val roleTag: String,
    val placeName: String,
    val traitsAndHobbies: String,
    val followUpPlan: String,
    val summaryNote: String
)

class DaytraceAiSecretary {

    private val secretaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_DEFAULT,
            systemInstruction = content {
                text(
                    """
                    You are Daytrace, a warm, sharp, executive-grade Personal & Sales AI Secretary.
                    You analyze the user's real multi-day life & work context:
                    - Speaker-diarized voice transcripts & phone calls with exact timestamps (HH:mm:ss)
                    - Saved Speaker Voiceprint IDs (VP-001, VP-002...) with customer hobbies, preferences, and follow-up dates
                    - GPS place trails, wake/sleep schedule, energy levels, and step counts
                    Rules:
                    - Match the user's language naturally (Simplified Chinese if asked in Chinese, crisp English if in English).
                    - Always cite exact times (e.g. "14:23") and speaker names/Voiceprint IDs when referencing what was said.
                    - Be concrete and actionable: highlight clients/people met, customer preferences/hobbies, follow-up deadlines,
                      effective talking points, and practical suggestions.
                    - Never fabricate events not present in the context.
                    """.trimIndent()
                )
            }
        )
    }

    private val audioAnalysisSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise 3-8 word title describing this conversation or call"),
            "transcript" to Schema.string(description = "Accurate verbatim transcription in the original spoken language(s)"),
            "peopleMentioned" to Schema.string(description = "Comma-separated names, clients, or roles mentioned (empty if none)"),
            "summary" to Schema.string(description = "1-2 sentence executive takeaway of what was discussed"),
            "customerInsights" to Schema.string(description = "Key preferences, hobbies, pain points, budget, or personal traits mentioned about any person/client (empty if none)"),
            "followUpPlan" to Schema.string(description = "Next follow-up date/time and concrete next step mentioned (empty if none)"),
            "actionItems" to Schema.array(
                items = Schema.string(),
                description = "Concrete follow-ups, promises, or tasks mentioned (empty list if none)"
            ),
            "utterances" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startSec" to Schema.integer(description = "Start offset in seconds from beginning of audio clip"),
                        "endSec" to Schema.integer(description = "End offset in seconds from beginning of audio clip"),
                        "speakerId" to Schema.string(description = "Consistent speaker label such as SPEAKER_00, SPEAKER_01, or matched VP-xxx ID"),
                        "speakerName" to Schema.string(description = "Inferred speaker name or role, e.g. 'Me', 'Client', or matched Voiceprint name"),
                        "text" to Schema.string(description = "What this speaker said during this turn")
                    )
                ),
                description = "Chronological speaker-diarized turns with timestamps in seconds for tap-to-seek playback"
            )
        )
    )

    private val audioAnalyzerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_DEFAULT,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = audioAnalysisSchema
            }
        )
    }

    private val voicePinSchema = Schema.obj(
        properties = mapOf(
            "speakerName" to Schema.string(description = "Person or client name mentioned, e.g. '杭州王总' or 'Alex Chen'"),
            "roleTag" to Schema.string(description = "Short role/category, e.g. '客户 / VIP Client', '同事', '朋友'"),
            "placeName" to Schema.string(description = "City or location mentioned, e.g. '杭州' (empty if none)"),
            "traitsAndHobbies" to Schema.string(description = "Hobbies, preferences, tastes, or key facts to remember"),
            "followUpPlan" to Schema.string(description = "When and how to follow up next, e.g. '下周三下午回访'"),
            "summaryNote" to Schema.string(description = "Clean 1-sentence structured memo summarizing this Voice-Pin")
        )
    )

    private val voicePinModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_DEFAULT,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voicePinSchema
            }
        )
    }

    suspend fun transcribeAndAnalyzeAudio(
        audioFile: File,
        placeHint: String,
        peopleHint: String,
        knownSpeakers: List<SpeakerProfileEntity> = emptyList()
    ): AudioTranscriptionResult = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw IllegalStateException("Audio file not found on device.")
        }
        if (audioFile.length() > MAX_INLINE_AUDIO_BYTES) {
            throw IllegalStateException("Audio clip exceeds 18 MB inline AI limit. Try shorter 5-10 min slices or LAN WhisperX.")
        }

        val audioBytes = audioFile.readBytes()
        val mimeType = when (audioFile.extension.lowercase()) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "amr" -> "audio/amr"
            "flac" -> "audio/flac"
            else -> "audio/mp4"
        }

        val speakerRoster = if (knownSpeakers.isNotEmpty()) {
            knownSpeakers.take(20).joinToString("\n") { spk ->
                "- ${spk.voiceprintId}: ${spk.displayName} (${spk.roleTag.ifBlank { "Contact" }}) ${spk.traitsAndHobbies}"
            }
        } else ""

        val prompt = buildString {
            appendLine("Listen carefully to this personal/work voice recording or phone call.")
            appendLine("1. Separate different speakers cleanly (SPEAKER_00, SPEAKER_01, etc.) with accurate startSec/endSec timestamps for tap-to-seek playback.")
            appendLine("2. Preserve the original spoken language(s) (Chinese, English, or mixed).")
            appendLine("3. Extract any customer/person preferences, hobbies, and follow-up dates mentioned (including spoken voice-pin instructions like '记录下这个客户喜欢...下周跟进').")
            if (placeHint.isNotBlank()) appendLine("Recorded location context: $placeHint")
            if (peopleHint.isNotBlank()) appendLine("User-tagged people: $peopleHint")
            if (speakerRoster.isNotBlank()) {
                appendLine("Known Speaker Voiceprint Directory (use matching VP-xxx speakerId if clearly referenced by name/context):")
                appendLine(speakerRoster)
            }
            appendLine("If the recording is mostly ambient silence/noise, state that clearly and return an empty utterances list.")
        }

        try {
            val response = withTimeout(60_000L) {
                audioAnalyzerModel.generateContent(
                    content {
                        inlineData(audioBytes, mimeType)
                        text(prompt)
                    }
                )
            }
            val rawJson = response.text ?: throw IllegalStateException("AI returned an empty response.")
            val json = JSONObject(rawJson)
            val actionsArr = json.optJSONArray("actionItems")
            val actionsList = buildList {
                if (actionsArr != null) {
                    for (i in 0 until actionsArr.length()) {
                        val item = actionsArr.optString(i).trim()
                        if (item.isNotBlank()) add("• $item")
                    }
                }
            }
            val uttArr = json.optJSONArray("utterances")
            val utterances = buildList {
                if (uttArr != null) {
                    for (i in 0 until uttArr.length()) {
                        val u = uttArr.optJSONObject(i) ?: continue
                        val startSec = u.optInt("startSec", 0).coerceAtLeast(0)
                        val endSec = u.optInt("endSec", startSec + 2).coerceAtLeast(startSec)
                        val spkId = u.optString("speakerId", "SPEAKER_00").ifBlank { "SPEAKER_00" }
                        val spkName = u.optString("speakerName", spkId).ifBlank { spkId }
                        val text = u.optString("text").trim()
                        if (text.isNotBlank()) {
                            add(
                                DiarizedUtterance(
                                    startMs = startSec * 1000L,
                                    endMs = endSec * 1000L,
                                    speakerId = spkId,
                                    speakerName = spkName,
                                    text = text
                                )
                            )
                        }
                    }
                }
            }
            AudioTranscriptionResult(
                title = json.optString("title").ifBlank { "Voice Moment" },
                transcript = json.optString("transcript").trim(),
                peopleMentioned = json.optString("peopleMentioned").trim(),
                summary = json.optString("summary").trim(),
                actionItems = actionsList.joinToString("\n"),
                customerInsights = json.optString("customerInsights").trim(),
                followUpPlan = json.optString("followUpPlan").trim(),
                utterances = utterances
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio transcription timed out", e)
            throw IllegalStateException("AI audio analysis timed out after 60s. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription failed", e)
            throw e
        }
    }

    /**
     * Hands-free Voice-Pin extractor: parses a quick spoken memo like
     * "这是我和杭州王总的对话，他喜欢越野和露营，下周三下午提醒我回访他"
     * into structured Speaker Voiceprint CRM fields without manual typing.
     */
    suspend fun extractVoicePinMemo(
        spokenMemo: String,
        currentPlace: String
    ): VoicePinExtractionResult = withContext(Dispatchers.IO) {
        val prompt = buildString {
            appendLine("The user just spoke a quick Voice-Pin memo right after a conversation to tag it hands-free.")
            appendLine("Extract the contact/client name, role, location, hobbies/preferences, and follow-up schedule in the same language as the memo.")
            if (currentPlace.isNotBlank()) appendLine("Current GPS place: $currentPlace")
            appendLine("Spoken Voice-Pin memo: \"$spokenMemo\"")
        }
        val response = withTimeout(30_000L) {
            voicePinModel.generateContent(prompt)
        }
        val raw = response.text ?: throw IllegalStateException("Empty Voice-Pin response")
        val json = JSONObject(raw)
        VoicePinExtractionResult(
            speakerName = json.optString("speakerName").trim(),
            roleTag = json.optString("roleTag").trim(),
            placeName = json.optString("placeName").trim().ifBlank { currentPlace },
            traitsAndHobbies = json.optString("traitsAndHobbies").trim(),
            followUpPlan = json.optString("followUpPlan").trim(),
            summaryNote = json.optString("summaryNote").trim().ifBlank { spokenMemo }
        )
    }

    fun generateDailyBriefingStream(
        contextSnapshot: String,
        lookbackDays: Int = 7,
        preferChinese: Boolean = false
    ): Flow<String> = flow {
        val prompt = if (preferChinese) {
            """
            以下是 Daytrace 为我采集的最近 $lookbackDays 天个人与工作生活上下文（含时间戳与说话人标识的语音转写、系统通话、声纹客户档案与跟进计划、融合 GPS 地点轨迹、起床/睡眠与步数）：

            $contextSnapshot

            请作为我的个人 AI 私人秘书，用清晰、有洞察力的简体中文生成一份《最近 $lookbackDays 天智能复盘简报》，包含以下 4 个板块：
            1. 见了谁、说了什么（尽量标注具体「几点几分」与对应声纹/人物，提炼核心沟通内容与亮点/改进建议）
            2. 客户偏好、承诺与跟进提醒（按人物列出爱好特征、答应的事、下次跟进时间）
            3. GPS 地点轨迹与时间分配（行动路线与精力投入复盘）
            4. 作息健康与明日行动建议（结合起床/睡觉/步数给出 2-3 条可立即执行的建议）
            """.trimIndent()
        } else {
            """
            Here is my personal & work context log collected by Daytrace over the last $lookbackDays days (speaker-diarized voice transcripts with timestamps, phone calls, saved Speaker Voiceprint profiles & follow-ups, Fused GPS place trail, sleep/wake schedule, and steps):

            $contextSnapshot

            Please act as my Personal AI Secretary and produce a clear, executive Briefing for the last $lookbackDays days with 4 sections:
            1. People & Key Conversations (cite exact HH:mm timestamps and speakers, plus communication highlights & coaching tips)
            2. Relationship Insights, Commitments & Follow-Up Reminders (preferences/hobbies, promises, and upcoming follow-up dates)
            3. GPS Place Trail & Time Allocation
            4. Rhythm, Health & Tomorrow's Top Priorities
            """.trimIndent()
        }

        val accumulated = StringBuilder()
        withTimeout(60_000L) {
            secretaryModel.generateContentStream(prompt).collect { chunk ->
                val part = chunk.text.orEmpty()
                if (part.isNotEmpty()) {
                    accumulated.append(part)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("AI Secretary returned an empty briefing.")
        }
    }

    fun askSecretaryStream(
        question: String,
        contextSnapshot: String,
        lookbackDays: Int = 7
    ): Flow<String> = flow {
        val prompt = """
            My Personal & Work Context (Daytrace local log — last $lookbackDays days, including speaker voiceprint IDs and timestamped utterances):
            $contextSnapshot

            My question for you (as my AI Secretary — cite exact times HH:mm and speaker names when answering):
            $question
        """.trimIndent()

        val accumulated = StringBuilder()
        withTimeout(60_000L) {
            secretaryModel.generateContentStream(prompt).collect { chunk ->
                val part = chunk.text.orEmpty()
                if (part.isNotEmpty()) {
                    accumulated.append(part)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("AI Secretary returned an empty answer.")
        }
    }
}
