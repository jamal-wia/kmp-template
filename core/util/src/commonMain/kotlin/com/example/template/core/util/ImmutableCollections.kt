package com.example.template.core.util

import androidx.compose.runtime.Immutable
import kotlin.jvm.JvmInline

@Immutable
@JvmInline
value class ImmutableList<out E>(private val value: List<E>) : List<E> by value

val EmptyImmutableList = ImmutableList(emptyList<Nothing>())

fun <T> immutableListOf(vararg items: T) = ImmutableList(items.toList())

fun <T> ImmutableList<T>.add(item: T) = ImmutableList(this + item)

fun <T> ImmutableList<T>.add(index: Int, item: T) =
    ImmutableList(toMutableList().apply { add(index, item) })

fun <T> ImmutableList<T>.addAll(items: Iterable<T>) = ImmutableList(this + items)

fun <T> ImmutableList<T>.remove(item: T) = ImmutableList(this - item)

fun <T> ImmutableList<T>.removeAt(index: Int) =
    ImmutableList(toMutableList().apply { removeAt(index) })

fun <T> ImmutableList<T>.set(index: Int, value: T) =
    ImmutableList(toMutableList().apply { this[index] = value })

fun <T> ImmutableList<T>.move(fromIndex: Int, toIndex: Int): ImmutableList<T> {
    val indices: IntRange = this.indices
    if (fromIndex !in indices || toIndex !in indices) return this
    return ImmutableList(
        toMutableList().apply {
            val item: T = removeAt(fromIndex)
            add(toIndex, item)
        }
    )
}

fun <T> List<T>.toImmutable() = ImmutableList(this)

fun <T> List<T>?.orEmptyImmutable() = ImmutableList(this.orEmpty())

@Immutable
@JvmInline
value class ImmutableMap<K, out V>(private val value: Map<K, V>) : Map<K, V> by value

val EmptyImmutableMap = ImmutableMap(emptyMap<Nothing, Nothing>())

fun <K, V> immutableMapOf(vararg pairs: Pair<K, V>) = ImmutableMap(mapOf(*pairs))

fun <K, V> ImmutableMap<K, V>.put(key: K, value: V) = ImmutableMap(this + (key to value))

fun <K, V> ImmutableMap<K, V>.remove(key: K) = ImmutableMap(this - key)

fun <K, V> Map<K, V>.toImmutable() = ImmutableMap(this)

fun <K, V> Map<K, V>?.orEmptyImmutable() = ImmutableMap(this.orEmpty())

@Immutable
@JvmInline
value class ImmutableSet<out E>(private val value: Set<E>) : Set<E> by value

val EmptyImmutableSet = ImmutableSet(emptySet<Nothing>())

fun <T> immutableSetOf(vararg items: T): ImmutableSet<T> = ImmutableSet(items.toSet())

fun <T> ImmutableSet<T>.add(item: T) = ImmutableSet(this + item)

fun <T> ImmutableSet<T>.remove(item: T) = ImmutableSet(this - item)

fun <T> Set<T>.toImmutable() = ImmutableSet(this)

fun <E> Set<E>?.orEmptyImmutable() = ImmutableSet(this.orEmpty())
