# Web-Suche einrichten

Die Suche (Lupe im Seitenmenü) findet Videos und Bilder auf [Pixabay](https://pixabay.com)
und Fotos auf [Wikimedia Commons](https://commons.wikimedia.org), die ins Querformat des Fernsehers passen.
Treffer, die das Suchwort wirklich in der Beschreibung haben, stehen oben; darunter folgen „ähnliche Treffer“. Ein Treffer wird mit OK in deine Medien geladen,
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

## Reiter

- **Alle Ergebnisse**: Videos und Bilder aus allen Quellen gemischt.
- **Videos** / **Bilder**: nur Videos bzw. nur Bilder, ebenfalls aus allen Quellen.

Quellen: Pixabay (mit Schlüssel), Wikimedia Commons, NASA (Weltraum und Erde, gemeinfrei, ohne Schlüssel)
und Coverr (kurze Video-Loops, optional mit eigenem kostenlosem Schlüssel, 50 Suchen pro Stunde).
Pexels und Unsplash sind bewusst nicht dabei: Ihre API-Regeln verbieten Wallpaper-Apps.

Coverr-Schlüssel: kostenloses Konto auf coverr.co, dann unter coverr.co/developers eine App anlegen
und den Schlüssel im Upload-Portal unter „Web-Suche: Schlüssel“ eintragen.

## Welche Quelle wofür

- **Pixabay** ist Stockmaterial: schöne Natur-, Stadt- und Abstrakt-Videos. Markennamen (z. B. Mercedes)
  und Spiele (z. B. Minecraft) gibt es dort kaum, weil Fotografen dort keine fremden Marken hochladen dürfen.
  Pixabay zeigt dann ähnliche Inhalte, etwa andere Autos.
- **Wikimedia Commons** (ohne Schlüssel) hat viele Fotos von echten Autos, Orten und Dingen,
  frei lizenziert, dazu einige Videos (WebM). Fotograf und Lizenz stehen unter jedem Treffer.
- Spielszenen (Minecraft usw.) gehören den Spielefirmen. Eine legale Quelle mit Such-API dafür gibt es nicht.
  Eigene Aufnahmen oder offizielle Hintergründe lassen sich aber über das Upload-Portal oder per Web-Adresse laden.

## Grenzen

- Videos werden in Full HD geladen (schont den Fire TV Cube), Bilder in bis zu 1280 Pixel Breite.
- Pixabay erlaubt rund 100 Suchen pro Minute. Bei „Zu viele Suchen“ kurz warten.
