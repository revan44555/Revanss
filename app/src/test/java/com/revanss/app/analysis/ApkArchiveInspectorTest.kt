package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkArchiveInspectorTest {
    @Test
    fun inventoriesApkEntriesAndComputesStableHash() {
        val apk = zip(
            "AndroidManifest.xml" to byteArrayOf(1, 2, 3),
            "resources.arsc" to byteArrayOf(4, 5),
            "classes.dex" to byteArrayOf(6),
            "classes2.dex" to byteArrayOf(7),
            "classes10.dex" to byteArrayOf(9),
            "lib/arm64-v8a/libgame.so" to byteArrayOf(8),
            "assets/data.json" to "{}".toByteArray()
        )
        val first = ApkArchiveInspector().inspect(ByteArrayInputStream(apk))
        val second = ApkArchiveInspector().inspect(ByteArrayInputStream(apk))
        assertTrue(first.isLikelyApk)
        assertTrue(first.hasManifest)
        assertTrue(first.hasResourceTable)
        assertTrue(first.hasClassesDex)
        assertEquals(listOf("classes.dex", "classes10.dex", "classes2.dex"), first.dexFiles)
        assertEquals(listOf("arm64-v8a"), first.nativeAbis)
        assertEquals(listOf("assets/data.json"), first.assetFiles)
        assertEquals(first.sha256, second.sha256)
        val expectedHash = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals(expectedHash, first.sha256)
        assertEquals(7, first.entryCount)
    }

    @Test
    fun reportsProgressStagesInOrder() {
        val steps = mutableListOf<ApkArchiveInspector.InspectionStep>()
        ApkArchiveInspector().inspectWithProgress(
            ByteArrayInputStream(zip(
                "AndroidManifest.xml" to byteArrayOf(1),
                "resources.arsc" to byteArrayOf(2),
                "classes.dex" to byteArrayOf(3)
            )),
            progressCheck = steps::add
        )

        assertEquals(
            listOf(
                ApkArchiveInspector.InspectionStep.ARCHIVE,
                ApkArchiveInspector.InspectionStep.METADATA,
                ApkArchiveInspector.InspectionStep.RESOURCES,
                ApkArchiveInspector.InspectionStep.COMPLETE
            ),
            steps
        )
    }

    @Test
    fun extractsDexStringsDuringApkIntake() {
        val apk = zip(
            "AndroidManifest.xml" to byteArrayOf(1),
            "classes.dex" to minimalDex("Play", "Settings")
        )
        val report = ApkArchiveInspector().inspect(ByteArrayInputStream(apk))
        assertEquals(1, report.dexStringReports.size)
        assertEquals("classes.dex", report.dexStringReports.single().path)
        assertEquals(
            listOf("Play", "Settings"),
            report.dexStringReports.single().report.strings.map { it.value }
        )
    }

    @Test
    fun reportsMissingCoreEntriesWithoutPretendingItIsComplete() {
        val report = ApkArchiveInspector().inspect(
            ByteArrayInputStream(zip("assets/readme.txt" to "not apk".toByteArray()))
        )
        assertFalse(report.isLikelyApk)
        assertFalse(report.hasManifest)
        assertFalse(report.hasResourceTable)
        assertTrue(report.warnings.isNotEmpty())
    }

    @Test
    fun rejectsNonZipInput() {
        val error = runCatching {
            ApkArchiveInspector().inspect(ByteArrayInputStream("not an apk".toByteArray()))
        }.exceptionOrNull()
        assertTrue(error is ApkArchiveInspector.InspectionException)
    }

    @Test
    fun rejectsPathTraversal() {
        val error = runCatching {
            ApkArchiveInspector().inspect(ByteArrayInputStream(zip("../escape.txt" to byteArrayOf(1))))
        }.exceptionOrNull()
        assertTrue(error is ApkArchiveInspector.InspectionException)
        assertTrue(error?.message.orEmpty().contains("Unsafe"))
    }

    @Test
    fun rejectsAbsoluteAndBackslashPaths() {
        listOf("/absolute.txt", "C:/absolute.txt", "folder\\\\escape.txt").forEach { path ->
            val error = runCatching {
                ApkArchiveInspector().inspect(ByteArrayInputStream(zip(path to byteArrayOf(1))))
            }.exceptionOrNull()
            assertTrue("Expected rejection for $path", error is ApkArchiveInspector.InspectionException)
        }
    }

    @Test
    fun rejectsCompressionRatioAboveConfiguredLimit() {
        val compressed = zip("compressed.bin" to ByteArray(16_384) { 0 })
        val error = runCatching {
            ApkArchiveInspector(ApkArchiveInspector.Limits(maxCompressionRatio = 2))
                .inspect(ByteArrayInputStream(compressed))
        }.exceptionOrNull()
        assertTrue(error is ApkArchiveInspector.InspectionException)
        assertTrue(error?.message.orEmpty().contains("compression ratio"))
    }

    @Test
    fun enforcesEntryCountAndExpandedSizeLimits() {
        val tooMany = zip("a" to byteArrayOf(1), "b" to byteArrayOf(2))
        val countError = runCatching {
            ApkArchiveInspector(ApkArchiveInspector.Limits(maxEntries = 1))
                .inspect(ByteArrayInputStream(tooMany))
        }.exceptionOrNull()
        assertTrue(countError is ApkArchiveInspector.InspectionException)

        val tooLarge = zip("large.bin" to ByteArray(16) { 1 })
        val sizeError = runCatching {
            ApkArchiveInspector(ApkArchiveInspector.Limits(maxEntryUncompressedBytes = 8))
                .inspect(ByteArrayInputStream(tooLarge))
        }.exceptionOrNull()
        assertTrue(sizeError is ApkArchiveInspector.InspectionException)
    }

    @Test
    fun rejectsDirectoryAndFilePathCollision() {
        val bytes = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("assets/"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets"))
                zip.write(byteArrayOf(1))
                zip.closeEntry()
            }
        }.toByteArray()
        val error = runCatching {
            ApkArchiveInspector().inspect(ByteArrayInputStream(bytes))
        }.exceptionOrNull()
        assertTrue(error is ApkArchiveInspector.InspectionException)
        assertTrue(error?.message.orEmpty().contains("Duplicate"))
    }

    @Test
    fun rejectsDuplicateEntryNames() {
        val bytes = duplicateNameZip()
        val error = runCatching {
            ApkArchiveInspector().inspect(ByteArrayInputStream(bytes))
        }.exceptionOrNull()
        assertTrue(error is ApkArchiveInspector.InspectionException)
        assertTrue(error?.message.orEmpty().contains("Duplicate"))
    }


    private fun minimalDex(vararg strings: String): ByteArray {
        val stringIdsOffset = 0x70
        val dataOffset = stringIdsOffset + strings.size * 4
        val data = ByteArrayOutputStream()
        val offsets = strings.map { value ->
            val offset = dataOffset + data.size()
            data.write(value.length)
            data.write(value.toByteArray(Charsets.UTF_8))
            data.write(0)
            offset
        }
        val fileSize = dataOffset + data.size()
        val bytes = ByteArray(fileSize)
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(32, fileSize)
        header.putInt(36, 0x70)
        header.putInt(40, 0x12345678)
        header.putInt(56, strings.size)
        header.putInt(60, if (strings.isEmpty()) 0 else stringIdsOffset)
        header.putInt(104, data.size())
        header.putInt(108, dataOffset)
        offsets.forEachIndexed { index, offset -> header.putInt(stringIdsOffset + index * 4, offset) }
        data.toByteArray().copyInto(bytes, dataOffset)
        return bytes
    }

    private fun duplicateNameZip(): ByteArray {
        val name = "classes.dex".toByteArray()
        val contents = listOf(byteArrayOf(1), byteArrayOf(2))
        val output = ByteArrayOutputStream()
        val data = DataOutputStream(output)
        val central = mutableListOf<Pair<Long, Pair<Long, ByteArray>>>()

        contents.forEach { content ->
            val crc = CRC32().apply { update(content) }.value
            val offset = output.size().toLong()
            data.writeIntLe(0x04034b50)
            data.writeShortLe(20); data.writeShortLe(0); data.writeShortLe(0)
            data.writeShortLe(0); data.writeShortLe(0)
            data.writeIntLe(crc.toInt())
            data.writeIntLe(content.size); data.writeIntLe(content.size)
            data.writeShortLe(name.size); data.writeShortLe(0)
            data.write(name); data.write(content)
            central += offset to (crc to content)
        }

        val centralOffset = output.size()
        central.forEach { (offset, crcAndContent) ->
            val (crc, content) = crcAndContent
            data.writeIntLe(0x02014b50)
            data.writeShortLe(20); data.writeShortLe(20)
            data.writeShortLe(0); data.writeShortLe(0)
            data.writeShortLe(0); data.writeShortLe(0)
            data.writeIntLe(crc.toInt())
            data.writeIntLe(content.size); data.writeIntLe(content.size)
            data.writeShortLe(name.size); data.writeShortLe(0); data.writeShortLe(0)
            data.writeShortLe(0); data.writeShortLe(0)
            data.writeIntLe(0); data.writeIntLe(offset.toInt())
            data.write(name)
        }
        val centralSize = output.size() - centralOffset
        data.writeIntLe(0x06054b50)
        data.writeShortLe(0); data.writeShortLe(0)
        data.writeShortLe(contents.size); data.writeShortLe(contents.size)
        data.writeIntLe(centralSize); data.writeIntLe(centralOffset)
        data.writeShortLe(0)
        data.flush()
        return output.toByteArray()
    }

    private fun DataOutputStream.writeShortLe(value: Int) {
        writeByte(value and 0xff)
        writeByte((value ushr 8) and 0xff)
    }

    private fun DataOutputStream.writeIntLe(value: Int) {
        writeByte(value and 0xff)
        writeByte((value ushr 8) and 0xff)
        writeByte((value ushr 16) and 0xff)
        writeByte((value ushr 24) and 0xff)
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray =
        ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content)
                    zip.closeEntry()
                }
            }
        }.toByteArray()
}
