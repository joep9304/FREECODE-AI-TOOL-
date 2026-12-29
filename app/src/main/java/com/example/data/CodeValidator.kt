package com.example.data

data class CodeValidationResult(
    val isValid: Boolean,
    val issues: List<String> = emptyList(),
    val looksTruncated: Boolean = false
)

data class AppValidationReport(
    val html: CodeValidationResult,
    val css: CodeValidationResult,
    val js: CodeValidationResult
) {
    val isValid: Boolean
        get() = html.isValid && css.isValid && js.isValid

    fun failingFiles(): List<String> = buildList {
        if (!html.isValid) add("index.html")
        if (!css.isValid) add("styles.css")
        if (!js.isValid) add("app.js")
    }

    fun summary(): String {
        val parts = mutableListOf<String>()
        if (!html.isValid) parts.add("index.html: ${html.issues.joinToString("; ")}")
        if (!css.isValid) parts.add("styles.css: ${css.issues.joinToString("; ")}")
        if (!js.isValid) parts.add("app.js: ${js.issues.joinToString("; ")}")
        return if (parts.isEmpty()) "All files validated" else parts.joinToString(" | ")
    }
}

object CodeValidator {

    /**
     * Strips accidental outer markdown code fences on plain-text code generation stages.
     * Should NOT be called on structured JSON schema outputs.
     */
    fun stripCodeFences(raw: String): String {
        var text = raw.trim()
        val firstFence = text.indexOf("```")
        if (firstFence in 0..2) {
            val lineEnd = text.indexOf('\n', startIndex = firstFence)
            text = if (lineEnd >= 0) {
                text.substring(lineEnd + 1)
            } else {
                ""
            }
        }
        val trimmedEnd = text.trimEnd()
        if (trimmedEnd.endsWith("```")) {
            text = trimmedEnd.removeSuffix("```").trimEnd()
        }
        return text.trim()
    }

    /**
     * Preserves 100% of [existing] and appends only the non-overlapping suffix of [continuation].
     * Never overwrites previously completed code.
     */
    fun stitchWithoutOverlap(existing: String, continuation: String): String {
        val cleanExisting = existing
        val cleanContinuation = stripCodeFences(continuation)
        if (cleanContinuation.isBlank()) return cleanExisting
        if (cleanExisting.isBlank()) return cleanContinuation

        // Exact tail/head overlap detection (up to 600 chars)
        val maxCheck = minOf(600, cleanExisting.length, cleanContinuation.length)
        for (len in maxCheck downTo 18) {
            val tail = cleanExisting.substring(cleanExisting.length - len)
            if (cleanContinuation.startsWith(tail)) {
                return cleanExisting + cleanContinuation.substring(len)
            }
        }

        // Line-based overlap detection (handles minor trailing whitespace diffs)
        val existingLines = cleanExisting.trimEnd().lines()
        val contLines = cleanContinuation.lines()
        val maxLines = minOf(12, existingLines.size, contLines.size)
        for (lineCount in maxLines downTo 1) {
            val tailLines = existingLines.takeLast(lineCount).map { it.trim() }
            val headLines = contLines.take(lineCount).map { it.trim() }
            if (tailLines.any { it.length >= 6 } && tailLines == headLines) {
                val remainder = contLines.drop(lineCount).joinToString("\n")
                return if (remainder.isBlank()) cleanExisting else "${cleanExisting.trimEnd()}\n$remainder"
            }
        }

        // Join cleanly without destroying existing formatting
        val needsNewline = !cleanExisting.endsWith("\n") &&
            !cleanExisting.endsWith(" ") &&
            !cleanContinuation.startsWith("\n") &&
            !cleanContinuation.startsWith(";") &&
            !cleanContinuation.startsWith(",") &&
            !cleanContinuation.startsWith(")") &&
            !cleanContinuation.startsWith("}") &&
            !cleanContinuation.startsWith("]")
        return if (needsNewline) {
            "$cleanExisting\n$cleanContinuation"
        } else {
            cleanExisting + cleanContinuation
        }
    }

