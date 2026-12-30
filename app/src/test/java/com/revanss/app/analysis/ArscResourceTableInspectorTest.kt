package com.revanss.app.analysis

import com.reandroid.arsc.chunk.TableBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException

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
        assertEquals(1, resource.variants.size)
        assertEquals("STRING", resource.variants.single().valueType)
        assertEquals("Example Game", resource.variants.single().text)
        assertTrue(resource.resourceId.startsWith("0x7f"))
    }

    @Test
    fun resolvesScalarStringReferences() {
        val table = TableBlock()
        val packageBlock = table.newPackage(0x7f, "com.example.game")
        val target = packageBlock.getOrCreate("", "string", "source_text")
        target.setValueAsString("Referenced text")
        table.refreshFull()
        val alias = packageBlock.getOrCreate("", "string", "alias_text")
        alias.setValueAsReference(target.resourceId)
        table.refreshFull()
        val output = ByteArrayOutputStream()
        table.writeBytes(output)

        val report = ArscResourceTableInspector().inspect(output.toByteArray())
        val resource = report.resources.single { it.type == "string" && it.name == "alias_text" }
        assertEquals("Referenced text", resource.variants.single().text)
        assertEquals("REFERENCE", resource.variants.single().valueType)
    }

    @Test
    fun namesPluralQuantitiesAndArrayIndices() {
        assertEquals("other", arscMapKeyName("plurals", 0x01000004))
        assertEquals("zero", arscMapKeyName("plurals", 0x01000005))
        assertEquals("one", arscMapKeyName("plurals", 0x01000006))
        assertEquals("item_0", arscMapKeyName("array", 0x01000001))
        assertEquals("item_1", arscMapKeyName("array", 0x01000002))
        assertNull(arscMapKeyName("string", 0x01000006))
    }

    @Test
    fun propagatesCancellationDuringResourceIteration() {
        val table = TableBlock()
        val packageBlock = table.newPackage(0x7f, "com.example.game")
        packageBlock.getOrCreate("", "string", "app_name").setValueAsString("Example Game")
        table.refreshFull()
        val output = ByteArrayOutputStream()
        table.writeBytes(output)
        var checks = 0

        val failure = runCatching {
            ArscResourceTableInspector().inspect(output.toByteArray()) {
                checks++
                if (checks >= 3) throw CancellationException("cancelled")
            }
        }.exceptionOrNull()
        assertTrue(checks >= 3)
        assertTrue(failure is CancellationException)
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
