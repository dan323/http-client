package com.dan323.httpclient.core

import com.dan323.httpclient.core.application.BrunoConverter
import com.dan323.httpclient.core.application.BrunoLosses
import com.dan323.httpclient.core.application.BrunoRunPlan
import com.dan323.httpclient.core.application.BrunoRunRequest
import com.dan323.httpclient.core.application.BrunoSettings
import com.dan323.httpclient.core.domain.Body
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrunoRunPlanTest {
    private fun bru(url: String, extra: String = "", auth: String = "none", body: String = "none") =
        "meta {\n  name: A b\n  seq: 1\n}\n\nget {\n  url: $url\n  body: $body\n  auth: $auth\n}\n\n$extra"

    private fun block(name: String, content: String) = "$name {\n  $content\n}\n\n"

    private fun request(name: String, url: String, extra: String = "", auth: String = "none", inherited: BrunoSettings = BrunoSettings()) =
        BrunoRunRequest(name, name, BrunoConverter.request(bru(url, extra, auth), name, inherited = inherited, forFile = false))

    private fun plan(vararg requests: BrunoRunRequest, partial: Boolean = false, given: Set<String> = emptySet()) =
        BrunoRunPlan.plan(requests.toList(), partial, given)

    @Test fun aPreRequestScriptStopsTheRequestUnlessPartial() {
        val r = request("a", "http://h", block("script:pre-request", "req.setHeader('a', 'b')"))
        assertContains(assertNotNull(plan(r).single().blocked), "script:pre-request")
        val partial = plan(r, partial = true).single()
        assertNull(partial.blocked)
        assertTrue(partial.warnings.any { "script:pre-request" in it })
    }

    @Test fun testsAreSentButCountAsNotRunUnlessPartial() {
        val r = request("a", "http://h", block("tests", "test('x', () => {})"))
        val step = plan(r).single()
        assertNull(step.blocked)
        assertContains(assertNotNull(step.unchecked), "tests")
        assertNull(plan(r, partial = true).single().unchecked)
    }

    @Test fun aLaterRequestUsingAValueALeftOutScriptSetsIsNotSent() {
        val login = request("login", "http://h", block("script:post-response", "bru.setEnvVar(\"token\", res.body.token)"))
        val steps = plan(login, request("uses", "http://h/{{token}}"), request("other", "http://h/{{host}}"))
        assertNull(steps[0].blocked)
        assertContains(assertNotNull(steps[1].blocked), "{{token}}")
        assertNull(steps[2].blocked)
    }

    @Test fun aGivenVariableIsNeverStale() {
        val login = request("login", "http://h", block("vars:post-response", "token: res.body.token"))
        val uses = request("uses", "http://h/{{token}}")
        assertNull(plan(login, uses, given = setOf("token"))[1].blocked)
        assertNotNull(plan(login, uses)[1].blocked)
        val partial = plan(login, uses, partial = true)[1]
        assertNull(partial.blocked)
        assertTrue(partial.warnings.any { "{{token}}" in it })
    }

    @Test fun staleValuesAreFollowedThroughOtherVariables() {
        val login = request("login", "http://h", block("vars:post-response", "token: res.body.token"))
        val uses = request("uses", "http://h/{{header}}", block("vars:pre-request", "header: Bearer {{token}}"))
        assertContains(assertNotNull(plan(login, uses)[1].blocked), "{{token}}")
    }

    @Test fun aScriptThatCannotBeReadMakesEveryVariableStaleButNotDynamicOnes() {
        val first = request("first", "http://h", block("tests", "bru.setVar(name, 1)"))
        val steps = plan(first, request("uses", "http://h/{{host}}"), request("fixed", "http://h/{{\$uuid}}"))
        assertNotNull(steps[1].blocked)
        assertNull(steps[2].blocked)
    }

    @Test fun whichVariablesAScriptSets() {
        assertEquals(setOf("a", "b"), BrunoLosses.ofScript("bru.setVar('a', 1); bru.setEnvVar( \"b\" , bru.getVar('c'))").sets)
        assertTrue(!BrunoLosses.ofScript("expect(res.status).to.equal(bru.getEnvVar('x'))").setsUnknown)
        for (script in listOf("bru.setVar(`a`, 1)", "const x = bru", "bru.setGlobalEnvVar('a', 1)", "require('./x')", "eval(s)", "bru['setVar']('a', 1)",
            "\\u0062ru.setVar('a', 1)", "globalThis['b' + 'ru'].setVar('a', 1)", "new Function('x')()", "this.bru.setVar('a', 1)")) {
            assertTrue(BrunoLosses.ofScript(script).setsUnknown, script)
        }
    }

    @Test fun inheritedSettingsCarryWhatTheyLose() {
        val collection = BrunoConverter.settings("auth {\n  mode: oauth2\n}\n\ntests {\n  x\n}\n")
        val inherits = request("a", "http://h", auth = "inherit", inherited = collection)
        val own = request("b", "http://h", inherited = collection)
        assertContains(assertNotNull(plan(inherits).single().blocked), "oauth2")
        assertNull(plan(own).single().blocked)
        assertNotNull(plan(own).single().unchecked)
        // a folder with authentication of its own replaces the one that cannot be applied
        val folder = BrunoConverter.settings("auth {\n  mode: bearer\n}\n\nauth:bearer {\n  token: t\n}\n")
        assertNull(plan(request("c", "http://h", auth = "inherit", inherited = collection.then(folder))).single().blocked)
    }

    @Test fun aRunKeepsWhatOnlyAHttpFileCannotHold() {
        val text = bru("http://h", block("body:text", "###\n  < x"), body = "text")
        assertNull(BrunoConverter.request(text, "a").template.body)
        val run = BrunoConverter.request(text, "a", forFile = false)
        assertEquals(Body.Text("###\n< x"), run.template.body)
        assertEquals("A b", run.name)
        assertNull(plan(BrunoRunRequest("a", "a", run)).single().blocked)
    }

    @Test fun aRequestWithoutUrlIsNeverSent() {
        val r = request("a", "")
        assertNotNull(plan(r, partial = true).single().blocked)
    }
}
