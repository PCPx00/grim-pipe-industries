package com.xtri6.grimpipes.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.NativeImage;
import com.xtri6.grimpipes.GrimPipes;
import com.xtri6.grimpipes.Registration;
import com.xtri6.grimpipes.block.PipeBlock;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.client.ClientHooks;
import com.xtri6.grimpipes.client.GuiStyle;
import com.xtri6.grimpipes.client.GuideScreen;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.pipe.ConnectionMode;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Dev only (never shipped). Walks a real client through every screen in every language (and every style in
 * English), saving a screenshot of each, and measures every string against the space the screens give it.
 * Enabled with -Dgrimpipes.guiaudit=true. Results are logged with the [audit] prefix.
 */
public final class ClientGuiAudit {
    private record Step(int frames, Consumer<MinecraftServer> server, Runnable client, String shot) {
    }

    private static final String[] LANGS = {"en_us", "es_es", "pt_br", "fr_fr", "de_de", "ru_ru", "zh_cn"};
    private static final List<Step> STEPS = new ArrayList<>();
    private static final BlockPos O = new BlockPos(0, -60, 40);
    private static int step = -1;
    private static int wait;
    private static int ready;
    private static String lang = "en_us";
    private static int problems;
    private static java.util.concurrent.CompletableFuture<Void> reloading;

