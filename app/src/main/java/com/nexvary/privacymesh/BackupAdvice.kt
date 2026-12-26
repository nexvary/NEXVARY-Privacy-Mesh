package com.nexvary.privacymesh

internal enum class BackupAdvice { SHORT, PATTERN, MEDIUM, LONG }

// Advisory only. Inspect the editable in place without copying it or changing NXB1 compatibility.
internal fun backupAdvice(value: CharSequence?): BackupAdvice {
    if (value == null || value.length < 8) return BackupAdvice.SHORT
    val indices = value.indices
    if (indices.all { value[it].isWhitespace() }) return BackupAdvice.PATTERN
    for (period in 1..value.length / 2) {
        if ((period until value.length).all { value[it] == value[it - period] })
            return BackupAdvice.PATTERN
    }
    val step = value[1] - value[0]
    if ((step == 1 || step == -1) && (2 until value.length).all { value[it] - value[it - 1] == step })
        return BackupAdvice.PATTERN
    return if (value.length < 16) BackupAdvice.MEDIUM else BackupAdvice.LONG
}
