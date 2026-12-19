package com.reader.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Кодек резервной копии: значения DataStore переживают экспорт и импорт. */
class BackupCodecTest {

    @Test
    fun `значения всех типов кодируются и читаются обратно`() {
        val values: List<Any> = listOf(
            "строка с : двоеточием",
            "",
            42,
            -7,
            1234567890123L,
            1.5f,
            0f,
            true,
            false,
            setOf("a", "b"),
            emptySet<String>(),
        )
        values.forEach { value ->
            val decoded = BackupCodec.decode(BackupCodec.encode(value))
            assertEquals("значение $value", value, decoded)
        }
    }

    @Test
    fun `неизвестный префикс не разбирается`() {
        assertNull(BackupCodec.decode("x:42"))
        assertNull(BackupCodec.decode("нет префикса"))
        assertNull(BackupCodec.decode("i:не число"))
    }
}
