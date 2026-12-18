package com.convation.clipingai.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightWeightsTest {

    @Test
    fun `default weights sum to 100 and are valid`() {
        val defaults = HighlightWeights.DEFAULT
        assertEquals(100, defaults.total)
        assertTrue(defaults.isValid)
        assertEquals(25, defaults.semanticInterestingness)
        assertEquals(15, defaults.emotionalIntensity)
        assertEquals(15, defaults.audioExcitement)
        assertEquals(15, defaults.visualInterest)
        assertEquals(15, defaults.standaloneContext)
        assertEquals(10, defaults.hookPotential)
        assertEquals(5, defaults.sceneQuality)
    }

    @Test
    fun `weights not summing to 100 or negative are invalid`() {
        assertFalse(HighlightWeights(semanticInterestingness = 30).isValid)
        assertFalse(
            HighlightWeights(
                semanticInterestingness = -5,
                emotionalIntensity = 30,
                audioExcitement = 30,
                visualInterest = 15,
                standaloneContext = 15,
                hookPotential = 10,
                sceneQuality = 5
            ).isValid
        )
    }

    @Test
    fun `computeScore calculates expected weighted score and clamps inputs`() {
        val score = HighlightWeights.DEFAULT.computeScore(
            semantic = 80.0,
            emotion = 60.0,
            audio = 100.0,
            visual = 40.0,
            standalone = 80.0,
            hook = 120.0, // clamped to 100
            scene = -10.0 // clamped to 0
        )
        // (80*25 + 60*15 + 100*15 + 40*15 + 80*15 + 100*10 + 0*5) / 100
        // = (2000 + 900 + 1500 + 600 + 1200 + 1000 + 0) / 100 = 72.0
        assertEquals(72.0, score, 0.001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `computeScore throws when weights do not sum to 100`() {
        HighlightWeights(semanticInterestingness = 10).computeScore(
            semantic = 50.0,
            emotion = 50.0,
            audio = 50.0,
            visual = 50.0,
            standalone = 50.0,
            hook = 50.0,
            scene = 50.0
        )
    }
}
