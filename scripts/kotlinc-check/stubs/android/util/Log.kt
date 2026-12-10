package android.util

class Log {
    companion object {
        fun i(tag: String, msg: String): Int = 0
        fun d(tag: String, msg: String): Int = 0
        fun w(tag: String, msg: String): Int = 0
        fun w(tag: String, msg: String, throwable: Throwable): Int = 0
    }
}
