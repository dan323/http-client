package com.dan323.httpclient.core

import com.dan323.httpclient.core.application.HttpFileWriter
import com.dan323.httpclient.core.application.ResponseRedactor
import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.FormField
import com.dan323.httpclient.core.domain.RequestTemplate
import kotlin.test.Test
import kotlin.test.assertContains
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
}
