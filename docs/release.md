# Release erstellen

Die APK wird von GitHub Actions gebaut und signiert. Sobald ein Tag `v*` (z. B. `v0.1.0`) gepusht wird, erscheint die fertige Datei `TVWall-v0.1.0.apk` unter **Releases**. Von dort lädt die Downloader-App sie auf den Fernseher.

## Einmalig: Signier-Schlüssel anlegen

Android installiert Updates nur, wenn sie mit **demselben Schlüssel** signiert sind. Den Keystore daher gut sichern (z. B. im Passwort-Manager) und **nie ins Repository legen**. Geht er verloren, muss die App vor dem nächsten Update deinstalliert werden.

Mit Java-`keytool` (kommt mit Android Studio bzw. jedem JDK):

```
keytool -genkeypair -v -keystore tvwall-release.jks -alias tvwall -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` fragt nach einem Passwort und nach Namensangaben (die dürfen beliebig sein).

Den Keystore als Base64-Text umwandeln:

- Linux / macOS: `base64 -w0 tvwall-release.jks > keystore.txt` (macOS: `base64 -i tvwall-release.jks -o keystore.txt`)
- Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("tvwall-release.jks")) | Set-Content keystore.txt`

## Einmalig: Secrets in GitHub eintragen

Im Repository: **Settings → Secrets and variables → Actions → New repository secret**. Vier Einträge:

| Name | Inhalt |
|---|---|
| `KEYSTORE_BASE64` | kompletter Inhalt von `keystore.txt` |
| `KEYSTORE_PASSWORD` | Passwort des Keystores |
| `KEY_ALIAS` | `tvwall` (bzw. der gewählte Alias) |
| `KEY_PASSWORD` | Passwort des Schlüssels (bei `keytool` meist dasselbe wie oben) |

Danach `keystore.txt` löschen.

## Release auslösen

```
git tag v0.1.0
git push origin v0.1.0
```

Der Workflow **Release** setzt `versionName` aus dem Tag (`0.1.0`) und zählt `versionCode` bei jedem Lauf hoch. Fehlt ein Secret, bricht er mit einer klaren Meldung ab.

Testlauf ohne Release: **Actions → Release → Run workflow**. Die signierte APK liegt dann nur als Artefakt am Lauf.

Bei jedem Push und Pull Request baut der Workflow **Build** zusätzlich eine Debug-APK, um Build-Fehler früh zu sehen.
