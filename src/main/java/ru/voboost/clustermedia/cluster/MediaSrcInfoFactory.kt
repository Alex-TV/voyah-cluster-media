package ru.voboost.clustermedia.cluster

import com.qinggan.cluster.info.MediaSrcInfo
import com.qinggan.cluster.info.MediaSrcType
import com.qinggan.cluster.info.MediaState
import com.qinggan.cluster.info.MediaType
import ru.voboost.clustermedia.media.TrackInfo

/** Builds [MediaSrcInfo] for the native cluster media card. */
object MediaSrcInfoFactory {
    /** Resolves a [MediaSrcType] by name, falling back to NetworkMusic. */
    fun sourceType(name: String): MediaSrcType = MediaSrcType.values().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MediaSrcType.NetworkMusic

    /** Info for [track], or an empty "no song" info when [track] is null. */
    fun create(
        track: TrackInfo?,
        sourceType: MediaSrcType,
    ): MediaSrcInfo =
        MediaSrcInfo(sourceType).apply {
            mediaType = MediaType.SimpleAudio
            if (track == null) {
                mediaState = MediaState.STOP
            } else {
                mediaState = if (track.playing) MediaState.PLAY else MediaState.PAUSE
                songName = track.title.orEmpty()
                artist = track.artist.orEmpty()
                albumName = track.album.orEmpty()
            }
        }
}
