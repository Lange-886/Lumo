package io.github.cinevault.player.player

import io.github.cinevault.player.data.model.EnginePreference
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.PlayableTarget

object SmartEngineRouter {
    private val MPV_PREFERRED_EXTS = setOf("rmvb", "rm", "avi", "wmv", "flv", "iso", "vob", "ogm", "mpg", "mpeg")

    fun chooseEngine(
        preference: EnginePreference,
        target: PlayableTarget,
        fileName: String
    ): ActiveEngineType {
        return when (preference) {
            EnginePreference.MEDIA3 -> ActiveEngineType.MEDIA3
            EnginePreference.MPV -> ActiveEngineType.MPV
            EnginePreference.AUTO -> {
                val ext = MediaExtensions.extOf(fileName.ifBlank { target.url.substringBefore('?') })
                // Media3 now has native libass (ASS/SSA + MKV embedded fonts) and Jellyfin FFmpeg audio decoding.
                // Route legacy/exotic containers to libmpv and modern containers (including ASS anime MKVs) to Media3.
                if (ext in MPV_PREFERRED_EXTS) {
                    ActiveEngineType.MPV
                } else {
                    ActiveEngineType.MEDIA3
                }
            }
        }
    }
}
