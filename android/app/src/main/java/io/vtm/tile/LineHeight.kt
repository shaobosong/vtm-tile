package io.vtm.tile

internal const val DEFAULT_LINE_HEIGHT = 1.2f
internal const val MIN_LINE_HEIGHT = .1f
internal const val MAX_LINE_HEIGHT = 10f

/** Missing legacy values and invalid numbers use the same fixed text-size multiplier. */
internal fun normalizedLineHeight(value: Float?): Float =
    value?.takeIf { it.isFinite() }?.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT) ?: DEFAULT_LINE_HEIGHT
