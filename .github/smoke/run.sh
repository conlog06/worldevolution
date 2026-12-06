#!/usr/bin/env bash
# Startet einen echten Paper-26.3-Server mit WorldEvolution + MySQL und prüft das Log.
set -u
VERSION="${PAPER_VERSION:-26.3}"
mkdir -p server/plugins/WorldEvolution && cd server
URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/$VERSION/builds/latest" | jq -r '.downloads["server:default"].url')
if [ -z "$URL" ] || [ "$URL" = "null" ]; then echo "Paper-Download nicht gefunden"; exit 1; fi
curl -fsSL -o paper.jar "$URL"
echo "eula=true" > eula.txt
printf 'online-mode=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\n' > server.properties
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
mkfifo in.fifo
( tail -f in.fifo | timeout 420 java -Xmx2G -jar paper.jar --nogui > log.txt 2>&1 ) &
exec 3>in.fifo
for i in $(seq 1 300); do
  if grep -q "Done (" log.txt 2>/dev/null; then break; fi
  sleep 1
done
sleep 25   # Welten/Strukturen anlaufen lassen
# Aether testweise generieren (Chunks laden)
echo "datapack list" >&3
sleep 2
# Aether-Chunks generieren (Generator, Biome, Strukturen) – Welt heißt laut config wild.aether-world
echo "forceload add 0 0 160 160" >&3 2>/dev/null
for w in crafter_aether; do echo "execute in minecraft:$w run forceload add -64 -64 64 64" >&3; done
sleep 25
echo "stop" >&3
sleep 20
exec 3>&-
echo "================ LOG ================"
cat log.txt
echo "================ VANILLA-BIOME (Format-Referenz) ================"
MJ=$(ls cache/mojang_*.jar 2>/dev/null | head -1)
if [ -n "$MJ" ]; then
  unzip -p "$MJ" 'META-INF/versions/*/server-*.jar' > /tmp/vanilla.jar 2>/dev/null || cp "$MJ" /tmp/vanilla.jar
  unzip -p /tmp/vanilla.jar data/minecraft/worldgen/biome/plains.json 2>/dev/null || true
  unzip -l /tmp/vanilla.jar | grep "worldgen/biome/cherry" | head -2
  unzip -p /tmp/vanilla.jar data/minecraft/worldgen/biome/cherry_grove.json 2>/dev/null || true
fi
unzip -p /tmp/vanilla.jar version.json 2>/dev/null | head -30; ls versions 2>/dev/null; find . -maxdepth 3 -name "*.jar" | head
echo "================ CHECK ================"
FAIL=0
grep -q "Done (" log.txt || { echo "::error::Server nicht gestartet"; FAIL=1; }
grep -nE "WorldEvolution.*(Exception|SEVERE|konnte nicht)|Error occurred while enabling WorldEvolution|Could not load 'plugins/WorldEvolution" log.txt && { echo "::error::Fehler von WorldEvolution im Log"; FAIL=1; }
grep -nE "^\S* ?\[.*(ERROR|WARN)\]" log.txt | grep -i -E "worldevolution|datapack|biome" | head -40
exit $FAIL
