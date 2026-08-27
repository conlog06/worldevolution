# CrafterTeam Suite – All-in-One Server-Suite (Paper 26.2)

Multi-Modul-Maven-Projekt. Module: **crafter-core**, **crafter-gameplay**, **crafter-bank**, **crafter-ranks**, **crafter-social**, **crafter-admin**. Datenbank: **MySQL 5.7/8.x ODER MariaDB** (umschaltbar via `database.type`).

## Der Spielmodus: "World Evolution"
EIN kombinierter Modus statt vier getrennter – OneBlock ▸ Skyblock ▸ Inselwelt ▸ Citybuild:
1. **Start = OneBlock** – jeder Spieler bekommt eine Void-Insel mit einem einzigen Block, der sich endlos regeneriert.
2. **Skyblock** – aus den Drops baust du deine Insel aus (Grid-Welt, 512 Blöcke Abstand).
2b. **Inselwelt** – 8 freischaltbare Themen-Inseln (🌲 Wald, 🏜 Wüste, 🌴 Dschungel, ❄ Eis, ⛏ Mine, 🌋 Vulkan, 🔥 Nether, 🐉 End) werden prozedural um den Origin OneBlock generiert, gehören dem Spieler und sind frei bebau- & verbindbar. Freischaltung kostet Coins + OneBlock-Phase.
3. **LuckyBlocks** – mit Seltenheiten **Common ▸ Rare ▸ Epic ▸ Legendary ▸ Mythic** (Belohnungs-Multiplikator bis x8, Mythic mit Server-Broadcast; Legendary+ verwandelt Pech-Events in Loot). 9 Event-Typen inkl. Coins.
4. **Phasen** – Wiese ▸ Untergrund ▸ Nether ▸ End: neue Blöcke, Erze, Mobs (alles in der config.yml erweiterbar).
5. **Citybuild** – ab Insel-Level X öffnet die gemeinsame Stadt mit Grundstücken (nächstes Update, Hook im GUI schon drin).

## Voraussetzungen
- **JDK 25** (Pflicht für Paper 26.2)
- **Maven 3.9+**
- **Paper 26.2** Server-Jar
- **MariaDB oder MySQL** Server

## Bauen
```bash
mvn clean package
```
Ergebnis: `crafter-core/target/CrafterCore-1.0.0.jar` → in den `plugins/`-Ordner legen.

Beim ersten Serverstart lädt der eingebaute Paper-`PluginLoader` HikariCP und den
MariaDB-Treiber automatisch nach – **kein Fat-Jar, kein Shading nötig**.
Der Server braucht dafür beim ersten Start Internetzugang.

## Einrichten
1. Server einmal starten → `plugins/CrafterCore/config.yml` wird erzeugt
2. MySQL-Zugangsdaten unter `database:` eintragen
3. Datenbank anlegen: `CREATE DATABASE crafterteam CHARACTER SET utf8mb4;`
4. `/ccore reload` oder Server neu starten

## Befehle
| Befehl | Beschreibung | Permission |
|---|---|---|
| `/ccore info` | Status der Suite | – |
| `/ccore demo` | GUI-Framework-Demo (Design-Vorschau) | – |
| `/ccore reload` | Config neu laden | `crafterteam.admin` |

## Was der Core anderen Modulen bietet
- **`Menu` / `PaginatedMenu` / `ItemBuilder`** – einheitliches GUI-Design
  (Rahmen, Klick-Sounds, Seiten, Schließen-Button, CustomModelData fürs Texturepack)
- **`DatabaseManager`** – async MariaDB über HikariCP + Virtual Threads,
  `update(...)` und `query(...)` mit `CompletableFuture`
- **`Text`** – MiniMessage mit eigenen Suite-Tags:
  `<accent>`, `<primary>`, `<secondary>`, `<error>`, `<success>` + globaler Prefix
- **`CrafterAPI`** – statischer Zugriff für alle weiteren Module

## Design anpassen
Alles in `config.yml` unter `design:` – Prefix, Farben, Gradient.
Beispiel: `<accent><bold>Bank</bold></accent>` rendert automatisch im Suite-Gradient.

## Roadmap
1. ✅ **crafter-core** – GUI-Framework, DB, Styling, Basisbefehle
2. ✅ **crafter-gameplay** – CrafterWorld: OneBlock, Skyblock-Inseln, LuckyBlocks, Phasen, modernes Scoreboard
3. ✅ **crafter-bank** – Geldbeutel + Mehrkonten mit GUI, Kontoränge (Bronze→Diamant), Zinsen, Konten teilen, Clanbank-API, Transaktionslog
4. ⬜ **crafter-ranks** – Rank-/Permissionsystem mit Tablist (separates Plugin)
5. ✅ **crafter-social** – Freunde (Anfragen mit Klick-Buttons, GUI mit Online-Status) + Clans (Rollen, Einladungen, GUI, automatische Clanbank)
6. ✅ **Citybuild-Welt** – gemeinsame Stadtwelt mit Straßenraster, riesige Grundstücke (100x100 ▸ 150 ▸ 200 ▸ 300), Grundstücksschutz, Trust-System, /city visit. Freischaltung erst nach 4 Themen-Inseln – Progression: OneBlock ▸ Skyblock ▸ Inselwelt ▸ Citybuild
6a. ✅ **RTP & TPA** – DREI Farmwelten (Überwelt, **Nether** mit Dach-Scan-RTP, **End** mit Void-Schutz), alle erst ab Citybuild-Grundstück; /tpa mit Klick-Buttons
6d. ✅ **Server-Shop** (/shop) – Kategorien-GUI, Links=Kaufen (Shift=64x), Rechts=Verkaufen (Shift=Alles), komplett config-gesteuert
6e. ✅ **Leaderboards** (/top) – Insel-Level, Reichste Spieler & Daily-Streaks live per SQL
6f. ✅ **Auktionshaus** (/ah, /ah sell [Preis]) – Items werden als Paper-ItemBytes in MySQL gespeichert, Offline-Verkäufer werden direkt per SQL ausgezahlt, Ablauf nach 48h (Config), Einstellgebühr & Limit pro Spieler
6b. ✅ **Daily Quests** (OneBlock-Farmer, Glückspilz, Stadtplaner – mit Fortschrittsbalken & Abholen im GUI) + **Daily Rewards mit Streak-System**
6c. ⬜ **Achievements, Leaderboards, Weekly Quests** (Slot im /menu vorbereitet)
7. ⬜ **LuckyBlock-Texturepack** (CustomModelData-Slots im ItemBuilder vorbereitet)

AntiCheat: Empfehlung Grim/Vulcan als Basis statt Eigenentwicklung.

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
