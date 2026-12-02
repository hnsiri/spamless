# Spamless SMS: working rules

Spamless SMS is a free, open-source, offline SMS spam filter.
- **Android:** it hides spam notifications and counts them.
- **iOS:** it files spam from unknown senders under Junk.

Rules are the user's own plus a community list downloaded from this repo. Nothing ever leaves the phone.
- Design (the why and the decisions): `docs/superpowers/specs/2026-11-29-sms-spam-filter-design.md`
- Plan (the tasks): `docs/superpowers/plans/2026-11-29-spamless.md`
- Machine-specific paths (SDK, emulator): `CLAUDE.local.md` (not committed)

## One task per session

1. **Read** this file, then the spec, then **only the first unchecked task** in the plan, plus the
   Global Constraints and Review Focus. Do that one task, nothing more.
2. **Build it** with these skills, each at its stage:

   | Stage | Skill |
   |---|---|
   | Running the task | `superpowers:executing-plans` (for this one task only) |
   | Writing any logic | `superpowers:test-driven-development`: failing test first, then the code |
   | A failure you don't understand | `superpowers:systematic-debugging`, before changing code |
   | Screens and the logo | `ui-ux-pro-max:ui-ux-pro-max`, `ui-ux-pro-max:brand`, `design:accessibility-review` |
   | Any text users read (UI, README) | `design:ux-copy`, `marketing-skills:copy-editing` |
   | Network or regex-safety code | `security-review` |
   | Before saying "done" | `superpowers:verification-before-completion`: run the task's commands and read the output |

3. **Review:** dispatch a **fresh** review agent with the prompt below. It must not be the session that
   wrote the code. For tasks with error handling (time limits, fetch, the listener), also dispatch a
   `pr-review-toolkit:silent-failure-hunter` agent. Run `ponytail:ponytail-review` on the diff. Fix the
   must-fix findings, rerun the tests, and note in the commit why any finding was rejected.
4. **Record:**
   - Add the lessons that a future session could repeat as a mistake to **Lessons** below: one line
     each, dated, with the task number.
   - Tick the task's checkboxes in the plan.
   - If a decision changed, update the spec.
5. **Commit and push** (see Git). Then tell the owner what was done, what they need to test on a phone
   (if anything), and the next task.

### Review agent prompt

```
You are reviewing Task <N> of the Spamless SMS plan. You did not write this code; be skeptical.
Read CLAUDE.md, the spec (docs/superpowers/specs/2026-11-29-sms-spam-filter-design.md), the Task <N>
section and the Global Constraints of the plan (docs/superpowers/plans/2026-11-29-spamless.md), and the
diff: `git diff <base-commit>..HEAD`.
Report findings on:
1. Completeness: is everything Task <N> asks for there, with the exact names, values and limits?
2. Tests: would each test fail if the logic broke? Was any test, vector or limit weakened to pass?
3. Decisions: are the choices and their reasons sound and consistent with the spec? Flag decisions
   made that are not written down in the spec or plan.
4. Simplicity: what could be deleted, or done with less code or no dependency?
5. Safety: fail-open on every error, no network except the user-tapped Update, no message content
   stored, release APK size.
Format: one line per finding: [must-fix|should-fix|note] file:line: what, and why.
Say "no findings" if there are none.
```

## Rules

- **Keep it simple:**
  - no dependencies the plan doesn't list;
  - no abstractions with one user;
  - smallest working change;
  - mark a deliberate shortcut with a `ponytail:` comment that names its limit.
- **Tests:**
  - one small test for each piece of non-trivial logic, written before the code;
  - pure logic goes in JVM / `swift test` tests; Android-specific code goes in instrumented tests;
  - never weaken a test, a vector or a limit to make it pass; fix the code or the rules instead.
- **Fail open:** any error, timeout or unreadable input means the message is **allowed**.
- **Privacy:** the only network request is the user-tapped Update (HTTPS). Never store, log or print
  message content. Android stores only a count.
- **Small app:** zero runtime dependencies; release APK ≤ 1 MB (CI checks it); R8 on.
- **UI:**
  - Android uses its built-in Material theme and widgets (`Theme.DeviceDefault`), not Material
    Components or Compose, because those cost more than 1 MB;
  - iOS uses SwiftUI;
  - text goes in resources, in plain English.
- **Docs:** `README.md` is for non-technical phone users: what it does, how it works, how to install.
  Anything technical goes in `docs/`.
- **Git:**
  - commits are authored by the owner's git identity. **Never** add `Co-Authored-By`, session links or
    any Claude attribution;
  - keep "Claude" out of pushed files, except this file;
  - ask the owner before pushing a tag or creating a release.

## Commands

- Android (run in `android/`):
  - JVM tests: `./gradlew testDebugUnitTest`
  - debug APK: `./gradlew assembleDebug`
  - instrumented tests (emulator or phone connected): `./gradlew connectedDebugAndroidTest`
- iOS: no Mac here. `swift test --package-path ios/Matcher` and the Xcode build run on the macOS CI
  runner. Push, then `gh run watch`.
- CI: `gh run list`, `gh run watch`, `gh run view --log-failed`.

