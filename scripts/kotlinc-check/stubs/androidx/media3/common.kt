// Compile-only stubs mirroring the exact media3 1.5.1 + platform API surface
// used by the three files under validation. Types/annotations that matter for
// overload resolution and nullity are reproduced faithfully.

package androidx.media3.common

class MediaItem {
    class Builder {
        fun setMediaId(mediaId: String): Builder = this
        fun setUri(uri: String?): Builder = this
        fun setMediaMetadata(mediaMetadata: MediaMetadata): Builder = this
        fun build(): MediaItem = MediaItem()
    }
}

class MediaMetadata {
    class Builder {
        fun setTitle(title: CharSequence?): Builder = this
        fun setArtist(artist: CharSequence?): Builder = this
        fun setAlbumTitle(albumTitle: CharSequence?): Builder = this
        fun setGenre(genre: CharSequence?): Builder = this
        fun setIsBrowsable(isBrowsable: Boolean?): Builder = this
        fun setIsPlayable(isPlayable: Boolean?): Builder = this
        fun setMediaType(mediaType: Int?): Builder = this
        fun setDurationMs(durationMs: Long?): Builder = this
        fun setRecordingYear(recordingYear: Int?): Builder = this
        fun setTrackNumber(trackNumber: Int?): Builder = this
        fun setTotalTrackCount(totalTrackCount: Int?): Builder = this
        fun build(): MediaMetadata = MediaMetadata()
    }

    companion object {
        const val MEDIA_TYPE_MUSIC = 1
        const val MEDIA_TYPE_ALBUM = 10
        const val MEDIA_TYPE_ARTIST = 11
        const val MEDIA_TYPE_GENRE = 12
        const val MEDIA_TYPE_PLAYLIST = 13
        const val MEDIA_TYPE_FOLDER_MIXED = 20
        const val MEDIA_TYPE_FOLDER_ALBUMS = 21
        const val MEDIA_TYPE_FOLDER_ARTISTS = 22
        const val MEDIA_TYPE_FOLDER_GENRES = 23
        const val MEDIA_TYPE_FOLDER_PLAYLISTS = 24
    }
}

class AudioAttributes {
    class Builder {
        fun setUsage(usage: Int): Builder = this
        fun setContentType(contentType: Int): Builder = this
        fun build(): AudioAttributes = AudioAttributes()
    }
}

class C {
    companion object {
        const val USAGE_MEDIA = 1
        const val AUDIO_CONTENT_TYPE_MUSIC = 2
        const val AUDIO_SESSION_ID_UNSET = 0
    }
}
