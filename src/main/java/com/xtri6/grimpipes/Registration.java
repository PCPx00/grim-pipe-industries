package com.xtri6.grimpipes;

import java.util.EnumMap;
import java.util.Map;

import com.xtri6.grimpipes.block.PipeBlock;
import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.block.WatcherBlock;
import com.xtri6.grimpipes.block.WatcherBlockEntity;
import com.xtri6.grimpipes.item.BlueprintItem;
import com.xtri6.grimpipes.item.FieldGuideItem;
import com.xtri6.grimpipes.item.ImprintItem;
import com.xtri6.grimpipes.item.PipeItem;
import com.xtri6.grimpipes.item.SoulLinkItem;
import com.xtri6.grimpipes.item.SpoolItem;
import com.xtri6.grimpipes.item.TagFilterItem;
import com.xtri6.grimpipes.item.UpgradeItem;
import com.xtri6.grimpipes.item.WrenchItem;
import com.xtri6.grimpipes.menu.EndMenu;
import com.xtri6.grimpipes.network.Deeds;
import com.xtri6.grimpipes.pipe.PipeTier;
import com.xtri6.grimpipes.pipe.PipeType;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.Registries;
import com.xtri6.grimpipes.port.StackData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Every block, item and block entity the mod adds. */
public final class Registration {
    private static final String MODID = GrimPipes.MODID;

    public static final DeferredRegister<net.minecraft.world.level.block.Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** Tag other mods use for their wrenches; any wrench in it can configure Reaper pipes. */
    public static final TagKey<Item> WRENCH_TAG = TagKey.create(Registries.ITEM, new ResourceLocation("forge", "tools/wrench"));

    // ---- The one pipe block (it holds any mix of strands) ----
    public static final RegistryObject<PipeBlock> PIPE = BLOCKS.register("reaper_pipe",
            () -> new PipeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(0.6f, 6.0f)
                    .sound(SoundType.COPPER)
                    .noOcclusion()
                    .dynamicShape()
                    .pushReaction(PushReaction.BLOCK)
                    .isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)));

    public static final RegistryObject<WatcherBlock> WATCHER = BLOCKS.register("reaper_watcher",
            () -> new WatcherBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6.0f)
                    .sound(SoundType.COPPER).lightLevel(s -> s.getValue(WatcherBlock.LIT) ? 9 : 0)
                    .isRedstoneConductor((s, l, p) -> false)));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<WatcherBlockEntity>> WATCHER_ENTITY = BLOCK_ENTITIES.register("reaper_watcher",
            () -> BlockEntityType.Builder.of(WatcherBlockEntity::new, WATCHER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<PipeBlockEntity>> PIPE_ENTITY = BLOCK_ENTITIES.register("reaper_pipe",
            () -> BlockEntityType.Builder.of(PipeBlockEntity::new, PIPE.get()).build(null));

    // ---- Items ----
    public static final Map<PipeType, RegistryObject<PipeItem>> PIPE_ITEMS = new EnumMap<>(PipeType.class);
    public static final Map<PipeTier, RegistryObject<UpgradeItem>> UPGRADES = new EnumMap<>(PipeTier.class);

    static {
        for (PipeType type : PipeType.VALUES) {
            PIPE_ITEMS.put(type, ITEMS.register(type.id() + "_pipe", () -> new PipeItem(PIPE.get(), type, new Item.Properties())));
        }
        for (PipeTier tier : PipeTier.VALUES) {
            if (tier != PipeTier.HOLLOW) {
                UPGRADES.put(tier, ITEMS.register(tier.id() + "_upgrade", () -> new UpgradeItem(tier, new Item.Properties().stacksTo(16))));
            }
        }
    }

    public static final RegistryObject<MenuType<EndMenu>> END_MENU = MENUS.register("pipe_end",
            () -> IForgeMenuType.create(EndMenu::new));

    public static final RegistryObject<WrenchItem> WRENCH = ITEMS.register("reaper_wrench", () -> new WrenchItem(new Item.Properties().stacksTo(1)));

    /** Rules of a Tag Filter, e.g. "#forge:ingots, @mekanism". */
    public static final StackData<String> FILTER_PATTERNS = new StackData<>("filter_patterns", Codec.STRING);

    public static final RegistryObject<TagFilterItem> TAG_FILTER = ITEMS.register("tag_filter", () -> new TagFilterItem(new Item.Properties()));
    public static final RegistryObject<ImprintItem> IMPRINT = ITEMS.register("reaper_imprint", () -> new ImprintItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<SoulLinkItem> SOUL_LINK = ITEMS.register("soul_link", () -> new SoulLinkItem(new Item.Properties().stacksTo(1), false));
    public static final RegistryObject<SoulLinkItem> ABYSSAL_LINK = ITEMS.register("abyssal_soul_link",
            () -> new SoulLinkItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant(), true));

    /** Where the line a Reaper Spool is laying starts. */
    public static final StackData<net.minecraft.core.GlobalPos> SPOOL_START = new StackData<>("spool_start", net.minecraft.core.GlobalPos.CODEC);
    public static final RegistryObject<SpoolItem> SPOOL = ITEMS.register("reaper_spool", () -> new SpoolItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<net.minecraft.world.item.BlockItem> WATCHER_ITEM = ITEMS.register("reaper_watcher",
            () -> new net.minecraft.world.item.BlockItem(WATCHER.get(), new Item.Properties()));

    /** Pipes held by a Reaper Blueprint, and how far it is turned. */
    public static final StackData<net.minecraft.nbt.CompoundTag> BLUEPRINT_DATA = new StackData<>("blueprint", net.minecraft.nbt.CompoundTag.CODEC);
    public static final RegistryObject<BlueprintItem> BLUEPRINT = ITEMS.register("reaper_blueprint",
            () -> new BlueprintItem(new Item.Properties().stacksTo(1)));

    public static final Deeds DEEDS = net.minecraft.advancements.CriteriaTriggers.register(new Deeds());
    public static final RegistryObject<FieldGuideItem> FIELD_GUIDE = ITEMS.register("field_guide", () -> new FieldGuideItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.grimpipes"))
            .icon(() -> PIPE_ITEMS.get(PipeType.OMNI).get().getDefaultInstance())
            .displayItems((params, output) -> {
                for (PipeType type : PipeType.VALUES) {
                    output.accept(PIPE_ITEMS.get(type).get());
                }
                output.accept(WRENCH.get());
                output.accept(SPOOL.get());
                output.accept(BLUEPRINT.get());
                output.accept(WATCHER_ITEM.get());
                output.accept(TAG_FILTER.get());
                output.accept(IMPRINT.get());
                output.accept(SOUL_LINK.get());
                output.accept(ABYSSAL_LINK.get());
                output.accept(FIELD_GUIDE.get());
                for (PipeTier tier : PipeTier.VALUES) {
                    if (tier != PipeTier.HOLLOW) {
                        output.accept(UPGRADES.get(tier).get());
                    }
                }
            })
            .build());

    public static PipeItem pipeItem(PipeType type) {
        return PIPE_ITEMS.get(type).get();
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
    }

    private Registration() {
    }
}
