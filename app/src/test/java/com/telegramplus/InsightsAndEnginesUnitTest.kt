package com.telegramplus

import com.telegramplus.data.local.ProfilePreferenceWeightEntity
import com.telegramplus.insights.RecommendationEngine
import com.telegramplus.insights.RecommendationSignals
import com.telegramplus.media.Media3PlayerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsAndEnginesUnitTest {

    @Test
    fun recommendation_signals_and_feedback_rules_score_weights_accurately() {
        val positiveFeedback = RecommendationEngine.evaluateWatchFeedback(
            watchedDurationMs = 75_000L,
            totalDurationMs = 100_000L
        )
        assertNotNull(positiveFeedback)
        assertTrue(positiveFeedback!!.isPositive)
        assertEquals(RecommendationEngine.DELTA_COMPLETED_OR_HIGH_WATCH, positiveFeedback.delta, 0.01)

        val negativeFeedback = RecommendationEngine.evaluateWatchFeedback(
            watchedDurationMs = 45_000L,
            totalDurationMs = 1_200_000L
        )
        assertNotNull(negativeFeedback)
        assertFalse(negativeFeedback!!.isPositive)
        assertEquals(RecommendationEngine.DELTA_EARLY_ABANDON, negativeFeedback.delta, 0.01)

        val weights = listOf(
            ProfilePreferenceWeightEntity(
                recordKey = "p1::GENRE::bilim kurgu",
                profileId = "p1",
                weightType = ProfilePreferenceWeightEntity.TYPE_GENRE,
                label = "Bilim Kurgu",
                score = 5.0
            ),
            ProfilePreferenceWeightEntity(
                recordKey = "p1::ACTOR::keanu reeves",
                profileId = "p1",
                weightType = ProfilePreferenceWeightEntity.TYPE_ACTOR,
                label = "Keanu Reeves",
                score = 3.0
            ),
            ProfilePreferenceWeightEntity(
                recordKey = "p1::GENRE::romantik",
                profileId = "p1",
                weightType = ProfilePreferenceWeightEntity.TYPE_GENRE,
                label = "Romantik",
                score = -4.0
            )
        )

        val signals = RecommendationSignals.fromEntities(weights)
        val sciFiScore = signals.scoreFor(
            genres = listOf("Bilim Kurgu", "Aksiyon"),
            tags = listOf("cyberpunk"),
            cast = listOf("Keanu Reeves"),
            rating = 8.4
        )
        val romanceScore = signals.scoreFor(
            genres = listOf("Romantik"),
            tags = listOf("drama"),
            cast = listOf("Someone Else"),
            rating = 7.0
        )
        assertTrue(sciFiScore > romanceScore)
        assertTrue(romanceScore < 0.0)
    }

    @Test
    fun media3_buffer_constants_match_specs() {
        assertEquals(15_000, Media3PlayerFactory.PLAYER_MIN_BUFFER_MS)
        assertEquals(50_000, Media3PlayerFactory.PLAYER_MAX_BUFFER_MS)
        assertEquals(2_500, Media3PlayerFactory.PLAYER_PLAYBACK_START_MS)
        assertEquals(5_000, Media3PlayerFactory.PLAYER_REBUFFER_MS)
        assertEquals(40_000L, Media3PlayerFactory.BUFFER_STALL_TIMEOUT_MS)
    }
}
