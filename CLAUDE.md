# TVWall – Wallpaper-/Screensaver-App für Fire TV und Android TV

## Ziel
Eine Android-App für TV-Geräte, die ähnlich wie Wallpaper Engine animierte Hintergründe (Video-Loops) und Bilder zeigt.
Ein echter Launcher-Hintergrund ist auf TVs technisch nicht möglich, daher gibt es zwei Modi:
1. **Player-Modus (MVP):** normale App, startet aus dem Home-Menü und zeigt den gewählten Loop im Vollbild. Funktioniert ohne ADB.
2. **Screensaver-Modus (Phase 2):** `DreamService`, damit die Wiedergabe automatisch bei Inaktivität startet.

Der Nutzer hat ADB nicht verstanden und will es möglichst nicht nutzen. Alles Wichtige muss daher ohne ADB funktionieren. ADB ist höchstens ein einmaliger, in der App Schritt für Schritt erklärter Zusatz.

## Zielgeräte
- Amazon Fire TV Cube (Fire OS, Android-basiert; Android-Version je nach Generation ca. 9 bis 11)
- Sony Fernseher mit Android TV / Google TV
- Eine APK für beide. `minSdk` so niedrig wie sinnvoll (Ziel: 26), `targetSdk` aktuell.
- Bedienung **nur mit Fernbedienung** (D-Pad, OK, Zurück). Sichtbarer Fokus auf jedem Element. Kein Touch.
- Muss als TV-App erscheinen: `LEANBACK_LAUNCHER`-Intent, Banner 320x180, `uses-feature touchscreen required=false`.

## Nutzer und Randbedingungen
- Sprache der Oberfläche: Deutsch (Strings in `strings.xml`, Englisch als Zweitsprache).
- Verteilung über **GitHub Releases** (APK), Installation per Downloader-App (Sideloading). Kein Play Store, kein Amazon Appstore im ersten Schritt.
- Kein Konto, kein Tracking, keine Werbung, keine unnötigen Berechtigungen.
- DRM-Inhalte (Netflix, Prime usw.) sind nicht Teil des Projekts.

## Funktionsumfang

### MVP (Phase 1)
- Vollbild-Wiedergabe von Video-Loops (MP4/H.264/H.265) mit nahtloser Schleife, Bilder als Diashow mit Überblendung.
- Medienbibliothek in der App-Speicherung (`getExternalFilesDir`), Auswahl per Fernbedienung, Playlist mit Zufallsreihenfolge.
- **Upload-Portal im lokalen Netz:** Die App startet einen kleinen HTTP-Server (z. B. Ktor oder NanoHTTPD), der eine Weboberfläche ausliefert. Der Nutzer öffnet am **PC oder Handy** die angezeigte Adresse (`http://<TV-IP>:8080`, zusätzlich QR-Code für das Handy) und arbeitet dort im Browser:
  - Dateien per Drag-and-drop oder Dateiauswahl hochladen (mehrere gleichzeitig, mit Fortschrittsanzeige).
  - Bestehende Medien als Liste sehen, umbenennen, löschen, Reihenfolge ändern.
  - Kleine Vorschaubilder.
  - Kein Cloud-Dienst, kein Konto, keine Kosten. Erreichbar nur im lokalen Netz.
  - Technik: Upload per `multipart/form-data` an die App, die Dateien landen in `getExternalFilesDir`. Eine statische Single-Page im `assets`-Ordner als Oberfläche. Auf große Dateien achten (Streaming statt alles in den RAM laden).
  - Grenzen: Der Server läuft nur, solange die App im Vordergrund oder als aktiver Bildschirmschoner aktiv ist. Fire OS kann ihn nach Standby beenden. Für dauerhaften Betrieb im Hintergrund wäre ein Foreground-Service nötig, das muss am Gerät getestet werden.
- Einstellungen: Anzeigedauer pro Bild, Loop an/aus, Lautstärke (Standard: stumm), optionale Abdunklung und Wärmefilter.
- Bedienbare Fehlermeldungen (Datei kaputt, Speicher voll, kein Netzwerk).

### Phase 2
- `DreamService`-Screensaver mit derselben Wiedergabe-Engine.
- Geführte Einrichtung in der App: Zeigt, ob die App bereits als Bildschirmschoner gesetzt ist, und erklärt die Möglichkeiten.
  - Android TV / Google TV: Link in die Systemeinstellungen, falls dort verfügbar.
  - Fire OS: kein Menü vorhanden. Optional einmaliger Befehl `pm grant <paket> android.permission.WRITE_SECURE_SETTINGS`, danach kann die App den Schoner selbst setzen. Mit Bildschirmtext, Bebilderung und Kopierwert für Schritt-für-Schritt-Erklärung.
