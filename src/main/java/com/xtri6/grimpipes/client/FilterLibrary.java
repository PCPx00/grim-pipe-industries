package com.xtri6.grimpipes.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.block.SavedFilter;

import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * The player's saved filters. They live in config/grimpipes-filters.txt, one per line in the same text that is used
 * for sharing, so they follow the player into every world and server.
 */
final class FilterLibrary {
    private static final int MAX = 200;
    /** Lines as they are in the file. Kept as text so filters with items from a missing mod aren't lost. */
    private static List<String> lines;

    private FilterLibrary() {
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("grimpipes-filters.txt");
    }

    private static List<String> lines() {
        if (lines == null) {
            lines = new ArrayList<>();
            try {
                if (Files.exists(file())) {
                    for (String line : Files.readAllLines(file())) {
                        if (!line.isBlank()) {
                            lines.add(line.strip());
                        }
                    }
                }
            } catch (IOException e) {
                GrimPipes.LOGGER.error("Could not read saved pipe filters", e);
            }
        }
        return lines;
    }

    private static HolderLookup.Provider registries() {
        return Minecraft.getInstance().level.registryAccess();
    }

    record Entry(int line, SavedFilter filter) {
    }

    static List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < lines().size(); i++) {
            SavedFilter f = SavedFilter.fromText(lines().get(i), registries());
            if (f != null) {
                out.add(new Entry(i, f));
            }
        }
        return out;
    }

    /** Saves a filter; one with the same name is replaced. False when the list is full. */
    static boolean save(SavedFilter filter) {
        String text = filter.toText(registries());
        for (Entry e : all()) {
            if (e.filter().name().equalsIgnoreCase(filter.name())) {
                lines().set(e.line(), text);
                write();
                return true;
            }
        }
        if (lines().size() >= MAX) {
            return false;
        }
        lines().add(text);
        write();
        return true;
    }

    static void delete(Entry entry) {
        lines().remove(entry.line());
        write();
    }

    private static void write() {
        try {
            Files.write(file(), lines());
        } catch (IOException e) {
            GrimPipes.LOGGER.error("Could not save pipe filters", e);
        }
    }
}
