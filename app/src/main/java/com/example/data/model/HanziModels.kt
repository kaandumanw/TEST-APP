package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import androidx.room.TypeConverter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

enum class ErrorCategory {
    RECOGNITION, STROKE, GRAMMAR, LISTENING, RECALL
}

@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String,
    val email: String,
    val streak_count: Int,
    val last_active: Long
)

@Entity(tableName = "decks")
data class Deck(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val user_id: String,
    val title: String,
    val hsk_target: Int? = null,
    val created_at: Long = System.currentTimeMillis()
)

@Entity(tableName = "flashcards")
data class Flashcard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deck_id: Long,
    val hanzi: String,
    val pinyin: String,
    val meaning: String,
    val radical_breakdown: String,
    val mnemonic_hint: String,
    val stroke_svgs: String, // Stored as raw SVG paths JSON representation (e.g. array of stroke paths)
    val stroke_count: Int,
    val hsk_level: Int,
    val example_sentence: String,
    val example_pinyin: String,
    val example_translation: String
)

@Entity(tableName = "review_states")
data class ReviewState(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val flashcard_id: Long,
    val user_id: String,
    val interval: Int, // in days
    val ease_factor: Float,
    val next_due_date: Long, // timestamp
    val step: Int // SM-2repetitions
)

@Entity(tableName = "telemetry_logs")
data class TelemetryLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val user_id: String,
    val error_category: ErrorCategory,
    val metadata: String // JSONB representation
)

@Entity(tableName = "activity_logs")
data class ActivityLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val user_id: String,
    val date: String, // YYYY-MM-DD DateOnly string
    val cards_reviewed: Int,
    val session_accuracy: Float,
    val session_time_seconds: Int
)

@Entity(tableName = "grammar_rules")
data class GrammarRule(
    @PrimaryKey val id: String, // Custom id e.g. "GRM-001"
    val hsk_level: Int,
    val rule_name: String,
    val formula: String,
    val example_hanzi: String,
    val example_pinyin: String,
    val example_en: String
)

@Entity(tableName = "static_hanzi_dict")
data class StaticHanziDict(
    @PrimaryKey val id: String, // Hanzi character itself (must be length 1, e.g. "永")
    val stroke_data: String, // JSON stroke vector paths or fallback
    val stroke_count: Int
)
