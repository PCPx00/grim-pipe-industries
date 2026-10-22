package com.xtri6.grimpipes.item;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * Item tooltips don't wrap on their own, so a long line runs off small screens. This splits a line into short
 * pieces (keeping its color) before it goes into the tooltip. Works for any language: spaces where there are
 * some, any character for scripts without them.
 */
public final class TooltipText {
    /** Roughly 200 pixels of Minecraft's font. */
    private static final int MAX_CHARS = 36;
    /** CJK glyphs are about twice as wide. */
    private static final int MAX_CHARS_CJK = 18;

    private TooltipText() {
    }

    public static void add(List<Component> tooltip, Component line) {
        String text = line.getString();
        Style style = line.getStyle();
        boolean cjk = text.codePoints().anyMatch(c -> c >= 0x2E80);
        int max = cjk ? MAX_CHARS_CJK : MAX_CHARS;
        if (text.length() <= max) {
            tooltip.add(line);
            return;
        }
        String indent = text.startsWith("  ") ? "  " : "";
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + max);
            if (end < text.length() && !cjk) {
                int space = text.lastIndexOf(' ', end);
                if (space > start + max / 3) {
                    end = space;
                }
            }
            String piece = text.substring(start, end).strip();
            if (!piece.isEmpty()) {
                tooltip.add(Component.literal(start == 0 ? piece : indent + piece).withStyle(style));
            }
            start = end;
        }
    }
}
