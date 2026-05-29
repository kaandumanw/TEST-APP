package com.example.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.TypeConverters
import androidx.room.TypeConverter
import com.example.data.model.User
import com.example.data.model.Deck
import com.example.data.model.Flashcard
import com.example.data.model.ReviewState
import com.example.data.model.TelemetryLog
import com.example.data.model.ActivityLog
import com.example.data.model.GrammarRule
import com.example.data.model.StaticHanziDict
import com.example.data.model.ErrorCategory
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter
    fun toErrorCategory(value: String): ErrorCategory = ErrorCategory.valueOf(value)

    @TypeConverter
    fun fromErrorCategory(category: ErrorCategory): String = category.name
}

@Dao
interface UserDao {
    @Query("SELECT * FROM users LIMIT 1")
    fun getCurrentUser(): Flow<User?>

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: String): User?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: User)
}

@Dao
interface DeckDao {
    @Query("SELECT * FROM decks")
    fun getAllDecks(): Flow<List<Deck>>

    @Query("SELECT * FROM decks WHERE id = :deckId LIMIT 1")
    suspend fun getDeckById(deckId: Long): Deck?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeck(deck: Deck): Long
}

@Dao
interface FlashcardDao {
    @Query("SELECT * FROM flashcards WHERE deck_id = :deckId")
    fun getCardsByDeckFlow(deckId: Long): Flow<List<Flashcard>>

    @Query("SELECT * FROM flashcards")
    fun getAllCardsFlow(): Flow<List<Flashcard>>

    @Query("SELECT * FROM flashcards WHERE id = :cardId")
    suspend fun getCardById(cardId: Long): Flashcard?

    @Query("SELECT * FROM flashcards WHERE hanzi = :hanzi LIMIT 1")
    suspend fun getCardByHanzi(hanzi: String): Flashcard?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCard(flashcard: Flashcard): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCards(flashcards: List<Flashcard>)
}

@Dao
interface ReviewStateDao {
    @Query("SELECT * FROM review_states")
    fun getAllReviewStatesFlow(): Flow<List<ReviewState>>

    @Query("SELECT * FROM review_states WHERE flashcard_id = :cardId LIMIT 1")
    suspend fun getReviewByCardId(cardId: Long): ReviewState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReviewState(reviewState: ReviewState): Long

    @Query("SELECT * FROM review_states WHERE next_due_date <= :now")
    suspend fun getDueReviews(now: Long): List<ReviewState>
}

@Dao
interface TelemetryLogDao {
    @Query("SELECT * FROM telemetry_logs ORDER BY id DESC")
    fun getTelemetryLogsFlow(): Flow<List<TelemetryLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetryLog(log: TelemetryLog)
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs")
    fun getAllActivityLogs(): Flow<List<ActivityLog>>

    @Query("SELECT * FROM activity_logs WHERE date = :dateString LIMIT 1")
    suspend fun getActivityByDate(dateString: String): ActivityLog?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivityLog(log: ActivityLog)
}

@Dao
interface GrammarRuleDao {
    @Query("SELECT * FROM grammar_rules")
    fun getAllGrammarRulesFlow(): Flow<List<GrammarRule>>

    @Query("SELECT * FROM grammar_rules WHERE hsk_level = :hsk")
    fun getRulesByHskFlow(hsk: Int): Flow<List<GrammarRule>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRules(rules: List<GrammarRule>)
}

@Dao
interface StaticHanziDictDao {
    @Query("SELECT * FROM static_hanzi_dict WHERE id = :hanzi LIMIT 1")
    suspend fun getCharacter(hanzi: String): StaticHanziDict?

    @Query("SELECT * FROM static_hanzi_dict WHERE id IN (:hanzis)")
    suspend fun getCharacters(hanzis: List<String>): List<StaticHanziDict>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharacter(hanzi: StaticHanziDict)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharacters(characters: List<StaticHanziDict>)
}

@Database(
    entities = [
        User::class,
        Deck::class,
        Flashcard::class,
        ReviewState::class,
        TelemetryLog::class,
        ActivityLog::class,
        GrammarRule::class,
        StaticHanziDict::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun deckDao(): DeckDao
    abstract fun flashcardDao(): FlashcardDao
    abstract fun reviewStateDao(): ReviewStateDao
    abstract fun telemetryLogDao(): TelemetryLogDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun grammarRuleDao(): GrammarRuleDao
    abstract fun staticHanziDictDao(): StaticHanziDictDao
}
