package android.app

open class Service : android.content.Context() {
    open fun onCreate() {}
    open fun onDestroy() {}
    open fun onTaskRemoved(rootIntent: android.content.Intent?) {}
    fun stopSelf() {}
}

class PendingIntent {
    companion object {
        fun getActivity(
            context: android.content.Context,
            requestCode: Int,
            intent: android.content.Intent,
            flags: Int,
        ): PendingIntent = TODO()
        const val FLAG_UPDATE_CURRENT = 1
        const val FLAG_IMMUTABLE = 2
    }
}