    fun validateHtml(html: String): CodeValidationResult {
        val trimmed = html.trim()
        val issues = mutableListOf<String>()
        var truncated = false

        if (trimmed.isBlank()) {
            return CodeValidationResult(
                isValid = false,
                issues = listOf("HTML document is empty"),
                looksTruncated = true
            )
        }
        val lower = trimmed.lowercase()
        if (!lower.contains("<html") && !lower.contains("<!doctype")) {
            issues.add("missing HTML5 doctype/root tag")
        }
        if (!lower.contains("<body")) {
            issues.add("missing <body> section")
        }
        if (!lower.contains("</body>")) {
            issues.add("missing closing </body> tag")
            truncated = true
        }
        if (!lower.contains("</html>")) {
            issues.add("missing closing </html> tag")
            truncated = true
        }
        val lastOpen = trimmed.lastIndexOf('<')
        val lastClose = trimmed.lastIndexOf('>')
        if (lastOpen > lastClose) {
            issues.add("unfinished HTML tag at end of file")
            truncated = true
        }
        if (trimmed.length < 80) {
            issues.add("HTML content appears incomplete")
            truncated = true
        }

        return CodeValidationResult(
            isValid = issues.isEmpty(),
            issues = issues,
            looksTruncated = truncated
        )
    }

