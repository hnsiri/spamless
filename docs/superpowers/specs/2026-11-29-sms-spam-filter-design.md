# Spamless: SMS Spam Filter Design

Date: 2026-11-29. Status: approved by owner 2026-11-29.

## Intent

A private SMS spam filter for Android and iOS. The user writes their own patterns and can pull a community
pattern list from a URL (by default, a file in this project's public GitHub repo). Nothing about the user's
messages ever leaves the phone. The only network use is downloading the pattern list, and only when the user
taps "Update". The app is very lightweight with a minimal UI. It never stores spam messages. On Android it
counts them.

The owner has no Mac. Android builds and ships for free from a public GitHub repo with GitHub Actions. iOS
needs the paid Apple Developer account ($99 a year, owner 2026-12-02) and ships on the App Store.

## Goals

- **Android:** hide notifications for spam that arrives in the user's existing messaging app, and count how
  many were hidden.
- **iOS:** move spam from unknown senders to the Messages "Junk" folder, using the same patterns.
- **Patterns:** user-defined rules plus a community list fetched from a URL (default: this repo), both usable
  fully offline after the fetch.
- **CI/CD:** GitHub Actions runs tests on every push and PR. On a version tag it builds a signed Android APK
  and attaches it to a GitHub Release, and it uploads a signed iOS build to App Store Connect (TestFlight).
  The owner submits that build for App Store review.

## Non-goals

- Replacing the user's messaging app or becoming the default SMS app.
- Storing, logging or showing blocked messages. There is no history, only a count.
- Accounts, cloud sync, analytics, crash reporting, ads, background update checks.
- Play Store publishing (for now). iOS ships on the App Store (owner, 2026-12-02). Call blocking. ML or "smart" detection.
- Learning from blocked messages on the phone (considered 2026-11-29, rejected). It would have to store
  words from messages, and a learned rule could hide one-time codes without the user knowing. Reading
  other apps' spam folders isn't possible either: Android and iOS keep each app's data private, and
  commercial spam lists need API keys and per-message network calls. What's built instead is the
  "share to make a rule" flow (Android, and iOS since 2026-12-02) and dataset-informed seed rules, both below.

## Anti-goals (failure even if it "works")

- Any network request other than the user-tapped pattern download.
- Hiding one-time codes, bank alerts or messages from contacts because of a bad pattern. **The filter must
  fail open:** any doubt, error, timeout or unreadable content means allow.
- Deleting anything. Android only dismisses the notification and the message stays in the messaging app.
  iOS only moves it to Junk.
- An app that hangs, drains battery, or grows heavy with libraries.

## Approaches considered

**Android**
1. Become the default SMS app (e.g. fork Fossify Messages). Real blocking, but a full messenger to build and
   maintain, and users lose RCS. **Rejected:** too heavy.
   - **Reconsidered 2026-12-01 and put off (owner):** keep Google Messages and add "mark spam as read".
   - Revisit after the owner has used Task 7 on the phone for a week, if spam in the inbox still annoys.
   - The comparison of QUIK and Fossify Messages, and what a fork would change, is in
     `docs/research/2026-12-01-other-apps.md`.
2. Read SMS via `RECEIVE_SMS`, have the user mute their messaging app, and re-post notifications for clean
   messages. **Rejected:** RCS messages would get no notification at all, it needs a Play-restricted
   permission, and it loses reply actions.
3. **Chosen:** `NotificationListenerService`. With "notification access" granted, the app dismisses
   notifications from the default SMS app whose content matches a block pattern. It needs no SMS permission,
   covers RCS, keeps the messaging app's normal notifications and reply actions, and is the smallest app.
   Known cost: spam may flash or blip briefly before it is dismissed (to be measured on a device).

**iOS:** there is one way to do this: a Message Filter Extension (IdentityLookup).

**Cross-platform framework vs native:** both platform hooks must be native (an Android service and an iOS app
extension), so Flutter/React Native would only cover the settings screens. **Chosen:** native on both, and
what is shared is the pattern file format plus a shared test-vector file rather than code.

## Constraints and platform facts

**Android**
- The listener only sees what the notification exposes: the sender (contact name, number or alphanumeric
  sender ID) and the message text.
- Android 15+ redacts one-time-code notifications for third-party listeners. There is no public API to tell
  a redacted notification apart (checked against API 37, Task 5), so the placeholder text goes through the
  rules like any message, and no community body rule matches it. **Limit:** a sender rule still
  applies to a redacted code, because the code's text, which an allow rule would match, is hidden.
  That's why a community list may block a sender only if that sender sends nothing but ads (see
  "Named senders").
