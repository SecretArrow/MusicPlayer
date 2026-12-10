package com.google.common.util.concurrent

interface ListenableFuture<T> {}

object Futures {
    fun <T> immediateFuture(value: T): ListenableFuture<T> = TODO()
}
