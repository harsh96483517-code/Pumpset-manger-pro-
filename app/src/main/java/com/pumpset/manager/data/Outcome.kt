package com.pumpset.manager.data

/** Result of a database operation: either a value or a message that can be shown to the user. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val message: String) : Outcome<Nothing>
}

inline fun <T> Outcome<T>.onOk(block: (T) -> Unit): Outcome<T> {
    if (this is Outcome.Ok) block(value)
    return this
}

inline fun <T> Outcome<T>.onErr(block: (String) -> Unit): Outcome<T> {
    if (this is Outcome.Err) block(message)
    return this
}

val Outcome<*>.isOk: Boolean get() = this is Outcome.Ok