- **Contacts are never filtered**, without `READ_CONTACTS`. Messaging apps attach a contacts URI
  (`content://com.android.contacts/…`) to the `MessagingStyle` Person of a saved sender, so Do Not Disturb
  can recognise them, and the listener skips those messages. This is verified on the owner's phone. If a
  messaging app doesn't set it, allow rules cover the exception, and nothing is ever deleted.
- Some OEM battery savers kill listeners. Document this in the README; don't engineer around it.
- **Restricted settings (Android 13+):** an APK installed from a browser or file manager can't be given
  notification access until the user opens Settings → Apps → Spamless → ⋮ → "Allow restricted settings".
  The README and the in-app status hint say so.

**iOS**
- The filter extension only runs for SMS/MMS from **unknown senders**. It never sees iMessage or contacts.
- The filter extension is sandboxed: it can **read** the App Group shared container but **cannot write anything**,
  so **iOS has no counter**.
- The user must enable the filter in Settings (Messages → Unknown & Spam / Text Message Filter; the path
  varies by iOS version). The app shows these steps.
- Developers report flaky behaviour on iOS 26: once a thread is marked Junk it can stay there. Accept this;
  it's Apple's behaviour.
- **Paid Apple Developer account, App Store (owner, 2026-12-02; in effect once the account is active,
  about 2026-12-08).** This replaces the free-account plan (SideStore, a 7-day expiry, 3 app IDs, App Group
  IDs rewritten with a team suffix). Users install Spamless from the App Store. The owner tests each build
  through TestFlight first.
- **No Mac.** Everything Apple needs is done on the web (developer.apple.com, App Store Connect) or on the
  macOS CI runner. Signing is Xcode's automatic signing with an App Store Connect API key (Admin role, which
  cloud-managed distribution certificates need), kept in GitHub secrets.
- **Risk to test first:** that CI can archive, sign and upload to TestFlight with only that key. Developer
  forum reports disagree on whether archiving (not only exporting) works this way. If it doesn't, the
  fallback is a distribution certificate made from a CSR generated with `openssl` on Linux, plus App Store
  provisioning profiles downloaded from the web, all kept as secrets and imported on the runner.
- **What the App Store asks for:**
  - a privacy policy URL (`docs/privacy.md`: nothing is collected) and the App Privacy answer "Data Not
    Collected";
  - `ITSAppUsesNonExemptEncryption = NO` (HTTPS only);
  - category Utilities, a support URL (the repo), and review notes saying how to turn the filter on;
  - iPhone screenshots, taken on the owner's iPhone from a TestFlight build;
  - a higher build number for every upload.

**Both**
- **Regex engines differ** (Java regex vs ICU `NSRegularExpression`). Users' own patterns live on one device,
  so this only matters for the community list, and CI covers it by running the shared test vectors on both
  engines.
- **Who changes the default lists (owner, 2026-11-29):** the lists in `patterns/` in this repo change only
  by the owner's own commits or by pull requests the owner accepts. CI (lint, slowness, vectors) runs on
  every pull request, so the owner sees a failing check before merging. The app still treats every list
  as untrusted, because the URL is editable and the repo could be compromised.
- **Fetched lists are untrusted input.** Limits: download ≤ 256 KB, ≤ 1000 rules, each pattern ≤ 300 chars.
  Patterns that match the empty string (e.g. `""`, `.*`, `a*`), or a lone letter, digit or "x 1" (e.g. `.`,
  `\S+`, `\d+`; Task 7), are rejected, because they would block (almost) every message.
  A list is accepted only if the whole file parses and every pattern compiles and passes the slowness check;
  otherwise the previous list is kept and an error is shown. HTTPS only.