## Lessons

- 2026-11-29 (planning): JDK 21 makes `(a+)+b` and `(\w+\s?)+$` fast, but `a*a*a*a*b` on 250 `a`s
  takes > 3 s. Use the latter to test slowness detection on the JVM, and re-check on ICU.
- 2026-11-29 (planning): Android's `java.util.regex` is ICU in native code, so a running match can't be
  interrupted. The time limit gives up waiting and disables the rule.
- 2026-11-29 (planning): SideStore/AltStore rewrite App Group IDs with a team suffix. Obsolete since
  2026-12-02: iOS ships on the App Store with a paid account, which uses `group.io.github.hnsiri.spamless`
  as is.
- 2026-11-29 (planning): Android 13+ blocks notification access for browser-installed APKs until
  "Allow restricted settings" is used. Every install guide must mention it.
- 2026-11-29 (Task 1): the new cmdline-tools (Android CLI) name packages `platforms;android-37.0`. On the
  NTFS SDK drive, the install crashes during temp cleanup after unpacking; check `--list_installed`.
- 2026-11-29 (Task 1): `./gradlew` reuses a daemon started by a downloaded Gradle. Kill it before
  deleting that download, or the build fails with `NoSuchFileException` in the deleted folder.
- 2026-11-29 (Task 1): targetSdk 37 forces edge-to-edge on Android 15+, so the Task 7 screen must
  handle window insets.
- 2026-11-29 (Task 2): Android's `org.json` differs from the JVM test jar: no nesting limit
  (`StackOverflowError`, an `Error`), comments and trailing text accepted, `optString` returns `""`/`"null"`.
  Catch `StackOverflowError` too, and read values with `opt(k) as? String`.
- 2026-11-29 (Task 2): `matcher("").find()` misses patterns like `.` or `\w`, which still match almost every
  message. Don't widen it; the slowness check and vectors are the backstop.
- 2026-11-29 (Task 2): the `security-review` skill diffs against `origin/HEAD`, which isn't set here. Run
  `git remote set-head origin -a` once, and run the review before pushing (the diff is empty after).
- 2026-11-29 (Task 3): a JDK regex stack overflow depends on JIT warm-up: `(a|1| |b)*x` on 2000 chars
  overflows cold but not after ~15 runs, so tests pass or fail by order. `((((a|b)|c)|d)|e)*x` always
  overflows. Run a new timing or crash test several times with `--rerun-tasks`.
- 2026-11-29 (Task 3): orphaned slow matches keep running in the test JVM and steal CPU from later timing
  tests. Make slow inputs just over budget (`a*a*a*a*b` on 140 `a`s is ~2 s; on 300 it's ~2 min).
- 2026-11-29 (Task 3): on timeout, the rule running at that moment isn't always the slow one (cold start,
  many rules). Blame only a rule that alone ran half the budget, or a fast allow rule gets disabled.
- 2026-11-29 (Task 4): JVM tests read `../../patterns`, which Gradle didn't know about, so editing
  `community.json` left `testDebugUnitTest` UP-TO-DATE (a 1 s "pass" that ran nothing). `build.gradle.kts`
  now declares it with `inputs.dir`. A test that reads a file outside `src/` needs the same.
- 2026-11-29 (Task 4): the public SMS datasets (UCI 2012, Mendeley 2022) are mostly UK premium-rate spam,
  so the catch rate on them says little about modern smishing. Their "ham" is personal chat, with no
  bank, retailer, carrier or clinic texts: 0 dataset false positives still let 15 real-looking messages
  be blocked. For every block rule, write a near-miss allow vector that a real business would send.
- 2026-11-29 (Task 4): over half of Persian SMS use Arabic ي/ك, and many use ZWNJ and Persian or
  Arabic-Indic digits. Write `[یي]`, `[کك]`, `[ \u200c]?` and `[0-9۰-۹٠-٩]`, and pin each with a vector.
- 2026-11-29 (Task 4): the ad opt-out tag `لغو۱۱` is also on power and gas bills and order notices. It
  marks an ad only together with an ad word.
- 2026-11-29 (Task 4): phrases repeated across senders still held names (businesses greet the phone's
  owner by name). From private messages, drop contact names and words next to گرامی/آقای/خانم/عزیز
  before printing anything. Also split on every whitespace (a name can follow a line break) and expect
  names glued to the word before them; anonymizing free text is never complete.
- 2026-11-29 (Task 4): with no `\b` in Persian rules, a short ad word matches inside longer words: «تور»
  inside «فاکتور» and «موتور», «اقساط» in installment reminders, «پرواز» in ticket confirmations. Anchor short
  words with `(^|[^\u0600-\u06FF])`, prefer phrases, and add a near-miss allow vector for each.
- 2026-12-01 (Task 5): Google Messages re-posts every open conversation's notification when any SMS
  arrives, so per-posting logic runs many times per message. Key anything counted on the message's
  own time, and run the listener end to end on the emulator (`cmd notification allow_listener`,
  `adb emu sms send`); unit tests didn't show this.
