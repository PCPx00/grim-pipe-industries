<p align="center"><img src="docs/gifs/hero.gif" alt="Grim Pipe Industries" width="100%"></p>

<p align="center">
  <img src="docs/gifs/badge_neoforge.gif" alt="NeoForge 1.21.1" width="24%">
  <img src="docs/gifs/badge_pipes.gif" alt="5 pipes" width="24%">
  <img src="docs/gifs/badge_tiers.gif" alt="5 speed tiers" width="24%">
  <img src="docs/gifs/badge_lagfree.gif" alt="Lag free" width="24%">
</p>

<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/grim-pipe-industries"><img src="docs/gifs/b_download.gif" alt="Download on CurseForge" width="30%"></a>
  <a href="https://github.com/PCPx00/grim-pipe-industries"><img src="docs/gifs/b_github.gif" alt="Source code" width="30%"></a>
  <a href="https://github.com/PCPx00/grim-pipe-industries/issues"><img src="docs/gifs/b_issues.gif" alt="Report a bug" width="30%"></a>
</p>

<h3 align="center">Items. Fluids. Energy. Chemicals. One clean pipe.</h3>

<p align="center">
  Small, lag-free pipes for <b>NeoForge 1.21.1</b>, built to match <a href="https://github.com/PCPx00/grim-soul-industries">Grim Soul Industries</a><br>
  and <a href="https://github.com/PCPx00/grim-storage-industries">Grim Storage Industries</a>.
</p>

<p align="center"><img src="docs/gifs/showcase.gif" alt="Grim Pipe Industries in game" width="85%"></p>

**Grim Pipe Industries** gives you five slate pipes, each with a glowing core in its own color. Stack several in **one block** and they all reach **the same side** of a machine. Speed comes from cards you put **only in the end that pulls**, never in the pipes in between.

### Up and running in three steps

> **1.** Run a pipe from one block to another.<br>
> **2.** Click the end you want to pull from with the **Reaper Wrench**. Its plate turns gold: that's the **Input**.<br>
> **3.** Right-click that end with an empty hand to add a speed card or a filter. Done.

### What you get

| | |
| :---: | --- |
| <img src="docs/icons/omni_pipe.png" width="32" alt=""> | **Five pipes** for items, fluids, energy and Mekanism chemicals, plus the Omni pipe that carries all four |
| <img src="docs/icons/item_pipe.png" width="32" alt=""> | **Bundles:** any mix of the five in one block, all on one face |
| <img src="docs/icons/tag_filter.png" width="32" alt=""> | **Real sorting:** filters, tags, whole mods, priority, stock limits and saved filters |
| <img src="docs/icons/reaper_spool.png" width="32" alt=""> | **Fast building:** lay a whole line in two clicks, copy a setup with a blueprint, undo a mistake |
| <img src="docs/icons/field_guide.png" width="32" alt=""> | **Answers, not guesses:** one screen shows every end of a line and why it's stuck, and the Reaper Watcher warns you |
| <img src="docs/icons/abyssal_soul_link.png" width="32" alt=""> | **Soul Links** that join pipes across the world, or across dimensions |
| <img src="docs/icons/soulforged_upgrade.png" width="32" alt=""> | **Up to 5,120 items a second**, with pipes that never tick |

<p align="center"><img src="docs/gallery/06_dusk_line.png" alt="A factory line at sunset" width="85%"></p>

<p align="center"><img src="docs/gifs/h_pipes.gif" alt="Five Pipes" width="100%"></p>

<p align="center"><img src="docs/gifs/pipe_icons.gif" alt="Item, Fluid, Energy, Chemical and Omni pipe icons" width="85%"></p>

| | Pipe | Glow | Moves |
| :---: | --- | --- | --- |
| <img src="docs/icons/item_pipe.png" width="32" alt=""> | **Reaper Item Pipe** | Purple | Items, from any inventory (chests, machines, AE2, Refined Storage, Sophisticated Storage...) |
| <img src="docs/icons/fluid_pipe.png" width="32" alt=""> | **Reaper Fluid Pipe** | Blue | Any fluid, from any tank |
| <img src="docs/icons/energy_pipe.png" width="32" alt=""> | **Reaper Energy Pipe** | Red | Forge Energy (FE), from any generator or battery |
| <img src="docs/icons/chemical_pipe.png" width="32" alt=""> | **Reaper Chemical Pipe** | Green | Mekanism gases, infuse types, pigments and slurries (Mekanism optional) |
| <img src="docs/icons/omni_pipe.png" width="32" alt=""> | **Reaper Omni Pipe** | RGB | **All four** on a single pipe |

