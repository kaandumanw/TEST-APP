package com.example.data.srs

import com.example.data.model.ReviewState
import java.util.Calendar

object SrsEngine {
    // Quality maps perfectly to FAIL, HARD, GOOD, EASY:
    // FAIL: quality = 0 (reset)
    // HARD: quality = 3
    // GOOD: quality = 4
    // EASY: quality = 5
    fun calculateNextState(currentState: ReviewState, rating: String): ReviewState {
        val quality = when (rating.uppercase()) {
            "FAIL" -> 0
            "HARD" -> 3
            "GOOD" -> 4
            "EASY" -> 5
            else -> 4
        }

        var repetitions = currentState.step
        var interval = currentState.interval
        var easeFactor = currentState.ease_factor

        if (quality < 3) {
            // FAIL - Reset interval and step
            interval = 1
            repetitions = 0
            easeFactor = (easeFactor - 0.2f).coerceAtLeast(1.3f)
        } else {
            // SUCCESS
            if (repetitions == 0) {
                interval = if (quality == 5) 2 else 1
            } else if (repetitions == 1) {
                interval = if (quality == 5) 7 else 4
            } else {
                val multiplier = when (quality) {
                    3 -> 1.2f // HARD
                    4 -> easeFactor // GOOD
                    5 -> easeFactor * 1.3f // EASY
                    else -> easeFactor
                }
                interval = (interval * multiplier).toInt().coerceAtLeast(1)
            }

            repetitions += 1

            // Adjust Ease Factor
            val delta = 0.1f - (5 - quality) * (0.08f + (5 - quality) * 0.02f)
            easeFactor = (easeFactor + delta).coerceAtLeast(1.3f)
        }

        // Calculate next due date
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, interval)
        val nextDueDate = calendar.timeInMillis

        return currentState.copy(
            interval = interval,
            ease_factor = easeFactor,
            next_due_date = nextDueDate,
            step = repetitions
        )
    }

    // Creates an initial default ReviewState for a flashcard
    fun createDefaultState(flashcardId: Long, userId: String): ReviewState {
        return ReviewState(
            flashcard_id = flashcardId,
            user_id = userId,
            interval = 1,
            ease_factor = 2.5f,
            next_due_date = System.currentTimeMillis(),
            step = 0
        )
    }
}
