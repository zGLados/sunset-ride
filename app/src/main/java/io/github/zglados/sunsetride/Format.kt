package io.github.zglados.sunsetride

import java.util.Locale

internal const val MISSING = "not delivered"

fun number(value: Double?, digits: Int, unit: String) =
    value?.let { String.format(Locale.UK, "%,.${digits}f %s", it, unit) } ?: MISSING
