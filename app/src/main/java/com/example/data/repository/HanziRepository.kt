package com.example.data.repository

import com.example.BuildConfig
import com.example.data.api.Content
import com.example.data.api.GeminiClient
import com.example.data.api.GeminiRequest
import com.example.data.api.GenerationConfig
import com.example.data.api.Part
import com.example.data.db.AppDatabase
import com.example.data.model.ActivityLog
import com.example.data.model.Deck
import com.example.data.model.ErrorCategory
import com.example.data.model.Flashcard
import com.example.data.model.GrammarRule
import com.example.data.model.ReviewState
import com.example.data.model.StaticHanziDict
import com.example.data.model.TelemetryLog
import com.example.data.model.User
import com.example.data.srs.SrsEngine
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Structure of Gemini API returned raw JSON mapping exactly to the schema properties
@JsonClass(generateAdapter = true)
data class LinguisticCard(
    val hanzi: String,
    val hsk_level: Int,
    val radical_breakdown: String,
    val mnemonic_hint: String,
    val example_sentence: String,
    val example_pinyin: String,
    val example_translation: String
)

class HanziRepository(private val db: AppDatabase) {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    // Base Flow mappings
    val currentUser: Flow<User?> = db.userDao().getCurrentUser()
    val allDecks: Flow<List<Deck>> = db.deckDao().getAllDecks()
    val allGrammarRules: Flow<List<GrammarRule>> = db.grammarRuleDao().getAllGrammarRulesFlow()
    val allReviewStates: Flow<List<ReviewState>> = db.reviewStateDao().getAllReviewStatesFlow()
    val activityLogs: Flow<List<ActivityLog>> = db.activityLogDao().getAllActivityLogs()
    val allCards: Flow<List<Flashcard>> = db.flashcardDao().getAllCardsFlow()
    val telemetryLogs: Flow<List<TelemetryLog>> = db.telemetryLogDao().getTelemetryLogsFlow()

    fun getRulesByHsk(hsk: Int): Flow<List<GrammarRule>> = db.grammarRuleDao().getRulesByHskFlow(hsk)
    fun getCardsByDeck(deckId: Long): Flow<List<Flashcard>> = db.flashcardDao().getCardsByDeckFlow(deckId)

