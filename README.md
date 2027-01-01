# Yarn

An audiobook player for Android in Material You, written in Kotlin with Jetpack Compose and Material 3 Expressive.
It plays from your own Audiobookshelf or Jellyfin, from thousands of free LibriVox recordings, from podcasts, from nearly any web
address, and from files on the phone. It lays itself out for phones, foldables and tablets. No ads, no tracking.

<p align="center">
  <img src="docs/listen.jpg" width="19%" alt="The Listen page: the book in hand, the goal of the day and the week">
  <img src="docs/player.jpg" width="19%" alt="The player in the colors of the cover">
  <img src="docs/words.jpg" width="19%" alt="Read along: the words light up as they are said">
  <img src="docs/book.jpg" width="19%" alt="The page of a book">
  <img src="docs/library.jpg" width="19%" alt="The library as a grid of covers">
</p>

Android 8.0 or later. The APKs are under [Releases](../../releases/latest); most phones take `arm64-v8a`.

## Where books come from

| Source | What it does |
| --- | --- |
| Audiobookshelf | Sign in with name and password, or an API key. Browse, search, stream, download. Your place goes both ways. |
| Jellyfin 10.10 or later | The same, for libraries of the type Books. Files of one folder and album become one book. |
| LibriVox and the Internet Archive | Search by words, genre and language. Their own torrents can be copied or opened in a torrent client. |
| Project Gutenberg | 4,840 books read by a computer voice, kept at the Internet Archive. The app says so on each. |
| Podcasts | Search the directory of Apple for shows and audio dramas, then play from their own feeds. |
| Old radio plays | Serials and dramas from the collection of the Internet Archive. |
| Any web address | An audio file, an open folder, WebDAV, a podcast feed, a playlist, or a page about a book. Asks for a name and password when the server does. |
| OPDS catalogs | Shows the audiobooks in them. |
| Files and folders of the phone | MP3, M4B and others. Every folder becomes a book. |
| YouTube, through yt-dlp | Search for long readings, with a Creative Commons filter, or paste a link. Plays right away. Finds the other videos of a book in parts, or you choose them, put them in order, and they are one book. Splits videos by their chapters. Download only what you may. |

Each place on the Discover page can be switched off in the settings.

A page without audio still gives the title, author, description and cover. Then you choose the files that belong to it.

## Listening

- Speed for each book, or the same pace in all of them however fast their readers are, skip silence, even volume, voice boost, an equalizer, chapters, bookmarks with notes that can be shared.
- Rain, storm, waves, a stream, wind, fire, crickets or plain noise behind the book. The nature sounds are [real recordings](docs/SOUNDS.md), mixed anew all the time so that no loop is heard.
- Podcasts of every kind: the newest episode first, an own place and a mark for each, single downloads, and word of new ones.
- Music beside the book, from YouTube, a link or files on the phone, with its own volume and shuffle.
- A sleep timer that fades out, stops at the end of a chapter, and starts again when you shake the phone.
- At bedtime the timer starts by itself, between the hours you set.
- Goes back a little after a pause: the longer the pause, the further.
- Downloads go into the app, or into a folder you choose, with a folder of its own for every book.
- Skips sponsors and other pieces of YouTube videos, by kind, with a way back. The marks come from [SponsorBlock](https://sponsor.ajay.app), under CC BY-NC-SA 4.0.
- Keeps the place in every book, with a way back after every jump, accidental touch and sleep timer, and to where you began to listen on other days.
- Series, whose next book starts by itself, categories, and covers of your own. Choose several books to sort, download or remove them at once.
- The next parts are fetched while you listen, and cleared once heard. New episodes of podcasts are announced.
- On an unfolded phone a book lies beside its list, and the chapters beside the cover.
- Notification, lock screen, headset buttons, a widget and a shortcut.
- Android Auto, with your books, downloads, series and categories, chapters, search and bookmarks.
- A daily goal, days in a row, and statistics by month, author and book.

## Reading along

The player can show the words in place of the cover, and light each one up as it is said. Touch a word to go there, hold a line
to keep it as a quote, or to share it: as words, as a picture in the colors of the cover, or as the voice that read it. What has been written down can be searched, for the place where something was said.

The phone does the listening itself. One of NVIDIA's Parakeet models, for English (104 MB) or for 25 European languages (488 MB), runs in
[Tritomite](https://github.com/L0GIC0L/Tritomite), an app that keeps such models once for all apps with its signature. Yarn writes down the chapter that plays and the
next one, a whole book, or everything you have downloaded, at once or while the phone charges. That saves the battery later. No audio and no text leaves the phone. Videos with captions use those instead.

## The story so far

Whoever comes back to a book after a while can have its story told up to their place: from the start, or only the last half hour.
The phone writes down what was heard, and Gemma sums it up, both through Tritomite. The model gets to see no word from beyond the
place, nor the title of the book, so that it can't give away the end. What was summed up once is kept, so the next time only what is new
is added. By wish the stories of the books in hand are made ready once a day while the phone charges. No text leaves the phone.

On the same page a name can be looked up when nobody remembers who that was. Yarn shows the first and the latest sentences about it, word for word, up to
the place and no further. It asks no model for that: a small one mixed people up too often when it was tried.

What comes next is in the [roadmap](ROADMAP.md).

## Backups and the log

Books, places, bookmarks, quotes, categories and settings go into one file, by hand or by themselves every day, week or month, into a folder
you choose. The newest five stay. The words of your books lie beside them in `material-audiobook-words.zip`, which can be restored the same way. The log says what the app did and what went wrong; it can be saved by hand or beside each backup.
It leaves out passwords and keys, but not titles and addresses. The app sends neither anywhere.

## Your servers

What you sign in with is encrypted with a key that stays in the phone's keystore, and is sent to that server only.
Backups leave it out. For Audiobookshelf and Jellyfin the password itself is used once and not kept.
Plain HTTP is allowed, because most servers at home speak it. Use HTTPS for one that is reachable from outside.

## Building

```
./gradlew assembleRelease -PdebugSigned
./gradlew testDebugUnitTest lintDebug
```

The tests against real servers need Docker and ffmpeg:

```
python3 scripts/qa/servers.py start /tmp/servers
LIVE_SERVERS=1 ./gradlew testDebugUnitTest --tests '*LiveServersTest'
python3 scripts/qa/servers.py stop
```

## Releasing

Raise `versionName` and `versionCode` in `app/build.gradle.kts`, say what is new in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`,
and merge to main. GitHub Actions then tests, builds, signs and publishes the version. It needs the signing key as the secret `RELEASE_KEY`.

## License

GPL 3, as the app contains [youtubedl-android](https://github.com/yausername/youtubedl-android).
The speech models are not part of the app. They are by NVIDIA, under CC BY 4.0. The folder `tritomite` is a copy of `client` from Tritomite.
