package com.telegramplus.insights

import com.telegramplus.data.local.ProfilePreferenceWeightEntity

data class RecommendationSignals(
    val genreWeights: Map<String, Double> = emptyMap(),
    val tagWeights: Map<String, Double> = emptyMap(),
    val actorWeights: Map<String, Double> = emptyMap()
) {
    fun scoreFor(
        genres: List<String>,
        tags: List<String>,
        cast: List<String>,
        rating: Double? = null
    ): Double {
        var total = 0.0
        genres.forEach { g ->
            total += genreWeights[g.trim().lowercase()] ?: 0.0
        }
        tags.forEach { t ->
            total += tagWeights[t.trim().lowercase()] ?: 0.0
        }
        cast.forEach { actor ->
            total += actorWeights[actor.trim().lowercase()] ?: 0.0
        }
        val ratingBonus = rating?.let { (it - 6.0).coerceIn(0.0, 4.0) * 0.25 } ?: 0.0
        return total + ratingBonus
    }

    companion object {
        fun fromEntities(entities: List<ProfilePreferenceWeightEntity>): RecommendationSignals {
            val genres = HashMap<String, Double>()
            val tags = HashMap<String, Double>()
            val actors = HashMap<String, Double>()
            entities.forEach { entity ->
                val key = ProfilePreferenceWeightEntity.normalizeLabel(entity.label)
                if (key.isBlank()) return@forEach
                when (entity.weightType) {
                    ProfilePreferenceWeightEntity.TYPE_GENRE -> genres[key] = (genres[key] ?: 0.0) + entity.score
                    ProfilePreferenceWeightEntity.TYPE_TAG -> tags[key] = (tags[key] ?: 0.0) + entity.score
                    ProfilePreferenceWeightEntity.TYPE_ACTOR -> actors[key] = (actors[key] ?: 0.0) + entity.score
                }
            }
            return RecommendationSignals(
                genreWeights = genres,
                tagWeights = tags,
                actorWeights = actors
            )
        }
    }
}

data class RecommendationFeedbackDelta(
    val delta: Double,
    val isPositive: Boolean
)

object RecommendationEngine {

    const val DELTA_ADD_OR_LIKE = 3.0
    const val DELTA_COMPLETED_OR_HIGH_WATCH = 5.0
    const val DELTA_EARLY_ABANDON = -2.0
    const val HIGH_COMPLETION_THRESHOLD = 0.70f
    const val EARLY_EXIT_MAX_MS = 120_000L
    const val EARLY_EXIT_MAX_RATIO = 0.25f

    fun evaluateWatchFeedback(
        watchedDurationMs: Long,
        totalDurationMs: Long
    ): RecommendationFeedbackDelta? {
        if (watchedDurationMs <= 0L) return null
        val ratio = if (totalDurationMs > 0L) {
            (watchedDurationMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        return when {
            ratio >= HIGH_COMPLETION_THRESHOLD -> RecommendationFeedbackDelta(
                delta = DELTA_COMPLETED_OR_HIGH_WATCH,
                isPositive = true
            )
            watchedDurationMs in 5_000L..EARLY_EXIT_MAX_MS &&
                (totalDurationMs <= 0L || ratio < EARLY_EXIT_MAX_RATIO) -> RecommendationFeedbackDelta(
                delta = DELTA_EARLY_ABANDON,
                isPositive = false
            )
            else -> null
        }
    }
}