- Startverzögerung einstellbar.

### Phase 3 (optional)
- **Gehostetes Portal statt nur LAN:** Upload von überall über das Internet, der TV holt die Dateien. Zwei Wege:
  - Einfach: TV zieht von **WebDAV oder einer URL-Liste** (Nextcloud, Cloudflare R2, GitHub). Du lädst die Dateien dort über deren Web-Oberfläche hoch, die App pollt und synchronisiert.
  - Aufwendig: **eigenes Portal** mit Backend, Speicher, Geräte-Pairing (Code auf dem TV) und Anmeldung. Bedeutet laufende Kosten und Wartung. Nur bauen, wenn der LAN-Upload nicht reicht.
  - Google Drive wegen OAuth am aufwendigsten; eher meiden.
- Mehrere Playlists, Zeitpläne (z. B. abends dunkler).
- Wärmefilter/Rotfilter als Option im Wiedergabebild.

## Technik
- Sprache: Kotlin. UI: Jetpack Compose for TV (`androidx.tv`) oder, falls Fokus-Probleme auftreten, Leanback.
- Wiedergabe: Media3 / ExoPlayer, `RepeatMode.ONE`, Hardware-Decoding. Auf Speicherverbrauch und Codec-Unterschiede achten (Fire TV Cube hat begrenzten RAM).
- Bilder: Coil.
- Build: Gradle (Kotlin DSL), Version Catalog, CI über GitHub Actions: baut eine signierte Release-APK bei jedem Tag `v*` und hängt sie an das GitHub Release.
- Signierung: Keystore als GitHub-Secret, nie ins Repository.
- Paketname: `de.<nutzer>.tvwall` (Platzhalter, vor dem ersten Release festlegen).

## Repository-Struktur (Vorschlag)
```
tvwall/
├─ CLAUDE.md
├─ README.md            # Nutzer-Anleitung: Installation per Downloader
├─ app/                 # Android-Modul
├─ docs/                # Einrichtung, Fehlersuche
└─ .github/workflows/   # build.yml, release.yml
```

## Arbeitsweise für Claude Code
- Arbeite in kleinen Schritten, die jeweils ein lauffähiges Ergebnis liefern. Nach jedem Schritt erklären, wie man es testet.
- Vor größeren Entscheidungen (Compose TV vs. Leanback, Server-Bibliothek) kurz Alternativen nennen und eine Empfehlung geben.
- Keine Funktion bauen, die ADB oder Root voraussetzt, ohne vorher zu fragen.
- Fehlerfälle von Anfang an einplanen: Dateiformat nicht abspielbar, App im Hintergrund beendet, Netzwerkwechsel, Fire OS beendet den Server nach Standby.
- Code sauber und knapp kommentiert. Keine toten Abhängigkeiten.
- Commit-Nachrichten auf Englisch, UI-Texte auf Deutsch.

## Annahmen, die am Gerät geprüft werden müssen
- Ob Fire OS den HTTP-Server im Vordergrund ausreichend lange laufen lässt.
- Wie sich 4K-Loops auf dem Cube und dem Sony in Bezug auf Ruckeln und Speicher verhalten (Test mit 1080p und 4K).
- Ob der Sony einen Eintrag für fremde Bildschirmschoner anzeigt.
- Welche Fire-OS-Version der Cube hat, denn davon hängen Berechtigungen und Verhalten ab.

## Akzeptanzkriterien MVP
1. APK lässt sich per Downloader auf dem Cube und auf dem Sony installieren.
2. App erscheint im TV-Launcher mit Banner.
3. Video-Loop läuft im Vollbild, schleift nahtlos und lässt sich mit der Fernbedienung beenden.
4. Datei-Upload vom Handy über die angezeigte Adresse klappt und die Datei erscheint in der Bibliothek.
5. Komplette Bedienung ohne Maus, Touch oder ADB.

## Erster Auftrag
Lege das Projekt an: Gradle-Projekt mit TV-Manifest, einer Startseite mit Fokus-Navigation und einem Vollbild-Player, der eine Beispieldatei im Loop abspielt. Danach die GitHub-Actions-Pipeline, die eine APK baut. Erst dann Medienbibliothek und Upload-Server.
