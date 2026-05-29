package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.ActivityLog
import com.example.data.model.ErrorCategory
import com.example.data.model.Flashcard
import com.example.data.model.GrammarRule
import com.example.data.model.ReviewState
import com.example.data.model.TelemetryLog
import com.example.data.model.User
import com.example.data.repository.HanziRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HanziViewModel(private val repository: HanziRepository) : ViewModel() {

    // Seeding & Init
    init {
        viewModelScope.launch {
            repository.seedInitialDataIfNeeded()
        }
    }

    // Selected Deck State
    private val _selectedDeckId = MutableStateFlow<Long?>(1L)
    val selectedDeckId = _selectedDeckId.asStateFlow()

    // Filters for Grammar Rules list
    private val _selectedHskFilter = MutableStateFlow<Int?>(null) // null represents "ALL"
    val selectedHskFilter = _selectedHskFilter.asStateFlow()

    private val _grammarSearchQuery = MutableStateFlow("")
    val grammarSearchQuery = _grammarSearchQuery.asStateFlow()

    // Interactive practice states
    private val _currentPracticeCardIndex = MutableStateFlow(0)
    val currentPracticeCardIndex = _currentPracticeCardIndex.asStateFlow()

    // --- SESSION MANAGER STATES (RANDOM DYNAMIC QUEUE) ---
    private val _sessionQueue = MutableStateFlow<List<Flashcard>>(emptyList())
    val sessionQueue = _sessionQueue.asStateFlow()

    private val _currentSessionCard = MutableStateFlow<Flashcard?>(null)
    val currentSessionCard = _currentSessionCard.asStateFlow()

    private val _isDotModeEnabled = MutableStateFlow(false)
    val isDotModeEnabled = _isDotModeEnabled.asStateFlow()

    private val _showHint = MutableStateFlow(false)
    val showHint = _showHint.asStateFlow()

    // Sentence builder states
    private val _assembledSentence = MutableStateFlow<List<String>>(emptyList())
    val assembledSentence = _assembledSentence.asStateFlow()

    // CSV Import pipeline state
    private val _importProgress = MutableStateFlow<Int?>(null)
    val importProgress = _importProgress.asStateFlow()

    private val _importProgressMessage = MutableStateFlow<String>("")
    val importProgressMessage = _importProgressMessage.asStateFlow()

    private val _importedCardsPreview = MutableStateFlow<List<Map<String, String>>>(emptyList())
    val importedCardsPreview = _importedCardsPreview.asStateFlow()

    private val _showImportSuccessToast = MutableStateFlow(false)
    val showImportSuccessToast = _showImportSuccessToast.asStateFlow()

    private val _lastImportedDeckTitle = MutableStateFlow("")
    val lastImportedDeckTitle = _lastImportedDeckTitle.asStateFlow()

    // Expose state flows from repository reactive sources
    val currentUser: StateFlow<User?> = repository.currentUser.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val allCards: StateFlow<List<Flashcard>> = repository.allCards.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activityLogs: StateFlow<List<ActivityLog>> = repository.activityLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val telemetryLogs: StateFlow<List<TelemetryLog>> = repository.telemetryLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Filtered grammar rules depending on query and HSK selection
    val filteredGrammarRules: StateFlow<List<GrammarRule>> = combine(
        repository.allGrammarRules,
        _selectedHskFilter,
        _grammarSearchQuery
    ) { rules, hsk, query ->
        rules.filter { rule ->
            val matchesHsk = hsk == null || rule.hsk_level == hsk
            val matchesQuery = query.isEmpty() ||
                    rule.rule_name.contains(query, ignoreCase = true) ||
                    rule.formula.contains(query, ignoreCase = true) ||
                    rule.example_hanzi.contains(query, ignoreCase = true)
            matchesHsk && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Filtered flashcards depending on active deck
    val currentDeckFlashcards: StateFlow<List<Flashcard>> = combine(
        repository.allCards,
        _selectedDeckId
    ) { cards, deckId ->
        if (deckId == null) emptyList() else cards.filter { it.deck_id == deckId }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Action setters
    fun setHskFilter(hsk: Int?) {
        _selectedHskFilter.value = hsk
    }

    fun setGrammarSearch(query: String) {
        _grammarSearchQuery.value = query
    }

    fun revealHint() {
        _showHint.value = true
    }

    fun hideHint() {
        _showHint.value = false
    }

    fun nextPracticeCard(totalCardsSize: Int) {
        val current = _currentPracticeCardIndex.value
        if (totalCardsSize > 0) {
            _currentPracticeCardIndex.value = (current + 1) % totalCardsSize
        }
        _showHint.value = false
    }

    // Submit user review evaluation directly to SRS SM-2 Engine
    fun evaluateCard(cardId: Long, rating: String, totalCardsSize: Int) {
        viewModelScope.launch {
            repository.recordReview(cardId, rating, "user_default")
            // Progress to next card
            nextPracticeCard(totalCardsSize)
        }
    }

    // --- SESSION MANAGER CONTROLLER ACTIONS (RANDOM DYNAMIC QUEUE) ---
    fun toggleDotMode() {
        _isDotModeEnabled.value = !_isDotModeEnabled.value
    }

    fun startNewSession(cards: List<Flashcard>) {
        if (cards.isNotEmpty()) {
            val shuffled = cards.shuffled().toMutableList()
            val firstCard = shuffled.removeAt(0)
            _sessionQueue.value = shuffled
            _currentSessionCard.value = firstCard
        } else {
            _sessionQueue.value = emptyList()
            _currentSessionCard.value = null
        }
        _showHint.value = false
    }

    fun evaluateSessionCard(rating: String) {
        val activeCard = _currentSessionCard.value ?: return
        viewModelScope.launch {
            repository.recordReview(activeCard.id, rating, "user_default")
            
            val remaining = _sessionQueue.value.toMutableList()
            if (remaining.isNotEmpty()) {
                // Randomly pull (splice) the next card
                val randomIndex = (0 until remaining.size).random()
                val nextCard = remaining.removeAt(randomIndex)
                _sessionQueue.value = remaining
                _currentSessionCard.value = nextCard
            } else {
                _sessionQueue.value = emptyList()
                _currentSessionCard.value = null
            }
            _showHint.value = false
        }
    }

    // Telemetry log tracking error occurrences
    fun logTelemetry(category: ErrorCategory, details: String) {
        viewModelScope.launch {
            repository.logTelemetry(category, "{\"details\":\"$details\"}", "user_default")
        }
    }

    // Sentence construction builder controls
    fun assembleWord(word: String) {
        val currentList = _assembledSentence.value.toMutableList()
        currentList.add(word)
        _assembledSentence.value = currentList
    }

    fun clearAssembledSentence() {
        _assembledSentence.value = emptyList()
    }

    // Parse uploaded CSV inputs as analytical raw arrays and trigger dual enrichment pipeline
    // Highly optimized asynchronous chunk loader running on background thread (Dispatchers.IO)
    fun parseAndProcessCsv(csvText: String, deckId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            _importProgress.value = 0
            _importProgressMessage.value = "Preparing CSV lines..."
            val lines = csvText.lines()
            if (lines.size <= 1) {
                _importProgress.value = null
                return@launch
            }

            // Headers scan fallback
            val headerLine = lines[0].split(",")
            val hanziIndex = headerLine.indexOfFirst { it.trim().equals("hanzi", ignoreCase = true) }.coerceAtLeast(0)
            val pinyinIndex = headerLine.indexOfFirst { it.trim().equals("pinyin", ignoreCase = true) }.coerceAtLeast(1)
            val meaningIndex = headerLine.indexOfFirst { it.trim().equals("meaning", ignoreCase = true) }.coerceAtLeast(2)

            val parsedList = mutableListOf<Map<String, String>>()
            val batchSize = 100
            val dataLines = lines.drop(1).filter { it.isNotBlank() }
            val totalLines = dataLines.size

            if (totalLines == 0) {
                _importProgress.value = null
                return@launch
            }

            _lastImportedDeckTitle.value = "Flash Import"

            for (index in dataLines.indices) {
                val line = dataLines[index]
                val tokens = line.split(",")
                if (tokens.size >= 3) {
                    val rawMap = mapOf(
                        "hanzi" to tokens.getOrNull(hanziIndex)?.trim().orEmpty(),
                        "pinyin" to tokens.getOrNull(pinyinIndex)?.trim().orEmpty(),
                        "meaning" to tokens.getOrNull(meaningIndex)?.trim().orEmpty()
                    )
                    parsedList.add(rawMap)
                }

                val processedCount = index + 1
                // Process in background batches of batchSize elements
                if (parsedList.size == batchSize || processedCount == totalLines) {
                    if (parsedList.isNotEmpty()) {
                        repository.enrichHanziData(parsedList.toList(), deckId)
                        parsedList.clear()
                    }
                    val progressPercent = (processedCount * 100) / totalLines
                    _importProgress.value = progressPercent
                    _importProgressMessage.value = "Importing: $progressPercent% [$processedCount / $totalLines]"
                    
                    // Relinquish thread to let rendering context handle UI loop smoothly
                    delay(15)
                }
            }

            _importProgress.value = 100
            delay(500)
            _importProgress.value = null
            _showImportSuccessToast.value = true
        }
    }

    fun dismissToast() {
        _showImportSuccessToast.value = false
    }
}

// ViewModelProvider Factory custom configuration
class HanziViewModelFactory(private val repository: HanziRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(HanziViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return HanziViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
