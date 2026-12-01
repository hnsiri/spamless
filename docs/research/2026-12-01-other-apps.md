# Other SMS filter apps and the "become the messaging app" option

Date: 2026-12-01. These are research notes. The decisions themselves live in the spec
(`docs/superpowers/specs/2026-11-29-sms-spam-filter-design.md`).

## Simply Filter SMS (iOS) and Bouncer (iOS)

Repos: https://github.com/adibendahan/SimplyFilterSMS-iOS and https://github.com/afterxleep/Bouncer
(both MIT). The code was read, not just the READMEs.

**Simply Filter SMS** (`MessageEvaluationManager.swift`). It checks a message in this order, and the first
match decides:
1. the user's allow rules;
2. "all unknown senders";
3. the downloaded allow lists;
4. smart filters;
5. the user's block rules;
6. language;
7. the downloaded block lists.

- **"AI Filtering"** is per-language keyword lists from their server, refreshed by a `BGTaskScheduler`
  background task. There is no machine learning.
- **Smart filters** (`SmartFilterType`): links, sender is an email, emojis, short sender (length ≤ N),
  sender has letters, a country allowlist by calling code, and all unknown senders.
- **"Exact" matching:** the word must have no letter (`Character.isLetter`) directly before or after it.
  This works for Persian, where `\b` doesn't.
- **Stay Reachable:** the user types a first name, surname and street per language, and each becomes an
  allow rule (whole word, any field, case-insensitive), so couriers and clinics get through.
- **Test your filters:** type a message and see where it lands and why.
- **Also:**
  - a Reporting extension that sends the message to their server;
  - iCloud sync (CloudKit);
  - export and import;
  - Siri, Shortcuts and Spotlight;
  - Junk, Transactions and Promotions folders.

**Bouncer** (`SMSOfflineFilter.swift`).
- **Rules** apply to the sender, the message or both, as plain text or regex, case-sensitive or not.
  Allow rules run first.
- **Folders:** each rule picks Junk, Transaction or Promotion, plus a sub-folder.
- **Regex safety:** it scans for nested quantifiers and caps the input at 4096 characters.
- **Hit counts:** `RuleActivityStore` writes per-rule counts from inside the filter extension into the
  App Group. Our spec says the extension can't write there, so their counts probably fail silently on a
  device. This is unverified, but it doesn't matter to us.
- **Analytics:** the production app sends rule creation, edits and deletions to a server.

**Taken into Spamless:** whole word (letters and marks as the boundary) and Test a message.
**Not taken:**
- background updates, the report server, analytics and iCloud sync (non-goals or anti-goals);
- folders (iOS only, possibly limited by region, and they would change the rule format);
- per-rule hit counts (deferred).

iCloud sync was reconsidered once the owner planned a paid Apple account: it adds little, because only
the iPhone filters SMS and iCloud Backup already restores app data to a new phone.

## Named senders

Iranian users complain about operator promo senders that arrive with English names: `HAMRAH AVAL`,
`MCI Club`, `HamrahYar`, `MCI Packages`. A user sender rule (`^MCI Club$`) handles them in Spamless.
These rules are not in the community lists: on Android 15+ a code from such a sender is redacted, and a
sender rule would hide it. In Google Messages, "Block & report spam" on the conversation blocks the
sender for real, so the spam never reaches the inbox. This was not yet tried with a named sender.

## SpamBlocker's SMS Screening Protocol

https://github.com/aj3423/SpamBlocker/wiki/SMS-Screening-Protocol

- **How it works:** a messaging app binds to an exported service with the action
  `sms.screening.provider.PublicSMSScreeningService`. It sends a `Message` (`what = 1`) with `number`,
  `smsContent` and `simSlot`. The provider answers `what = 2` with `shouldBlock` and `reason`.
- **Who supports it (checked 2026-12-01):**
  - not Google Messages, Samsung Messages, QUIK (octoshrimpy/quik) or PVOT Messages;
  - only the author's personal fork `aj3423/quik` (last updated July 2026), and that client is
    hard-coded to `setPackage("spam.blocker")` and sends only the number.
- **Result:** implementing the provider in Spamless (about 40 lines) would get no callers today.

## What Android allows without being the messaging app

A notification listener can dismiss the notification and press the notification's own actions. It can't
delete the message, move it to a spam folder or block the number: those belong to the default SMS app.
Spamless therefore hides the notification and, as an opt-in, sends the `SEMANTIC_ACTION_MARK_AS_READ`
action.

## Becoming the messaging app: QUIK vs Fossify Messages

Checked 2026-12-01.

| | QUIK (octoshrimpy/quik) | Fossify Messages (FossifyOrg/Messages) |
|---|---|---|
| License | GPL-3.0 | GPL-3.0 |
| Release APK | 49.3 MB (v4.3.7, Sep 2026) | 6.4 MB (1.10.3, Nov 2026) |
| Kotlin/Java files | 588 | 116 |
| Target SDK, build | 33; AGP 8.2.2, Gradle 8.2, Kotlin 1.7.21 | 36; Gradle 9.8.2 |
| Libraries | Realm 10.15, RxJava 2.1, Dagger 2.18 (the build script also has a Crashlytics plugin) | Fossify Commons, Room, EventBus, mmslib, a few AndroidX |
| Open issues | 317 | 216 |
| Content filter | Regex or plain, case option, "include contacts" (`MessageContentFilter`) | Plain keywords, case-insensitive substring, with import and export |
| Where it checks | `filterRepo.isBlocked(text, address, contactsRepo)` in `ReceiveSmsWorker` and `ReceiveMmsWorker` | `ReceiverUtils.isMessageFilteredOut(context, body)`, called from `SmsReceiver` and `MmsReceiver` |
| What a match does | Deletes the saved message (`messageRepo.deleteMessages`) | Returns before saving it, so the message is never stored |
| Looks | Polished | Plain; would need our own styling |

**What a fork would change for Spamless:**
- the Android app becomes GPL-3.0 and about 7 MB;
- it needs full SMS and contacts permissions, and loses RCS;
- the ≤ 1 MB, no-library and "stores only a count" rules go;
- the Task 5 listener and the Task 7 screen are thrown away.

**What carries over:** rules, matcher, time limits, lists, vectors, logo, whole word and Test a message.

**What a fork would gain:**
- spam never reaches the inbox;
- full message text even on Android 15+ (no OTP redaction);
- reliable contact detection.

**A fork must never drop a message.** Both apps delete or never save a filtered message, which breaks
our "never delete" anti-goal. A fork must save every message first, then file spam away silently
(marked read, no notification).

**Preference if revisited:** Fossify. It is current, small and actively maintained, and restyling it is
cheaper than modernising QUIK. QUIK looks better.
- Owner: don't send changes upstream to Fossify, because users would then need two apps.
- Plan for a revisit: a time-boxed trial (build the base, plug `SafeFilter` into the check, save and
  file away instead of dropping, then the owner uses it for a few days). Rewrite the spec only after
  that.

**Decision (owner, 2026-12-01):** keep Google Messages and add "mark spam as read". Revisit after a week
of Task 7 on the phone, if spam in the inbox, read and silent, still annoys.
