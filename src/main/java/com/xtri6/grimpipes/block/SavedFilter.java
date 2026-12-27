package com.xtri6.grimpipes.block;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.pipe.FilterMode;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * A named filter that can be kept, loaded into any end, and shared as one line of text:
 * <pre>grimfilter{exact:0b,items:["minecraft:diamond","rules:#c:ingots"],mode:"whitelist",name:"Ores"}</pre>
 * Plain items are just their id, Tag Filters are "rules:" and their rules, and items with extra data
 * (enchantments, damage...) keep it.
 */
public record SavedFilter(String name, FilterMode mode, boolean exact, List<ItemStack> items) {
    public static final int MAX_NAME = 32;
    public static final int MAX_TEXT = 16_000;
    private static final String PREFIX = "grimfilter";
    private static final String RULES = "rules:";

    public CompoundTag toTag(HolderLookup.Provider registries) {
        // One list can't mix strings and compounds, so every entry is a string; items with data are written as SNBT.
        ListTag list = new ListTag();
        for (ItemStack s : items) {
            if (s.getItem() instanceof TagFilterItem) {
                list.add(StringTag.valueOf(RULES + TagFilterItem.patterns(s)));
            } else if (s.getComponentsPatch().isEmpty()) {
                list.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()));
            } else {
                list.add(StringTag.valueOf(s.save(registries).toString()));
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("name", name);
        tag.putString("mode", mode.id());
        tag.putBoolean("exact", exact);
        tag.put("items", list);
        return tag;
    }

    /** Reads a filter from a tag that may come from anywhere. Unknown items are skipped; null if it isn't a filter. */
    @Nullable
    public static SavedFilter fromTag(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains("items", Tag.TAG_LIST) || !tag.contains("mode", Tag.TAG_STRING)) {
            return null;
        }
        FilterMode mode = null;
        for (FilterMode m : FilterMode.values()) {
            if (m.id().equals(tag.getString("mode"))) {
                mode = m;
            }
        }
        if (mode == null) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>();
        ListTag list = tag.getList("items", Tag.TAG_STRING);
        for (int i = 0; i < list.size() && items.size() < EndConfig.FILTER_SLOTS; i++) {
            ItemStack s = entry(list.getString(i), registries);
            if (!s.isEmpty()) {
                items.add(s.copyWithCount(1));
            }
        }
        String name = tag.getString("name").strip();
        return new SavedFilter(name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name, mode, tag.getBoolean("exact"), items);
    }

    private static ItemStack entry(String text, HolderLookup.Provider registries) {
        if (text.startsWith(RULES)) {
            ItemStack filter = new ItemStack(Registration.TAG_FILTER.get());
            TagFilterItem.setPatterns(filter, text.substring(RULES.length()));
            return filter;
        }
        if (text.startsWith("{")) {
            try {
                return ItemStack.parseOptional(registries, TagParser.parseTag(text));
            } catch (CommandSyntaxException e) {
                return ItemStack.EMPTY;
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(text);
        return id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id));
    }

    public String toText(HolderLookup.Provider registries) {
        return PREFIX + toTag(registries);
    }

    /** Reads the shared text; anything around it (a chat message, a code block) is ignored. Null if there is none. */
    @Nullable
    public static SavedFilter fromText(String text, HolderLookup.Provider registries) {
        int start = text.indexOf(PREFIX + "{");
        int end = text.lastIndexOf('}');
        if (start < 0 || end < start || text.length() > MAX_TEXT) {
            return null;
        }
        try {
            return fromTag(TagParser.parseTag(text.substring(start + PREFIX.length(), end + 1)), registries);
        } catch (CommandSyntaxException e) {
            return null;
        }
    }
}
