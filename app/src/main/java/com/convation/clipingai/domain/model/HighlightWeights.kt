package com.convation.clipingai.domain.model

import kotlinx.serialization.Serializable

/**
 * Configurable weighted highlight scoring configuration (Section 1D).
 * All weights are integer percentages and must sum to 100.
 */
@Serializable
data class HighlightWeights(
    val semanticInterestingness: Int = 25,
    val emotionalIntensity: Int = 15,
    val audioExcitement: Int = 15,
    val visualInterest: Int = 15,
    val standaloneContext: Int = 15,
    val hookPotential: Int = 10,
    val sceneQuality: Int = 5
) {
    val total: Int
        get() = semanticInterestingness +
            emotionalIntensity +
            audioExcitement +
            visualInterest +
            standaloneContext +
            hookPotential +
            sceneQuality

    val isValid: Boolean
        get() = total == 100 &&
            semanticInterestingness >= 0 &&
            emotionalIntensity >= 0 &&
            audioExcitement >= 0 &&
            visualInterest >= 0 &&
            standaloneContext >= 0 &&
            hookPotential >= 0 &&
            sceneQuality >= 0

    /**
     * Computes a 0..100 score from normalized factor scores (each clamped to 0..100).
     */
    fun computeScore(
        semantic: Double,
        emotion: Double,
        audio: Double,
        visual: Double,
        standalone: Double,
        hook: Double,
        scene: Double
    ): Double {
        require(isValid) { "Highlight weights must be non-negative and sum to 100 (actual=$total)." }
        val weighted =
            semantic.coerceIn(0.0, 100.0) * semanticInterestingness +
                emotion.coerceIn(0.0, 100.0) * emotionalIntensity +
                audio.coerceIn(0.0, 100.0) * audioExcitement +
                visual.coerceIn(0.0, 100.0) * visualInterest +
                standalone.coerceIn(0.0, 100.0) * standaloneContext +
                hook.coerceIn(0.0, 100.0) * hookPotential +
                scene.coerceIn(0.0, 100.0) * sceneQuality
        return weighted / 100.0
    }

    companion object {
        val DEFAULT = HighlightWeights()
    }
}
