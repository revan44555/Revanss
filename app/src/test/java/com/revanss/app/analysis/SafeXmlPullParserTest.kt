package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class SafeXmlPullParserTest {
    @Test
    fun readsNamespaceAttributesAndText() {
        val parser = SafeXmlPullParser().apply {
            setInput(StringReader("""<x:root xmlns:x="urn:test" version="1"><x:item id="a">A &amp; B</x:item></x:root>"""))
        }
        var event = parser.eventType
        while (event != SafeXmlPullParser.START_TAG && event != SafeXmlPullParser.END_DOCUMENT) {
            event = parser.nextToken()
        }
        assertEquals("root", parser.name)
        assertEquals("urn:test", parser.namespace)
        assertEquals("1", parser.getAttributeValue(null, "version"))

        while (event != SafeXmlPullParser.START_TAG || parser.name != "item") event = parser.nextToken()
        assertEquals("a", parser.getAttributeValue(null, "id"))
        var text = ""
        while (true) {
            event = parser.nextToken()
            if (event == SafeXmlPullParser.TEXT) text += parser.text.orEmpty()
            if (event == SafeXmlPullParser.END_TAG && parser.name == "item") break
        }
        assertEquals("A & B", text)
    }

    @Test
    fun rejectsDoctypeAndExternalEntities() {
        val xml = """<!DOCTYPE root [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><root>&xxe;</root>"""
        val failure = runCatching {
            SafeXmlPullParser().setInput(StringReader(xml))
        }.exceptionOrNull()
        assertTrue(failure != null)
    }

    @Test
    fun rejectsLowercaseDoctypeDeclaration() {
        val failure = runCatching {
            SafeXmlPullParser().setInput(StringReader("<!doctype root><root/>"))
        }.exceptionOrNull()
        assertTrue(failure != null)
    }

    @Test
    fun missingAttributeReturnsNull() {
        val parser = SafeXmlPullParser().apply { setInput(StringReader("<root/>")) }
        while (parser.nextToken() != SafeXmlPullParser.START_TAG) Unit
        assertNull(parser.getAttributeValue(null, "missing"))
    }
}
