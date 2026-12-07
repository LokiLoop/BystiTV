package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTrackPreferenceTest {
    @Test
    fun buildsStableKeyFromLabelLanguageAndCodecs() {
        assertEquals(
            "русский|ru|mp4a.40.2",
            PlayerTrackPreference.key(
                label = "Русский",
                language = "ru",
                codecs = "mp4a.40.2",
                mimeType = "audio/mp4a-latm",
                id = "1"
            )
        )
    }

    @Test
    fun ignoresUndeterminedLanguageAndFallsBackToCodecs() {
        assertEquals(
            "ec-3",
            PlayerTrackPreference.key(
                label = null,
                language = "und",
                codecs = "ec-3",
                mimeType = "audio/eac3",
                id = "2"
            )
        )
    }

    @Test
    fun fallsBackToMimeTypeAndIdWhenMetadataIsMissing() {
        assertEquals(
            "audio/mp4a-latm|audio-1",
            PlayerTrackPreference.key(
                label = " ",
                language = "und",
                codecs = "",
                mimeType = "audio/mp4a-latm",
                id = "audio-1"
            )
        )
    }

    @Test
    fun usesDefaultKeyWhenEverythingIsMissing() {
        assertEquals(
            "track-default",
            PlayerTrackPreference.key(
                label = null,
                language = null,
                codecs = null,
                mimeType = null,
                id = null
            )
        )
    }
}
