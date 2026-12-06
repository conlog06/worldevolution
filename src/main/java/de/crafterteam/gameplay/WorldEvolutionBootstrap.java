package de.crafterteam.gameplay;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;

import java.net.URI;
import java.util.Objects;

/**
 * Läuft vor dem Laden der Welten: meldet das eingebaute Datapack an (eigene Aether-Biome mit
 * türkisem Gras, lila Himmel und goldenem Laub). Ohne Datapack nutzt der Aether Vanilla-Biome.
 */
public final class WorldEvolutionBootstrap implements PluginBootstrap {

    @Override
    public void bootstrap(BootstrapContext context) {
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY.newHandler(event -> {
            try {
                URI uri = Objects.requireNonNull(getClass().getResource("/datapack"), "datapack fehlt im Jar").toURI();
                event.registrar().discoverPack(uri, "aether");
            } catch (Exception e) {
                context.getLogger().error("Aether-Datapack konnte nicht geladen werden: {}", e.getMessage());
            }
        }));
    }
}
