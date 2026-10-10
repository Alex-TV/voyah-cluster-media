package ru.voboost.clustermedia.cluster

import com.qinggan.cluster.info.MediaSrcType
import com.qinggan.cluster.info.MediaState
import com.qinggan.cluster.info.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.voboost.clustermedia.media.TrackInfo

class MediaSrcInfoFactoryTest {
    @Test
    fun resolvesSourceTypeByName() {
        assertEquals(MediaSrcType.A2DP, MediaSrcInfoFactory.sourceType("a2dp"))
        assertEquals(MediaSrcType.NetworkMusic, MediaSrcInfoFactory.sourceType("unknown"))
    }

    @Test
    fun playingTrack() {
        val track = TrackInfo("ru.yandex.music", "Song", "Artist", "Album", playing = true)
        val info = MediaSrcInfoFactory.create(track, MediaSrcType.NetworkMusic)
        assertEquals(MediaSrcType.NetworkMusic, info.srcType)
        assertEquals(MediaType.SimpleAudio, info.mediaType)
        assertEquals(MediaState.PLAY, info.mediaState)
        assertEquals("Song", info.songName)
        assertEquals("Artist", info.artist)
        assertEquals("Album", info.albumName)
    }

    @Test
    fun pausedTrackWithMissingFields() {
        val info = MediaSrcInfoFactory.create(TrackInfo("app", null, null, null, playing = false), MediaSrcType.NetworkMusic)
        assertEquals(MediaState.PAUSE, info.mediaState)
        assertEquals("", info.songName)
    }

    @Test
    fun noTrackMeansStopWithoutSong() {
        val info = MediaSrcInfoFactory.create(null, MediaSrcType.NetworkMusic)
        assertEquals(MediaState.STOP, info.mediaState)
        // null song makes the cluster show "no song"
        assertNull(info.songName)
    }

    @Test
    fun enumOrdinalsMatchFirmware() {
        // The cluster reads values()[ordinal]: our copies must keep firmware order
        assertEquals(18, MediaSrcType.NetworkMusic.ordinal)
        assertEquals(39, MediaSrcType.NetworkMusic.value)
        assertEquals(1, MediaType.SimpleAudio.ordinal)
        assertEquals(1, MediaState.PLAY.ordinal)
    }
}
