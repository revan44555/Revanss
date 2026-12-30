package com.revanss.app.analysis

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter
import java.util.concurrent.CancellationException
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.InputSource

class SafeXmlSerializerTest {
    @Test
    fun escapesTextAndAttributesAndEmitsWellFormedXml() {
        val writer = StringWriter()
        SafeXmlSerializer().apply {
            setOutput(writer)
            setPrefix("", "urn:test")
            startDocument("UTF-8", true)
            startTag("urn:test", "root").attribute("", "value", "\"<&")
            startTag("urn:test", "text").text("A & B < C > D ' \"")
            endTag("urn:test", "text")
            endTag("urn:test", "root")
            endDocument()
            flush()
        }
        val xml = writer.toString()
        assertTrue(xml.contains("value=\"&quot;&lt;&amp;\""))
        assertTrue(xml.contains("A &amp; B &lt; C &gt; D ' \""))
        SAXParserFactory.newInstance().newSAXParser().parse(InputSource(xml.reader()), org.xml.sax.helpers.DefaultHandler())
    }

    @Test
    fun rejectsXml10ControlCharactersAndUnpairedSurrogates() {
        val writer = StringWriter()
        val serializer = SafeXmlSerializer().apply {
            setOutput(writer)
            startDocument("UTF-8", true)
            startTag("", "root")
        }
        assertTrue(runCatching { serializer.text("bad\u0001") }.isFailure)
        assertTrue(runCatching { serializer.text("bad\uD800") }.isFailure)
    }

    @Test
    fun rejectsNamespacePrefixReuse() {
        val serializer = SafeXmlSerializer()
        serializer.setPrefix("p", "urn:first")
        assertTrue(runCatching { serializer.setPrefix("p", "urn:second") }.isFailure)
    }
}
