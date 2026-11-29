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
        // ponytail: only catches patterns that match empty text; `.` or `\w` still match almost
        // every message. The slowness check and test vectors are the backstop.
        if (compiled.matcher("").find()) return "The pattern would match every message. Make it more specific."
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
