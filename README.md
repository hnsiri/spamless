<p align="center"><img src="brand/logo.svg" width="96" alt="Spamless logo"></p>

# Spamless SMS

Hides spam text messages. Free, private, works offline.

## What it does

- Spamless removes the alerts (notifications) for spam texts, so they don't pile up on your screen.
- Your messages stay in your messaging app. Spamless never deletes anything.
- Texts from your contacts are never hidden (in Google Messages and most other messaging apps). The
  shared list has rules that let login and verification codes through.
- It counts how much spam it has caught.

<p align="center"><img src="docs/images/main.png" width="270" alt="The Spamless home screen: notification access is on, 12 texts blocked, your Block and Allow lists, and the shared lists"></p>

## How it works

- When a text arrives, Spamless checks its alert against a set of rules: words and phrases that only
  spam uses. Some rules are your own, and you can add a shared list that other users help keep up to date.
- If the text looks like spam, Spamless removes the alert. If anything goes wrong, or it isn't sure, the
  alert stays.
- Everything happens on your phone. Your messages are never sent anywhere.
- Spamless only goes online when you tap **Update lists**, to download the shared list.

## Install on Android

You need Android 9 or newer.

1. On your phone, open the [download page](https://github.com/hnsiri/spamless/releases/latest) and tap
   the file whose name starts with `spamless` and ends in `.apk`. That's the app.
2. Open the downloaded file. If your phone asks, allow your browser (or Files app) to install apps, then
   tap **Install**.
3. In some countries, Android blocks apps whose developer isn't verified by Google, and Spamless isn't.
   You can still install it in one of two ways:
   - Google's "advanced flow": turn on **Developer options** (**Settings → About phone**, tap **Build
     number** seven times), then follow the steps Android shows. You restart the phone, wait one day,
     confirm with your PIN, and then tap **Install anyway**. Google
     [describes it here](https://android-developers.googleblog.com/2026/03/android-developer-verification.html).
   - Or ask a technically minded friend to install it from a computer (the steps are in
     [docs/development.md](docs/development.md#install-from-a-computer)).
4. Open **Spamless** and tap **Turn on access**. Find Spamless in the list and switch it on.

   If the switch is greyed out, go to **Settings → Apps → Spamless**, tap **⋮** (top right), then
   **Allow restricted settings**, and try again. Android asks for this for apps that don't come from the
   Play Store.

   <img src="docs/images/access.png" width="270" alt="Android's notification access settings, with Spamless allowed">

5. Back in Spamless, tap **Shared lists**, turn on the languages you get texts in, then tap **Update lists**.

That's it. Spamless now works in the background.

## Tips

- **Add your own rules:** tap **Block list** (or **Allow list**), then **+**. Type a word or phrase and
  choose how it matches:
  - **Contains** finds it anywhere, even inside a longer word.
  - **Whole word** finds it only on its own, so "tour" doesn't match "detour".
  - **Pattern** is for people who know regular expressions.

  <img src="docs/images/rules.png" width="270" alt="The Block list: a phrase, a whole word, a sender, a Persian phrase and a pattern">

- **Spam got through?** Long-press it in your messaging app, tap **Share**, and pick **Block texts like
  this**. Spamless opens with a rule made from the text. Shorten it to the words that make it spam, then
  tap **Add**.

  <img src="docs/images/share.png" width="270" alt="Spamless with a rule filled in from a shared text, ready to shorten">

- **Not sure a rule is right?** Tap **Test a message** and type a text to see whether it would be
  blocked, and which rule decided.
- **Spam still shows as unread?** Spamless removes the alert, but the text stays unread in your messaging
  app. Turn on **Also mark hidden spam as read** if you prefer. If a real text is ever hidden by mistake,
  it won't show as unread either.
- **Spamless stopped working?** Some phones (Xiaomi, Huawei, Samsung and others) close apps in the
  background to save battery. Go to **Settings → Apps → Spamless → Battery** (the names vary
  by phone) and choose **Unrestricted**.
- Spamless removes a spam alert right after it arrives, so you may still hear it, or see it for a moment.

## Install on iPhone

Coming soon.

## Questions

**Is it free?**\
Yes. It has no ads and no in-app purchases.

**Does it read my messages?**\
Only on your phone, to check them. Spamless doesn't keep them, and it never sends them anywhere.

**How do I turn it off?**\
Uninstall Spamless, or switch off its notification access. Spamless never deletes your messages, so
there's nothing to undo.

**How do I suggest a spam pattern for the shared list?**\
See [docs/patterns.md](docs/patterns.md).

**I'm a developer. How do I build it?**\
See [docs/development.md](docs/development.md).

Spamless SMS is open source, under the [MIT license](LICENSE).
