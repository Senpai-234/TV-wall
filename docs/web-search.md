# Web-Suche einrichten

Die Suche (Lupe im Seitenmenü) findet Videos und Bilder auf [Pixabay](https://pixabay.com),
die ins Querformat des Fernsehers passen. Ein Treffer wird mit OK in deine Medien geladen,
danach spielt OK ihn ab.

## Einmalig: kostenlosen Schlüssel holen

1. Auf pixabay.com oben rechts **Beitreten** wählen und ein kostenloses Konto anlegen.
2. Angemeldet [pixabay.com/api/docs](https://pixabay.com/api/docs/) öffnen. Unter „Parameters“
   steht bei **key** dein persönlicher Schlüssel. Ihn kopieren.
3. TVWall am Fernseher öffnen. Am PC die Adresse aus dem Plus-Menü öffnen (Upload-Portal).
4. Ganz unten „Web-Suche: Pixabay-Schlüssel“ aufklappen, Schlüssel einfügen, **Speichern**.

Der Schlüssel bleibt nur auf dem Fernseher. Er steckt nicht in der APK und nicht im Repository.

## Warum Pixabay

- Videos und Fotos, versteht deutsche Suchwörter, Filter für Querformat.
- Die API-Regeln erlauben eine solche App. Pexels verbietet Wallpaper-Apps ausdrücklich,
  Unsplash hat keine Videos.
- Pixabay verlangt: Quelle anzeigen (steht über den Treffern), Suchergebnisse 24 Stunden
  zwischenspeichern (macht die App) und Dateien herunterladen statt direkt verlinken (macht die App).

## Grenzen

- Videos werden in Full HD geladen (schont den Fire TV Cube), Bilder in bis zu 1280 Pixel Breite.
- Pixabay erlaubt rund 100 Suchen pro Minute. Bei „Zu viele Suchen“ kurz warten.
