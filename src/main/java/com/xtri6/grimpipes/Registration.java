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

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Every block, item and block entity the mod adds. */
public final class Registration {
    private static final String MODID = GrimPipes.MODID;

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(MODID);
    public static final DeferredRegister<net.minecraft.advancements.CriterionTrigger<?>> TRIGGERS =
            DeferredRegister.create(Registries.TRIGGER_TYPE, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** Tag other mods use for their wrenches; any wrench in it can configure Reaper pipes. */
    public static final TagKey<Item> WRENCH_TAG = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "tools/wrench"));

    // ---- The one pipe block (it holds any mix of strands) ----
    public static final DeferredBlock<PipeBlock> PIPE = BLOCKS.register("reaper_pipe",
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

    public static final DeferredBlock<WatcherBlock> WATCHER = BLOCKS.register("reaper_watcher",
            () -> new WatcherBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6.0f)
                    .sound(SoundType.COPPER).lightLevel(s -> s.getValue(WatcherBlock.LIT) ? 9 : 0)
                    .isRedstoneConductor((s, l, p) -> false)));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WatcherBlockEntity>> WATCHER_ENTITY = BLOCK_ENTITIES.register("reaper_watcher",
            () -> BlockEntityType.Builder.of(WatcherBlockEntity::new, WATCHER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PipeBlockEntity>> PIPE_ENTITY = BLOCK_ENTITIES.register("reaper_pipe",
            () -> BlockEntityType.Builder.of(PipeBlockEntity::new, PIPE.get()).build(null));

    // ---- Items ----
    public static final Map<PipeType, DeferredItem<PipeItem>> PIPE_ITEMS = new EnumMap<>(PipeType.class);
    public static final Map<PipeTier, DeferredItem<UpgradeItem>> UPGRADES = new EnumMap<>(PipeTier.class);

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

    public static final DeferredHolder<MenuType<?>, MenuType<EndMenu>> END_MENU = MENUS.register("pipe_end",
            () -> IMenuTypeExtension.create(EndMenu::new));

    public static final DeferredItem<WrenchItem> WRENCH = ITEMS.register("reaper_wrench", () -> new WrenchItem(new Item.Properties().stacksTo(1)));

    /** Rules of a Tag Filter, e.g. "#c:ingots, @mekanism". */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> FILTER_PATTERNS =
            COMPONENTS.registerComponentType("filter_patterns", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    public static final DeferredItem<TagFilterItem> TAG_FILTER = ITEMS.register("tag_filter", () -> new TagFilterItem(new Item.Properties()));
    public static final DeferredItem<ImprintItem> IMPRINT = ITEMS.register("reaper_imprint", () -> new ImprintItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SoulLinkItem> SOUL_LINK = ITEMS.register("soul_link", () -> new SoulLinkItem(new Item.Properties().stacksTo(1), false));
    public static final DeferredItem<SoulLinkItem> ABYSSAL_LINK = ITEMS.register("abyssal_soul_link",
            () -> new SoulLinkItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant(), true));

    /** Where the line a Reaper Spool is laying starts. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.core.GlobalPos>> SPOOL_START =
            COMPONENTS.registerComponentType("spool_start", b -> b.persistent(net.minecraft.core.GlobalPos.CODEC)
                    .networkSynchronized(net.minecraft.core.GlobalPos.STREAM_CODEC));
    public static final DeferredItem<SpoolItem> SPOOL = ITEMS.register("reaper_spool", () -> new SpoolItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<net.minecraft.world.item.BlockItem> WATCHER_ITEM = ITEMS.registerSimpleBlockItem(WATCHER);

    /** Pipes held by a Reaper Blueprint, and how far it is turned. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.nbt.CompoundTag>> BLUEPRINT_DATA =
            COMPONENTS.registerComponentType("blueprint", b -> b.persistent(net.minecraft.nbt.CompoundTag.CODEC)
                    .networkSynchronized(ByteBufCodecs.TRUSTED_COMPOUND_TAG));
    public static final DeferredItem<BlueprintItem> BLUEPRINT = ITEMS.register("reaper_blueprint",
            () -> new BlueprintItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<net.minecraft.advancements.CriterionTrigger<?>, Deeds> DEEDS = TRIGGERS.register("deed", Deeds::new);
    public static final DeferredItem<FieldGuideItem> FIELD_GUIDE = ITEMS.register("field_guide", () -> new FieldGuideItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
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
        COMPONENTS.register(bus);
        TRIGGERS.register(bus);
        TABS.register(bus);
    }

    private Registration() {
    }
}
