export interface ReviewState {
  id: string;
  flashcard_id: string;
  user_id: string;
  interval: number; // in days
  ease_factor: number;
  next_due_date: Date;
  step: number; // SM-2 repetition count
}

export type SrsRating = "FAIL" | "HARD" | "GOOD" | "EASY";

/**
 * SRS Spacing SM-2 Core Algorithm Logic
 */
export function calculateNextReviewState(currentState: ReviewState, rating: SrsRating): ReviewState {
  let repetitions = currentState.step;
  let interval = currentState.interval;
  let easeFactor = currentState.ease_factor;

  const quality = {
    "FAIL": 0,
    "HARD": 3,
    "GOOD": 4,
    "EASY": 5
  }[rating];

  if (quality < 3) {
    // FAIL - Reset spacing intervals
    repetitions = 0;
    interval = 1;
    easeFactor = Math.max(1.3, easeFactor - 0.2);
  } else {
    // SUCCESS - Progress interval and calculate compound spacing multiplier
    if (repetitions === 0) {
      interval = quality === 5 ? 2 : 1;
    } else if (repetitions === 1) {
      interval = quality === 5 ? 7 : 4;
    } else {
      const modifier = {
        3: 1.2,                // HARD
        4: easeFactor,         // GOOD
        5: easeFactor * 1.3    // EASY
      }[quality] || easeFactor;

      interval = Math.max(1, Math.round(interval * modifier));
    }

    repetitions += 1;

    // Adjust Ease factor using standard SM-2 formula parameters
    const delta = 0.1 - (5 - quality) * (0.08 + (5 - quality) * 0.02);
    easeFactor = Math.max(1.3, easeFactor + delta);
  }

  const nextDueDate = new Date();
  nextDueDate.setDate(nextDueDate.getDate() + interval);

  return {
    ...currentState,
    step: repetitions,
    interval: interval,
    ease_factor: easeFactor,
    next_due_date: nextDueDate
  };
}
