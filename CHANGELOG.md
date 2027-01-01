# Changelog

## 1.7.9 — Works with odd machines

**Fixed**
- Pipes cope with machines that don't play by the rules: ones with a hidden limit per tick, ones that only take whole buckets, ones that say yes and then take less, and ones that give a wrong answer. This goes for items, fluids, energy and chemicals.
- Anything a machine turns down halfway stays in the pipe and goes out next. It's saved with the world. Held items drop if you break the pipe.
- Power a pipe was holding is no longer lost when the world reloads.
- A machine that throws an error can't crash the game through a pipe. The pipe skips it for 10 seconds, writes its name in the log and tries again.
- Pipe lines that feed each other in a circle through other blocks can't lock up the game.

## 1.7.8 — Full speed

**Fixed**
- Fluid, energy, chemical and item pipes now reach the speed on their card. Before, a machine or tank that only moves a little each time it's asked (a bucket, a stack, 10k FE) held the whole line to that.
- Fluids and chemicals move every tick. They used to skip every other one, which cut small tanks to half speed.
- Power from blocks that push it, like a Flux Point, isn't limited by machines that charge in small bites anymore.
- Power no longer disappears when a machine asks for more than it ends up taking, like a Draconic Reactor's energy injector. The pipe keeps the rest and sends it next.
- Fluid, energy and chemical lines start moving again within a quarter second after a pause. It could take two seconds.

## 1.7.7 — Skull logo is back

- **Changed:** the mod logo is the skull on the four-line pipe from 1.7.4 again.

## 1.7.6 — Simpler logo

- **New mod logo:** a plain iron pipe with a skull dropping out of it.

## 1.7.5 — Logo is a pipe now

- **Redrawn mod logo:** a round steel pipe with an open end and a glass window, with the skull riding through it. The project page has an animated version.

## 1.7.4 — New logo

- **New mod logo:** a hand-placed pixel skull on a four-line pipe, shown in the mod list.

## 1.7.3 — Network screen rows

- **Fixed:** rows in the network screen could trade places when the line changed. They now keep a fixed order: Input ends first, then Output ends, with stuck ones at the top of each group.

## 1.7.2 — Building previews with shaders

- **Fixed:** the Reaper Spool and Reaper Blueprint previews, and the outline from the network screen, didn't show at all with shaders on.
- **Changed:** those outlines are now thicker, so they are easier to see without shaders too.

## 1.7.1 — New pipe icons

- **New item icons for all five pipes:** solid pipes with flanges and a glass window. You can see what each one carries moving inside: crates, liquid, lightning, gas bubbles, or a rainbow in a gold Omni pipe.

## 1.7.0 — Reaper Watcher, Reaper Blueprint and chemical filters

**New**
- **Reaper Watcher:** place it next to a pipe and it keeps an eye on that line. Give it a name and pick what it warns about: the line is stuck, or an item is running low. While something is wrong it glows, gives a redstone signal and sends you a message.
- **Reaper Blueprint:** click two corners to copy a pipe setup with its filters, limits, paint and Input / Output ends, then click a block to build it again from your inventory. Use it in the air to turn it. Speed cards, facades and Soul Links are not copied.
- **Undo for the Reaper Spool:** sneak-use it to take back the last line you laid. It takes back a blueprint too, and you get the pipes back.
- **Chemical filters:** filters, stock limits and Keep now work for chemicals. Click a filter with a filled chemical tank, drag a chemical in from EMI or JEI, or use a Reaper Tag Filter. On an Omni pipe, a filter that only lists items and fluids still leaves chemicals alone.
- **Type numbers:** click the number for Priority, Stock limit or Keep and type it, or scroll over it.

**Changed**
- **Shorter end screens:** the EMI search bar no longer covers your hotbar.

**Field guide**
- New pages for the Watcher and the Blueprint, for 19 in total, in all seven languages.

**Note:** the server and every player need 1.7.0.

## 1.6.0 — Network screen, Reaper Spool, saved filters and links between dimensions

