# WorldEvolution – Skyblock & Citybuild in EINEM Plugin (Paper 26.3)

**Ein Jar statt sieben:** Core, Gameplay, Bank, Ränge, Social, Admin & AntiCheat laufen jetzt als ein Plugin
`WorldEvolution-x.jar`. Datenbank: **MySQL 5.7/8.x oder MariaDB**. Java **25**, Paper **26.3**.

**Download:** [Releases → latest](https://github.com/conlog06/worldevolution/releases/tag/latest) (wird bei jedem Push auf `main` gebaut)

## Neu in 2.18.1 – Bugfixes & Performance

**Behoben**
- Geld & Bankkonten werden pro Spieler/Konto in fester Reihenfolge gespeichert; schnelles Wiedereinloggen lädt nie einen alten Stand
- Silvester-Countdown startet auch nach einem Ruckler oder Neustart kurz vor Mitternacht
- Minions und Grundstücks-Anträge lassen sich nicht mehr doppelt auslösen (zwei offene Menüs)
- Neuer Grundstücksbesitzer erbt keine alten Sperren, Begrüßungen, Zeiten & Schalter
- Grundstücks-Zeit & Begrüßung greifen auch bei Teleports; teure Spawner überleben Explosionen; `/kill` in der Gruft kostet keine Items
- Magnet/Haustier/Boss: kein Fehler mehr, wenn Item oder Spieler genau auf der Stelle liegt
- Aufräumen lässt Deko-Items liegen und meldet sich erst ab `lag-guard.min-items`

**Schneller:** Spielernamen, Inventar-Schutz, Itemwerte, Haustiere, Kosmetik und Magnet arbeiten mit Zwischenspeichern;
Aether-Portale laden Chunks im Hintergrund; gesammelte Datenbank-Schreibvorgänge laufen in einem Commit.

## Neu in 2.18.0 – Kontrolle, Komfort & Ausrüstung
- **📒 Handels-Log** (`/welog [spieler]`): Trades, Auktionen, Grundstücke, Mieten, Codes & große Geldbewegungen – `crafterteam.log.admin`
- **📊 Wirtschafts-Übersicht** (`/wewirtschaft`): Geld im Umlauf und Einnahmen/Ausgaben je Feature (1/7/30 Tage)
- **🧱 Block-Log & Rollback** für Stadt + Spawn-Stadt: `/wecheck`, `/werollback <spieler> <2h> [radius]` (Vorschau, rücknehmbar; ohne Kisteninhalte) – `crafterteam.blocklog.admin`
- **🗂 Hauptmenü**: sechs Bereiche mit allen Features als Knöpfe
- **🎒 Rucksack** (`/rucksack`, 9–54 Plätze), **Sortieren** (Shift + Rechtsklick auf leeres Feld, `/sortieren`), **🎁 Codes** (`/code`, Team: `/wecode`)
- **📘 Verzauberungen** (`/verzaubern`): Holzfäller, Bohrer, Schmelzer, Magnet, Erntehelfer, Lebensraub, Weisheit
- **🧿 Talismane** (`/talismane`): 8 Dauerboni, 3 gleichzeitig; Splitter aus Gruft, Bossen & Bestiarium
- **🌀 Stapelbare Spawner** (`/spawner`): bis 16 in einem Block, Tiere als ein Stapel; kein Job-Geld für Spawner-Tiere
- **🏗 Bauwettbewerb** (`/bauwettbewerb`): 2–12 Spieler, Thema, Kreativmodus, Abstimmung
- `weselbsttest` (Konsole) prüft Handels-Log, Block-Log & Spawner

## Neu in 2.17.0 – Absicherung, Gruft, Prestige & Gemeinschaft
- **🎒 Inventar-Schutz**: Spleef, Bogenschießen & Schneeballschlacht sichern Inventare als Datei, nach einem Absturz gibt es sie beim Join zurück
- **💎 Itemwert in der Beschreibung** (nur Anzeige, echte Items unverändert; `/wert anzeige` schaltet um, `worth.lore`)
- **🔑 Grundstücke vermieten**: `/plot vermieten <preis pro woche>`, `/plot miete` (Mieter dürfen bauen, bis 4 Wochen im Voraus)
- **⚔ Gruft** (`/gruft`): Dungeon-Instanzen für 1–4 Spieler, 5 Stufen, 4 Wellen + Endboss, Bestzeiten, kein Item-Verlust
- **🌟 Prestige** (`/prestige`): OneBlock neu starten, dauerhaft mehr Job-Geld & Minions
- **🎓 Tutorial** (`/tutorial`), **💤 AFK** (`/afk`), **📖 Bestiarium** (`/bestiarium`), **🏛 Museum** (`/museum`, Admin: `/museum podest <1-9>`),
  **🎟 Lotterie** (`/lotterie`), **🗳 Votes** (`/vote`, Votifier oder Konsole `wevote <spieler>`), **💍 Hochzeit** (`/heiraten`, `/ehe`)
- **🌐 Englisch** für die Texte aus 2.15–2.17 (Sätze mit Zahlen/Namen mittendrin bleiben teils deutsch)
- Selbsttests beim Start & im Smoke-Test: Inventar-Sicherung, Itemwert-Pakete, Bau & Monster aller Gruft-Stufen (`/wegruft`)

## Neu in 2.16.0 – Welten, Boss, Wirtschaft & Grundstücke
- **Strukturen besser verteilt** (Farmwelt, Nether, End, Aether): Raster statt Zufall – max. 1 Struktur je 10×10 Chunks
  (Nether 9×9, Aether 7×7, Aether-Dungeons 16×16), nur auf ebenem, trockenem Land, nicht am Spawn, nie mehr auf Bäumen/Wasser
- **Mehr Custom-Welt**: ☄ Meteoritenkrater, ⛲ Wunschbrunnen, ⛏ verlassene Minen, 🔥 Nether-Außenposten,
  Felsbrocken, umgestürzte Stämme, Beerensträucher, Kürbis-/Melonenfelder, Glutsäulen & Kristallnester (Nether), Amethyst & Erz-Brocken (Aether)
- **Boss schwerer**: 2,5× Leben (+50 % je weiterem Spieler), mehr Schaden, Rüstung, max. 5 % Schaden pro Treffer,
  Wut-Phase (< 50 %) & letztes Gefecht mit Schild (< 20 %), Fähigkeiten öfter
- **Boss-Siegel nur noch per Rezept** (`/rezepte`): 4 Siegel-Fragmente + 4 Goldblöcke + 1 Diamantblock; Fragmente aus Strukturen,
  Dungeons, Bossen & selten von Monstern; automatische Bosse standardmäßig aus (`boss.auto-spawn`)
- **💎 Itemwert** wie auf SMP (`/wert`, `/wert inv`, Actionbar) – Shop-Preise, Grundwerte & aus Rezepten berechnet
- **💰 Teurere Preise**: `economy.price-multiplier: 2.0` für alle Käufe (Verkaufspreise bleiben)
- **🔗 Grundstücke zusammenlegen** (`/plot merge`), **🏷 Grundstücks-Markt** (`/plot verkaufen`, `/plot markt`), **🏠 Fertighäuser** (`/plot fertighaus`)
- **📝 Inaktive Grundstücke beantragen** (`/plot beantragen`): Besitzer ≥ 180 Tage offline & unbebaut → Admin bestätigt in `/plot antraege`
- **🤖 Minions** (`/minions`), **🏦 Kredite** (`/kredit`), **💀 Kopfgeld** (`/kopfgeld`), **🍲 Kochen & Brauen** (8 Gerichte mit Buffs),
  **⭐ Insel des Monats** (`/inselvote`), **🌴 Insel-Stil** (`/inselstil`: Biom, Wetter, Zeit), **☃ Schneeballschlacht** (`/schneeballschlacht`)
- **🧹 Lag-Schutz**: Item-Clear mit Vorwarnung, Limits für Trichter/Observer/Kolben pro Chunk, Redstone-Bremse

## Neu in 2.15.0 – Citybuild-Fixes & Performance
- **Bugfix Citybuild**: keine wilden Zombies/Skelette/Phantome mehr auf Straßen & Grundstücken (bestehende werden weggeräumt),
  keine wilden Tiere auf Straßen, Türen/Explosionen/Endermen zerstören nichts mehr
- **Tierschutz**: Tiere, Villager, Rüstungsständer & Rahmen auf Grundstücken können Fremde nicht töten/scheren/anleinen
- **Tier-Limit pro Chunk** (Stadt 40, Inseln 60) gegen Lag durch Riesenfarmen (`city-rules.*`)
- **/plot**: Monster-Spawn, PvP, Besucher, Tiere für Fremde, Tageszeit & Begrüßung pro Grundstück, Spieler aussperren
- **Performance**: 3D-NPCs/Stadtbewohner rechnen weniger (Spielerliste pro Tick, ferne NPCs halbe Rate)

## Neu in 2.14.0 – Englisch
- **Übersetzung über das Resource-Pack**: rund 1.700 Texte (Menüs, Meldungen, Items) erscheinen für Spieler mit englischer
  Client-Sprache auf Englisch – automatisch, ohne Einstellung. Wörterbuch: `src/main/resources/i18n/en.json`, Pack-Skript `tools/pack/lang.py`.
  Texte mit eingesetzten Werten (Namen, Zahlen mitten im Satz) bleiben teils deutsch. Aus: `lang.translate: false`
- **Hüte kippen mit dem Kopf** (`cosmetics.pitch-sign`)

## Neu in 2.13.0 – Stadt, Events & Kosmetik
- **Häuser** `/haus`: Wettbewerb „Schönstes Haus“ (1–5 ★, Wochensieger), Gästebuch, Türklingel, besuchen
- **Fahrender Händler** `/haendler`: jede Woche an einer anderen Kutschenstation, 6 seltene Waren
- **Stadtkasse** `/stadtkasse`: Steuern auf Shop-Umsatz & Miete; der Bürgermeister gibt sie aus (Bonus-XP, Aufträge, Markt, Feuerwerk, Spende)
- **Belagerung** `/belagerung`: Wellen an den Stadttoren, Stadt-Leben, Boss – automatisch sonntags 19 Uhr (`siege.*`)
- **Silvester**: Countdown, Feuerwerk über dem Palast & Neujahrs-Belohnung (`/silvester test`) · **Event-Kalender** `/kalender` (+ Dashboard, Discord)
- **Minispiele**: Spleef & Bogenschießen im Kolosseum, Verstecken in der Stadt, wöchentliches Labyrinth mit Fallen (`crafter_maze`)
- **Haustier-Level** (Magnet, Glück, Bonus+1) · **Kosmetik** `/kosmetik`: 3D-Hüte, Flügel/Rucksäcke, Spuren, Emotes (`/emote`)
- **Clan-Level & Clan-Aufgaben** `/clanlevel`: Bankzinsen, HQ-Banner, +10 % Punkte
- **Post** `/post` (Briefe & Pakete, auch offline) · **Discord-Live-Status** (`discord.status-webhook`) · **Performance-Wächter** `/perf`
- **Englisch** (Grundgerüst: Hilfe & Willkommensbuch nach Client-Sprache, `lang.force`)
- Pack-Skripte: items → pets → npcmodels → furniture → cosmetics → gui → gui2 → skins → sounds → **lang**

## Neu in 2.12.0 – Stadtleben, Minispiele & Fortschritt
- **Möbel** `/moebel`: 16 3D-Möbel (Stuhl, Sofa, Bett, Lampen, Kamin …) – aufstellen, hinsetzen, drehen, abbauen; nur wo man bauen darf
- **Kutschenstationen** `/reise`: Schnellreise zwischen 10 Stadtvierteln, Kutscher-NPCs (`travel.*`)
- **Tag & Nacht**: Laternen gehen abends an (`/laterne setzen`), Bewohner gehen heim, Nachtwächter laufen Streife (`daynight.*`)
- **Schwarzes Brett** `/brett`: Biete/Suche zwischen Spielern, mit Postfach
- **Clans**: Verwaltungsmenü (befördern, kicken, einladen, Farbe, Einladungen annehmen) in `/clans` und in der Lobby;
  **Clan-HQ** `/miete clan`; **Clan-Krieg** `/clankrieg` (bis 5 gegen 5 im Kolosseum)
- **Minispiele**: Dach-Parkour `/parkour`, Pferde-/Bootsrennen mit Wetten `/rennen`, wöchentliche Schatzsuche `/schatz`
- **Erfolge** `/erfolge`: 23 Kategorien × 5 Stufen mit Medaillen · **Herausforderungen** `/challenges` mit Serien-Bonus · **Sammelbuch** `/sammelbuch`
- **Web**: Spielerprofil `/spieler?name=…`, Spielersuche, Admin-Statistik (`web-api.admin-token`, `…/?admin=<token>`)
- **Backups** jede Nacht nach `plugins/WorldEvolution/backups` (`/webackup` sofort)
- Neue NPC-Aktionen: MOEBEL, REISE, BRETT, RENNEN, PARKOUR, SCHATZ, ERFOLGE, CHALLENGES, SAMMELBUCH
- Pack-Skripte (Reihenfolge): items → pets → npcmodels → **furniture** → gui → gui2 → skins → sounds

## Neu in 2.11.0 – Lebendige Stadt
- **/hilfe** (Menü mit allen Themen) + **Willkommensbuch** beim ersten Join (`/hilfe buch`)
- **config.yml ergänzt sich selbst**: fehlende Einstellungen aus neuen Versionen werden beim Start eingetragen (eigene Werte bleiben)
- **Häuser kaufen/mieten**: 798 leere Häuser der TempestCity-Map als Mietfläche „Haus“ (`/miete`), gleiche 120-Tage-Regel
- **Stadtbewohner**: 3D-Figuren laufen die Alleen ab, winken, reden beim Anklicken (`citizens.*`)
- **Stadtpferd** `/pferd` in Spawn-Stadt & Stadtwelt (verschwindet beim Absteigen)
- **Stadt-Events** `/events`: Markttag (Shop-Verkäufer +10 %), Erntefest (Aufträge ×1,5), Turnier-Abend (Fr 20 Uhr)
- **K.-o.-Turnier** `/turnier beitreten` im Kolosseum, Admin: `/turnier start` (`crafterteam.events.admin`)
- **3D-Bosse**: Frostkönig + Dungeon-Wächter als große 3D-Modelle mit Schlag-Animation (`boss.types.*.model`)
- **Eigene Sounds** (Menüs, Kolosseum, NPCs, Events, Bosse) – ohne Pack Vanilla-Ersatz
- **Discord-Webhook** (`discord.webhook`): Rekorde, Turniersieger, Bürgermeister, Mietflächen-Warnungen
- **Dashboard**: Mietflächen-Karte (zoombar, frei/vermietet) + Kolosseum-Rangliste (`/api/rentals`, `/api/arena`)

## Neu in 2.5.0 – „alles“
Jedes Feature lässt sich in der `config.yml` unter `features:` einzeln abschalten.

| Feature | Befehl | Kurz |
|---|---|---|
| 🎄 Weihnachts-Event | `/advent`, `/eventshop` | 24 Türchen, Geschenke in allen Welten, Lebkuchen-Währung, Frostkönig-Boss (Dez.) |
| 🏛 Aether-Dungeons | Leitstein-Altar | Bronze → Silber → Gold, Wächter-Bosse, Dungeon-Schlüssel, Belohnungstruhe |
| ⚒ Aether-Ausrüstung | `/schmiede` | Himmelskristall (Amethyst im Aether) + Sternenstaub → 6 Teile mit Effekten (Doppelsprung, kein Fallschaden …) |
| ☁ Aether-Extras | – | Wolkenschafe (Wolkenwolle = Wolke unter dir), Sternschnuppen |
| 📈 Fähigkeiten | `/skills`, `/skills top` | Bergbau, Farmen, Holz, Kampf, Fischen bis Lv. 50, Perks |
| 📜 Story | `/story` | 11 Kapitel „Das Erbe des Himmels“ mit Archivar Eldrin |
| 🐾 Haustiere | `/pets` | 6 schwebende Begleiter mit Bonus |
| ⚔ Clan-Wettbewerb | `/clanwar` | Wochenpunkte, Top 3 bekommen Geld in die Clanbank |
| 🏪 Spieler-Shops | `/shophilfe` | Schild `[Shop]` an Truhe: Menge, `K 500` / `V 500` |
| 📊 Börse | `/boerse` | 12 Rohstoffe mit Live-Kursen |
| 🏛 Bürgermeister | `/wahl` | Monatliche Wahl, Gehalt, Stadt-Bonus für alle |
| 🛠 Admin | `/weadmin` | Items geben, Bosse, Spielerwerte, globale Werte |
| 🌐 Dashboard | `web-api.enabled` | `http://server:8095/` + JSON (`/api/stocks` …) |

NPC-Aktionen (`/npc`): `STORY`, `SKILLS`, `SCHMIEDE`, `EVENTSHOP`, `PETS`, `BOERSE`, `CLANWAR`, `WAHL`.

## Neu in 2.4.0

- **Clanbank & Clantresor für Netzwerk-Clans** (BungeeSystem): `/clanbank [einzahlen|abheben <Betrag|alles>|log]` und `/clantresor` – vom Proxy aus auch `/clan bank` · `/clan tresor`. Einzahlen & Reinlegen darf jeder, Abheben & Rausnehmen nur Leader/Moderatoren. Tabellen `we_clan_bank`, `we_clan_bank_log`, `we_clan_vault`. Liegen die `ls_*`-Tabellen in einer anderen Datenbank: `config.yml → network.clan-database`.
- **Clan-Farbe** (`/clan color`) im Tab & Chat.
- **Rang Mallaga** (Badge Türkis → Blau) direkt unter Owner – wird in bestehende `ranks.yml` automatisch eingefügt.

## Startwahl: Skyblock ODER Citybuild
Beim ersten Betreten (und bei jedem neuen Profil) wählt der Spieler seinen Start – die andere Welt wird freigeschaltet:

| Start | Sofort | Freischalten der anderen Welt |
|---|---|---|
| ☁ **Skyblock** | OneBlock-Insel ▸ Phasen ▸ LuckyBlocks ▸ Themen-Inseln | **Citybuild:** `paths.city.required-themes` Themen-Inseln (Standard 4) + Grundstückspreis (`city.claim-cost`) |
| 🏙 **Citybuild** | eigenes Grundstück (gratis), Farmwelten, Shop, AH | **Skyblock:** Grundstück auf Stufe `paths.skyblock.required-plot-level + 1` + `paths.skyblock.unlock-cost` Coins |

- `/skyblock` (`/sb`) · `/citybuild` (`/cb`) – zur Welt, ohne Profil Startwahl, gesperrt → Freischalt-Menü · `/skyblock menu` = beide Welten im Überblick
- Gesperrte Welt ist wirklich zu: Citybuild-Starter landen bei `/is home`, Void-Rettung usw. in der Stadt, Themen-Inseln gehen erst nach der Freischaltung
- Pro Profil gespeichert (`ct_islands.start_path`, `sky_unlocked`, `city_unlocked`) – bestehende Profile werden automatisch Skyblock-Starter, wer schon ein Grundstück hat, hat Citybuild frei
- Scoreboard, Hauptmenü (`/menu` → 🌍), Fortschritts-Stufen & Lobby-Level passen sich dem Weg an

## Neu in 2.3
- **Neuer Aether** (eigener Generator, alte Aether-Welt wird einmal neu erzeugt – `aether.reset-on-update`):
  große schwebende Kontinente + hohe Inseln über einem Wolkenmeer, **türkises Gras & lila Himmel** (eigene Biome per
  eingebautem Datapack), **Goldener Hain** mit goldenem Laub, Himmelsstein, Himmelskristall-Adern, Seen, Bäume & Blumen
- **Aether-Portal:** Glowstone-Rahmen (wie Netherportal) + Wassereimer → Portal; im Aether entsteht automatisch ein Rückportal
- **Wolken:** weiß = kein Fallschaden, blau = Sprungwolke, gold = Schwebewolke; wer aus dem Aether fällt, schwebt zur Erde
- **Himmelsschweine** mit goldenen Flügeln – mit Sattel fliegen (Blickrichtung, Springen = steigen)
- **Moderne Menüs (Wynncraft-Stil):** mit Netzwerk-Pack haben alle Menüs Hintergrundbilder, die Startwahl zeigt Skyblock-
  und Citybuild-Karten, die Profile sind Charakter-Karten (`core.yml → design.textured-menus`)
- **Profilwechsel kostet Aufwand** (`profiles.switch`): 60 min Abklingzeit, 20 min Spielzeit auf dem aktuellen Profil,
  5.000 Coins, 5 s stillstehen (Bypass: `crafterteam.profiles.bypass`)
- **CI-Smoke-Test:** jeder Push startet einen echten Paper-26.3-Server mit MySQL, generiert Aether/Farmwelten und prüft das Log

## Neu in 2.2
- **Profil abschließen:** Ein neues Profil gibt es erst, wenn alle eigenen abgeschlossen sind (Skyblock + Citybuild frei,
  Insel-Level 30, Grundstück Stufe 2 – `profiles.complete`). Abschluss = Titel, Broadcast, 50.000 Coins, 25 Kristalle, Mythic-Key
- **Citybuild → Skyblock über Stadt-Meilensteine** (`paths.skyblock.milestones`): Grundstück ausbauen, 2.500 Blöcke bauen,
  1.500 Blöcke in Farmwelten abbauen, 150 Monster jagen, 20.000 Coins im Shop verdienen, einen Welt-Boss besiegen – dann 25.000 Coins
- **Bosse in allen Welten** (`boss.types`, `world:`): Überwelt (Brutalo, Knochenkönig, Spinnenkönigin), Nether (Glutfürst, Witherfürst,
  Bastionsherr), End (Leerenwächter), Aether (Sturmkönig, Himmelswächter) – Bossleiste, neue Fähigkeiten (Feuerbälle, Sturm, Levitation,
  Wither, Gift, Teleport). Automatisch dort, wo Spieler sind
- **Boss-Altäre** (Überwelt, Nether, End, Aether-Wolkenschrein): 🔮 **Boss-Siegel** draufklicken → Boss beschwören (10 min Abklingzeit).
  Siegel aus Struktur-Kisten, Bossen (25 %) und der Mythic-Crate
- **Neue Strukturen:** Aether – Himmelstempel, Wolkenschrein, Sturmturm (Breeze-Spawner), Himmelsruine, Himmelsgarten; Überwelt – verfallenes Haus
- **Neue Items:** 🔮 Boss-Siegel (Echo-Splitter, 1006), 🪶 Himmelsfeder (Feder, 1007 – sanfter Fall + Sprungkraft)
- **Chat mit Rang** (Badge, Namensfarbe, Clantag – `ranks.yml → network.chat`), eigene **Join-/Quit-Nachrichten** (`config.yml → messages`)
- Fixes: WE-Coin/Kristall-Glyphen in richtiger Größe, kein doppeltes Coin-Symbol, keine roten Zahlen im Scoreboard,
  neuer LuckyBlock-Look, keine „Attack Damage“-Zeilen in Menüs, LobbySystem findet auch ältere Profile

## Rangsystem (Netzwerk)
Im Netzwerk gelten **dieselben Ränge wie im LobbySystem**: Rang = erster Eintrag in `ranks.yml → network.ranks`, dessen
Permission (`lobbysystem.rank.owner`, `…premium`, `…vip` …) der Spieler über LuckPerms hat. Gekauft wird im Rang-Shop der Lobby.
- **Vorteile:** jeder Netzwerk-Rang verweist mit `perks:` auf einen WE-Rang (`ranks:`) → dessen Permissions (Insel-Fly, Profil-Slots, /ec …).
  Standard: VIP → Premium-Vorteile, Premium → VIP, Premium+ → Crafter, Elite/Legende → VIP+, Team-Ränge → Team-Werkzeuge
- **Tab:** Rang-Badge aus dem Netzwerk-Pack + Clantag vom BungeeSystem, sortiert nach Rang; Scoreboard zeigt den Rang
- Rang-Wechsel (z. B. in der Lobby gekauft) wird alle 30 s ohne Rejoin übernommen
- `/rank` zeigt Rang & Vorteile, `/rank list` alle Netzwerk-Ränge; `/rank set` und `/rangshop` verweisen auf Lobby/LuckPerms
- `ranks.yml → mode: own` = altes eigenes Rangsystem mit Rangshop für WE-Coins

## Ressourcenpaket (eigene Items)
| Item | Basis | custom_model_data |
|---|---|---|
| ⚒ Hammer · 🌾 Erntehelfer · ⚡ Blitzstab · ✚ Heilstab · 🧲 Magnet | Netherit-Spitzhacke · Goldhacke · Lohenrute · Endstab · Leitstein | 1001–1005 |
| 🔑 Crate-Keys Common / Epic / Mythic | Haken | 2001 / 2002 / 2003 |
| 🍀 LuckyBlock | Schwamm (Blocktextur → goldener ?-Block) | – |
| WE-Coin & Kristall im Scoreboard | Schrift-Glyphen `\uE300` / `\uE301` | – |

Ohne Pack sieht man das normale Vanilla-Item (kein lila-schwarzer Würfel). Im Netzwerk steckt alles im **LobbySystem-Pack**
(ab 2.18), das BungeeSystem verteilt es einmal pro Sitzung. Quelle: `resourcepack/`, Texturen neu erzeugen:
`python3 tools/pack/items.py resourcepack && python3 tools/pack/pets.py resourcepack && python3 tools/pack/npcmodels.py resourcepack && python3 tools/pack/gui.py resourcepack && python3 tools/pack/gui2.py resourcepack && python3 tools/pack/skins.py resourcepack`. Ohne Netzwerk: Pack zippen, hosten und in `core.yml → resourcepack` eintragen.

## Eigene Coins
WorldEvolution hat seine **eigene Währung** (`bank.yml → currency`), komplett getrennt von den Lobby-Coins
(LobbySystem / BungeeSystem `/coins`). Mit Vault werden die WE-Coins als Economy (Priorität *Highest*) angeboten –
Shop-/Jobs-Plugins auf dem WorldEvolution-Server nutzen dann die WE-Coins. Tipp: im LobbySystem auf diesem Server `vault: false`.

## Netzwerk (BungeeSystem + LobbySystem)
| Teil | Was passiert |
|---|---|
| **BungeeSystem** (ab 1.5.0) | `/skyblock`, `/citybuild`, `/worldevolution` (`/wev`) auf dem Proxy → leerster `WorldEvolution*`-Server + direkt in die richtige Welt (`WE_GOTO`). Freunde, Party, Clans, Strafen & Chat übernimmt der Proxy |
| **LobbySystem** (ab 2.17.0) | Navigator/NPC „World Evolution“ öffnet die Auswahl Skyblock / Weiterspielen / Citybuild mit dem Stand des Profils; das Ziel kommt über `ls_game_joins` an. Im Game-Modus auf dem WE-Server: Insel-Level im Lobby-Profil & `/setleaderboard worldevolution_level` |
| **LuckPerms** | Ränge im Scoreboard kommen aus LuckPerms, das eigene Rangsystem bleibt aus |

**Wichtig:** gleiche MySQL-Datenbank wie Lobby & Proxy in `core.yml` eintragen (für Lobby-Menü & Lobby-Stats).
Im Netzwerk-Modus (`network.mode: auto` = sobald *BungeeSystemAddon* oder *LobbySystem* auf dem Server liegt) sind die doppelten Module aus:

```yaml
modules:          # true | false | auto
  bank: true
  ranks: auto     # aus, wenn LuckPerms da ist
  social: auto    # Freunde/Clans/msg → BungeeSystem
  admin: true     # invsee, heal, fly, eco …
  punish: auto    # ban/mute → BungeeSystem
  anticheat: true
```

## Installation
1. Alte Jars entfernen (`CrafterCore`, `CrafterGameplay`, `CrafterBank`, `CrafterRanks`, `CrafterSocial`, `CrafterAdmin`, `CrafterAntiCheat`)
2. `WorldEvolution-x.jar` in `plugins/` – optional Vault, LuckPerms, LobbySystem (Game-Modus), BungeeSystemAddon
3. Server starten: Die alten Configs werden automatisch übernommen (`plugins/CrafterBank/config.yml` → `plugins/WorldEvolution/bank.yml` usw.)
4. Datenbank in `plugins/WorldEvolution/core.yml` prüfen, neu starten. HikariCP & Treiber lädt der Paper-PluginLoader beim ersten Start selbst.

| Datei | Inhalt |
|---|---|
| `config.yml` | Module, Netzwerk, Startwahl (`paths`), Welten, OneBlock, City … |
| `core.yml` | Datenbank, Design (Prefix, Farben) |
| `bank.yml` | eigene Coins, Konten, Zinsen |
| `ranks.yml` · `social.yml` · `admin.yml` · `anticheat.yml` | wie vorher in den einzelnen Plugins |

Bauen: `mvn package` → `target/WorldEvolution-x.jar` (JDK 25).

## Performance (2.0)
- Quest-, Battlepass- & Job-Fortschritt wird gebündelt geschrieben (alle 5 s + beim Verlassen) statt bei **jedem** abgebauten Block bis zu 3 SQL-Updates
- Scoreboard schickt nur geänderte Zeilen (vorher: 13 Zeilen MiniMessage-Parsing + Pakete pro Spieler alle 2 s)
- Void-Rettung reagiert nur auf Blockwechsel (nicht auf Kopfdrehen)
- Datenbank wartet beim Stoppen, bis alle Speichervorgänge fertig sind (vorher konnten Inseln/Geld beim Shutdown verloren gehen)
- Fixes: Geld an Offline-Spieler überschrieb den Kontostand, Doppelkäufe konnten unter 0 gehen, Grundstücks-Upgrade/Trust wirkten auf alle Profile, neue Grundstücke ohne Profil-Zuordnung

## Befehle (Core)
| Befehl | Beschreibung | Permission |
|---|---|---|
| `/ccore info` | Status | – |
| `/ccore reload` | `core.yml` neu laden | `crafterteam.admin` |

## Warps, Playerwarps, Booster & CustomItems (konsolidiert)
| Befehl | Beschreibung |
|---|---|
| `/warp` (`/warps`) | GUI mit 4 Welten-RTPs (🌲 Farmwelt · 🔥 Nether · 🐉 End · ☁ Aether) + allen Admin-Warps |
| `/warp farmwelt\|nether\|end\|aether\|[Name]` | Direkt-Teleport (Farmwelten erst ab Citybuild-Grundstück) |
| `/setwarp [Name]` · `/delwarp [Name]` | Admin-Warps (`crafterteam.admin.warp`), gespeichert in `ct_warps` |
| `/pwarp` (`/playerwarp`, `/pw`) | Playerwarps: `set`/`delete`, Besucherzähler, ⭐ 1–5-Sterne-Bewertung per GUI (jeder außer dem Besitzer), sortiert nach Bewertung · max. 1 Warp (Premium: 2) |
| `/booster` (`/boosters`) | 3 Booster (⛏ Break = Eile I–III · ✈ Fly = Insel/City/überall je Stufe · 📈 XP = 1.5x/2x/3x) × 3 Stufen, 30 Min, Kauf im GUI |
| `/crystals give [Spieler] [Anzahl]` | ❖ Kristalle (eigene Booster-Währung, `ct_crystals`) – auch im Scoreboard sichtbar. Quellen: Daily-Reward +1, Boss-Kill +5, Achievement +10 |
| `/citem give [Spieler] [Item]` | CustomItems vergeben (`crafterteam.admin.citem`): hammer, erntehelfer, blitzstab, heilstab, magnet |

**AntiCheat (erweitert):** FastBreak · Xray · Redstone · Fly · Speed · AutoClicker · **Reach** – alle Flags an `crafterteam.anticheat.alerts` + `ct_ac_log`, Einsicht per `/ac` GUI.

**Tab-Vervollständigung:** Alle Spieler-Befehle schlagen nur ONLINE-Spieler vor. Ausnahme: die Sync-fähigen Admin-Befehle `/invsee` & `/ecsee` schlagen ALLE bekannten Spieler vor (Offline-Bearbeitung über das MySQL-Sync-System).

## Economy-Architektur
`crafter-core` definiert `EconomyProvider`; `crafter-bank` registriert sich darüber.
Dadurch nutzen Scoreboard-Coins, LuckyBlock-Geldgewinne und später Citybuild-Shops
& Grundstückspreise automatisch dieselbe Economy – ohne harte Modul-Abhängigkeiten.
Die Clanbank wird vom kommenden Social-Modul über `AccountManager#createClanAccount(...)` angelegt.

## Neue Befehle (Ranks, Social, Teleport)
| Befehl | Beschreibung |
|---|---|
| `/rank` · `/rank list` · `/rank set [Spieler] [Rang]` | Ranksystem (set: `crafterteam.rank.admin`) |
| `/friend` + `add/accept/deny/remove [Spieler]` | Freunde mit GUI & Klick-Buttons |
| `/clan` + `create [Tag] [Name]` · `invite` · `accept` · `leave` | Clans mit GUI & Clanbank |
| `/rtp` (`/wild`) | Welten-GUI: Farmwelt-Teleport – **erst ab Citybuild-Grundstück** (Nether/End soon) |
| `/tpa [Spieler]` · `/tpaccept` · `/tpdeny` | Teleport-Anfragen |

## Profil-System (Hypixel-Skyblock-Stil)
Jeder Spieler hat mehrere Profile (= komplett eigene Insel-Welten mit eigenem OneBlock-,
Phasen- und Themen-Fortschritt). Standard **2 Slots**, per Rang bis **5**
(`crafterteam.profiles.3/4/5` – in CrafterRanks bereits Premium/Mod/Admin zugewiesen).
Co-op: `/is invite [Spieler]` – die Einladung **belegt einen Profil-Slot** des Eingeladenen.
Verwaltung: `/is profiles` oder Klick auf den Kopf im `/menu`. Wechseln teleportiert aufs Profil.
Migration: bestehende Inseln bleiben erhalten (automatische ALTERs beim ersten Start).

## CrafterAdmin (Extra-Plugin)
`/invsee`, `/ecsee`, `/armorsee [Spieler]` (Inventar/Enderchest LIVE, Rüstung als GUI),
dazu `/heal`, `/feed`, `/fly [Spieler]`. Permissions: `crafterteam.admin.[befehl]`.
Jede Aktion wird in MySQL geloggt (`ct_admin_log`: wer, was, wen, wann).

## LuckyBlock-Texturepack
`CrafterTeam-LuckyBlock-Pack.zip` – retexturiert den Schwamm (= LuckyBlock des Modus)
als goldenen ?-Block. Format: min_format 84 / max_format 999 (26.1+, zukunftssicher).
Verteilen z. B. per `resource-pack=` in der server.properties.

## Extras-Update ("alles rein")
| System | Befehl | Details |
|---|---|---|
| 🏆 Achievements | `/achievements` | 8 Erfolge (Phase/Level/Themen/Citybuild/Streak), Auto-Check alle 5s, Coin-Belohnung + Server-Broadcast, `ct_achievements` |
| 🎁 Crates & Keys | `/crates`, `/crate give [Spieler] [Crate] [Anzahl]` | Common/Epic/Mythic, PDC-markierte Key-Items, gewichteter Loot (Geld + Items), Mythic-LuckyBlock-Jackpot droppt Mythic-Key |
| 🔄 Trade | `/trade [Spieler]`, `/trade accept` | Beidseitiges GUI: Items per Klick ins eigene Inventar anbieten (max. 12), BEIDE müssen bestätigen, jede Änderung resettet Bestätigungen, Schließen = Abbruch mit Rückgabe |
| ✨ Cosmetics | `/cosmetics` | 5 Partikel-Trails + 4 Pets (folgen per Teleport, unverwundbar, Namensschild), Auswahl in `ct_cosmetics`, Auto-Apply beim Join |
| 🗿 NPCs | `/npc create [MENU\|SHOP\|AH\|BANK] [Name]` | Unverwundbare Villager ohne KI, öffnen per Rechtsklick GUIs, persistiert in `ct_npcs`, Respawn beim Serverstart |
| ⚔ Welt-Boss | `/boss spawn` (Admin) | Spawnt alle 90 Min. in der Farmwelt (Broadcast mit Koordinaten), 300 HP, glühend – Kill = 5.000 Coins + Epic-Key |

Menu-Framework erweitert: `bottomClick()` (Klicks ins Spieler-Inventar, fürs Trade-GUI) und `onClose()` (Abbruch-Handling).

## Farmwelt-Strukturen & LuckyBlock-Ausbau
- **🏚 Dungeons** (~0,4%/Chunk): unterirdische Mossy-Räume mit Zombie/Skelett-Spawner + Loot-Kiste (25% Common-Key)
- **🍀 LuckyBlock-Tempel** (RAR, ~0,12%/Chunk): Quarz-Tempel mit 4 echten LuckyBlocks auf Säulen, Gold-Altar + Schatzkiste mit garantiertem Epic-Key
- LuckyBlock-Blöcke in ALLEN Farmwelten lösen beim Abbau echte Lucky-Events aus (zählen auch für die Glückspilz-Quest)
- **4 neue LuckyBlock-Events**: CRATE_KEY (Common/Epic je nach Rarität), SUPER_TOOL (Eff V/Unbr III/Fortune-Diamantspitzhacke), LIGHTNING (Blitz + Goldregen), FIREWORKS (Feuerwerk-Show + XP) – jetzt 13 Event-Typen

## Groß-Update: Jobs, Battlepass, Rangshop, Admin & AntiCheat
| System | Befehle | Details |
|---|---|---|
| 💼 Jobsystem | `/jobs` | 6 Berufe (Miner, Holzfäller, Farmer, Jäger, Fischer, Baumeister) mit Level, XP-Balken und skalierendem Lohn (+2%/Level); Aktionen: Break/Kill/Fish/Place; max. 2 aktiv; `ct_jobs` |
| 🎫 Battlepass | `/bp`, `/bp buy`, `/bp give` (Admin) | 50 Level, Free- & Premium-Track (doppeltes Geld + bessere Keys); XP: OneBlock +2, Lucky +10, Quest +50, Job-Level +25; Premium 500k im /rangshop oder /bp buy; `ct_battlepass` + `ct_bp_claims` |
| 💎 Rangshop | `/rangshop` | TEURE Preise: Premium 500k, VIP 1,5M, Crafter 4M, VIP+ 10M + Premium-Battlepass-Kachel; Kauf setzt Rang sofort inkl. Broadcast |
| 👑 14 Ränge | – | Spieler, Premium, VIP, Crafter, VIP+, YT, T-Sup, Supporter, Builder, Developer, Moderator, Mod+, Admin, Owner – mit gestaffelten Permissions (Profile-Slots, Admin-Tools, AC-Alerts) |
| ✒ Signieren | `/sign [Text]`, `/unsign`, `/kopf [Spieler]` | Item signieren kostet 10k, NUR EINMAL möglich (PDC-Schutz), Text erscheint in der Lore; /unsign nur durch den Signierer; Köpfe 25k |
| 🛠 Admin+ | `/eco give\|take\|set`, `/gm`, `/broadcast`, `/clearchat` | Alles mit Permissions + MySQL-Log |
| 🛡 AntiCheat | (CrafterAntiCheat, 7. Plugin) | FastBreak (>18 Blöcke/2s), Xray (Erz-Quoten-Analyse über 250er-Proben), Redstone-Anlagen-Detektor (>3000 Aktivierungen/Chunk/min = Auto-Farm/Lag-Maschine); Alerts an Team + `ct_ac_log`; Bypass-Perm |

## Mega-Update: Aether, Profil-Citys, 1000 Fische, Premium-Features, Boss- & Struktur-Ausbau
- **☁ Aether-Welt** (`crafter_aether`): eigener Generator mit schwebenden Inseln (Erze, Kisten, LuckyBlocks), Zugang übers Welten-GUI
- **🏙 Pro Profil EINE City**: Plots hängen jetzt am Profil (`ct_plots.island_id`, Auto-Migration); Co-op-Mitglieder haben AUTOMATISCH Trust; /city home folgt dem aktiven Profil
- **🎣 Angelsystem**: 1000 deterministische Fische (10 Arten × 10 Präfixe × 10 Suffixe), 5 Raritäten mit Gewichten, Größen-Roll beeinflusst den Wert, Sammlung `ct_fish` mit /fische-GUI, /fischverkauf, Legendary+-Broadcast
- **★ 10 Premium-Features** (auf allen Kaufrängen): /islandfly, /ec, /wb, /hat, /kit (24h), +1 Job, doppelte AH-Slots, 2x Daily, 10% Shop-Rabatt, 3–5 Profil-Slots
- **🎰 Crate-Roulette**: Items rotieren mit Sound und werden langsamer – früh schließen zahlt trotzdem aus
- **⚔ 3 Boss-Typen** mit Fähigkeiten alle 10s: Brutalo (MINIONS), Knochenkönig (LIGHTNING), Glutfürst Vulkanor (FIRE) – eigene HP/Geld/Crate pro Typ
- **🏰 Strukturen+**: Dungeons jetzt mit Korridor + Schatzkammer (2 Spawner), neue Wach-Türme (4 Etagen), Nether-Bastion-Ruinen & End-Obsidian-Spitzen (beide mit LuckyBlocks) – Populator läuft auf allen 3 Farmwelten

## Komfort-Update (alles mit GUI)
- **💼 Jobs transparent**: Rechtsklick auf einen Job → Verdienst-GUI mit JEDER Auszahlung (Basis-Geld → dein effektiver Lohn mit Level-Bonus) + **Bossbar** zeigt bei jeder Aktion Level & XP-Fortschritt (verschwindet nach 5s)
- **☁ Aether-Themeninsel** fürs OneBlock: schwebt 40 Blöcke ÜBER der Hauptinsel (3 Insel-Pads, LuckyBlock, Amethyst, Kiste) – Phase 3, 75k
- **📋 Tablist-Fix**: Sortierung über Scoreboard-Teams – Owner/Team jetzt OBEN, Spieler unten
- **✉ /msg, /r** mit [Antworten]-Klick-Button; **Freunde+**: Online/Offline-Benachrichtigungen, /friend tp
- **🏦 Clantresor** (/clan vault, Button im Clan-GUI): 54 Slots in MySQL – ALLE legen rein, nur **Anführer & Offiziere** nehmen raus
- **📊 /stats [Spieler]**: Spielzeit, Kills/Tode, Geld, Insel-Level, Themen, Battlepass, Fische, Achievements, Job-Level, Streak, City
- **🗿 NPC-Skins**: `/npc create MENU skin:Notch <Name>` – Armorstand mit Spielerkopf-Skin (Kopf-Klau blockiert)
- **⚒ 5 CustomItems** (/citem give): Hammer (3×3), Erntehelfer (3×3 + Auto-Replant), Blitzstab, Heilstab, Magnet
- **🛗 Fahrstuhl**: Tageslichtsensoren übereinander – Springen = hoch, Schleichen = runter

## Rang-Features v2 (jetzt 17!)
Gestaffelt: **Premium/VIP** = die 10 Basis-Features · **Crafter** zusätzlich: +10% Shop-Verkaufserlös, +25% Job-XP, +25% Battlepass-XP, /back (zurück zum Todespunkt) · **VIP+ & YT** on top: /heilen (Self-Heal, 10min CD), 0% AH-Einstellgebühr, farbiger Chat (MiniMessage), /rename (Items mit Farben umbenennen).
Fixes: Plot-Konstruktor (island_id), FunCommands-Klammer, PlayerJumpEvent (Paper-Package), ItemBuilder.enchant() ergänzt, sortTablist eingefügt, MenuType-Werkbank statt Deprecation, 3 Warnungen entfernt.

## Update: Resourcepack-Items, Rangshop-Details, Admin+, Bank-Logs, Homes
- **⚒ CustomItems im Resourcepack**: ModelData 1001–1005 + eigene 16×16-Texturen; Pack nutzt die moderne Item-Model-Definition (range_dispatch über custom_model_data) unter `assets/minecraft/items/` – Hammer, Erntehelfer, Blitzstab, Heilstab & Magnet sehen jetzt einzigartig aus
- **💎 /rangshop v2**: Jede Rang-Kachel listet ALLE Vorteile lesbar auf (✔ Insel-Fly, ✔ +25% Job-XP, ...)
- **🛠 /isadmin** (crafterteam.admin.island): `delete [Spieler]` (aktives Profil komplett löschen inkl. Members/Themes/DB), `setphase`, `addlevel` (1 Level = 50 Blöcke)
- **📜 Bank-Transaktionslog**: JEDE Einzahlung/Abhebung/Überweisung landet mit Verursacher in `ct_bank_log`; "Kontoauszug"-Button im Konto-GUI zeigt die letzten 10 Bewegungen (Name, ±Betrag, Zeit) – perfekt für geteilte & Clan-Konten
- **🏠 Home-System**: /sethome [Name], /home (GUI: Links=Teleport, Rechts=Löschen, Welt-Icons), /delhome; 3 Homes Standard, 6 mit Premium (`crafterteam.premium.homes`, Feature Nr. 18); `ct_homes`

## Update: Sync, Offline-Edit, Bansystem, AC-GUI, Island-Fix, Berlin-Zeit
- **🕐 Berlin-Zeit** überall (Bank-Log, AC-GUI, Bansystem)
- **🔄 Sync-System (Core)**: Inventar, Enderchest, XP, Leben & Hunger bei Quit → MySQL (`ct_sync`), beim Join angewendet + **Actionbar-Bestätigung** "✔ Deine Daten wurden synchronisiert"
- **👁 /invsee & /ecsee auch OFFLINE** editierbar (bearbeitet die Sync-Daten, greift beim nächsten Join); **/armorsee jetzt editierbar** (Rüstung + Offhand, wird beim Schließen angewendet)
- **🏝 Island-Fix**: Break-Event wird gecancelt und der Block SOFORT ersetzt – kein Luft-Frame mehr (kein Runterfallen), Drops gehen DIREKT ins Inventar statt durch die Gegend zu fliegen (+XP direkt)
- **🛡 /ac GUI**: letzte 200 AntiCheat-Einträge mit Icons pro Check, Details & Berliner Zeit
- **🔨 Bansystem** (CrafterAdmin): /ban, /tempban (30d/2h/45m/perma), /banip, /unban, /unbanip, /mute, /unmute, /alts (IP-Abgleich über `ct_ips`), **/punish [Spieler]** = modernes GUI mit **Config-Vorlagen** (Hacking 30d, Griefing 7d, Beleidigung 2h Mute, ...) + Historie + Begnadigen-Button; Login-Check kickt Gebannte mit schönem Screen, Mutes blocken den Chat live

## Update: Tablist-Fix v2, Sand-Fix, 6 Phasen, 12 Themen, Struktur- & Angel-Polish
- **📋 Tablist ENDGÜLTIG gefixt**: jetzt über Papers `setPlayerListOrder` (Scoreboard-Teams kollidierten mit dem Sidebar-Scoreboard) – Owner oben, garantiert
- **🏝 Sand/Kies-Fix**: `EntityChangeBlockEvent` blockt fallende Blöcke auf dem OneBlock-Center – die Insel kann nicht mehr kaputtgehen
- **⛏ 6 OneBlock-Phasen**: neu Phase 5 "☁ Aether" (6000 Blöcke, Amethyst/Debris/Beacon, Allay/Phantom) und Phase 6 "✦ Mythisch" (15000, Netherite/Drachenei, Warden!)
- **🏝 12 Themen-Inseln**: Aether ist jetzt SICHTBAR (Menü hatte nur 8 Slots) + NEU: 🍄 Pilzland, 🌊 Ozean, 💎 Kristall – 2. Richtungs-Ring in 160er-Distanz, jede mit eigener Deko
- **🎣 Angeln 2.0**: nach Rarität sortierte Sammlung, Sounds mit Raritäts-Pitch, Splash-/End-Rod-Partikel, Title bei NEUEN Fischen, Actionbar statt Chat-Spam bei bekannten
- **🏰 Strukturen**: Türme 2,5x seltener, Dungeons +50%, NEU: ⛺ Verlassenes Lager (Zelte+Campfire), 💀 BOSS-Dungeon (13×13-Raum, 4 Wither/Blaze-Spawner, 2x Mythic-Loot, Mossy-Säule als Markierung), 🕯 Nether-Seelenbrunnen
- **☁ Aether-RTP v2**: scannt bei Fehlschlag 12 Positionen im geladenen Chunk (Y 130→80) statt sofort neu zu würfeln
- **★ 3 neue Rang-Features (21 gesamt)**: /xpbottle (Premium+), /ptime (Crafter+), /cityfly (VIP+) – alles im Rangshop gelistet

## Update: Warps, Playerwarps ⭐, Booster ❖, AC v2, Tab-Complete
- **🌀 /warp** (GUI): 4 Farmwelt-Warps (Farmwelt/Nether/End/Aether via sicherem RTP, Plot-Gate) + Admin-Warps (/setwarp, /delwarp, `ct_warps`)
- **⭐ Playerwarps**: /pwarp set [Name] (1 Slot, Premium 2), GUI sortiert nach Bewertung – Links besuchen (Besuchszähler), Rechts bewerten (1–5 ★ GUI, `ct_pwarp_ratings`), 4.5★+ glüht
- **🚀 Booster-System** mit neuer Währung **❖ Kristalle** (`ct_crystals`, im Scoreboard!): BREAK (Haste I–III), FLY (I: Insel, II: +City, III: überall), XP (×1.5/×2/×3 auf Job- & BP-XP) – je 30 Min, 10/25/50 ❖; Quellen: Boss +5, Achievement +10, /crystals give; im Booster-GUI außerdem **CustomItem-Shop** (Hammer 60❖ ...)
- **🛡 AntiCheat v2**: NEU Fly- (schweben ohne Fallen), Speed- (Blöcke/2s) und AutoClicker-Check (CPS) – jetzt 6 Detektoren, alles konfigurierbar
- **⌨ Tab-Complete**: Spielernamen überall vervollständigbar (online) – bei den Sync-Admin-Befehlen /invsee & /ecsee werden ALLE bekannten Spieler vorgeschlagen (Offline-Bearbeitung!)

## Update: Warps, Playerwarps, Booster, AC v2, Tab-Complete
- **🌀 /warp [GUI]**: 4 Welten-Kacheln (Farmwelt/Nether/End/Aether via sicherem RTP, Plot-Gate) + Admin-Warps; /setwarp & /delwarp (`crafterteam.admin.warp`), `ct_warps`
- **🌟 Playerwarps** (/pwarp): jeder setzt 1 Warp (/pwarp set), GUI sortiert nach ⭐; Links = Besuchen (Zähler!), Rechts = Bewerten über klickbare ★-Reihen (1–5, änderbar), `ct_pwarps` + `ct_pwarp_ratings`
- **🚀 Booster-System** (/booster): NEUE Währung 💎 Kristalle (im Scoreboard!), Quellen: Daily +1, Boss-Kill +2, Achievement +1; 3 Booster × 3 Stufen (30 Min, Stufe×2💎): ⛏ Break (Eile I–III), ✈ Fly (Insel+City), 📈 XP (1.5x/2x/3x auf Job- & BP-XP), `ct_crystals`
- **⚒ CustomItems erspielbar**: Magnet & Erntehelfer in der Epic-Crate, Hammer/Blitzstab/Heilstab in der Mythic-Crate (CUSTOM-Loot-Typ)
- **🛡 AntiCheat v2**: FLIGHT-Check (6s steigend in der Luft, mit Elytra/Effekt/Fahrzeug/Wasser-Ausnahmen) + SPEED-Check (>13 Blöcke/s horizontal) – Schwellen in der Config
- **⌨ Tab-Vervollständigung**: Online-Spieler bei /trade, /stats, /msg und allen Admin-Befehlen; bei den Sync-Befehlen **/invsee & /ecsee ALLE bekannten Spieler** (auch offline)
