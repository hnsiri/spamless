# Patterns

How Spamless rules work, and how to contribute to the shared (community) lists in `patterns/`.

## Rule format

A list is a JSON file:

```json
{
  "version": 1,
  "rules": [
    { "action": "block", "field": "body", "pattern": "you (have )?won .{0,40}(prize|gift)", "note": "prize scam" },
    { "action": "allow", "field": "body", "pattern": "\\b(otp|verification code)\\b" }
  ]
}
```

- `action`: `"block"` or `"allow"`, in exact lowercase.
- `field`: `"body"` (the message text) or `"sender"` (the name or number the phone shows).
- `pattern`: a regular expression, always matched case-insensitively and Unicode-aware, anywhere in the
  field (a "find", not a full match). Remember to double every `\` in JSON.
- `note`: optional text saying what the rule is for. Every community rule must have one (CI checks it).

The user's own rules are stored in the same format. The app's **Whole word** box wraps a pattern as
`(^|[^\p{L}\p{M}])(?:<pattern>)($|[^\p{L}\p{M}])`, so it matches only when no letter touches it.

## How a message is judged

1. If **any allow rule** matches, the message is shown.
2. Otherwise, if any block rule matches, its notification is removed.
3. Otherwise it is shown.

Allow beats block, so an allow rule is how a list protects one-time codes, bills and orders from its own
block rules. The user's rules and every turned-on language's list are judged together, which is why each
language's vectors are also checked against all lists at once.

The filter **fails open**: an error, a timeout or anything unreadable means the message is shown.
Messages from the phone's contacts are never checked, when the messaging app marks them as contacts
(Google Messages does).

## Limits

A list is accepted only as a whole. If anything below fails, the app keeps the previous copy and shows
the error.

| Limit | Value |
|---|---|
| Download size | 256 KB |
| Rules in a list | 1000 |
| Pattern length | 300 characters (UTF-16 units, whole-word wrapper included) |
| Message text checked | first 2000 characters |
| Time for one whole check of a message | 500 ms |
| Time per stress string in the slowness check | 100 ms (a timeout is retried once) |

A pattern is rejected if it is blank, too long, doesn't compile, or matches `""`, `"a"`, `"1"` or
`"x 1"`. Patterns like `.*`, `.`, `\S+` or `\d+` would match almost every message.

On the phone, each new pattern is also run against stress strings, and one that is too slow is rejected.
While filtering, a block rule that alone takes half the time budget is disabled.

## Contributing a rule

Lists change only through pull requests that the maintainer accepts. Each language has a list and a
file of test vectors:

- `patterns/<lang>.json`: the rules (`<lang>` is an ISO 639-1 code: `en`, `fa`);
- `patterns/<lang>.tests.json`: a JSON array of
  `{ "sender": "…", "body": "…", "expect": "block" | "allow" }`.

With every rule, add vectors in your own words (never copy someone's real message):

- for a block rule, at least one message it must block;
- a near miss: a real-looking message from a bank, shop, carrier, clinic or friend that shares its words
  and must still be allowed;
- for a sender rule, also a code or bill from that same sender that must stay allowed. Only add a sender
  rule for a sender that sends nothing but ads: on Android 15 and newer, a one-time code's text is hidden
  from Spamless, so a sender rule would hide that sender's codes too.

Write patterns so that they are fast on every phone:

- **No nested quantifiers:** no quantified group that contains a quantifier or `|`, like `(a+)+` or
  `(a|b)*`. `{n}` counts as repeating when n ≥ 3.
- **At most 3 unbounded quantifiers** (`*`, `+`, `{n,}`) per pattern.
- **Bounded gaps:** use `.{0,60}`, never `.*`.
- **No unbounded quantifier at the start** of the pattern, or of a group or alternative it starts with:
  `\d+%` rescans the rest of the message from every position. Use one digit (`\d%` hides the same
  messages), or put a word or `\b` before it.
- **Not allowed:** backreferences, lookarounds and any other `(?` group except `(?:`, `\Q…\E`, a class
  inside a class, and a class starting with `]`.
- **Two signals per block rule**, for example "won" plus "gift card", or "package" plus "fee" plus a link.
  One word alone blocks real messages.

For Persian (and other non-Latin scripts), don't use `\b`, `\w`, `\d` or `\s`; Android's and iOS's regex
engines treat non-ASCII text differently there. Write `[یي]` and `[کك]` for the letters that come in
Arabic and Persian forms, `[ \u200c]?` between word parts, `[0-9۰-۹٠-٩]` for digits, and `[\s\S]{0,N}`
for a gap across lines. Short words match inside longer ones, so anchor them with `(^|[^\u0600-\u06FF])`
and prefer phrases.

**A new language** is a new file pair, plus its code in `Store.LANGUAGES`
(`android/app/src/main/kotlin/io/github/hnsiri/spamless/Store.kt`) and in the `languages` checks of
`CommunityListTest` and `CommunityVectorsDeviceTest`, which pin the exact set of lists.

## CI checks on a pull request

`CommunityListTest` (JVM) and `CommunityVectorsDeviceTest` (an Android emulator) check every list:

- it parses and passes every limit above;
- every pattern passes the lint described above and isn't slow;
- English has at least 20 rules, other languages at least 10;
- every language has at least 10 block and 10 allow vectors;
- every vector gets its expected result, with its own list and with all lists together;
- every block rule is matched by at least one of its language's block vectors;
- every rule has a note.

Run them locally with `./gradlew testDebugUnitTest` in `android/` (see
[development.md](development.md)).

## How the seed rules were made

**English (`en.json`)** was written after studying two public datasets, on a developer's machine. Neither
is committed, and every vector is written in our own words:

- *SMS Spam Collection v.1*, Almeida and Gómez Hidalgo (UCI Machine Learning Repository), free to use
  with credit;
- *SMS Phishing Dataset for Machine Learning and Pattern Recognition*, Mishra and Soni, Mendeley Data
  2022, doi:10.17632/f45bkkt8pr.1, CC BY 4.0.

The rules were checked against every non-spam message in both: **0 of 9,671 blocked**. They catch 155 of
1,874 spam messages. That's on purpose: most of the misses are 2012-era premium-rate spam, and the rules
stay conservative. The datasets' non-spam messages are personal chat, with no bank, shop or carrier
texts, which is why every block rule also has near-miss vectors.

**Persian (`fa.json`)** has no public dataset with a license that allows this use. It was made from a
privately lent SMS backup, processed only on the developer's machine: nothing from it is committed, and
the vectors are invented. Messages from contacts and sent messages blocked: 0 of 2,777 (measured with its first 16 rules).

### Re-running the false-positive check

When you add block rules, check them against real non-spam messages. Never commit the data or this test.

1. Put the non-spam messages in a text file, one per line. For the UCI file:
   `awk -F'\t' '$1=="ham"{print $2}' SMSSpamCollection > ham.txt`.
2. Save this as `android/app/src/test/kotlin/io/github/hnsiri/spamless/FalsePositiveCheck.kt`:

   ```kotlin
   package io.github.hnsiri.spamless

   import java.io.File
   import org.junit.Assert.assertEquals
   import org.junit.Test

   /** Throwaway: every non-spam message in HAM_FILE (one per line) must be allowed by all lists together. */
   class FalsePositiveCheck {
       @Test fun noHamBlocked() {
           val lists = File("../../patterns").listFiles { f -> f.name.matches(Regex("[a-z]{2}\\.json")) }!!
           val rules = CompiledRules(lists.flatMap { Rules.parseList(it.readText()) })
           val ham = File(System.getenv("HAM_FILE")).readLines().filter { it.isNotBlank() }
           val blocked = ham.filter { evaluate(rules, null, it) == Verdict.BLOCK }
           blocked.forEach(::println)
           assertEquals("blocked ${blocked.size} of ${ham.size}", 0, blocked.size)
       }
   }
   ```

3. In `android/`, run
   `HAM_FILE=/full/path/ham.txt ./gradlew testDebugUnitTest --tests '*FalsePositiveCheck' -i --rerun-tasks`
   (Gradle doesn't know about the ham file, so without `--rerun-tasks` a second run may skip the test).
   It prints each blocked message. Tighten the rule that blocked it, or, if the "non-spam" message is
   really spam, say so in the pull request.
4. Delete the file.