    // Initial Database Seeding
    suspend fun seedInitialDataIfNeeded() = withContext(Dispatchers.IO) {
        // 1. Seed DEFAULT_USER if no users present
        val currentUserId = "user_default"
        val existingUser = db.userDao().getUserById(currentUserId)
        if (existingUser == null) {
            db.userDao().insertUser(
                User(
                    id = currentUserId,
                    email = "khaganduman@gmail.com",
                    streak_count = 14,
                    last_active = System.currentTimeMillis()
                )
            )
        }

        // 2. Seed default Deck if none present
        val existingDecks = db.deckDao().getAllDecks().firstOrNull() ?: emptyList()
        val deckId = if (existingDecks.isEmpty()) {
            db.deckDao().insertDeck(
                Deck(
                    user_id = currentUserId,
                    title = "Mandarin Essentials",
                    hsk_target = 2
                )
            )
        } else {
            existingDecks.first().id
        }

        // 3. Seed StaticHanziDict for fast lookups
        val dictSeed = listOf(
            StaticHanziDict("永", "{\"strokes\":[\"M 50 10 L 50 90\",\"M 50 10 C 25 35 15 50 15 65\",\"M 50 40 L 80 40\",\"M 50 60 C 70 75 85 90 85 90\"]}", 8),
            StaticHanziDict("学", "{\"strokes\":[\"dot\",\"horizontal\",\"hook\",\"line\"]}", 8),
            StaticHanziDict("的", "{\"strokes\":[\"box\",\"inside\",\"slash\"]}", 8),
            StaticHanziDict("不", "{\"strokes\":[\"top\",\"diagonal\",\"vertical\",\"dot\"]}", 4),
            StaticHanziDict("了", "{\"strokes\":[\"bend\",\"hook\"]}", 2),
            StaticHanziDict("被", "{\"strokes\":[\"left\",\"top\",\"fold\",\"box\"]}", 10),
            StaticHanziDict("比", "{\"strokes\":[\"left-box\",\"right-hook\"]}", 4),
            StaticHanziDict("和", "{\"strokes\":[\"left\",\"vertical\",\"box\"]}", 8),
            StaticHanziDict("水", "{\"strokes\":[\"center-hook\",\"left-dots\",\"right-sweeps\"]}", 4),
            StaticHanziDict("道", "{\"strokes\":[\"head\",\"body\",\"bottom-wave\"]}", 12),
            StaticHanziDict("明", "{\"strokes\":[\"left-sun\",\"right-moon\"]}", 8),
            StaticHanziDict("力", "{\"strokes\":[\"hook\",\"cross\"]}", 2),
            StaticHanziDict("天", "{\"strokes\":[\"horizontal-top\",\"horizontal-mid\",\"diagonal-left\",\"diagonal-right\"]}", 4)
        )
        db.staticHanziDictDao().insertCharacters(dictSeed)

        // 4. Seed Grammar rules matching user spec mockups perfectly
        val existingRules = db.grammarRuleDao().getAllGrammarRulesFlow().firstOrNull() ?: emptyList()
        if (existingRules.isEmpty()) {
            val rules = listOf(
                GrammarRule("GRM-001", 1, "The Particle 了 (le)", "[Verb + 了 + Object]", "了", "le", "Indicates a completed action or a change of state. Example: \"I ate.\" (我吃了)"),
                GrammarRule("GRM-042", 2, "The Structural Particle 的 (de)", "[Possessor + 的 + Noun]", "的", "de", "Attributive marker used to show possession or description. Example: \"My book.\" (我的书)"),
                GrammarRule("GRM-015", 1, "Basic Negation with 不 (bù)", "[不 + Verb / Adjective]", "不", "bù", "Negates present or future actions and most adjectives. Example: \"Don't go.\" (不去)"),
                GrammarRule("GRM-112", 3, "Passive Structure with 被 (bèi)", "[Object + 被 + Agent + Verb]", "被", "bèi", "Used to indicate the passive voice in a sentence. Example: \"Was eaten by...\" (被吃了)"),
                GrammarRule("GRM-089", 2, "Comparative Using 比 (bǐ)", "[A + 比 + B + Adjective]", "比", "bǐ", "Compares two things, where A is 'more' of an attribute than B. Example: \"A is taller than B.\" (A比B高)")
            )
            db.grammarRuleDao().insertRules(rules)
        }

        // 5. Seed initial Flashcards and Review States for immediate interactive practice
        val existingCards = db.flashcardDao().getCardsByDeckFlow(deckId).firstOrNull() ?: emptyList()
        if (existingCards.isEmpty()) {
            val initialCards = listOf(
                Flashcard(
                    deck_id = deckId,
                    hanzi = "永",
                    pinyin = "yǒng",
                    meaning = "eternity",
                    radical_breakdown = "水 (Water) + ⺀ (Dot)",
                    mnemonic_hint = "Water flowing forever representing eternity.",
                    stroke_svgs = "{\"strokes\":[\"M50,10 L50,90\",\"M50,30 L20,30\",\"M50,30 M50,55 L80,55\"]}",
                    stroke_count = 8,
                    hsk_level = 1,
                    example_sentence = "我们永不放弃学习。",
                    example_pinyin = "Wǒmen yǒng bù fàngqì xuéxí.",
                    example_translation = "We will never give up studying."
                ),
                Flashcard(
                    deck_id = deckId,
                    hanzi = "学",
                    pinyin = "xué",
                    meaning = "study / learn",
                    radical_breakdown = "子 (Child) + 宀 (Roof)",
                    mnemonic_hint = "A child studying inside the school building under a roof.",
                    stroke_svgs = "{}",
                    stroke_count = 8,
                    hsk_level = 1,
                    example_sentence = "他在实验室里努力学中文。",
                    example_pinyin = "Tā zài shíyànshì lǐ nǔlì xué Zhōngwén.",
                    example_translation = "He studies Chinese hard in the laboratory."
                ),
                Flashcard(
                    deck_id = deckId,
                    hanzi = "的",
                    pinyin = "de",
                    meaning = "attributive marker",
                    radical_breakdown = "白 (White) + 勺 (Ladle)",
                    mnemonic_hint = "A white ladle belonging to the household.",
                    stroke_svgs = "{}",
                    stroke_count = 8,
                    hsk_level = 2,
                    example_sentence = "这是我的书面报告。",
                    example_pinyin = "Zhè shì wǒ de shūmiàn bàogào.",
                    example_translation = "This is my written report."
                )
            )

            for (card in initialCards) {
                val cardId = db.flashcardDao().insertCard(card)
                db.reviewStateDao().insertReviewState(
                    ReviewState(
                        flashcard_id = cardId,
                        user_id = currentUserId,
                        interval = 1,
                        ease_factor = 2.5f,
                        next_due_date = System.currentTimeMillis(),
                        step = 0
                    )
                )
            }
        }
    }

