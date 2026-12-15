package com.devforge.ai.data

/** Memory / speed presets. AUTO picks one from the phone's RAM and the model size. */
enum class MemoryProfile(
    val id: String,
    val label: String,
    val ctx: Int,
    val batch: Int,
    val kvQ8: Boolean,
    val lowMem: Boolean,
    val blurb: String
) {
    AUTO("auto", "Auto", 0, 0, false, false, "Picks the best setting for your phone and the loaded model."),
    QUALITY("quality", "Quality", 8192, 512, false, false, "Long context, fastest prompt reading. Needs plenty of RAM."),
    BALANCED("balanced", "Balanced", 4096, 256, true, false, "Good default: 4K context, compressed attention cache."),
    LOW("low", "Low memory", 2048, 128, true, true, "Weights stay on storage (memory-mapped). Runs larger models; a bit slower."),
    EXTREME("extreme", "Extreme", 1024, 64, true, true, "Smallest footprint. For models that barely fit; short chats only.");

    companion object {
        fun from(id: String): MemoryProfile = entries.firstOrNull { it.id == id } ?: AUTO
        val levels = listOf(QUALITY, BALANCED, LOW, EXTREME)
    }
}

data class Fit(val label: String, val level: Int) // level: 0 great .. 3 too big

object MemoryLogic {
    private const val GB = 1024.0 * 1024.0 * 1024.0

    /** Rough size of the attention cache (f16) for a model of this file size. */
    fun kvBytes(modelBytes: Long, ctx: Int): Double = ctx * 16.0 * 1024.0 * (modelBytes / GB)

    fun resolve(setting: MemoryProfile, modelBytes: Long, totalBytes: Long, crashes: Int): MemoryProfile {
        val levels = MemoryProfile.levels
        var idx = if (setting != MemoryProfile.AUTO) {
            levels.indexOf(setting)
        } else {
            val budget = totalBytes * 0.55
            val m = modelBytes.toDouble()
            when {
                budget >= m * 1.30 + kvBytes(modelBytes, 8192) + 0.5 * GB -> 0
                budget >= m * 1.15 + kvBytes(modelBytes, 4096) -> 1
                budget >= m * 0.70 + kvBytes(modelBytes, 2048) -> 2
                else -> 3
            }
        }
        idx = (idx + crashes).coerceIn(0, levels.size - 1)
        return levels[idx]
    }

    fun fit(modelBytes: Long, totalBytes: Long): Fit {
        if (modelBytes <= 0 || totalBytes <= 0) return Fit("Unknown", 1)
        val ratio = totalBytes.toDouble() / modelBytes.toDouble()
        return when {
            ratio >= 3.2 -> Fit("Runs smoothly", 0)
            ratio >= 2.0 -> Fit("Runs well", 0)
            ratio >= 1.3 -> Fit("Works in memory-saver mode", 1)
            ratio >= 0.9 -> Fit("Slow: streams from storage", 2)
            else -> Fit("Too big for this phone", 3)
        }
    }
}
