// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import xyz.liecosys.papertabs.data.AppStorage

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
class Setting<T> internal constructor(
    private val key: String,
    private val first: T,
    private val read: SharedPreferences.(String) -> T?,
    private val write: SharedPreferences.Editor.(String, T) -> SharedPreferences.Editor,
    private val isAllowed: (T) -> Boolean = { true },
    private val fit: (T) -> T = { it },
    private val state: MutableStateFlow<T> = MutableStateFlow(first)
) : StateFlow<T> by state {
    val isChanged get() = value != first

    fun set(context: Context, value: T, isUrgent: Boolean = false) {
        if (!isAllowed(value)) return
        val fitting = fit(value)
        state.value = fitting
        AppStorage.settings(context).edit(commit = isUrgent) { write(key, fitting) }
    }

    internal fun load(from: SharedPreferences) {
        state.value = from.read(key)?.takeIf(isAllowed)?.let(fit) ?: first
    }

    internal companion object {
        fun flag(key: String, first: Boolean) = Setting(key, first, { getBoolean(it, first) }, SharedPreferences.Editor::putBoolean)

        fun number(key: String, first: Int, isAllowed: (Int) -> Boolean = { true }, fit: (Int) -> Int = { it }) =
            Setting(key, first, { getInt(it, first) }, SharedPreferences.Editor::putInt, isAllowed, fit)

        fun text(key: String, first: String) = Setting(key, first, { getString(it, first) }, SharedPreferences.Editor::putString)

        fun <T> choice(key: String, first: T, keyOf: (T) -> String, of: (String?) -> T) =
            Setting(key, first, { of(getString(it, null)) }, { name, value -> putString(name, keyOf(value)) })
    }
}