- 2026-12-01 (Task 5): `connectedDebugAndroidTest` uninstalls the app, wiping its data. Re-seed prefs
  with `run-as … mkdir -p shared_prefs` after it, or the listener runs with no rules and allows all.
- 2026-12-01 (Task 6): the adaptive icon's 66 dp safe zone fills ~92% of a round mask, so a glyph sized
  for iOS looks crowded on Android. Scale it in the vector with a `<group>`; keep `pathData` verbatim.
- 2026-12-01 (Task 6): `docker run … rsvg-convert -o` writes root-owned files into the repo. Pipe the SVG
  on stdin and redirect stdout on the host.
- 2026-12-01 (sender rules): the community checks were written when every rule matched the body, so
  `everyBlockRuleHasAVector` failed on the first sender rule. A community sender rule is only for a
  sender that sends nothing but ads: on Android 15+ it also hides a redacted code. Give it a code or
  bill vector from the same sender.
- 2026-12-01 (Task 7): "matches the empty string" isn't enough. A suggested or typed `\S+`, `\d+` or `.`
  passes it and hides almost every SMS. `Rules.validate` also probes `"a"`, `"1"` and `"x 1"`; any new way
  to build a pattern needs a near-match-all test.
- 2026-12-01 (Task 7): a Kotlin `Char.isWhitespace()`/`isDigit()` is Unicode-wide, but JDK `\s`/`\d` are
  ASCII. Generating regex from text must use the engine's own classes, or the pattern misses its source.
- 2026-12-01 (Task 7): right after boot, `connectedDebugAndroidTest` can fail with "0 compatible devices"
  (a cached property timeout in the Gradle daemon). Wait ~30 s after `sys.boot_completed` and run
  `./gradlew --stop` first.
- 2026-12-01 (Task 7): adb `input swipe` on a screen with a focused `EditText` types into the keyboard,
  and taps from a stale `uiautomator dump` hit whatever scrolled under them. Hide the keyboard
  (`KEYCODE_BACK`) and re-dump before each tap.
- 2026-12-01 (Task 7): Google Messages' notification has a working `SEMANTIC_ACTION_MARK_AS_READ` action,
  but it marks the whole conversation read, and the notification lists every unread message, including
  spam hidden earlier. Mark read only if every listed message is spam; a single-message rule never fires
  for a repeat spammer. A dismissed spam notification also hides an earlier unread message from that sender.
- 2026-12-01 (Task 7): on-device stress strings must not grow casually. Persian units made an English
  community rule with `\b` exceed 100 ms on CI's Android 14 emulator (local Android 13 passed), which
  would reject the whole list on a slow phone. Check `CommunityVectorsDeviceTest` in CI before relying on it.
- 2026-12-02 (Task 8): `keytool`'s default PKCS12 keystore uses the store password for the key (it ignores
  `-keypass`), so `SPAMLESS_KEY_PASSWORD` must equal `SPAMLESS_KEYSTORE_PASSWORD`.
- 2026-12-02 (Task 8): GitHub runners have several build-tools, so `build-tools/*/apksigner` expands to many
  paths. Pick one with `ls -d … | sort -V | tail -1`. Dry-run a workflow's shell lines locally (in `bash`,
  not zsh: an unquoted `$G` with flags doesn't split in zsh) before the first tag.
- 2026-12-02 (Task 8): `wm size` on the running `pos33` emulator froze System UI ("isn't responding"); tap
  Close app and it recovers. Run `wm size reset` before `adb emu kill`, or the AVD keeps the size.
- 2026-12-02 (Task 8): a community rule starting with `[0-9]+…` (even inside a leading alternative) is
  quadratic under find-anywhere: ~32 ms on 2000 digits on the JDK, >100 ms on CI's ICU emulator, so the
  device check failed 2 of 3 runs. `lint` now rejects it. Time a new rule on each stress unit at 500/1000/2000
  chars: ~4× per doubling means quadratic, even when it passes.
- 2026-12-02 (Task 8): the Write tool turns `\u200c`-style escapes in text into the real characters, so a
  doc meant to show `[ \u200c]?` showed an invisible ZWNJ. Write escapes in docs with a script and grep them.
- 2026-12-02 (Task 8): a single >100 ms timeout in `isTooSlow` on CI's emulator can be a stall, not a slow rule
  (a 0.01 ms rule failed once). `isTooSlow` retries a timeout once; to test timing logic, pass a stalling
  stand-in (its `find` parameter) rather than hunting for a regex that is "slow only sometimes".
- 2026-12-02 (Task 9): the app has no `supportsRtl`, so Android ignores `textDirection` and `textAlignment`, and a
  Persian line in a full-width `TextView` jumps to the right. Use `gravity="left"` (absolute) for text that must line up.
- 2026-12-02 (Task 9): retyping Material icon `pathData` changed three numbers. Copy paths by script from
  `google/material-design-icons` (`src/<category>/<name>/<style>/24px.svg`), never by hand.
- 2026-12-02 (Task 9): a `TextWatcher` that enables a button re-enables it while a background check runs, so a
  second tap saves twice. Disable the input while busy, and `ui {}` skips work once the activity is finishing.