    // THE DUAL-STEP ENRICHMENT PIPELINE (CRITICAL LOGIC)
    suspend fun enrichHanziData(rawCards: List<Map<String, String>>, deckId: Long): List<Flashcard> = withContext(Dispatchers.IO) {
        val enrichedList = mutableListOf<Flashcard>()
        val defaultUserId = "user_default"

        // Prepare raw items query description
        val itemsDescription = rawCards.joinToString("; ") {
            "${it["hanzi"]} (${it["pinyin"]} - ${it["meaning"]})"
        }

        val prompt = """
            You are an expert analytical Chinese learning platform data generator.
            Enrich the following raw characters or words into a highly comprehensive, linguistically accurate JSON array of objects.
            Raw elements list: $itemsDescription
            
            Strict compliance directives:
            - Make sure that for each word, you produce a separate object containing exact values.
            - Ensure radical breakdowns are crisp (e.g., 女 + 子).
            - example_sentence MUST strictly adhere to the STPVO Chinese syntax (Subject-Time-Place-Verb-Object).
            - Always return a proper valid array matching the format requested.
        """.trimIndent()

        // STEP A: AI LINGUISTIC ENRICHMENT (Gemini API with retry block)
        var responseText: String? = null
        val secretKey = BuildConfig.GEMINI_API_KEY

        val isKeyConfigured = secretKey.isNotEmpty() && secretKey != "MY_GEMINI_API_KEY"

        if (isKeyConfigured) {
            var attempt = 1
            val maxAttempts = 3
            var delayMs = 1500L

            while (attempt <= maxAttempts) {
                try {
                    val request = GeminiRequest(
                        contents = listOf(Content(parts = listOf(Part(text = prompt)))),
                        generationConfig = GenerationConfig(
                            responseMimeType = "application/json",
                            responseSchema = GeminiClient.getEnrichmentSchema()
                        )
                    )
                    val response = GeminiClient.service.generateContent(secretKey, request)
                    responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                    if (!responseText.isNullOrBlank()) {
                        break // Success!
                    }
                } catch (e: Exception) {
                    if (attempt == maxAttempts) {
                        // Failed after all retries. Will fallback gracefully.
                        break
                    }
                    delay(delayMs)
                    delayMs *= 2 // Exponential backoff
                    attempt++
                }
            }
        }

        // Parse list (or fallback mock enriched values if Gemini request failed / key unavailable)
        val schemaMatchedCards = mutableListOf<LinguisticCard>()
        if (!responseText.isNullOrBlank()) {
            try {
                val listType = Types.newParameterizedType(List::class.java, LinguisticCard::class.java)
                val adapter = moshi.adapter<List<LinguisticCard>>(listType)
                val parsed = adapter.fromJson(responseText)
                if (parsed != null) {
                    schemaMatchedCards.addAll(parsed)
                }
            } catch (e: Exception) {
                // Parsing failed, build fallback from raw items
            }
        }

        // Mock Enrichment Fallback Generator to ensure robust application even without keys
        if (schemaMatchedCards.isEmpty()) {
            for (raw in rawCards) {
                val hz = raw["hanzi"] ?: ""
                val py = raw["pinyin"] ?: ""
                val mn = raw["meaning"] ?: ""
                schemaMatchedCards.add(
                    LinguisticCard(
                        hanzi = hz,
                        hsk_level = hskLevelForWord(hz),
                        radical_breakdown = radicalBreakdownForWord(hz),
                        mnemonic_hint = "Memory clue for $hz: $mn",
                        example_sentence = "我想学习 $hz。",
                        example_pinyin = "Wǒ xiǎng xuéxí $hz.",
                        example_translation = "I want to study $hz."
                    )
                )
            }
        }

        // STEP B: MULTI-CHAR VECTOR DATA INJECTION (Database Lookup)
        for (aiCard in schemaMatchedCards) {
            val hanziStr = aiCard.hanzi
            var totalStrokes = 0
            val strokeDataList = mutableListOf<String>()

            // Slice string into individual characters
            for (charIndex in hanziStr.indices) {
                val charStr = hanziStr[charIndex].toString()
                val dictRecord = db.staticHanziDictDao().getCharacter(charStr)
                if (dictRecord != null) {
                    totalStrokes += dictRecord.stroke_count
                    strokeDataList.add(dictRecord.stroke_data)
                } else {
                    // Temporary defaults for unrecognised characters to preserve visual components
                    totalStrokes += 6
                    strokeDataList.add("{}")
                }
            }

            // If total accumulation is 0, fallback to character count or single HSK estimations
            if (totalStrokes == 0) {
                totalStrokes = hanziStr.length * 6
            }

            val strokeDataJsonStr = moshi.adapter<List<String>>(
                Types.newParameterizedType(List::class.java, String::class.java)
            ).toJson(strokeDataList)

            val flashcard = Flashcard(
                deck_id = deckId,
                hanzi = aiCard.hanzi,
                pinyin = aiCard.example_pinyin, // Default or manual mapping fallback
                meaning = aiCard.example_translation, // Primary meaning or fallback mapping
                radical_breakdown = aiCard.radical_breakdown,
                mnemonic_hint = aiCard.mnemonic_hint,
                stroke_svgs = strokeDataJsonStr,
                stroke_count = totalStrokes,
                hsk_level = aiCard.hsk_level,
                example_sentence = aiCard.example_sentence,
                example_pinyin = aiCard.example_pinyin,
                example_translation = aiCard.example_translation
            ).copy(
                pinyin = rawCards.find { it["hanzi"] == aiCard.hanzi }?.get("pinyin") ?: aiCard.example_pinyin,
                meaning = rawCards.find { it["hanzi"] == aiCard.hanzi }?.get("meaning") ?: aiCard.example_translation
            )

            val cardId = db.flashcardDao().insertCard(flashcard)
            enrichedList.add(flashcard.copy(id = cardId))

            // Insert initial default ReviewState in database
            db.reviewStateDao().insertReviewState(
                SrsEngine.createDefaultState(cardId, defaultUserId)
            )
        }

        enrichedList
    }

