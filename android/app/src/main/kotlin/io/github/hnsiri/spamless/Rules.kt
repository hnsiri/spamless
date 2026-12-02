package io.github.hnsiri.spamless

import org.json.JSONArray
import org.json.JSONObject
import java.util.regex.Pattern

enum class Action { BLOCK, ALLOW }
enum class Field { SENDER, BODY }

data class Rule(val action: Action, val field: Field, val pattern: String, val note: String? = null)

class RuleListException(message: String) : Exception(message)

object Rules {
    const val MAX_BYTES = 262_144
    const val MAX_RULES = 1000
    const val MAX_PATTERN = 300
    const val MAX_BODY = 2000
    const val FLAGS = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    private val PROBES = listOf("", "a", "1", "x 1")

    /** Returns null if the rule is usable, otherwise a reason to show the user. */
    fun validate(rule: Rule): String? {
        val p = rule.pattern
        if (p.isBlank()) return "The pattern is empty."
        if (p.length > MAX_PATTERN) return "The pattern is longer than $MAX_PATTERN characters."
        val compiled = try {
            Pattern.compile(p, FLAGS)
        } catch (e: Exception) {
            return "The pattern has a mistake. Check its brackets and symbols."
        }
        // Empty text, or a lone letter, digit or "word number" (what `.`, `\S+`, `\d+` or a link-only share
        // suggestion match). ponytail: probes only; the slowness check and test vectors are the backstop.
        if (PROBES.any { compiled.matcher(it).find() }) return "The pattern would match every message. Make it more specific."
        return null
    }

