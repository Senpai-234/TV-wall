# TVWall

Animierte Hintergründe (Video-Loops) und Bilder im Vollbild für Fire TV und Android TV.
Projektbeschreibung und Planung: [CLAUDE.md](CLAUDE.md).

## Stand

- Startseite mit Seitenmenü (nur Symbole): Playlists, Web-Suche, eigene Dateien hinzufügen, Einstellungen.
- Vollbild-Player mit nahtloser Video-Schleife und Diashow, mehrere Playlists.
- Upload-Portal im WLAN (Adresse und QR-Code am Fernseher), auch Laden per Web-Adresse.
- Web-Suche nach Hintergründen im 16:9-Format über Pixabay: [docs/web-search.md](docs/web-search.md).

## Bildschirmschoner

TVWall kann als Bildschirmschoner laufen. Einrichtung (auch Fire TV): [docs/screensaver.md](docs/screensaver.md).

## Bauen

Voraussetzung: JDK 17 und Android SDK (Platform 36), z. B. über Android Studio.

```sh
./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease   # unsigniert; signiert wird in der CI
```

## Testen

1. APK auf den Fire TV Cube oder Sony-TV bringen (Downloader-App oder Android Studio).
2. App „TVWall“ im Home-Menü öffnen: Sie erscheint mit Banner in der App-Leiste.
3. Der Fokus liegt auf „Beispiel-Loop abspielen“. Mit Pfeiltasten zu „Info“ wechseln und zurück:
   Das fokussierte Element ist hervorgehoben.
4. OK drücken: Das Video läuft im Vollbild ohne Ton und springt am Ende ohne Ruckler an den Anfang.
5. Zurück-Taste beendet die Wiedergabe und führt zur Startseite.

Paketname (App-ID): `de.senpai234.tvwallapp` (seit v0.7.1; vorher `de.senpai234.tvwall`, die alte App bitte deinstallieren).
