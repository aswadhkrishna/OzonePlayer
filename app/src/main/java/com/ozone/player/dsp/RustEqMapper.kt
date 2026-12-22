package com.ozone.player.dsp

import com.ozone.player.dsp.rust.EqBandConfig
import com.ozone.player.dsp.rust.FilterType
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Maps OzonePlayer's 15-band ISO graphic EQ frequencies and millibel gains
 * into Rust [EqBandConfig] descriptors for [OzoneRustAudioProcessor].
 */
object RustEqMapper {

    const val BAND_COUNT = 15
    private const val SHELF_Q = 0.707f
    private const val PEAKING_Q = 2.14f
    private const val MIN_GAIN_DB = -24f
    private const val MAX_GAIN_DB = 24f
    private const val ACTIVE_GAIN_THRESHOLD_DB = 0.05f

    val BAND_FREQUENCIES_HZ = intArrayOf(
        25, 40, 63, 100, 160, 250, 400, 630,
        1000, 1600, 2500, 4000, 6300, 10000, 16000,
    )

    fun quantizeDb(db: Float): Float =
        ((db.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) * 10f).roundToInt()) / 10f

    fun mapBands(
        bandsMb: List<Int>,
        eqEnabled: Boolean,
    ): List<EqBandConfig> = List(BAND_COUNT) { index ->
        val rawDb = (bandsMb.getOrNull(index) ?: 0) / 100f
        val gainDb = quantizeDb(rawDb)
        val (filterType, q) = when (index) {
            0 -> FilterType.LOW_SHELF to SHELF_Q
            BAND_COUNT - 1 -> FilterType.HIGH_SHELF to SHELF_Q
            else -> FilterType.PEAKING to PEAKING_Q
        }
        EqBandConfig(
            filterType = filterType,
            freqHz = BAND_FREQUENCIES_HZ[index].toFloat(),
            gainDb = gainDb,
            q = q,
            enabled = eqEnabled && abs(gainDb) > ACTIVE_GAIN_THRESHOLD_DB,
        )
    }
}
