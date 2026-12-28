package com.dan323.httpclient.core

import com.dan323.httpclient.core.application.DynamicVariables
import com.dan323.httpclient.core.application.InvalidDynamicVariableException
import com.dan323.httpclient.core.application.VariableResolver
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DateTimeVariablesTest {
    private fun r(text: String, now: String = "2026-03-08T22:05:09.007Z", zone: String = "Europe/Madrid"): String {
        val dynamic = DynamicVariables(clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC), localZone = ZoneId.of(zone))
        return VariableResolver.resolve(text, emptyMap(), dynamic = dynamic)
    }

    private fun invalid(text: String) = assertFailsWith<InvalidDynamicVariableException> { r(text) }.message!!

    @Test fun namedFormatsInUtc() {
        assertEquals("2026-03-08T22:05:09.007Z", r("{{\$datetime iso8601}}"))
        assertEquals("2026-03-08T22:05:09.000Z", r("{{\$datetime iso8601}}", now = "2026-03-08T22:05:09Z"))
        assertEquals("Sun, 08 Mar 2026 22:05:09 GMT", r("{{\$datetime rfc1123}}"))
    }

    @Test fun namedFormatsInLocalTime() {
        assertEquals("2026-03-08T23:05:09+01:00", r("{{\$localDatetime iso8601}}"))
        assertEquals("Sun, 08 Mar 2026 23:05:09 +0100", r("{{\$localDatetime rfc1123}}"))
        assertEquals("2026-03-08T18:35:09-03:30", r("{{\$localDatetime iso8601}}", now = "2026-03-08T22:05:09Z", zone = "-03:30"))
        assertEquals("2026-03-08T22:05:09+00:00", r("{{\$localDatetime iso8601}}", zone = "UTC"))
    }

    @Test fun customFormats() {
        assertEquals("2026-03-08 08-03-26", r("{{\$datetime 'YYYY-MM-DD'}} {{\$datetime \"DD-MM-YY\"}}"))
        assertEquals("8/3 Mar March 0 Su Sun Sunday", r("{{\$datetime 'D/M MMM MMMM d dd ddd dddd'}}"))
        assertEquals("22 22 10 10 pm PM 5 05 9 09 007", r("{{\$datetime 'H HH h hh a A m mm s ss SSS'}}"))
        assertEquals("12 am AM 0", r("{{\$datetime 'h a A H'}}", now = "2026-03-08T00:00:00Z"))
        assertEquals("12 pm PM", r("{{\$datetime 'hh a A'}}", now = "2026-03-08T12:00:00Z"))
        assertEquals("+00:00 +0000 +01:00", r("{{\$datetime 'Z ZZ'}} {{\$localDatetime 'Z'}}"))
        assertEquals("20260308T220509Z day 8", r("{{\$datetime 'YYYYMMDDTHHmmss[Z] [day] D'}}"))
    }

    @Test fun offsets() {
        assertEquals("2026-03-09", r("{{\$datetime 'YYYY-MM-DD' 1 d}}"))
        assertEquals("2025-03-08T22:05:09.007Z", r("{{\$datetime iso8601 -1 y}}"))
        assertEquals("2026-02-28", r("{{\$datetime 'YYYY-MM-DD' -1 M}}", now = "2026-03-31T10:00:00Z"))
        // Clocks go forward in Madrid on 2026-03-29: a day keeps the local time, 24 hours do not.
        val eve = "2026-03-28T12:00:00Z"
        assertEquals("2026-03-29T13:00:00+02:00", r("{{\$localDatetime iso8601 1 d}}", now = eve))
        assertEquals("2026-03-29T14:00:00+02:00", r("{{\$localDatetime iso8601 24 h}}", now = eve))
    }

    @Test fun wrongFormatsFailInsteadOfBeingSent() {
        for (text in listOf("{{\$datetime}}", "{{\$localDatetime}}", "{{\$datetime YYYY-MM-DD}}", "{{\$datetime iso}}", "{{\$datetime ''}}", "{{\$datetime 'YYYY}}")) {
            assertTrue(invalid(text).contains("quoted format"), text)
        }
        assertTrue(invalid("{{\$datetime 'yyyy-MM-dd'}}").contains("'y' has no meaning"))
        assertTrue(invalid("{{\$datetime 'YYY'}}").contains("'Y' has no meaning"))
        assertTrue(invalid("{{\$datetime iso8601 tomorrow}}").contains("offset must look like"))
        assertTrue(invalid("{{\$datetime iso8601 1 Q}}").contains("unknown offset unit"))
    }
}