**New**
- **Network screen:** sneak-click a pipe with an empty hand, then click a strand's name. It lists every end on that line, what each one moved in the last second, and why the others are stuck: full, filtered, no signal, nothing to take, not loaded and more, with a tip on how to fix it. Click a row to outline that end in the world.
- **Reaper Spool:** click where a line starts, then where it ends, and it lays the pipes in between from your inventory, with a live preview. Sneak-click a pipe to swap its whole line to another type; cards and settings stay, and you get the old pipes back.
- **Paint a whole line:** sneak-click with a dye.
- **Saved filters:** the small button above every filter. Name a filter, load it into any end, copy it as text to share, or paste one you were sent. They follow you into every world and server.
- **Keep:** Input ends can always leave a set amount of each item (or buckets of each fluid) behind in the block they pull from.
- **Abyssal Soul Link:** a late-game Soul Link that joins pipes in different dimensions. Both ends must be loaded, since pipes never load chunks. Servers can turn it off (`crossDimensionLinks`).
- **EMI support:** info pages for every item, without needing JEI.
- **Drag items and fluids from EMI or JEI** straight into a filter.

**Advancements**
- They now reward doing things instead of holding an item: laying a long line, painting one, sorting into ten filtered outputs, linking two dimensions, building a 1,000-pipe network, moving 1,000,000 items. There are 18 to earn, and the ones you already have stay.
- The only challenge is now the hardest one: **The Endless Harvest**, moving 100,000,000 items through pipes you placed.

**Field guide**
- Four new pages (The Network Screen, The Reaper Spool, Saved Filters, Abyssal Soul Link), for 17 in total. Everything is translated into all seven languages.

**Fixed**
- Buttons on the end screens lost their labels after resizing the window.
- The filter and speed card tooltips ran off the screen.

**Note:** the server and every player need 1.6.0.

## 1.5.2 — Advancements, flowing glows and Jade names

- **Advancements:** a Grim Pipe Industries tab with ten advancements. Five everyday ones (First Connection, Hands On, Copy Cat, Picky Eater, Read the Manual) and five legendary ones (Full Spectrum, Soulforged, Wraithbound, Soul Tied, and the challenge Every Flow: hold all five pipe types at once).
- **Field guide:** two new pages, Advancements and Looking at Pipes, for 13 pages in total.
- **Smoother glows:** the core glow now flows as a continuous wave instead of flickering, and the RGB Omni pipe's rainbow flows smoothly along the pipe.
- **Jade names:** Jade shows the real pipe name (Item Pipe, Fluid Pipe, and so on) instead of "Reaper Pipe".

## 1.5.1 — Screen and text fixes

Every screen was checked in all seven languages and all three styles, at Minecraft's smallest window size.