    private ClientGuiAudit() {
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ClientGuiAudit::tick);
        STEPS.add(new Step(40, ClientGuiAudit::build, () -> { }, null));
        for (String l : LANGS) {
            STEPS.add(new Step(20, s -> { }, () -> setLanguage(l), null));
            STEPS.add(new Step(5, s -> { }, ClientGuiAudit::measure, null));
            addScreens(l, true);
        }
        // Styles, in English.
        STEPS.add(new Step(20, s -> { }, () -> setLanguage("en_us"), null));
        for (GuiStyle.Theme theme : GuiStyle.Theme.values()) {
            STEPS.add(new Step(5, s -> { }, () -> GuiStyle.apply(theme), null));
            addScreens("theme_" + theme.name().toLowerCase(), false);
        }
        STEPS.add(new Step(5, s -> { }, () -> GuiStyle.apply(GuiStyle.Theme.REAPER), null));
    }

    private static void setLanguage(String code) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        lang = code;
        mc.options.languageCode = code;
        mc.getLanguageManager().setSelected(code);
        reloading = mc.reloadResourcePacks();
    }

    private static PipeBlockEntity at(MinecraftServer s, int x, int z) {
        return (PipeBlockEntity) s.overworld().getBlockEntity(O.offset(x, 0, z));
    }

    private static void open(MinecraftServer s, int x, int z, PipeType type, Direction side) {
        ServerPlayer p = s.getPlayerList().getPlayers().get(0);
        p.closeContainer();
        PipeBlock.openEnd(p, at(s, x, z), type, side);
    }

    private static void addScreens(String prefix, boolean guide) {
        STEPS.add(new Step(25, s -> open(s, 1, 0, PipeType.ITEM, Direction.WEST), () -> { }, prefix + "_01_input_item"));
        STEPS.add(new Step(25, s -> open(s, 1, 2, PipeType.OMNI, Direction.WEST), () -> { }, prefix + "_02_input_omni"));
        STEPS.add(new Step(25, s -> open(s, 2, 0, PipeType.ITEM, Direction.EAST), () -> { }, prefix + "_03_output_item"));
        STEPS.add(new Step(25, s -> open(s, 1, 4, PipeType.ENERGY, Direction.WEST), () -> { }, prefix + "_04_input_energy"));
        STEPS.add(new Step(25, s -> open(s, 2, 6, PipeType.FLUID, Direction.EAST), () -> { }, prefix + "_05_output_fluid"));
        STEPS.add(new Step(25, s -> open(s, 1, 4, PipeType.ENERGY, Direction.EAST), () -> { }, prefix + "_05b_output_energy"));
        STEPS.add(new Step(10, s -> s.getPlayerList().getPlayers().get(0).closeContainer(), () -> { }, null));
        STEPS.add(new Step(25, s -> { }, () -> ClientHooks.openOverview(O.offset(1, 0, 8)), prefix + "_06_overview_bundle"));
        STEPS.add(new Step(25, s -> {
            ServerPlayer p = s.getPlayerList().getPlayers().get(0);
            ItemStack f = new ItemStack(Registration.TAG_FILTER.get());
            TagFilterItem.setPatterns(f, "#c:ingots @mekanism *_log");
            p.setItemInHand(InteractionHand.MAIN_HAND, f);
        }, () -> { }, null));
        STEPS.add(new Step(25, s -> { }, () -> ClientHooks.openTagFilter(InteractionHand.MAIN_HAND), prefix + "_07_tag_filter"));
        if (guide) {
            for (int page = 0; page < 11; page++) {
                int pg = page;
                STEPS.add(new Step(6, s -> { }, () -> {
                    GuideScreen.openOnPage(pg);
                    ClientHooks.openGuide();
                }, prefix + String.format("_08_guide_%02d", page)));
            }
            STEPS.add(new Step(3, s -> { }, () -> GuideScreen.openOnPage(0), null));
        }
        STEPS.add(new Step(5, s -> { }, () -> Minecraft.getInstance().setScreen(null), null));
    }

    private static PipeBlockEntity pipe(ServerLevel level, BlockPos pos, PipeType type) {
        if (!level.getBlockState(pos).is(Registration.PIPE.get())) {
            level.setBlockAndUpdate(pos, Registration.PIPE.get().defaultBlockState());
        }
        PipeBlockEntity be = (PipeBlockEntity) level.getBlockEntity(pos);
        be.addType(type);
        return be;
    }

    /** Separate little setups, each two blocks deep, spaced 2 apart along z. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 10; z++) {
                for (int y = 0; y <= 2; y++) {
                    level.setBlockAndUpdate(O.offset(x, y, z), Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(O.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        // z=0: chest | item pipe (input, Soulforged, whitelist) | item pipe | chest (output, priority -5, stock 64)
        level.setBlockAndUpdate(O, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(3, 0, 0), Blocks.CHEST.defaultBlockState());
        PipeBlockEntity in = pipe(level, O.offset(1, 0, 0), PipeType.ITEM);
        PipeBlockEntity out = pipe(level, O.offset(2, 0, 0), PipeType.ITEM);
        in.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        in.swapCard(PipeType.ITEM.ordinal(), Direction.WEST, new ItemStack(Registration.UPGRADES.get(PipeTier.SOULFORGED).get()));
        var cfg = in.endConfig(PipeType.ITEM.ordinal(), Direction.WEST);
        cfg.filter.setStackInSlot(0, new ItemStack(Items.DIAMOND));
        cfg.filter.setStackInSlot(1, new ItemStack(Items.EMERALD));
        cfg.setMode(com.xtri6.grimpipes.pipe.FilterMode.WHITELIST);
        var oc = out.endConfig(PipeType.ITEM.ordinal(), Direction.EAST);
        oc.setPriority(-5);
        oc.setStock(64);
        // z=2: chest | omni input (Wraithbound) | chest
        level.setBlockAndUpdate(O.offset(0, 0, 2), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 2), Blocks.CHEST.defaultBlockState());
        PipeBlockEntity omni = pipe(level, O.offset(1, 0, 2), PipeType.OMNI);
        omni.setMode(PipeType.OMNI.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        omni.swapCard(PipeType.OMNI.ordinal(), Direction.WEST, new ItemStack(Registration.UPGRADES.get(PipeTier.WRAITHBOUND).get()));
        // z=4: copper (energy source) | energy input | iron (sink)
        level.setBlockAndUpdate(O.offset(0, 0, 4), Blocks.COPPER_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 4), Blocks.IRON_BLOCK.defaultBlockState());
        PipeBlockEntity en = pipe(level, O.offset(1, 0, 4), PipeType.ENERGY);
        en.setMode(PipeType.ENERGY.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        // z=6: gold (water) | fluid input | fluid pipe | lapis (output, stock 8)
        level.setBlockAndUpdate(O.offset(0, 0, 6), Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(O.offset(3, 0, 6), Blocks.LAPIS_BLOCK.defaultBlockState());
        PipeBlockEntity fin = pipe(level, O.offset(1, 0, 6), PipeType.FLUID);
        PipeBlockEntity fout = pipe(level, O.offset(2, 0, 6), PipeType.FLUID);
        fin.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        fout.endConfig(PipeType.FLUID.ordinal(), Direction.EAST).setStock(8);
        // z=8: a five-strand bundle between two chests, painted, with a soul link to the item input above
        level.setBlockAndUpdate(O.offset(0, 0, 8), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(O.offset(2, 0, 8), Blocks.CHEST.defaultBlockState());
        for (PipeType t : PipeType.values()) {
            pipe(level, O.offset(1, 0, 8), t);
        }
        PipeBlockEntity bundle = at(server, 1, 8);
        bundle.setMode(PipeType.ITEM.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        bundle.setMode(PipeType.FLUID.ordinal(), Direction.WEST, ConnectionMode.INPUT);
        bundle.setPaint(5);
        bundle.setSoulLink(O.offset(1, 0, 0));
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        p.teleportTo(level, O.getX() + 1.5, O.getY() + 1, O.getZ() + 5.5, 0, 60);
    }

    private static void report(String what) {
        problems++;
        GrimPipes.LOGGER.warn("[audit] {} {}", lang, what);
    }

    private static void fits(Font font, String key, int max, Object... args) {
        int w = font.width(Component.translatable(key, args));
        if (w > max) {
            report(key + " is " + w + "px, has " + max + "px: \"" + Component.translatable(key, args).getString() + "\"");
        }
    }

    /** For labels drawn with GuiStyle.fit*: they shrink to fit, so only flag them when they would shrink below 80%. */
    private static void fitsScaled(Font font, String key, int max, Object... args) {
        fits(font, key, (int) (max * 1.25), args);
    }

    /** Measures every string against the room its screen gives it (numbers come from the screen layouts). */
    private static void measure() {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int screenW = 427; // the narrowest scaled width Minecraft picks on its own (854x480 at GUI scale 2)
        // End screen
        for (PipeType t : PipeType.values()) {
            fitsScaled(font, "item.grimpipes." + t.id() + "_pipe", 148);
            fitsScaled(font, "gui.grimpipes.type." + t.id(), 74);
        }
        for (Direction d : Direction.values()) {
            fitsScaled(font, "gui.grimpipes.end.subtitle", 160, Component.translatable("side.grimpipes." + d.getName()));
            fitsScaled(font, "gui.grimpipes.end.subtitle_out", 160, Component.translatable("side.grimpipes." + d.getName()));
            fitsScaled(font, "gui.grimpipes.side_short." + d.getName(), 19);
        }
        for (PipeTier tier : PipeTier.values()) {
            if (font.width(tier.displayName()) > 64) {
                report("tier " + tier + " too wide");
            }
        }
        fitsScaled(font, "gui.grimpipes.card", 60);
        fits(font, "gui.grimpipes.filter", 70);
        fitsScaled(font, "gui.grimpipes.priority", 80);
        fitsScaled(font, "gui.grimpipes.priority.hint1", 82);
        fitsScaled(font, "gui.grimpipes.priority.hint2", 82);
        fitsScaled(font, "gui.grimpipes.stock", 160);
        fits(font, "gui.grimpipes.stock.off", 40);
        for (String m : new String[]{"whitelist", "blacklist", "void"}) {
            fitsScaled(font, "gui.grimpipes.mode." + m, 52);
        }
        for (String r : new String[]{"always", "high", "low"}) {
            fitsScaled(font, "gui.grimpipes.redstone." + r, 74);
        }
        for (String r : new String[]{"round_robin", "nearest", "random"}) {
            fitsScaled(font, "gui.grimpipes.distribution." + r, 74);
        }
        fitsScaled(font, "gui.grimpipes.redstone.title", 78);
        fitsScaled(font, "gui.grimpipes.distribution.title", 78);
        for (String key : new String[]{"gui.grimpipes.stock.hint", "gui.grimpipes.stock.hint_fluid"}) {
            int lines = font.split(Component.translatable(key), 80).size();
            if (lines > 2) {
                report(key + " wraps to " + lines + " lines (2 fit)");
            }
        }
        fitsScaled(font, "gui.grimpipes.rate.items", 82, "5120");
        fitsScaled(font, "gui.grimpipes.rate.fluid", 82, "25.6k");
        fitsScaled(font, "gui.grimpipes.rate.energy", 82, "4.1M");
        fitsScaled(font, "gui.grimpipes.rate.chemical", 82, "51.2k");
        fits(font, "container.inventory", 160);
        // Overview (panel 246 wide)
        fitsScaled(font, "gui.grimpipes.overview", 220);
        fitsScaled(font, "gui.grimpipes.overview.subtitle", 230, "-30000", "-64", "-30000");
        // Tag filter (panel 220 wide)
        fitsScaled(font, "gui.grimpipes.tag_filter", 190);
        fitsScaled(font, "gui.grimpipes.tag_filter.sub", 200);
        for (int i = 1; i <= 4; i++) {
            fits(font, "gui.grimpipes.tag_filter.help" + i, 62);
            fitsScaled(font, "gui.grimpipes.tag_filter.help" + i + ".desc", 136);
        }
        fitsScaled(font, "gui.grimpipes.tag_filter.count", 200, "999");
        fitsScaled(font, "gui.grimpipes.save", 56);
        fitsScaled(font, "gui.cancel", 56);
        // Guide: 14 lines of 210px under the title
        for (int page = 0; page < 11; page++) {
            fitsScaled(font, "guide.grimpipes." + page + ".title", 180);
            int lines = font.split(Component.translatable("guide.grimpipes." + page + ".text"), 210).size();
            if (lines > 14) {
                report("guide page " + page + " has " + lines + " lines (14 fit)");
            }
        }
        // Action-bar messages: must fit the narrowest screen
        for (String key : new String[]{"message.grimpipes.upgrade.input_only", "message.grimpipes.upgrade.done",
                "message.grimpipes.upgrade.already", "message.grimpipes.imprint.aim", "message.grimpipes.imprint.empty",
                "message.grimpipes.imprint.cleared", "message.grimpipes.soul_link.same", "message.grimpipes.soul_link.gone",
                "message.grimpipes.soul_link.none", "message.grimpipes.soul_link.broken", "message.grimpipes.soul_link.cleared",
                "message.grimpipes.paint.cleared"}) {
            fits(font, key, screenW - 20, "Soulforged");
        }
        fits(font, "message.grimpipes.paint.set", screenW - 20, Component.translatable("color.minecraft.light_gray"));
        fits(font, "message.grimpipes.soul_link.bound", screenW - 20, "-30000", "-64", "-30000");
        fits(font, "message.grimpipes.soul_link.range", screenW - 20, "100000");
        fits(font, "message.grimpipes.imprint.copied", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"));
        fits(font, "message.grimpipes.wrench.input", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"),
                Component.translatable("block.minecraft.chest"));
        fits(font, "message.grimpipes.wrench.nothing", screenW - 20, Component.translatable("item.grimpipes.chemical_pipe"),
                Component.translatable("side.grimpipes.south"));
        // Item tooltips: every line must fit on the narrowest screen next to the cursor
        Item[] items = {Registration.pipeItem(PipeType.ITEM), Registration.pipeItem(PipeType.OMNI), Registration.pipeItem(PipeType.CHEMICAL),
                Registration.WRENCH.get(), Registration.UPGRADES.get(PipeTier.SOULFORGED).get(), Registration.TAG_FILTER.get(),
                Registration.IMPRINT.get(), Registration.SOUL_LINK.get(), Registration.FIELD_GUIDE.get()};
        for (Item item : items) {
            List<Component> lines = new ItemStack(item).getTooltipLines(net.minecraft.world.item.Item.TooltipContext.EMPTY,
                    mc.player, TooltipFlag.Default.NORMAL);
            for (Component line : lines) {
                int w = font.width(line);
                if (w > 260) {
                    report("tooltip of " + item + " has a " + w + "px line: \"" + line.getString() + "\"");
                }
            }
        }
        GrimPipes.LOGGER.info("[audit] {} measured", lang);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (mc.player == null || server == null || server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        if (ready < 100) {
            ready++;
            return;
        }
        if (reloading != null && !reloading.isDone()) {
            return; // the new language is still loading
        }
        if (wait > 0) {
            wait--;
            if (wait == 0 && STEPS.get(step).shot() != null) {
                String name = STEPS.get(step).shot();
                try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    java.nio.file.Files.createDirectories(mc.gameDirectory.toPath().resolve("audit"));
                    img.writeToFile(mc.gameDirectory.toPath().resolve("audit").resolve(name + ".png"));
                } catch (Exception e) {
                    GrimPipes.LOGGER.error("[audit] screenshot failed", e);
                }
                if (mc.screen == null && !name.contains("_00_")) {
                    report(name + ": no screen was open");
                }
            }
            return;
        }
        step++;
        if (step >= STEPS.size()) {
            GrimPipes.LOGGER.info("[audit] RESULT {} problems", problems);
            mc.stop();
            return;
        }
        Step s = STEPS.get(step);
        server.execute(() -> s.server().accept(server));
        s.client().run();
        wait = s.frames();
    }
}