- **Slow regexes (catastrophic backtracking).** Android's `java.util.regex` runs in native ICU on a copy of
  the input, so a match there can't be interrupted. iOS `NSRegularExpression` is also ICU. Defence in
  layers (builder check finding, my call):
  1. **CI only, community list:** a static check rejects nested quantifiers (a quantified group that
     contains a quantifier or `|`), backreferences, lookarounds, and more than 3 unbounded quantifiers
     (`*`, `+`, `{n,}`). Authors write `.{0,40}` rather than `.*`. One implementation, in the Android
     unit tests. It is a scanner, so it also rejects what it can't scan reliably: any `(?` group except
     `(?:`, `\Q`, a class inside a class, and a class starting with `]`. `{n}` with n ≥ 3 counts as
     repeating (Task 4 review). An unbounded quantifier that can start the match (`\d+%`, or one at the
     head of a leading group or alternative) is rejected too: find-anywhere makes it quadratic (Task 8).
  2. **On the device, when a pattern is added or a list imported:** each pattern is run against stress
     strings (ASCII only; Persian units were tried in Task 7 and made a good English rule fail on a slow
     emulator) on the device's own engine with a time limit, and slow ones are rejected with a message. A
     stress string that times out is run once more first, so one stall (GC, a busy phone) doesn't reject a
     good rule or list.
  3. **At filter time:** the body is truncated to 2000 chars.
     - Android runs the whole evaluation on a worker thread and waits ≤ 500 ms. The worker records which
       rule it is on and since when. On timeout it allows the message and disables that rule, but only
       if it is a block rule and alone ran for half the budget (disabling an allow rule would block the
       messages it protects; Task 5); an overrun spread over many rules disables none (it
       might be an allow rule). A match that crashes is allowed and its rule disabled too. The orphaned native match can't be killed and runs to completion on bounded
       input (`ponytail:` comment, accepted; layers 1–2 make it rare).
     - iOS uses `enumerateMatches` with `.reportProgress` and sets `stop` past the deadline, then allows.
       The extension can't write, so it can't disable the rule.
- **Engine parity:** JVM unit tests run OpenJDK regex, not Android's ICU. CI should also run the test
  vectors on an Android emulator (free on public-repo Linux runners). The macOS Swift tests exercise ICU
  on the iOS side.
- Upgrade path, not built now: signed pattern lists, if the "repo hijacked" risk ever matters.

## Pattern model (decided)

A rule has:
- `action`: `block` | `allow`
- `field`: `sender` | `body`
- `pattern`: a regex, always matched case-insensitive and Unicode, as a "find anywhere" search
- an optional `note`

Evaluation: if any **allow** rule matches, allow. Otherwise, if any **block** rule matches, block. Otherwise
allow. User rules and community rules are evaluated together. The community list can be switched off as a
whole.