    /** Parses and validates a whole list; any problem rejects the whole list. */
    fun parseList(json: String): List<Rule> {
        if (json.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw RuleListException("The list is larger than 256 KB.")
        val notAList = "This isn't a rule list. The file may be an error page or incomplete."
        val array = try {
            JSONObject(json).getJSONArray("rules")
        } catch (e: Exception) {
            throw RuleListException(notAList)
        } catch (e: StackOverflowError) {
            // Android's org.json recurses with no depth limit, so deeply nested brackets overflow.
            throw RuleListException(notAList)
        }
        if (array.length() > MAX_RULES) throw RuleListException("The list has more than $MAX_RULES rules.")
        return (0 until array.length()).map { i ->
            val n = i + 1
            val rule = try {
                parseRule(array.opt(i))
            } catch (e: IllegalArgumentException) {
                throw RuleListException("Rule $n: ${e.message}")
            }
            validate(rule)?.let { throw RuleListException("Rule $n: $it") }
            rule
        }
    }

    fun toJson(rules: List<Rule>): String {
        val array = JSONArray()
        for (r in rules) {
            val o = JSONObject()
                .put("action", r.action.name.lowercase())
                .put("field", r.field.name.lowercase())
                .put("pattern", r.pattern)
            if (r.note != null) o.put("note", r.note)
            array.put(o)
        }
        return JSONObject().put("version", 1).put("rules", array).toString()
    }

    // Exact lowercase strings only, the same as the iOS decoder.
    private fun parseRule(item: Any?): Rule {
        val o = item as? JSONObject ?: throw IllegalArgumentException("This isn't a rule.")
        val action = when (o.opt("action") as? String) {
            "block" -> Action.BLOCK
            "allow" -> Action.ALLOW
            else -> throw IllegalArgumentException("The action must be \"block\" or \"allow\".")
        }
        val field = when (o.opt("field") as? String) {
            "sender" -> Field.SENDER
            "body" -> Field.BODY
            else -> throw IllegalArgumentException("The field must be \"sender\" or \"body\".")
        }
        val pattern = o.opt("pattern") as? String
            ?: throw IllegalArgumentException("The pattern is missing.")
        val note = if (o.isNull("note")) null
            else o.opt("note") as? String ?: throw IllegalArgumentException("The note must be text.")
        return Rule(action, field, pattern, note)
    }
}

// Whole word: no letter or mark may touch the match on either side. \b can't do this in Persian.
const val WHOLE_WORD_START = "(^|[^\\p{L}\\p{M}])(?:"
const val WHOLE_WORD_END = ")($|[^\\p{L}\\p{M}])"

fun wholeWord(pattern: String): String = WHOLE_WORD_START + pattern + WHOLE_WORD_END

private val LINK = Regex("(?i)(https?://|www\\.)\\S+")
private const val SPECIAL = "\\.^$|?*+()[]{}"

/** How Add turns the typed text into a pattern. */
enum class Match { CONTAINS, WHOLE_WORD, PATTERN }

const val TEXT_EMPTY = "The text is empty."
const val TEXT_TOO_LONG = "The text is too long. Make it shorter."

/** Every regex character gets a `\`, not `\Q…\E`, so [describe] can undo it (and ICU reads it the same). */
private fun escape(text: String) = buildString { for (c in text) { if (c in SPECIAL) append('\\'); append(c) } }

/** The text back from an [escape]d pattern, or null if the pattern is anything else. */
private fun unescape(pattern: String): String? {
    val out = StringBuilder()
    var i = 0
    while (i < pattern.length) {
        var c = pattern[i]
        if (c == '\\') {
            c = pattern.getOrNull(++i)?.takeIf { it in SPECIAL } ?: return null
        } else if (c in SPECIAL) return null
        out.append(c)
        i++
    }
    return out.toString()
}

fun buildPattern(text: String, match: Match): String = when (match) {
    Match.CONTAINS -> escape(text)
    Match.WHOLE_WORD -> wholeWord(escape(text))
    Match.PATTERN -> text
}

/** For display: a Contains or Whole word pattern gives back its text; anything else is PATTERN and the pattern. */
fun describe(pattern: String): Pair<Match, String> {
    if (pattern.startsWith(WHOLE_WORD_START) && pattern.endsWith(WHOLE_WORD_END) &&
        pattern.length >= WHOLE_WORD_START.length + WHOLE_WORD_END.length) {
        unescape(pattern.removeSurrounding(WHOLE_WORD_START, WHOLE_WORD_END))?.let { return Match.WHOLE_WORD to it }
    }
    return unescape(pattern)?.let { Match.CONTAINS to it } ?: (Match.PATTERN to pattern)
}

/** The rule Add would save, or why not. The text is trimmed; Pattern is validated as typed, the others as built. */
fun ruleFromInput(text: String, match: Match, action: Action, field: Field): Pair<Rule?, String?> {
    val t = text.trim()
    if (match != Match.PATTERN) {
        if (t.isEmpty()) return null to TEXT_EMPTY
        if (buildPattern(t, match).length > Rules.MAX_PATTERN) return null to TEXT_TOO_LONG
    }
    val rule = Rule(action, field, buildPattern(t, match))
    return Rules.validate(rule)?.let { null to it } ?: (rule to null)
}
// Only what JDK `\s` matches; other spaces (e.g. no-break) stay literal so the pattern still matches its text.
private const val SPACES = " \t\n\u000B\u000C\r"

/**
 * A block pattern suggested from a shared message: regex characters escaped, links → `\S+`, ASCII digit runs →
 * `\d+`, whitespace runs other than one space → `\s+`. Capped at [Rules.MAX_PATTERN] on a token boundary.
 */
fun suggestPattern(text: String): String {
    val s = text.trim().take(Rules.MAX_BODY)
    val out = StringBuilder()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        var end = i + 1
        val token = LINK.matchAt(s, i)?.let { end = it.range.last + 1; "\\S+" } ?: when {
            c in '0'..'9' -> { while (end < s.length && s[end] in '0'..'9') end++; "\\d+" }
            c in SPACES -> { while (end < s.length && s[end] in SPACES) end++; if (end - i == 1 && c == ' ') " " else "\\s+" }
            c in SPECIAL -> "\\$c"
            // ponytail: other scripts' digits stay literal, so a new amount in them won't match
            else -> { if (c.isHighSurrogate() && end < s.length && s[end].isLowSurrogate()) end++; s.substring(i, end) }
        }
        if (out.length + token.length > Rules.MAX_PATTERN) break
        out.append(token)
        i = end
    }
    return out.toString().trimEnd()
}
