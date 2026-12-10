package kotlinx.coroutines.flow

open class MutableStateFlow<T>(initialValue: T) {
    var value: T = initialValue
}