Pipes store nothing, so nothing can get stuck, mixed or lost inside them. Items arrive instantly with no item entities to render. Outputs are served round-robin by default, so every machine on a line gets its share. Pipes that are moving something show a soft flowing glow, so you can see at a glance which lines are working.

<p align="center"><img src="docs/gifs/h_bundles.gif" alt="Stack them on one side" width="100%"></p>

<p align="center"><img src="docs/gifs/bundle.gif" alt="Adding pipes to one block" width="70%"></p>

Right-click a placed pipe with a different pipe and both share that block, each as its own strand. A **bundle** can hold any mix of the five, and every strand connects to the **same face** of a chest or machine on its own. Pull drops out of a Virtualization Chamber and push power into it, both through the one face.

- Every pipe uses the **same casing size**. Strands that share a block show as neat **colored bands** inside it, always in the same order. A bundle lines up perfectly with a single pipe next to it.
- Each arm only shows the strands that actually go that way. Branch off the fluid strand and the rest of the bundle keeps going.
- Sneak-click the face of a chest that already has a pipe in front of it, holding a second pipe, to add it there directly.
- **Paint:** right-click a pipe with any dye. Pipes painted different colors never join, so two lines can run side by side without mixing. Unpainted pipes join any color; click again with the same dye to remove it. Sneak-click to paint the whole line at once.

**Paint:** three lines side by side, and none of them mix.

<p align="center"><img src="docs/gifs/paint.gif" alt="Painting pipes with dye" width="70%"></p>

<p align="center"><img src="docs/gifs/h_ends.gif" alt="Input ends and filters" width="100%"></p>

| Reaper Wrench | Does |
| --- | --- |
| Click a pipe end | Switch it between **Output** (purple plate) and **Input** (gold plate, pulls from the block) |
| Sneak-click an end, or click a link between pipes | Disconnect that side |
| Click a pipe's core on a side with no arm | Reconnect it |
| Sneak-click a core | Take that one strand out of the block |

The wrench targets the exact band you click, so in a bundle you flip just the strand you mean. Any wrench tagged `c:tools/wrench` from another mod works too.

**Empty-hand right-click an Input end** to open its screen:

