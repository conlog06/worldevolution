package de.crafterteam.gameplay.content;

import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Speichert einen Quader (Blöcke + Truhen-Inhalte + Schildtexte) in eine Datei und stellt ihn später
 * schrittweise wieder her (verteilt auf mehrere Ticks, damit der Server nicht laggt).
 */
final class RegionSnapshot {

    private static final int VERSION = 1;
    private static final int BLOCKS_PER_TICK = 25_000;

    private RegionSnapshot() {}

    static void save(World w, int x1, int y1, int z1, int x2, int y2, int z2, File file) throws IOException {
        file.getParentFile().mkdirs();
        Map<String, Integer> palette = new HashMap<>();
        List<String> paletteList = new ArrayList<>();
        int sx = x2 - x1 + 1, sy = y2 - y1 + 1, sz = z2 - z1 + 1;
        int[] idx = new int[sx * sy * sz];
        record Tile(int dx, int dy, int dz, byte kind, byte[] data, String[] lines) {}
        List<Tile> tiles = new ArrayList<>();
        int i = 0;
        for (int y = y1; y <= y2; y++) {
            for (int z = z1; z <= z2; z++) {
                for (int x = x1; x <= x2; x++) {
                    Block b = w.getBlockAt(x, y, z);
                    String data = b.getBlockData().getAsString();
                    Integer p = palette.get(data);
                    if (p == null) {
                        p = paletteList.size();
                        palette.put(data, p);
                        paletteList.add(data);
                    }
                    idx[i++] = p;
                    if (b.getType().isAir()) continue;
                    BlockState st = b.getState(false);
                    if (st instanceof Container c) {
                        tiles.add(new Tile(x - x1, y - y1, z - z1, (byte) 1, ItemStack.serializeItemsAsBytes(c.getInventory().getContents()), null));
                    } else if (st instanceof Sign s) {
                        String[] lines = new String[8];
                        for (int l = 0; l < 4; l++) {
                            lines[l] = GsonComponentSerializer.gson().serialize(s.getSide(Side.FRONT).line(l));
                            lines[4 + l] = GsonComponentSerializer.gson().serialize(s.getSide(Side.BACK).line(l));
                        }
                        tiles.add(new Tile(x - x1, y - y1, z - z1, (byte) 2, null, lines));
                    }
                }
            }
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(file))))) {
            out.writeInt(VERSION);
            out.writeInt(sx); out.writeInt(sy); out.writeInt(sz);
            out.writeInt(paletteList.size());
            for (String s : paletteList) out.writeUTF(s);
            for (int v : idx) writeVarInt(out, v);
            out.writeInt(tiles.size());
            for (Tile t : tiles) {
                out.writeShort(t.dx()); out.writeShort(t.dy()); out.writeShort(t.dz());
                out.writeByte(t.kind());
                if (t.kind() == 1) {
                    out.writeInt(t.data().length);
                    out.write(t.data());
                } else {
                    for (String l : t.lines()) out.writeUTF(l);
                }
            }
        }
    }

    /** Stellt den Quader ab (x1,y1,z1) wieder her; {@code done} läuft danach auf dem Main-Thread. */
    static void restore(Plugin plugin, World w, int x1, int y1, int z1, File file, Runnable done) {
        final int sx, sy, sz;
        final BlockData[] pal;
        final int[] idx;
        final List<Object[]> tiles = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            if (in.readInt() != VERSION) throw new IOException("Version");
            sx = in.readInt(); sy = in.readInt(); sz = in.readInt();
            pal = new BlockData[in.readInt()];
            for (int i = 0; i < pal.length; i++) {
                String s = in.readUTF();
                try {
                    pal[i] = Bukkit.createBlockData(s);
                } catch (IllegalArgumentException e) {
                    pal[i] = Bukkit.createBlockData(org.bukkit.Material.AIR);
                }
            }
            idx = new int[sx * sy * sz];
            for (int i = 0; i < idx.length; i++) idx[i] = readVarInt(in);
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                int dx = in.readShort(), dy = in.readShort(), dz = in.readShort();
                byte kind = in.readByte();
                if (kind == 1) {
                    byte[] data = new byte[in.readInt()];
                    in.readFully(data);
                    tiles.add(new Object[]{dx, dy, dz, kind, data});
                } else {
                    String[] lines = new String[8];
                    for (int l = 0; l < 8; l++) lines[l] = in.readUTF();
                    tiles.add(new Object[]{dx, dy, dz, kind, lines});
                }
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Snapshot " + file.getName() + " nicht lesbar: " + e.getMessage());
            done.run();
            return;
        }
        final int total = idx.length;
        final int[] pos = {0};
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            int end = Math.min(total, pos[0] + BLOCKS_PER_TICK);
            for (int i = pos[0]; i < end; i++) {
                int y = i / (sx * sz), rem = i % (sx * sz), z = rem / sx, x = rem % sx;
                Block b = w.getBlockAt(x1 + x, y1 + y, z1 + z);
                if (b.getState(false) instanceof Container c) c.getInventory().clear();
                BlockData target = pal[idx[i]];
                if (!b.getBlockData().equals(target)) b.setBlockData(target, false);
            }
            pos[0] = end;
            if (end < total) return;
            task.cancel();
            for (Object[] t : tiles) {
                Block b = w.getBlockAt(x1 + (int) t[0], y1 + (int) t[1], z1 + (int) t[2]);
                BlockState st = b.getState();
                if ((byte) t[3] == 1 && st instanceof Container c) {
                    c.getInventory().setContents(ItemStack.deserializeItemsFromBytes((byte[]) t[4]));
                } else if ((byte) t[3] == 2 && st instanceof Sign s) {
                    String[] lines = (String[]) t[4];
                    for (int l = 0; l < 4; l++) {
                        s.getSide(Side.FRONT).line(l, GsonComponentSerializer.gson().deserialize(lines[l]));
                        s.getSide(Side.BACK).line(l, GsonComponentSerializer.gson().deserialize(lines[4 + l]));
                    }
                    s.update(true, false);
                }
            }
            done.run();
        }, 1L, 1L);
    }

    private static void writeVarInt(DataOutputStream out, int v) throws IOException {
        while ((v & ~0x7F) != 0) {
            out.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int v = 0, shift = 0;
        byte b;
        do {
            b = in.readByte();
            v |= (b & 0x7F) << shift;
            shift += 7;
        } while ((b & 0x80) != 0);
        return v;
    }
}
