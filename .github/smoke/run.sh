#!/usr/bin/env bash
# Startet einen echten Paper-26.3-Server mit WorldEvolution + MySQL und prüft das Log.
set -u
VERSION="${PAPER_VERSION:-26.3}"
mkdir -p server/plugins/WorldEvolution && cd server
URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/$VERSION/builds/latest" | jq -r '.downloads["server:default"].url')
if [ -z "$URL" ] || [ "$URL" = "null" ]; then echo "Paper-Download nicht gefunden"; exit 1; fi
curl -fsSL -o paper.jar "$URL"
echo "eula=true" > eula.txt
printf 'online-mode=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nenable-rcon=true\nrcon.password=smoke\nrcon.port=25575\n' > server.properties
cp ../target/WorldEvolution-*.jar plugins/
cat > plugins/WorldEvolution/core.yml <<'YML'
database:
  host: 127.0.0.1
  port: 3306
  database: crafterteam
  type: mysql
  username: root
  password: smoke
YML
printf 'web-api:\n  enabled: true\n  port: 8095\nhub:\n  world: "crafter_city"\n' > plugins/WorldEvolution/config.yml
( timeout 600 java -Xmx3G -jar paper.jar --nogui > log.txt 2>&1 ) &
for i in $(seq 1 300); do
  if grep -q "Done (" log.txt 2>/dev/null; then break; fi
  sleep 1
done
sleep 10
R="python3 ../.github/smoke/rcon.py"
$R "datapack list enabled" "plugins" \
   "execute in minecraft:crafter_aether run forceload add -96 -96 96 96" \
   "execute in minecraft:crafter_wild run forceload add -32 -32 32 32" \
   "execute in minecraft:crafter_nether run forceload add -32 -32 32 32" || true
sleep 40   # Generierung + Populatoren laufen lassen
curl -fsS localhost:8095/api/status > web-status.txt; curl -fsS localhost:8095/api/stocks >> web-status.txt; curl -fsS localhost:8095/ | grep -c "WorldEvolution" >> web-status.txt || true; curl -fsS localhost:8095/api/rentals > web-rentals.txt || true; curl -fsS localhost:8095/api/arena > web-arena.txt || true; curl -fsS "localhost:8095/api/player?name=Notch" > web-player.txt || true
$R "weadmin features" "weadmin items" "weadmin global stock:diamant" | tee rcon-features.txt || true
$R "wecode erstellen SMOKE 500 10 5 common" "wecode liste" "welog alle" "weselbsttest" "wegruft" "wevote Notch smoke" || true
sleep 25
$R "execute in minecraft:crafter_aether run fill 0 150 0 0 150 0 minecraft:glowstone" "tps" "stop" || true
sleep 25
echo "================ LOG ================"
cat log.txt
echo "================ CHECK ================"
FAIL=0
cat rcon-features.txt || true
echo "Web-API:"; cat web-status.txt || true
grep -q '"online"' web-status.txt || { echo "::error::Web-API antwortet nicht"; FAIL=1; }
grep -q "Mietflächen geladen" log.txt || { echo "::error::Mietflächen nicht geladen"; FAIL=1; }
grep -q "regions" web-rentals.txt || { echo "::error::/api/rentals fehlt"; FAIL=1; }
grep -q "error\|name" web-player.txt || { echo "::error::/api/player fehlt"; FAIL=1; }
grep -q "record" web-arena.txt || { echo "::error::/api/arena fehlt"; FAIL=1; }
for f in Hub Rentals Arena SeasonEvents AetherGear AetherDungeons AetherExtras ClanWars Skills Story Pets PlayerShops StockMarket Elections AdminTools Help Citizens Mounts CityEvents Discord Furniture FastTravel DayNight Board ClanFight Parkour Races Treasure Trophies Challenges Collection Backups AdminStats Houses Merchant CityTreasury Siege NewYear EventPlan ArenaGames HideSeek Maze Cosmetics ClanLevel Post LiveStatus PerfWatch CityRules Recipes BossForge Worth PlotMarket SnowballFight Loans Minions IslandExtras Cooking Bounty LagGuard SafeInventory Tutorial Afk Bestiary Museum Lottery Votes Wedding Prestige Crypt Ledger BlockLog Codes Backpack Enchants Talismans Spawners BuildContest; do
  grep -q "$f" rcon-features.txt || { echo "::error::Feature $f nicht aktiv"; FAIL=1; }
done
grep -q "Inventar-Schutz bereit" log.txt || { echo "::error::Inventar-Schutz Selbsttest"; FAIL=1; }
grep -q "Itemwert in der Beschreibung bereit" log.txt || { echo "::error::Itemwert-Anzeige Selbsttest"; FAIL=1; }
for t in "Handels-Log bereit" "Block-Log bereit" "Rucksack bereit" "Sortieren bereit" "Verzauberungen bereit" "Menü-Befehle vollständig" "crafter_build mit VoidGenerator" "Selbsttest Handels-Log ✔" "Selbsttest Block-Log ✔" "Selbsttest Spawner ✔" "Selbsttest Silvester ✔" "Selbsttest Speichern ✔"; do
  grep -q "$t" log.txt || { echo "::error::Selbsttest fehlt: $t"; FAIL=1; }; done
grep -E "Menü-Befehle|Handels-Log|Block-Log|Rucksack|Sortieren|Verzauberungen|Selbsttest|Spawner-Test" log.txt || true
grep -q "Gruft-Test: alle" log.txt || { echo "::error::Gruft Selbsttest"; FAIL=1; }
grep -E "Gruft-Test|Itemwert in|Inventar-Schutz" log.txt || true
grep -q "Done (" log.txt || { echo "::error::Server nicht gestartet"; FAIL=1; }
grep -nE "WorldEvolution.*(Exception|SEVERE|konnte nicht)|Error occurred while enabling WorldEvolution|Could not load 'plugins/WorldEvolution" log.txt && { echo "::error::Fehler von WorldEvolution im Log"; FAIL=1; }
if grep -q "at de.crafterteam" log.txt; then grep -n -B3 "at de.crafterteam" log.txt | head -40; echo "::error::Stacktrace aus WorldEvolution"; FAIL=1; fi
grep -nE "\[(ERROR|WARN)\]" log.txt | grep -v -i "offline\|insecure\|authenticate\|online-mode\|hackers" | head -40
exit $FAIL