- **Item tooltips wrap:** long tooltip lines (speed cards, the Imprint, pipes) ran off small screens. They now wrap.
- **Nothing runs off the screens anymore:** titles, subtitles, labels, button text, speeds and the tier name shrink to fit or were shortened, in every language. The Omni pipe's four speed lines and long tier names no longer touch the panel edge.
- **Shorter action-bar messages** that fit on a small screen ("Speed cards go in an Input end", "Pipe painted …", "already connected").
- **Energy and chemical Output ends** no longer show a stock limit, which only works for items and fluids.
- **Pipe overview:** the In/Out cells are translated, and the screen shows the pipe's paint color.
- **Soul Link:** breaking one linked pipe now clears the link on the other one, so it no longer says it's linked to a pipe that's gone.
- Clearer filter words in several languages (Allow / Block instead of Whitelist / Blacklist where those didn't fit).

## 1.5.0 — New look, paint, stock limits, translations

**New look**
- Every pipe now has the slate casing of Grim Storage Industries with a glowing core in its own color: Item purple, Fluid blue, Energy red, Chemical green. The glow is full-bright, so it shows at night.
- The **Omni pipe glows RGB**: a rainbow that flows along the pipe.
- Straight runs are seamless; the core block only shows at corners, junctions and ends.
- New end plates (gold ring = Input, violet ring = Output) and new item icons. Still baked into the chunk mesh: no per-frame cost.

**Paint**
- Right-click a pipe with a dye to paint it. Pipes of different colors never join, so lines can run side by side. Unpainted pipes join any color; the same dye again removes the paint.

**Stock limits**
- Output ends get a **stock limit**: keep at most that many of each item (or buckets of each fluid) in the block. The rest flows on to the next Output. Copied by the Imprint, shown in Jade/WTHIT.

**Clearer screens**
- Input ends: Redstone and Distribution are now labeled buttons that say their current setting, instead of item icons.
- Long translated labels shrink to fit instead of running off the screen.

**Translations**
- Spanish, Brazilian Portuguese, French, German, Russian and Simplified Chinese.

**Compatibility**
- Now also checked on a real server with Powah, Industrial Foregoing and EnderIO, plus a scripted play session that builds and verifies a full sorting wall through real clicks and screens.

## 1.4.0 — Sorting, links, facades and polish

**Control**
- **Distribution modes** on every Input end: *Round-robin*, *Nearest first* or *Random*.
- **Exact match** toggle (book button) on every filter: off ignores enchantments, damage and contents; on must match exactly.
- **Reaper Tag Filter:** goes in any filter slot and matches by rule: `#c:ingots`, `#c:ores/*`, `@mekanism`, `*_log`. Shows what it matches while you type. Works for fluids too.
- **Pipe overview:** sneak-click a pipe with an empty hand to see every end of that block at once. Click an end to open it, right-click to switch Input / Output. End screens opened from here get a Back button.
- **Reaper Imprint:** sneak-click an end to copy its settings, click other ends to paste them.

**New items and blocks**
- **Soul Link:** joins two pipes in the same dimension into one network with no pipes in between. Reusable. Servers can limit its range (`soulLinkRange`).
- **Facades:** sneak-right-click a pipe with a full block to hide the pipe inside it. The wrench takes the block back.
- **Reaper Field Guide:** a 10-page in-game book.

**Polish**
- Pipes that are moving something show a subtle flowing glow. It's part of the chunk mesh, so it costs nothing per frame.
- **Jade** and **WTHIT** tooltips: strands, and the settings of the end you're looking at.
- **JEI** info pages for every item.
- **Server speeds sync to players:** the screens now show the server's configured speeds, not your local config.

**Grim Soul Industries**
- With Grim Soul Industries installed: craft the Soulforged card from a Grim Soul speed card, and the Soul Link from a Reaper's Lantern.
- Liquid Experience from XP Tanks moves through Fluid and Omni pipes (checked on a real server).

**Compatibility**
- Checked on a real server with Create, AE2, Refined Storage, Mekanism and Grim Soul Industries loaded together: items, fluids and energy go in and out of their storage and machines.

## 1.3.1 — Wrench fix

- **Fixed:** sneak-clicking with the Reaper Wrench did nothing in-game, so you couldn't **disconnect a pipe end from a block you don't want it attached to**, or take a single strand out of a bundle. Minecraft skips a block's click while you sneak with an item unless the item allows it; the wrench now does, on pipes only.
- Wrenches from other mods (`c:tools/wrench`) get the same sneak-click behavior on pipes.
- New tests click through Minecraft's real sneak rule, so this can't silently break again.

## 1.3.0 — Redstone, priority and output filters

- **Redstone control on Input ends:** Always on, Needs signal, or Stops with signal. Applies to pulling and to anything pushed into the end.
- **Output ends have their own screen** (empty-hand right-click): a **priority** number (higher fills first, equal priorities share round-robin; Shift for ±10) and a **Whitelist / Blacklist** filter for items and fluids.
- Priority also applies to energy and chemicals.
- **Mekanism support verified** on a real server with Mekanism 10.7: hydrogen through the Chemical Pipe and oxygen through the Omni Pipe, tank to tank.

## 1.2.0 — First public release

**Pipes**
- Five pipes: Reaper Item, Fluid, Energy, Chemical (Mekanism, optional) and Omni (all four on one pipe).
- Stack any mix of them in one block. Every strand connects to the same face of a block on its own.
- One uniform casing size for every pipe; shared strands show as neat colored bands, so bundles line up with single pipes.
- Pipes store nothing and move items instantly, round-robin across all outputs.
- Works with anything using NeoForge item, fluid and energy capabilities, plus Mekanism chemicals.

**Reaper Wrench**
- Click an end to switch Output / Input, sneak-click to disconnect, click a core to reconnect, sneak-click a core to remove one strand.
- Targets the exact band you click. Wrenches from other mods (`c:tools/wrench`) work too.

**Input ends**
- Empty-hand right-click an Input end to open its screen: speed card slot, 9-slot filter, Whitelist / Blacklist / Void.
- Buckets filter fluids. Filters also apply to things machines push into the pipe.
- Reaper, Vanilla and Dark screen styles, like Grim Soul Industries.

**Speed cards**
- Whispering, Restless, Wraithbound and Soulforged cards, only needed in Input ends, never in the pipes in between.
- The card's tier color shows on the end plate.

**Performance**
- Pipe blocks never tick; one manager per world runs whole networks, cached and rebuilt only where something changed.
- Idle ends back off automatically; pipes are part of the chunk mesh, so there is no per-frame cost.
- About 0.03 ms per tick for a 1,024-pipe network with 32 ends.
