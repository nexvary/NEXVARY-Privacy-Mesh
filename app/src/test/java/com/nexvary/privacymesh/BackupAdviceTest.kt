package com.nexvary.privacymesh

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupAdviceTest {
    @Test fun flagsSimplePatternsEvenWhenLong() {
        for (value in listOf("                  ", "abcdefgh", "987654321", "١٢٣٤٥٦٧٨",
            "wordwordwordword", "تجربةتجربةتجربةتجربة", "aaaaaaaaaaaaaaaa"))
            assertEquals(BackupAdvice.PATTERN, backupAdvice(value))
    }

    @Test fun lengthAdviceDoesNotChangeInput() {
        assertEquals(BackupAdvice.SHORT, backupAdvice(null))
        assertEquals(BackupAdvice.SHORT, backupAdvice("1234567"))
        assertEquals(BackupAdvice.MEDIUM, backupAdvice("rain sea"))
        assertEquals(BackupAdvice.MEDIUM, backupAdvice("rain sea forest"))
        val input = StringBuilder("rain sea forest!")
        assertEquals(BackupAdvice.LONG, backupAdvice(input))
        assertEquals("rain sea forest!", input.toString())
    }
}
