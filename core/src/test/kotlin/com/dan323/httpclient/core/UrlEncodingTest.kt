package com.dan323.httpclient.core

import com.dan323.httpclient.core.application.BrunoConverter
import com.dan323.httpclient.core.application.HttpFileWriter
import com.dan323.httpclient.core.application.ResponseRedactor
import com.dan323.httpclient.core.application.UrlEncoding
import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.FormField
import com.dan323.httpclient.core.domain.RequestTemplate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class UrlEncodingTest {
    /** The forms an `encodeUrl` request puts on the wire, which differ from those of `URLEncoder`. */
    @Test fun aSecretIsHiddenAsAnEncodedUrlHoldsIt() {
        val redactor = ResponseRedactor(mapOf("p@ss (1)!" to "a", "to/ken value" to "b", "key&more~x" to "c"))
        val shown = redactor.redact("/p%40ss%20(1)!?v=p%40ss%20(1)! /to/ken%20value ?k=key&more~x")
        listOf("ss%20", "ken%20value", "more~x").forEach { assertFalse(it in shown, shown) }
    }

    @Test fun aFormBodyIsWrittenAsText() {
        val written = HttpFileWriter.write(listOf(RequestTemplate(null, "POST", "http://h", body = Body.Form(listOf(FormField("a", "1"), FormField("b", "{{x}}"))))))
        assertContains(written, "a=1&b={{x}}")
    }

    @Test fun aValueWithEqualsAndAmpersandIsHiddenAsTheQueryHoldsIt() {
        val redactor = ResponseRedactor(mapOf("token=alpha&other=beta" to "v"))
        val sent = UrlEncoding.url("http://h/?q=token=alpha&other=beta")
        assertEquals("http://h/?q=token%3Dalpha&other=beta", sent)
        assertFalse("alpha" in redactor.redact(sent), redactor.redact(sent))
        assertFalse("beta" in redactor.redact("q=token%3Dalpha&other%3Dbeta"))
    }

    @Test fun aValueInAPathIsHiddenWhenAMalformedEscapeNextToItChangesTheDecoding() {
        val redactor = ResponseRedactor(mapOf("caf%C3%A9A" to "v"))
        val sent = UrlEncoding.url("http://h/caf%C3%A9Ax%E9")
        assertEquals("http://h/caf%25C3%25A9Ax%25E9", sent)
        assertFalse("caf" in redactor.redact("/caf%25C3%25A9Ax%25E9"), redactor.redact("/caf%25C3%25A9Ax%25E9"))
    }

    @Test fun aValueWithSlashesIsHiddenWhenOnlyItsFirstOrLastSegmentIsDecodedOneEscapeAtATime() {
        val value = "caf%C3%A9/m%C3%A9/tea%C3%A9"
        val redactor = ResponseRedactor(mapOf(value to "v"))
        // a malformed escape after the value spoils the last segment only
        assertEquals("http://h/caf%C3%A9/m%C3%A9/tea%25C3%25A9x%25E9", UrlEncoding.url("http://h/${value}x%E9"))
        // and one before it, the first segment only
        assertEquals("http://h/%25E9xcaf%25C3%25A9/m%C3%A9/tea%C3%A9", UrlEncoding.url("http://h/%E9x$value"))
        listOf("/caf%C3%A9/m%C3%A9/tea%25C3%25A9x%25E9", "/%25E9xcaf%25C3%25A9/m%C3%A9/tea%C3%A9").forEach {
            val shown = redactor.redact(it)
            listOf("caf", "m%C3", "tea").forEach { piece -> assertFalse(piece in shown, shown) }
        }
        assertEquals(4, UrlEncoding.pathForms(value).size)
        assertEquals(1, UrlEncoding.pathForms("abc").size)
    }

    @Test fun aQueryValueIsHiddenWhenTextBeforeItIsTheStartOfItsName() {
        val redactor = ResponseRedactor(mapOf("ey=a b&x=1 2" to "v"))
        // `k{{v}}`: the first piece `ey=a b` continues the name `k`, so the `=` stays
        val sent = UrlEncoding.url("http://h/?key=a b&x=1 2")
        assertEquals("http://h/?key=a%20b&x=1%202", sent)
        val shown = redactor.redact(sent)
        listOf("a%20b", "1%202").forEach { assertFalse(it in shown, shown) }
        // and `k={{v}}`: it is all the value, so the `=` is encoded
        val whole = redactor.redact("k=ey%3Da%20b&x=1%202")
        listOf("a%20b", "1%202").forEach { assertFalse(it in whole, whole) }
        assertEquals(2, UrlEncoding.inQueryForms("ey=a b&x=1 2").size)
        assertEquals(1, UrlEncoding.inQueryForms("abc").size)
    }

    @Test fun aMalformedSegmentIsDecodedOneEscapeAtATime() {
        assertEquals("%C3%A9xA", UrlEncoding.path("%C3%A9x%41"))
        assertEquals("%25C3%25A9x%25E9", UrlEncoding.path("%C3%A9x%E9"))
        assertEquals("a%25b", UrlEncoding.path("a%b"))
    }

    @Test fun aFormFieldNameReadsTheProcessEnvironmentLikeAValue() {
        val bru = "get {\n  url: http://h\n  body: formUrlEncoded\n}\n\nbody:form-urlencoded {\n  {{process.env.FIELD}}: {{process.env.VALUE}}\n}\n"
        val expected = "{{\$processEnv FIELD}}"
        val run = BrunoConverter.request(bru, "a", forFile = false).template.body as Body.Form
        assertEquals(FormField(expected, "{{\$processEnv VALUE}}"), run.fields.single())
        val written = BrunoConverter.request(bru, "a").template.body as Body.Text
        assertEquals("$expected={{\$processEnv VALUE}}", written.content)
    }
}
