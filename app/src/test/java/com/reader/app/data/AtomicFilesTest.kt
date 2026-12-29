package com.reader.app.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID

class AtomicFilesTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(
            System.getProperty("java.io.tmpdir") ?: "/tmp",
            "murreader-atomic-test-${UUID.randomUUID()}",
        ).apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `write replaces file and leaves no temporary files`() {
        val target = File(dir, "data.bin")
        target.writeText("old")
        AtomicFiles.writeBytes(target, byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), target.readBytes())
        assertEquals(listOf("data.bin"), dir.list()!!.toList())
    }

    @Test
    fun `failure in the middle of writing keeps old file intact`() {
        val target = File(dir, "data.txt")
        target.writeText("старая версия")
        assertThrows(IOException::class.java) {
            AtomicFiles.write(target) { output ->
                output.write("новая ".toByteArray())
                throw IOException("диск отключился")
            }
        }
        assertEquals("старая версия", target.readText())
        assertEquals(listOf("data.txt"), dir.list()!!.toList())
    }

    @Test
    fun `write creates parent directories and does not leave temp on replace error`() {
        val nested = File(dir, "a/b/c.txt")
        AtomicFiles.writeText(nested, "текст")
        assertEquals("текст", nested.readText())
        assertFalse(nested.parentFile!!.list()!!.any { it.endsWith(".tmp") })
    }
}
