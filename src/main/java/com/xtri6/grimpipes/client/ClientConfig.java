package com.xtri6.grimpipes.client;

import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.common.ForgeConfigSpec;

/** Client-only settings (config/grimpipes-client.toml). */
public final class ClientConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.EnumValue<GuiStyle.Theme> THEME = BUILDER
            .comment("Look of the Grim Pipe Industries screens: REAPER (light gray and purple), VANILLA (classic Minecraft) or DARK.",
                    "You can also switch it with the small button in the top-right corner of any pipe screen.")
            .defineEnum("gui.theme", GuiStyle.Theme.REAPER);

    public static final ForgeConfigSpec.BooleanValue SHOW_FLOW = BUILDER
            .comment("Show the flow animation on pipes that are moving something (the server can also turn it off for everyone).")
            .define("render.flowAnimation", true);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {}

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            GuiStyle.apply(THEME.get());
        }
    }

    static void saveTheme(GuiStyle.Theme theme) {
        if (SPEC.isLoaded()) {
            THEME.set(theme);
            THEME.save();
        }
    }
}
