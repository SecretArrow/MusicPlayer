package android.media.audiofx

class Equalizer(priority: Int, audioSession: Int) {
    var enabled: Boolean = false

    val numberOfBands: Short = 0
    val bandLevelRange: ShortArray = ShortArray(0)

    fun getBandFreqRange(band: Short): IntArray = TODO()
    fun setBandLevel(band: Short, level: Short) {}
    fun release() {}
}