    // A. POST /api/reviews: updates ReviewState & increments today's ActivityLog
    suspend fun recordReview(cardId: Long, rating: String, userId: String) = withContext(Dispatchers.IO) {
        val reviewState = db.reviewStateDao().getReviewByCardId(cardId) ?: SrsEngine.createDefaultState(cardId, userId)
        val updatedState = SrsEngine.calculateNextState(reviewState, rating)
        db.reviewStateDao().insertReviewState(updatedState)

        // Find or create today's ActivityLog
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val todayStr = dateFormat.format(Date())

        val activityLog = db.activityLogDao().getActivityByDate(todayStr)
        if (activityLog != null) {
            val updatedLog = activityLog.copy(
                cards_reviewed = activityLog.cards_reviewed + 1,
                session_accuracy = if (rating.uppercase() != "FAIL") {
                    calculateCumulativeAccuracy(activityLog.cards_reviewed + 1, activityLog.session_accuracy, true)
                } else {
                    calculateCumulativeAccuracy(activityLog.cards_reviewed + 1, activityLog.session_accuracy, false)
                }
            )
            db.activityLogDao().insertActivityLog(updatedLog)
        } else {
            val initialAccuracy = if (rating.uppercase() != "FAIL") 1.0f else 0.0f
            db.activityLogDao().insertActivityLog(
                ActivityLog(
                    user_id = userId,
                    date = todayStr,
                    cards_reviewed = 1,
                    session_accuracy = initialAccuracy,
                    session_time_seconds = 300 // default dummy session increment
                )
            )
        }
    }

    private fun calculateCumulativeAccuracy(totalCount: Int, currentAccuracy: Float, isSuccess: Boolean): Float {
        val successfulCount = (currentAccuracy * (totalCount - 1)) + (if (isSuccess) 1f else 0f)
        return (successfulCount / totalCount)
    }

    // B. POST /api/telemetry: Inserts logs into TelemetryLog.
    suspend fun logTelemetry(category: ErrorCategory, metadataJson: String, userId: String) = withContext(Dispatchers.IO) {
        db.telemetryLogDao().insertTelemetryLog(
            TelemetryLog(
                user_id = userId,
                error_category = category,
                metadata = metadataJson
            )
        )
    }

    // Helper utilities for manual / mockup dictionary seeding representations
    private fun hskLevelForWord(word: String): Int {
        return when (word) {
            "永" -> 1
            "学" -> 1
            "的" -> 2
            "不" -> 1
            "了" -> 1
            "被" -> 3
            "比" -> 2
            else -> 1
        }
    }

    private fun radicalBreakdownForWord(word: String): String {
        return when (word) {
            "永" -> "水 (Water)"
            "学" -> "子 (Child)"
            "的" -> "白 (White)"
            "不" -> "一 (One)"
            "了" -> "乛 (Vertical Hook)"
            "被" -> "衣 (Clothing)"
            "比" -> "匕 (Spoon)"
            else -> "讠 (Speech)"
        }
    }
}