- **Speed card slot:** drop a card in or take it out. The screen shows the exact speed that end runs at.
- **9-slot filter:** click with an item to add it (your item is not used up), shift-click from your inventory, or drag items and fluids in from EMI or JEI. Buckets filter fluids, and filled chemical tanks filter chemicals.
- **Keep:** always leave this many of each item (or buckets of each fluid or chemical) in the block it pulls from. Click the number to type it.
- **Saved filters:** the small button above the filter. Name a filter, load it into any end, copy it as text to share, or paste one you were sent.
- **Redstone control:** *Always on*, *Needs signal* or *Stops with signal*. Power the pipe block to switch that end on or off.
- **Distribution:** *Round-robin* (share evenly), *Nearest first* (fill the closest Output before the next) or *Random*.
- **Whitelist** (only pull these), **Blacklist** (pull everything except these) or **Void** (pull everything and delete what's in the filter).
- **Three styles**, switched from the corner button: *Reaper*, *Vanilla* and *Dark*, the same as Grim Soul Industries.

Machines that push on their own (hoppers, generators, auto-eject) can push straight into an Input end, and its filter and redstone setting still apply.

**Empty-hand right-click an Output end** to set where things go:

- **Priority:** higher numbers fill first; ends with the same priority share round-robin. Shift-click the buttons for ±10, or click the number to type it.
- **Whitelist / Blacklist filter** for items, fluids and chemicals, so one line can sort diamonds into one chest and everything else into another.
- **Stock limit:** keep at most this many of each item (or buckets of each fluid) in that block, like "keep 64 coal in the furnace". The rest flows on to the next Output.

**Sneak-click a pipe with an empty hand** to see every end of that block in one screen: each strand, each side, Input or Output, and its card. Click an end there to open its settings, right-click to switch it between Input and Output.

**Click a strand's name in that screen** to open the **network screen**: every end on the line, what each one moved in the last second, and why the others are stuck (full, filtered, no signal, nothing to take, not loaded...). Hover a row for how to fix it, or click it to outline that end in the world. Input ends come first, then Output ends, with stuck ones at the top of each group.

<p align="center"><img src="docs/gallery/08_gui.png" width="62%"></p>

<p align="center"><img src="docs/gallery/09_network.png" width="48%"></p>

<p align="center"><img src="docs/gifs/h_tools.gif" alt="Sorting and power tools" width="100%"></p>

| Tool | What it does |
| --- | --- |
| **Exact match** (book button on every filter) | Off: a filter matches the item, ignoring enchantments, damage and contents. On: it must match exactly. |
| <img src="docs/icons/tag_filter.png" width="32" alt=""><br>**Reaper Tag Filter** | Put it in any filter slot and type rules: `#c:ingots` (a tag), `#c:ores/*` (every tag under it), `@mekanism` (a whole mod), `*_log` (item ids with `*` as a wildcard). Shows what it matches as you type. Works for fluids and chemicals too. |
| <img src="docs/icons/reaper_spool.png" width="32" alt=""><br>**Reaper Spool** | Click where a line starts, then where it ends: it lays the pipes in between from your inventory, with a live preview. Sneak-click a pipe to swap its whole line to another type; cards and settings stay. Sneak-use it to undo the last line. |
| <img src="docs/icons/reaper_blueprint.png" width="32" alt=""><br>**Reaper Blueprint** | Click two corners to copy a pipe setup with its filters, limits, paint and ends, then click a block to build it again from your inventory. Use it in the air to turn it. |
| <img src="docs/icons/reaper_watcher.png" width="32" alt=""><br>**Reaper Watcher** | Place it next to a pipe. It warns you when the line is stuck or an item runs low: it glows, gives a redstone signal and sends you a message with the name you gave it. |
| <img src="docs/icons/reaper_imprint.png" width="32" alt=""><br>**Reaper Imprint** | Sneak-click an end to copy its settings, then click other ends to paste them: mode, filter, redstone, priority and distribution. Speed cards stay put. Handy for big sorting walls. |

The previews and outlines show up with shaders on too (checked with Iris and Complementary Reimagined).

**Reaper Spool:** click the start, click the end, done. Sneak-use to take it back.

<p align="center"><img src="docs/gifs/spool.gif" alt="Laying a line with the Reaper Spool" width="70%"></p>

**Reaper Blueprint:** copy a sorting setup and build it somewhere else, filters included.

<p align="center"><img src="docs/gifs/blueprint.gif" alt="Copying a setup with the Reaper Blueprint" width="70%"></p>

**Reaper Watcher:** the coal runs low, so it glows, lights the lamp and sends a message.

<p align="center"><img src="docs/gifs/watcher.gif" alt="The Reaper Watcher warns about low coal" width="70%"></p>

<p align="center"><img src="docs/gifs/h_extras.gif" alt="Links, facades and help" width="100%"></p>

- **Soul Link:** click one pipe, then another anywhere in the same dimension. Their networks become one, with no pipes in between. Both ends must be loaded (pipes never load chunks), and servers can set a maximum range. Sneak-click a linked pipe to break the link. The Soul Link isn't used up.
- **Abyssal Soul Link:** the late-game version, which also joins pipes in different dimensions. Things move while both ends are loaded, so keep a chunk loader at the far end. Servers can turn it off.
- **Facades:** sneak-right-click a pipe with a plain full block to hide it inside that block. It keeps working; click it with the wrench to get the block back.
- **Reaper Field Guide:** a 19-page in-game book that teaches the whole mod.
- **Advancements:** 18 of them, for doing things: sorting into ten filtered chests, linking two dimensions, building a 1,000-pipe network. The one challenge, The Endless Harvest, takes 100,000,000 items.
- **Jade and WTHIT:** look at a pipe to see its strands, and the mode, card, filter, redstone and priority of the end you're looking at. Jade names each pipe by its type.
- **EMI and JEI:** every item has an info page, and you can drag items and fluids into filters.
- **Servers:** speeds come from the server's config, and the screens show the server's numbers, not your local ones.
- **Languages:** English, Spanish, Brazilian Portuguese, French, German, Russian and Simplified Chinese.

**Soul Link:** two pipes, no line between them.

<p align="center"><img src="docs/gifs/link.gif" alt="Two pipes joined by a link" width="70%"></p>

**Facades:** the line disappears into the wall and keeps running.

<p align="center"><img src="docs/gifs/facade.gif" alt="Hiding a line behind blocks" width="70%"></p>

<p align="center"><img src="docs/gifs/h_tiers.gif" alt="Speed cards" width="100%"></p>

Speed cards use the Grim Soul Industries tiers and colors. With Grim Soul Industries installed, a Grim Soul speed card also crafts the Soulforged card. Only **Input ends** need one: a single Soulforged card on the end that pulls runs a whole line of plain pipes at full speed. The card's color shows on the corners of the end plate.

| | Tier | Items | Fluid | Energy | Chemicals |
| :---: | --- | --- | --- | --- | --- |
| | **Hollow** (no card) | 8 /s | 100 mB/t | 1,000 FE/t | 200 mB/t |
| <img src="docs/icons/whispering_upgrade.png" width="32" alt=""> | **Whispering** | 32 /s | 400 mB/t | 8,000 FE/t | 800 mB/t |
| <img src="docs/icons/restless_upgrade.png" width="32" alt=""> | **Restless** | 128 /s | 1,600 mB/t | 64,000 FE/t | 3,200 mB/t |
| <img src="docs/icons/wraithbound_upgrade.png" width="32" alt=""> | **Wraithbound** | 640 /s | 6,400 mB/t | 512,000 FE/t | 12,800 mB/t |
| <img src="docs/icons/soulforged_upgrade.png" width="32" alt=""> | **Soulforged** | 5,120 /s | 25,600 mB/t | 4,096,000 FE/t | 51,200 mB/t |

All of these can be changed in `config/grimpipes-common.toml`.

<p align="center"><img src="docs/gallery/04_tier_row.png" width="85%"></p>

<p align="center"><img src="docs/gifs/h_lagfree.gif" alt="Lag free by design" width="100%"></p>

- **Pipe blocks never tick.** One manager per world runs whole networks, and the work grows with the number of pipe *ends*, not pipe blocks.
- **Networks are built once and cached.** A change only rebuilds the networks it touches, batched to the next tick.
- **Idle ends back off** automatically and wake up the moment you change their card or filter.
- **Pipes are baked into the chunk mesh** like normal blocks, so there's zero per-frame rendering cost. No entities, no flying items.
- **Never loads chunks.**
- Measured on a real server: a single network of **1,024 pipes with 32 ends** costs about **0.1 ms per tick**, roughly 0.2% of the tick budget.

<p align="center"><img src="docs/gallery/02_factory_day.png" width="85%"></p>

<p align="center"><img src="docs/gifs/h_gallery.gif" alt="Gallery" width="100%"></p>

| | |
| :---: | :---: |
| ![](docs/gallery/03_macro_bundle.png)<br>All five pipes in one block | ![](docs/gallery/05_omni_bundle.png)<br>The same bundle at night |
| ![](docs/gallery/10_paint.png)<br>Painted lines | ![](docs/gallery/11_watcher.png)<br>The Reaper Watcher raising the alarm |

<p align="center"><img src="docs/gifs/h_info.gif" alt="Requirements & Modpacks" width="100%"></p>

## Requirements
- Minecraft **1.21.1**
- NeoForge **21.1.0** or newer
- Optional: **Mekanism** 10.7+ for the Chemical Pipe (and the chemical part of the Omni Pipe). Tested with real Mekanism tanks. As with Mekanism's own tubes, set the machine's side configuration to Output on the side you pull from.

Optional extras: **Jade** or **WTHIT** (look-at tooltips), **EMI** or **JEI** (info pages, dragging into filters), **Grim Soul Industries** (extra recipes).

Needed on both client and server.

## Compatibility
Works with anything that uses the standard NeoForge item, fluid and energy capabilities.

Checked on a real server with all of these loaded together, moving items, fluids and energy into and back out of each block:

| Mod | Blocks checked |
| --- | --- |
| Create 6.0 | Item Vault, Depot, Fluid Tank, Basin |
| Applied Energistics 2 | ME Interface (items), Energy Acceptor (power in) |
| Refined Storage 2 | Controller (power in) |
| Mekanism 10.7 | Bin, Fluid Tank, Energy Cube, Energized Smelter, chemical tanks (Chemical and Omni pipes) |
| Powah 6.2 | Energy Cell (power in and out) |
| Industrial Foregoing 3.6 | Block Placer (items), Fluid Extractor (power) |
| EnderIO 8.2 | Fluid Tank, Capacitor Bank (power in and out) |
| Grim Soul Industries | XP Tank (Liquid Experience in and out) |

Machines that only use power take it in but don't give it back, as expected. Mekanism energy cubes send power out of their own output face.

On the same server, a scripted play session builds a sorting wall the way a player does (placing pipes, wrench clicks, screens, tag filters, priority, a stock limit, the Imprint and two painted lines side by side) and checks that every item lands in the right chest.

## Building from source
```
./gradlew build
```
The jar appears in `build/libs/`. On Windows you can double-click `BUILD.bat` (see `BUILD_GUIDE.md`).

## Modpacks
Yes! You may include Grim Pipe Industries in any modpack on CurseForge or Modrinth. It was made for, and first shipped in, the **Nine Craft** modpack, alongside Grim Soul Industries.

<p align="center"><a href="https://discord.gg/p8vhxBYG4X"><img src="docs/gifs/discord.gif" alt="Join the Discord" width="100%"></a></p>

## License
Copyright © 2026 xTri6. All Rights Reserved. See [LICENSE](LICENSE) for what you can and can't do.
