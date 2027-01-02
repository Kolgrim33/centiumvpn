# Changelog

Each `## x.y.z` section becomes the GitHub release notes and the in-app
"What's new" dialog. Write for users: what changed for them, in plain words.

## 1.4.1
- While connecting, Centium now says what it's doing in plain words, such as when your network seems to be blocking Tor or you have no internet.
- It remembers which route worked on each network, and tries that one first next time.
- New: block trackers and ads inside the VPN. Turn it on under Settings, Blocking, and allow any site you still want. The Google Play version blocks trackers and malware only.
- If Android closes Centium in the background, it now restarts and reconnects by itself.
- Settings shows whether Android blocks traffic when Centium stops.
- The quick settings tile now follows the connection state.

## 1.3.0
- Centium now works where Tor is blocked. If a direct connection doesn't get through, it switches to Snowflake, then to obfs4 bridges, by itself, and remembers what worked for next time.
- In Settings you can pick Snowflake or obfs4 yourself, or paste your own obfs4, Snowflake or WebTunnel bridges.
- If you'd chosen "Connect directly" before, you're now on Automatic, which still tries a direct connection first.

## 1.2.3
- Apps that try a fast connection type Tor can't carry, like TikTok's comments, are now told straight away and switch to one that works, instead of hanging.
- Centium now targets Android 16, and its screens use the whole display on newer phones.
- While you type bridge relays, the tab bar steps aside so the keyboard doesn't cover the field.

## 1.2.1
- Settings has a new About section with a link to Centium's website, centium.web.app, so you can share Centium with others.

## 1.2.0
- Centium is now free software under the GPL-3.0 license, and coming to F-Droid.
- The exit country now comes from the Tor Project's own relay directory, through Tor, instead of a third-party lookup service.

## 1.1.1
- Installing your first update is smoother: after you allow Centium to install updates, it carries on by itself instead of asking you to tap Install again.
- Buttons that can't be used right now, like Check now during a download, look greyed out.
- Dialogs such as this one match the rest of Centium.

## 1.1.0
- Centium now updates itself. New versions download in the background through Tor, and you install them with one tap.
- After an update, this screen shows you what changed.
- New look: your connection is drawn as a route through three Tor relays.
- The Connect screen shows the real relays in your circuit, refreshed as Tor rotates them.
- Pick an exit country from a list instead of typing a code.
- Copy your logs with one tap.
