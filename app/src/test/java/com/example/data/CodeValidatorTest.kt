package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeValidatorTest {

    @Test
    fun validateHtml_detectsTruncation() {
        val truncated = "<!DOCTYPE html><html><head><title>Test</title></head><body><div class=\"app\"><h1>Hi"
        val res = CodeValidator.validateHtml(truncated)
        assertFalse(res.isValid)
        assertTrue(res.looksTruncated)
    }

    @Test
    fun validateHtml_acceptsCompleteDocument() {
        val complete = """
            <!DOCTYPE html>
            <html lang="en">
            <head><meta charset="utf-8"><link rel="stylesheet" href="styles.css"></head>
            <body><main id="app"><h1>Ready</h1></main><script src="app.js" defer></script></body>
            </html>
        """.trimIndent()
        val res = CodeValidator.validateHtml(complete)
        assertTrue(res.issues.joinToString(), res.isValid)
    }

    @Test
    fun validateCss_detectsUnclosedBraceAndAcceptsBalanced() {
        assertTrue(CodeValidator.validateCss("body { color: #fff; background: #000; } .btn { padding: 12px;").looksTruncated)
        val good = "/* theme */ body { color: #fff; background: #000; } .btn { padding: 12px; content: '}'; }"
        assertTrue(CodeValidator.validateCss(good).isValid)
    }

    @Test
    fun validateJs_handlesRegexAndTemplateLiteralsAndDetectsTruncation() {
        val good = """
            function slugify(s) {
                return s.toLowerCase().replace(/[^a-z0-9]+/g, '-');
            }
            const label = `Hello ${'$'}{slugify("My App")}!`;
            const ratio = (10 + 2) / 3;
            console.log(label, ratio);
        """.trimIndent()
        assertTrue(CodeValidator.validateJs(good).issues.joinToString(), CodeValidator.validateJs(good).isValid)

        val truncated = "function init() { const list = [1, 2, 3]; if (list.length > 0) { render(list);"
        val res = CodeValidator.validateJs(truncated)
        assertFalse(res.isValid)
        assertTrue(res.looksTruncated)
    }

    @Test
    fun stitchWithoutOverlap_preservesExistingAndDeduplicatesTail() {
        val existing = "function add(a, b) {\n  return a + b;\n}\nfunction sub(a, b) {"
        val continuation = "```js\nfunction sub(a, b) {\n  return a - b;\n}\n```"
        val merged = CodeValidator.stitchWithoutOverlap(existing, continuation)
        assertEquals("function add(a, b) {\n  return a + b;\n}\nfunction sub(a, b) {\n  return a - b;\n}", merged)
    }
}
