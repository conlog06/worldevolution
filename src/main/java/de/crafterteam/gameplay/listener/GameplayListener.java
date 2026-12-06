package de.crafterteam.gameplay.listener;

import de.crafterteam.core.text.Text;
import de.crafterteam.gameplay.GameplayPlugin;
import de.crafterteam.gameplay.island.Island;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Optional;

public final class GameplayListener implements Listener {

    private final GameplayPlugin plugin;

    public GameplayListener(GameplayPlugin plugin) {
        this.plugin = plugin;
    }

    /* ── OneBlock ─────────────────────────────────── */

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Location loc = event.getBlock().getLocation();
        if (!loc.getWorld().equals(plugin.islandWorld())) return;

        Optional<Island> islandOpt = plugin.islands().byCenter(loc.getBlockX(), loc.getBlockZ());
        if (islandOpt.isEmpty() || loc.getBlockY() != plugin.islandY()) return;

        Island island = islandOpt.get();
        Player player = event.getPlayer();

        // Besitzer + Co-op-Mitglieder dürfen farmen
        if (!island.canFarm(player.getUniqueId())) {
            event.setCancelled(true);
            player.sendMessage(Text.prefixed("<error>Das ist nicht dein Profil."));
            return;
        }

        // FIX: Event canceln + alles manuell -> der Block ist NIE Luft
        // (kein Runterfallen mehr) und Drops gehen DIREKT ins Inventar.
        event.setCancelled(true);
        boolean lucky = island.luckyPending()
                && event.getBlock().getType() == plugin.oneBlock().luckyMaterial();
        if (lucky) {
            island.setLuckyPending(false);
            plugin.luckyBlocks().trigger(player, loc);
            plugin.quests().increment(player, de.crafterteam.gameplay.quests.QuestManager.Type.LUCKY_OPEN, 1);
        } else {
            for (var drop : event.getBlock().getDrops(
                    player.getInventory().getItemInMainHand(), player)) {
                player.getInventory().addItem(drop).values().forEach(rest ->
                        player.getWorld().dropItemNaturally(player.getLocation(), rest));
            }
            player.giveExp(event.getExpToDrop());
        }

        plugin.oneBlock().onBlockBroken(player, island, loc);
        plugin.quests().increment(player, de.crafterteam.gameplay.quests.QuestManager.Type.ONEBLOCK_BREAK, 1);
        plugin.battlepass().addXp(player, 2);
        plugin.scoreboard().update(player);
    }

    /** Ersetzt die deprecatete GameRule DO_MOB_SPAWNING: nur Phasen-/LuckyBlock-Mobs. */
    @EventHandler
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (event.getLocation().getWorld().equals(plugin.islandWorld())
                && event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL) {
            event.setCancelled(true);
        }
    }

    /** 🍀 In den Farmwelten sind LuckyBlock-Blöcke (Tempel!) echte LuckyBlocks. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWildLucky(BlockBreakEvent event) {
        var world = event.getBlock().getWorld();
        if (!world.equals(plugin.wildWorld()) && !world.equals(plugin.wildNether())
                && !world.equals(plugin.wildEnd())) {
            return;
        }
        if (event.getBlock().getType() != plugin.oneBlock().luckyMaterial()) return;
        event.setDropItems(false);
        plugin.luckyBlocks().trigger(event.getPlayer(), event.getBlock().getLocation());
        plugin.quests().increment(event.getPlayer(),
                de.crafterteam.gameplay.quests.QuestManager.Type.LUCKY_OPEN, 1);
    }

    /** FIX: Sand/Kies auf dem OneBlock darf NIE runterfallen (Insel bleibt heil). */
    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void onFallingBlock(org.bukkit.event.entity.EntityChangeBlockEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.FallingBlock)) return;
        var loc = event.getBlock().getLocation();
        if (!loc.getWorld().equals(plugin.islandWorld())) return;
        if (loc.getBlockY() != plugin.islandY()) return;
        if (plugin.islands().byCenter(loc.getBlockX(), loc.getBlockZ()).isPresent()) {
            event.setCancelled(true);
        }
    }

    /* ── Void-Rettung ─────────────────────────────── */

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!event.hasChangedBlock()) return; // Kopfdrehen ignorieren (Performance)
        if (!player.getWorld().equals(plugin.islandWorld())) return;
        if (event.getTo().getY() > player.getWorld().getMinHeight() - 10) return;

        plugin.islands().byOwner(player.getUniqueId()).ifPresentOrElse(
                island -> {
                    plugin.islands().teleportHome(player, island);
                    player.setFallDistance(0);
                    player.sendMessage(Text.prefixed("<gray>Puh – gerade noch gerettet!"));
                },
                () -> player.teleportAsync(plugin.islandWorld().getSpawnLocation()));
    }

    /* ── Join / Quit ──────────────────────────────── */

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // eigene Join-Nachricht statt "xy joined the game"
        event.joinMessage(joinQuit(player, player.hasPlayedBefore() ? "messages.join" : "messages.first-join"));
        plugin.quests().load(player.getUniqueId());
        plugin.jobs().load(player.getUniqueId());
        plugin.battlepass().load(player.getUniqueId());
        plugin.fishing().load(player.getUniqueId());
        plugin.homes().load(player.getUniqueId());
        plugin.boosters().load(player.getUniqueId());
        plugin.rewards().load(player.getUniqueId());
        plugin.achievements().load(player.getUniqueId());
        plugin.cosmetics().load(player);
        java.util.concurrent.CompletableFuture.allOf(
                        plugin.islands().load(player.getUniqueId()),
                        plugin.paths().fetchLobbyTarget(player.getUniqueId()))
                .thenRun(() -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    plugin.scoreboard().show(player);
                    plugin.paths().onLoaded(player);
                }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        event.quitMessage(joinQuit(event.getPlayer(), "messages.quit"));
        if (plugin.network() != null) plugin.network().onQuit(event.getPlayer());
        plugin.paths().onQuit(event.getPlayer().getUniqueId());
        plugin.scoreboard().forget(event.getPlayer().getUniqueId());
        plugin.islands().unload(event.getPlayer().getUniqueId());
        plugin.quests().unload(event.getPlayer().getUniqueId());
        plugin.jobs().unload(event.getPlayer().getUniqueId());
        plugin.battlepass().unload(event.getPlayer().getUniqueId());
        plugin.fishing().unload(event.getPlayer().getUniqueId());
        plugin.homes().unload(event.getPlayer().getUniqueId());
        plugin.boosters().unload(event.getPlayer().getUniqueId());
        plugin.rewards().unload(event.getPlayer().getUniqueId());
        plugin.achievements().unload(event.getPlayer().getUniqueId());
        plugin.cosmetics().unload(event.getPlayer());
        // verzögerte Updates (Quests, Battlepass, Jobs) sofort schreiben – wichtig beim Serverwechsel
        var db = de.crafterteam.core.api.CrafterAPI.database();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, db::flushDeferred);
    }

    /** Join/Quit-Text aus der config.yml (leer = keine Nachricht). Platzhalter: {rank} {name} {players} */
    private net.kyori.adventure.text.Component joinQuit(Player player, String path) {
        String fmt = plugin.getConfig().getString(path, "");
        if (fmt == null || fmt.isBlank()) return null;
        String rank = de.crafterteam.core.api.CrafterAPI.ranks().map(r -> r.prefix(player.getUniqueId())).orElse("");
        return de.crafterteam.core.text.Text.mm(fmt.replace("{rank}", rank)
                .replace("{name}", player.getName())
                .replace("{players}", String.valueOf(plugin.getServer().getOnlinePlayers().size())));
    }
}