    fun validateCss(css: String): CodeValidationResult {
        val trimmed = css.trim()
        val issues = mutableListOf<String>()
        var truncated = false

        if (trimmed.isBlank()) {
            return CodeValidationResult(
                isValid = false,
                issues = listOf("Stylesheet is empty"),
                looksTruncated = true
            )
        }

        var braceDepth = 0
        var inComment = false
        var quote: Char? = null
        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            val next = if (i + 1 < trimmed.length) trimmed[i + 1] else '\u0000'

            if (inComment) {
                if (c == '*' && next == '/') {
                    inComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (quote != null) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == quote) quote = null
                i++
                continue
            }
            if (c == '/' && next == '*') {
                inComment = true
                i += 2
                continue
            }
            if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '{') {
                braceDepth++
            } else if (c == '}') {
                braceDepth--
                if (braceDepth < 0) {
                    issues.add("unexpected extra closing brace '}'")
                    braceDepth = 0
                }
            }
            i++
        }

        if (inComment) {
            issues.add("unclosed CSS comment /*")
            truncated = true
        }
        if (quote != null) {
            issues.add("unclosed CSS string quote")
            truncated = true
        }
        if (braceDepth > 0) {
            issues.add("$braceDepth unclosed CSS brace(s)")
            truncated = true
        }
        if (trimmed.length < 40) {
            issues.add("CSS appears incomplete")
            truncated = true
        }

        return CodeValidationResult(
            isValid = issues.isEmpty(),
            issues = issues,
            looksTruncated = truncated
        )
    }

    fun validateJs(js: String): CodeValidationResult {
        val trimmed = js.trim()
        val issues = mutableListOf<String>()
        var truncated = false

        if (trimmed.isBlank()) {
            return CodeValidationResult(
                isValid = false,
                issues = listOf("JavaScript file is empty"),
                looksTruncated = true
            )
        }

        var braceDepth = 0
        var parenDepth = 0
        var bracketDepth = 0
        var inLineComment = false
        var inBlockComment = false
        var inRegex = false
        var inRegexClass = false
        var quote: Char? = null
        val templateExprBraces = ArrayDeque<Int>()
        var lastSignificantChar = '\u0000'
        var lastWord = StringBuilder()

        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            val next = if (i + 1 < trimmed.length) trimmed[i + 1] else '\u0000'

            if (inLineComment) {
                if (c == '\n') inLineComment = false
                i++
                continue
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (inRegex) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == '[') {
                    inRegexClass = true
                } else if (c == ']') {
                    inRegexClass = false
                } else if (c == '/' && !inRegexClass) {
                    inRegex = false
                    lastSignificantChar = '/'
                } else if (c == '\n') {
                    // Recover gracefully if heuristic misidentified division
                    inRegex = false
                }
                i++
                continue
            }
            if (quote != null) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (quote == '`' && c == '$' && next == '{') {
                    templateExprBraces.addLast(braceDepth)
                    braceDepth++
                    quote = null
                    lastSignificantChar = '{'
                    lastWord.clear()
                    i += 2
                    continue
                }
                if (c == quote) {
                    quote = null
                    lastSignificantChar = c
                }
                i++
                continue
            }

            if (c == '/' && next == '/') {
                inLineComment = true
                i += 2
                continue
            }
            if (c == '/' && next == '*') {
                inBlockComment = true
                i += 2
                continue
            }
            if (c == '/') {
                val word = lastWord.toString()
                val canStartRegex = lastSignificantChar == '\u0000' ||
                    lastSignificantChar in "(=,:[!&|?{};~+-*%^<>" ||
                    word in REGEX_PRECEDING_KEYWORDS
                if (canStartRegex) {
                    inRegex = true
                    inRegexClass = false
                    i++
                    continue
                }
            }

            if (c == '"' || c == '\'' || c == '`') {
                quote = c
                lastWord.clear()
                i++
                continue
            }

            when (c) {
                '{' -> braceDepth++
                '}' -> {
                    braceDepth--
                    if (braceDepth < 0) {
                        issues.add("unexpected extra closing brace '}'")
                        braceDepth = 0
                    } else if (templateExprBraces.isNotEmpty() && braceDepth == templateExprBraces.last()) {
                        templateExprBraces.removeLast()
                        quote = '`'
                        lastSignificantChar = '}'
                        lastWord.clear()
                        i++
                        continue
                    }
                }
                '(' -> parenDepth++
                ')' -> {
                    parenDepth--
                    if (parenDepth < 0) {
                        issues.add("unexpected extra closing parenthesis ')'")
                        parenDepth = 0
                    }
                }
                '[' -> bracketDepth++
                ']' -> {
                    bracketDepth--
                    if (bracketDepth < 0) {
                        issues.add("unexpected extra closing bracket ']'")
                        bracketDepth = 0
                    }
                }
            }

            if (c.isLetterOrDigit() || c == '_' || c == '$') {
                lastWord.append(c)
            } else if (!c.isWhitespace()) {
                lastWord.clear()
            }
            if (!c.isWhitespace()) {
                lastSignificantChar = c
            }
            i++
        }

        if (inBlockComment) {
            issues.add("unclosed JS block comment /*")
            truncated = true
        }
        if (quote != null) {
            issues.add("unclosed JS string literal ($quote)")
            truncated = true
        }
        if (braceDepth > 0) {
            issues.add("$braceDepth unclosed '{' brace(s)")
            truncated = true
        }
        if (parenDepth > 0) {
            issues.add("$parenDepth unclosed '(' parenthesis")
            truncated = true
        }
        if (bracketDepth > 0) {
            issues.add("$bracketDepth unclosed '[' bracket(s)")
            truncated = true
        }
        if (trimmed.length < 40) {
            issues.add("JavaScript appears incomplete")
            truncated = true
        }

        return CodeValidationResult(
            isValid = issues.isEmpty(),
            issues = issues,
            looksTruncated = truncated
        )
    }

    fun validateApp(
        indexHtml: String,
        stylesCss: String,
        appJs: String
    ): AppValidationReport = AppValidationReport(
        html = validateHtml(indexHtml),
        css = validateCss(stylesCss),
        js = validateJs(appJs)
    )

    private val REGEX_PRECEDING_KEYWORDS = setOf(
        "return", "case", "throw", "typeof", "void", "delete", "in", "instanceof", "of", "new", "else"
    )
}