**Languages (owner, 2026-11-29).** There is one community file per language, `patterns/<lang>.json`
(ISO 639-1: `en`, `fa`), each with its own vectors in `patterns/<lang>.tests.json`.
- The user ticks the languages to use, and can tick several. On first run the phone's language is
  ticked if a list exists for it, and English otherwise (builder's call).
- Update downloads `<base URL><lang>.json` for each ticked language. Each list is validated on its own,
  and one that fails keeps its previous copy and shows its error.
- The ticked lists and the user's rules are evaluated together. No ticked language means the community
  lists are off.
- CI runs every language's vectors against its own list and against all lists together, so ticking
  several can't block a message that one language allows.

Each file is parsed with the built-in JSON parsers (`org.json`, `JSONDecoder`):

```json
{
  "version": 1,
  "rules": [
    { "action": "block", "field": "body", "pattern": "you (have )?won .{0,40}(prize|gift)", "note": "prize scam" },
    { "action": "allow", "field": "body", "pattern": "\\b(otp|verification code)\\b" }
  ]
}
```

User rules are stored in the same shape. Test vectors live in `patterns/<lang>.tests.json`: a list of
`{ "sender", "body", "expect": "block" | "allow" }`. Both platforms' unit tests run every vector against
its own list and against all lists together.

## The apps

**UI kit and size (owner: "simple, well-known UI kit; app as small as possible"):**
- **Android:** the built-in Material theme and widgets (`Theme.DeviceDefault`). It's Google's Material
  Design shipped inside Android, so it adds 0 KB and looks native on each phone. Material Components and
  Compose would add more than 1 MB.
- **iOS:** SwiftUI, Apple's own kit.
- Release APK budget: **≤ 1 MB**, checked in CI.
- Both apps use the logo in `brand/logo.svg` (adaptive and themed icon on Android, a 1024 px icon on iOS).
- **Logo (owner-approved, Task 6):** a speech bubble with a check cut out, white on teal **`#0F766E`**
  (white on it: 5.47:1). `brand/logo.svg` is the glyph on a rounded teal tile (it is the README header and
  the source of the iOS icon); `brand/logo-mono.svg` is the glyph alone. The brand colour is `@color/brand`
  on Android and the accent on both apps.

**Design (owner, 2026-12-02): the iOS grouped-list look, on both phones.** The owner disliked the first
Android screen and chose the look of Simply Filter SMS's screenshots
(https://github.com/adibendahan/SimplyFilterSMS-iOS, `docs/images`). Only the look and the layout are taken;
none of its extra features (AI filtering, block-all-links, countries, folders).
- **Look:** a large "Spamless" title, then white rounded cards on a light grey background (the system's dark
  colours in dark mode). A row is a coloured icon, a label, then a value, a switch, or `›` when it opens a
  screen. Section headers and footers are small grey text. The accent is the brand teal.
- **Home:**
  - a status card. Android: whether notification access is on (with **Turn on access** when it's off) and
    the blocked count. iOS: an app can't read whether the filter is on, so the card opens "How to turn on
    the filter";
  - **Your rules:** Block list and Allow list, each with its rule count;
  - **Shared lists:** how many are on and when they were last updated;
  - **Tools:** Test a message; on Android also **Also mark hidden spam as read** (a switch).
- **Block list / Allow list:** the rules, with a note where a rule has one. A sender rule is labelled "In the
  sender" (Task 9), or it would read like a message rule. Delete with a swipe (iOS) or a long press
  (Android). **+** opens Add.
- **Add** (a sheet on iOS, a dialog-style screen on Android):
  - the text;
  - **Match:** Contains (the text as typed, anywhere: regex characters are escaped), Whole word (Contains
    inside the whole-word wrapper) or Pattern (a regular expression, as before);
  - **Look in:** Message or Sender;
  - **Add.** The usual checks (matches everything, too slow) run on the pattern that is built.
    Contains and Whole word only need non-blank text, so a one-letter text passes and hides most texts:
    the user's own choice, as with a typed pattern (Task 9).
  - The list shows a Contains or Whole word rule as its text, not as the escaped pattern.
  - Share to make a rule opens Add with Pattern and the suggestion.
- **Shared lists:** a switch per language, the list URL, **Update lists** and the status line.
- **Test a message:** a sender (optional) and a message. The result says Blocked or Allowed and names the
  rule that decided.
- **Android without Material Components:** framework widgets (`TextView`, `Switch`, `EditText`,
  `RadioGroup` drawn as a segmented control, `ListView` or `LinearLayout`), XML shape drawables and vector
  icons. The ≤ 1 MB budget is unchanged.

**Android:** Kotlin, **no third-party libraries** (no AndroidX), framework views and theme, R8 on.
- minSdk 28 (Android 9): it has `MessagingStyle` `Person` and `isNotificationListenerAccessGranted`.
- Permissions: only `INTERNET`, plus the listener service's `BIND_NOTIFICATION_LISTENER_SERVICE`.
- It watches only the package from `Telephony.Sms.getDefaultSmsPackage()`.
- For each posted notification from that package:
  - extract the latest message (MessagingStyle `EXTRA_MESSAGES` last entry, falling back to
    `EXTRA_TITLE` / `EXTRA_TEXT` / `EXTRA_BIG_TEXT`);
  - skip group summaries and the user's own replies (redacted content can't be detected; see above);
  - on block, `cancelNotification(key)` and increment the counter, but only if the notification is still
    the message that was judged: the SMS app reuses one notification per conversation, and a newer message
    (maybe a code) may have replaced it while the check ran;
  - **Mark spam as read (owner, 2026-12-01):** an opt-in switch, off by default, because a message hidden
    by mistake would then not even show as unread.
    - When it is on, after cancelling, the app sends the notification's own action whose
      `semanticAction` is `SEMANTIC_ACTION_MARK_AS_READ`. A notification without one is just cancelled.
    - Only when every message the notification lists is spam by the same rules (Task 7 review): the
      action marks the whole conversation read, and an earlier unread message in it may be a code.
    - Any error is ignored, and the notification is still dismissed.
    - This is the most Android can do without becoming the messaging app: the message stays in the
      inbox, read and silent. See `docs/research/2026-12-01-other-apps.md` for the messaging-app option
      and why it was put off;
  - count each message once: Google Messages re-posts every open conversation when any SMS arrives;
  - if any stored list in use no longer parses, filter nothing: it may hold the allow rules the other
    lists' block rules need.
- Storage: `SharedPreferences` (user rules JSON, community file and date, URL, toggle, count).
- Network: `HttpURLConnection`.

**What the screens hold.** Task 7 built one screen; Task 9 rebuilds it as the home screen and sub-screens
of the Design above (owner, 2026-12-02). The contents don't change:
- **Status:** whether notification access is granted (with a button to grant it), and which messaging app
  is being watched; the blocked count, with Reset; the "mark spam as read" switch.
- **Rules:** the user's rules, with delete and Add (text, Match, Look in; block or allow comes from the
  list Add was opened from).
- **Test a message:** a sender (optional) and a message. It shows whether that message would be hidden,
  and which rule decided. It runs the same rules and time limit as the filter, stores nothing and logs
  nothing.
- **Shared lists:** a switch per language (English, Persian), the base URL (editable, defaults to this
  repo's raw `patterns/` folder), an Update button, and "N rules · updated <date>" per language.

**Whole word and Test a message (owner, 2026-12-01).** Both are taken from Simply Filter SMS, which was
reviewed together with Bouncer (notes in `docs/research/2026-12-01-other-apps.md`).
- **Whole word** (a Match choice in Add since 2026-12-02; first a box): wraps the escaped text as `(^|[^\p{L}\p{M}])(?:<escaped text>)($|[^\p{L}\p{M}])`, so a
  word only matches when no letter or mark touches it. «تور» then skips «فاکتور» and «موتور», and the same
  works for English. `\b` can't do this in Persian.
  - It is stored as a plain pattern, so the rule format and iOS don't change.
  - The list shows such a rule as "Whole word · <text>".
  - The 300-character limit counts the wrapper.
- **Named senders (owner, 2026-12-01):** users shouldn't have to block senders by hand.
  - `fa.json` blocks the operator's ad senders `HAMRAH AVAL`, `MCI Club`, `HamrahYar` and
    `MCI Packages`. They send only marketing (owner).
  - A community sender rule is allowed only for a sender that sends nothing but ads. On Android 15+, a
    redacted code from that sender would be hidden (see "Constraints").
  - Each sender rule has vectors: an ad that must be blocked, a code or bill from the same sender that
    must stay allowed (the allow rules win wherever the text is readable), and near-miss names.
  - Users can add their own sender rules (e.g. `^Some Shop$`), and Test a message checks them. Share
    carries no sender, so the user types the name as their phone shows it.
- **Not taken:**
  - background list updates, a report-spam server, cloud sync and analytics, which are non-goals or
    anti-goals here;
  - Junk/Transactions/Promotions folders: iOS only, possibly limited by region, and they would change the
    rule format;
  - per-rule hit counts: deferred.

**Share to make a rule (decided 2026-11-29):** when spam gets through, the user long-presses it in their
messaging app, taps Share and picks Spamless.
- The app opens Add filled in: BLOCK, Message, Match Pattern, and a pattern suggested from the text.
- The suggestion escapes regex characters and turns digit runs into `\d+` and links into `\S+`, so it
  still matches the next message with a new amount or link. It is capped at 300 characters.
- The user shortens it to the words that make it spam, then taps Add. The usual checks (matches
  everything, too slow) apply.
- Nothing is saved until Add, and the shared text isn't kept. A rule the user adds is their own choice,
  the same as typing it.
- Shared text has no sender, so suggestions are body rules. It needs no permission and no library.

**iOS:** Swift, SwiftUI, iOS 16+, no third-party libraries.
- Three targets: the app, the Message Filter Extension and the Share extension. Shared code is a local
  Swift package used by all three.
- The extension reads rules from App Group `UserDefaults`, returns `.junk` on block and `.allow` otherwise,
  with no network deferral and no Associated Domains.
- Every target uses the App Group `group.io.github.hnsiri.spamless` as is (a paid account doesn't rewrite
  it). If the group container is unavailable anyway, the extension has no rules and allows everything, and
  the app shows a warning.
- The app has the same screens as Android (see Design above), minus the counter.
- **Share to make a rule (owner, 2026-12-02: support both ways):** a Share extension
  (`io.github.hnsiri.spamless.share`) accepts shared text and shows Add with the suggestion. On Add it
  saves the rule to the App Group itself (a share extension, unlike the filter, may write there). Whether
  Messages offers Share on a text depends on the iOS version, so pasting the text into Add always works
  too. The app re-reads its rules when it comes to the foreground, so a rule added by Share shows up.
- The Xcode project is generated from `ios/project.yml` with XcodeGen, so no Mac is needed to maintain it.

## Repo layout

```
android/                 Gradle project
ios/                     project.yml, App/, FilterExtension/, ShareExtension/, Matcher/ (Swift package)
patterns/<lang>.json     community list per language, en and fa (served via raw.githubusercontent.com)
patterns/<lang>.tests.json  shared test vectors per language
brand/                   logo.svg (master), logo-mono.svg
.github/workflows/       CI
README.md                for non-technical users: what it does, how it works, how to install (with screenshots)
docs/development.md      technical: build, test, CI, release, signing, adb, App Store and TestFlight notes
docs/privacy.md          the privacy policy the App Store links to
docs/patterns.md         technical: rule format, limits, contributing community rules
CLAUDE.md                working rules, one-task-per-session workflow, lessons from reviews and tests
```

## CI/CD (GitHub Actions, public repo = free)

**On push and PR:**
- Android unit tests on Linux.
- Swift matcher tests on a macOS runner.
- Both validate every `patterns/<lang>.json`: it parses, the limits hold, every pattern compiles, no pattern is slow,
  and every test vector passes.

**On tag `v*`:**
- Build a release APK signed with a keystore stored in GitHub secrets.
- Archive and sign the iOS app with the App Store Connect API key, and upload it to App Store Connect, where
  it shows up in TestFlight. The owner submits it for review there. No iOS file goes on the GitHub Release:
  an App Store build can't be installed from a file.
- Create a GitHub Release with the APK.

**The owner must back up the Android keystore.** Losing it means existing installs can't be updated.

## Android distribution and developer verification

Since 30 September 2026, certified Android devices in Brazil, Indonesia, Singapore and Thailand only install
apps from Google-verified developers. A global rollout is planned. Unverified apps still install through:
- **"Advanced flow":** a one-time setting with a 24-hour wait and warnings, which can be enabled for 7 days
  or indefinitely;
- **ADB.**

Because registration ties the application ID to the signing key, both are fixed **before the first build
anyone installs**, so the owner can register later without breaking updates. The README covers advanced
flow and ADB. **Owner's decision: start unregistered.** The app is open source for users in every
country.

## Testing and order of work

- The owner tests on their own phones; the implementer can't run a physical device or TestFlight.
- Test devices: the owner's Android 14 phone and their iPhone. Android 14 does **not** redact OTP
  notifications (that is Android 15+), so OTP safety on the test phone relies entirely on allow rules and
  conservative block rules. The test vectors must cover this.
- Order (owner's decision: **Android first, iOS tested only after Android works on the phone**):
  1. Repo + CI skeleton, with the repo **public from day one** (the macOS runner is the only place iOS
     compiles, and private repos would burn the minutes quota).
  2. Shared pattern format, matcher and vectors.
  3. Android app. The owner tests it on the Android 14 phone until it passes.
  4. iOS app and extension, coded in full. CI keeps it compiling and its unit tests green. There is no
     device testing before step 3 passes.
  5. iOS device test via TestFlight: confirm that (a) the extension runs and (b) it sees the app's rules
     through the App Group. Then the owner submits the build for App Store review.
- If (a) or (b) fails, the App Store submission waits until it's fixed. If (a) can't be fixed, iOS is
  deferred and Android ships alone.
- Android pass bar: spam from an unknown number never stays visible in the notification shade, and an OTP
  and a contact's message are never dismissed.

## Seed pattern list

The implementer writes the first `en.json` (≈20–40 conservative rules) and `en.tests.json`. The test vectors
include OTP, bank, delivery and contact-style messages that must stay **allow**.
- **Persian (`fa`)** is the second language (owner, 2026-11-29). No public Persian SMS spam dataset with a
  license that allows this use was found. The seed comes instead from a private SMS backup that a
  Persian speaker lent on one condition: nothing is collected.
  - The backup is processed only on the developer's machine, and only counts and repeated phrases
    (≥ 5 messages from ≥ 3 unknown senders, with names and digits removed) are looked at. It is never
    committed, copied or quoted, and the vectors are invented.
  - Labels: messages from saved contacts and sent messages must be allowed. Among unknown senders,
    messages that look like bank transactions, bills, codes, orders or appointments must stay allowed
    too.
  - The ad opt-out tag `لغو۱۱` is not spam on its own: power and gas bills and order notices carry it.
    A block rule needs the tag **and** an ad word, and bills, codes, tracking codes, "your order" and
    "your appointment" have allow rules.
- Other languages come from community pull requests, one new file per language, with test vectors
  required for each new rule.

**Informed by public datasets (decided 2026-11-29).** Before writing rules, the implementer studies public
SMS spam and smishing datasets whose license allows this use, to find the phrasing spammers actually use.
This happens on the developer's machine, never on the phone.
- Dataset files and their messages are not committed. Test vectors are written in our own words.
- **False-positive check:** every non-spam message in those datasets runs through the list, and none
  may be blocked. A rule that blocks one is tightened. A "non-spam" message that is really spam is
  listed (dataset and row) in the commit message.
- The share of dataset spam the list catches is reported in the commit message as a guide. There is
  no target: rules stay conservative.

## Left to the builder

- Exact wording, spacing and icons within the Design above, and the stress string used for the slowness
  check.
- Whether CI is one workflow or several.
- Extraction details for oddly shaped notifications.
- Exact iOS Settings instructions per iOS version.

## Identity (decided)

- App name: **Spamless SMS** (README, GitHub, releases). The home-screen label is **Spamless**. The
  extra word separates it from an unrelated iOS App Store app called "SpamLess". App Store names must be
  unique, so the owner reserves "Spamless SMS" in App Store Connect on the account's first day.
- Repo: https://github.com/hnsiri/spamless (public).
- Android application ID / iOS bundle ID: `io.github.hnsiri.spamless`.
  - iOS extensions: `io.github.hnsiri.spamless.filter` (message filter) and
    `io.github.hnsiri.spamless.share` (share).
  - App Group: `group.io.github.hnsiri.spamless`.
- Default community list base URL: `https://raw.githubusercontent.com/hnsiri/spamless/main/patterns/`, plus
  `<lang>.json`.
- License: MIT.
