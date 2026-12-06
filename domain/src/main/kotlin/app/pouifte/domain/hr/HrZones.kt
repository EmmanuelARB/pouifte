package app.pouifte.domain.hr

import kotlin.math.roundToInt

/** Z1..Z5; bands are inclusive of minBpm and exclusive of the next zone's minBpm. */
data class HrZone(val index: Int, val label: String, val minBpm: Int, val maxBpm: Int)

object HrZones {
    /**
     * Z1 50-60 %, Z2 60-70 %, Z3 70-80 %, Z4 80-90 %, Z5 90-100 % of [maxHrBpm]
     * (rounded to the nearest bpm). Empty list if maxHrBpm <= 0.
     * maxBpm of Z5 equals maxHrBpm: it is the top band, values above still belong to Z5.
     */
    fun zones(maxHrBpm: Int): List<HrZone> {
        if (maxHrBpm <= 0) return emptyList()
        val minBpms = (1..5).map { z -> (maxHrBpm * (0.4 + 0.1 * z)).roundToInt() }
        return minBpms.mapIndexed { i, minBpm ->
            HrZone(
                index = i + 1,
                label = "Z${i + 1}",
                minBpm = minBpm,
                maxBpm = if (i == 4) maxHrBpm else minBpms[i + 1] - 1,
            )
        }
    }

    /** The zone containing [bpm], or null below 50 % of max (and null if maxHrBpm <= 0). */
    fun zoneFor(bpm: Int, maxHrBpm: Int): HrZone? {
        val zs = zones(maxHrBpm)
        if (zs.isEmpty() || bpm < zs.first().minBpm) return null
        return zs.last { bpm >= it.minBpm }
    }

    /**
     * Seconds spent per zone index (1..5) assuming one sample per second;
     * null and out-of-zone samples are ignored. Only zones with time > 0 appear in the map.
     */
    fun timeInZones(bpmSamples: List<Int?>, maxHrBpm: Int): Map<Int, Int> {
        val secondsPerZone = HashMap<Int, Int>()
        for (bpm in bpmSamples) {
            if (bpm == null) continue
            val zone = zoneFor(bpm, maxHrBpm) ?: continue
            secondsPerZone[zone.index] = (secondsPerZone[zone.index] ?: 0) + 1
        }
        return secondsPerZone
    }
}
