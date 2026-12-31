# WalesOffline

A simple Android news reader for personal use. It lists headlines from WalesOnline's published RSS feeds. When you tap one, it shows that article cleanly with its own photos.

**Unofficial.** This project is not made by, linked to or approved by WalesOnline or Reach plc. The articles, photos and names belong to their owners. No articles are included here.

## Install
You need Android 10 or newer.

1. On your phone, open [Releases](../../releases/latest) and download the `.apk` file.
2. Open the file. If Android asks, allow your browser to install apps.
3. Play Protect may say it hasn't seen this app before. Tap **Scan app**.
4. Open WalesOffline. It asks whether to open WalesOnline links. Tap **Set up**, then **Add link**, tick both boxes and tap **Add**. On a Samsung, tap **Supported web addresses** and turn both on. The app comes back by itself when both are on.

If your phone has Google's built-in AI (Gemini Nano), the app also offers **Just the facts**, which shortens a story to a few bullet points on the phone and shows them with the story's photos. Other phones don't show it. Everything else works the same. The AI can refuse some stories, and the app then says so and shows an error code.

There is no account and no server. The app connects to WalesOnline for headlines, articles and photos, and to GitHub to look for updates. If you choose Welsh, it also downloads a language pack of about 30 MB from Google.

Pull down on a section or a story to refresh it.

Links to stories in other apps open in WalesOffline once its web addresses are on. Facebook opens links inside itself until you tick **Open links in external browser** under its **Settings**, **Media**. If Facebook is on your phone, the app asks once and shows you how. An address typed into Chrome stays in Chrome. To move that page over, tap Chrome's menu, **Share**, then **WalesOffline**.

## Cymraeg
The **English | Cymraeg** switch is at the top of the front page. The first time you choose Welsh, you can also change the app's name to **CymruAll-lein** and its logo from W to C. Both are in the settings afterwards. Your phone may move the icon when you do this. Headlines and stories are translated on the phone by Google's translator, so expect mistakes, mostly in headlines. The English original is the correct version.

Translations are powered by Google Translate. Google disclaims all warranties related to the translations, express or implied, including any warranties of accuracy, reliability, and any implied warranties of merchantability, fitness for a particular purpose and noninfringement.

The app's own Welsh wording has not been checked by a Welsh speaker. Corrections are welcome in `assets/page/cy.json`.

## Updates
From version 2.3 the app looks for a new release here twice a day and when you open it. If there is one, it says so on the news page. Tap **Update** and it downloads and installs the new version. If you allow notifications for the app in Android's settings, it also tells you while it is closed. The first time, Android asks you to let the app install updates. Version 2.2 and older need 2.3 installed by hand.

## Rules the code keeps
- Only the RSS feeds are read automatically: the open section, at most every 10 minutes, or when you pull down. Tapping a red section label under a headline opens that section's feed.
- An article loads only when you tap it, as a normal web page, and it is not saved.
- A "not a robot" check is always left to you.
- Just the facts runs on the phone, and only after you turn it on.

## Build it
Put `sdk.dir=...` in `android/local.properties`, then run `./gradlew assembleRelease` in `android/` with JDK 17.

The build is signed with the debug key of the computer that makes it, so your own build will not install over a downloaded one. Uninstall that first.

## How it works
- `NewsActivity.java`: the app, its links and the story screen.
- `Feeds.java`: reads the RSS feeds and keeps the last few days of headlines on the phone.
- `Updater.java`: finds and installs new releases. The download must match GitHub's checksum, and Android only accepts it if it has the same signing key.
- `Brand.java`: the app's name and logo.
- `Welsh.java`: the language choice and the translator, through Google ML Kit.
- `PhoneAi.java`: the phone's own AI, through Google ML Kit. It uses the Prompt API first and the Summarization API as a backup.
- `assets/page/`: the news page. `assets/reader.js`: turns an article page into the clean version, with Mozilla Readability.

## Credits
- Idea, design choices and testing: [mcpannett](https://github.com/mcpannett)
- Built by Hank, an AI agent running in OpenBot, using [Claude](https://claude.com) (Claude Opus 5.6) by Anthropic

## Licences of included work
Mozilla Readability: Apache 2.0 (`android/app/src/main/assets/Readability-LICENSE.md`). Signika and Open Sans: SIL Open Font Licence (`licences/`).
