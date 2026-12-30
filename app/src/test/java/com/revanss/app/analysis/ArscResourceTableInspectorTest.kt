package com.revanss.app.analysis

import com.reandroid.arsc.chunk.TableBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class ArscResourceTableInspectorTest {
    @Test
    fun readsNamedScalarStringResourceFromTable() {
        val table = TableBlock()
        val packageBlock = table.newPackage(0x7f, "com.example.game")
        val appName = packageBlock.getOrCreate("", "string", "app_name")
        appName.setValueAsString("Example Game")
        table.refreshFull()
        val output = ByteArrayOutputStream()
        table.writeBytes(output)

        val report = ArscResourceTableInspector().inspect(output.toByteArray())
        val resource = report.resources.single { it.type == "string" && it.name == "app_name" }
        assertEquals("com.example.game", resource.packageName)
        assertEquals(listOf("Example Game"), resource.stringValues)
        assertTrue(resource.resourceId.startsWith("0x7f"))
    }

    @Test
    fun rejectsEmptyAndOversizedTables() {
        assertTrue(runCatching { ArscResourceTableInspector().inspect(byteArrayOf()) }.exceptionOrNull()
            is ArscResourceTableInspector.ParseException)
        assertTrue(runCatching {
            ArscResourceTableInspector(maxTableBytes = 4).inspect(ByteArray(5))
        }.exceptionOrNull() is ArscResourceTableInspector.ParseException)
    }
}
