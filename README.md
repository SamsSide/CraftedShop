![GitHub Release](https://img.shields.io/github/v/release/snowgears/Shop) [![Build and Package](https://github.com/snowgears/Shop/actions/workflows/build.yml/badge.svg)](https://github.com/snowgears/Shop/actions/workflows/build.yml) ![bStats Servers](https://img.shields.io/bstats/servers/25211) ![bStats Players](https://img.shields.io/bstats/players/25211) 

[![520ef725efdc8caad836d0370a17d58ce8ee99b2](https://github.com/user-attachments/assets/075aaff3-2328-4672-89af-32bc86ec3fcd)](https://www.spigotmc.org/resources/shop-the-intuitive-shop-plugin.9628/)

## Description
Allows players to quickly create shops to buy, sell, barter, or gamble items seamlessly!

By focusing on ease of use, players of any skill level can create in-game shops in a way that feels like a native feature.

> **This fork requires Minecraft 1.21.11 or newer** (Paper recommended). Support for older Minecraft versions has been dropped.

[![Server Metrics](https://bstats.org/signatures/bukkit/shop-the-intuitive-shop-plugin.svg)](https://bstats.org/plugin/bukkit/shop-the-intuitive-shop-plugin/25211)

## Features
- **Versatile Shop Types:** Create shops to sell, buy, barter, or gamble items
- **Multiple Currency Options:** Change currency to a custom item, virtual currency (Vault), or experience points
- **Multiple Shop Creation Methods:** Fill out a sign or hit a chest with an item
- **No Commands Required:** Create shops without needing complex commands
- **Item Support:** Easily handles items with custom display names, descriptions, and enchantments
- **Admin Shops:** Create shops that don't need to be stocked
- **Display Options:** Change between different types of displays (item floating, glass case, large item, item frame)
- **Holographic Displays:** Optional and fully configurable displays above shops
- **Keyword Search:** Search shops by item name or owner name with an anvil text input (GUI search icon or `/shop search`), then teleport to results (optional)
- **Trust System:** Let players grant chest access to friends with `/shop trust` — trusted players can stock and empty shop chests, but never manage or destroy the shop
- **Transaction History:** Admins can inspect any shop's or player's transaction history with `/shop history`
- **Integration Support:** Works with WorldGuard, Towny, AdvancedRegionMarket, DynMap, BlueMap, and more
- **Container Support:** Works with chests, double chests, barrels, even shulker boxes!

## Shop Types
- **Sell Shops:** Sell items to other players
- **Buy Shops:** Buy items from other players
- **Barter Shops:** Trade items with other players
- **Combo Shops:** Combined buy and sell functionality in one shop
- **Gamble Shops:** Let players gamble for random items

## Usage
Simply place a sign on a container (chest, barrel, etc.) and format it according to the shop type you want to create. Right-click the sign with the item you want to trade, and the shop will be created.

Players can then interact with the shop by right-clicking the sign.

## Fork Changes (SamsSide/Shop)
This fork adds the following on top of upstream Shop:

### Anvil Keyword Search
The old creative-inventory item-pick search has been replaced with a text search:
- Click the **search icon** in the shop GUI, or run **`/shop search`**, to open an anvil text input
- Type any keyword — matching is a case-insensitive substring against the sold item's custom display name, the item's material/localised name, and the shop owner's name
- **`/shop search <keyword...>`** skips the anvil and opens results directly
- Clicking a result teleports you to the shop (same `shop.gui.teleport` gate, `teleportCost` and `teleportCooldown` still apply)
- The anvil title, input placeholder, and "no results" icon are configurable in `guiConfig.yml`

### Trust System
- **`/shop trust <player>`** — allow a player to open all of your shop chests (current and future ones), even while you are offline
- **`/shop untrust <player>`** — remove them again (takes effect on their next chest open)
- **`/shop trusted`** — list who you trust
- Trust grants **chest access only**: trusted players can put items in and take items out, but cannot destroy the shop, break the sign/chest, change prices, or manage the shop in any way
- Trust never applies to admin shops, and never bypasses WorldGuard region denials or protection-plugin (Bolt/BlockProt/LWC) hard denies
- The list cap is configurable via `trustLimit` in `config.yml` (default 10, `0` = unlimited)

### Admin Transaction History
- **`/shop history`** — look at a shop sign or chest and see that shop's transaction history
- **`/shop history <player> [page]`** — full history where the player was the customer **or** the shop owner, newest first
- **`/shop history shop <shopUuid> [page]`** — paged continuation of the look-at variant (printed in its footer)
- Results are paged 8 per page and fetched asynchronously; every line is configurable in `chatConfig.yml` (`history` section)
- Requires transaction logging (`logging.type: FILE`) to be enabled

### Storage Changes
- **MySQL/MariaDB support has been removed.** `logging.type` now accepts only `OFF` and `FILE` (local H2 database, the default). Old configs that still say `MYSQL`/`MARIADB` automatically fall back to `FILE` with a console warning.
- New `logging.retentionDays` config key (default **90**, `0` = keep forever): transaction log rows older than the cutoff are purged automatically once every 24 hours (asynchronously).

### GUI Revamp & ItemsAdder Support
The Java-driven shop menus have been restyled to a deluxe look, all editable through `guiConfig.yml` / `config.yml`:
- **Grey-glass framing:** browse menus (all shops, player shops, search results) now show a grey stained-glass outer frame with shops filling the inner 28 slots per page; the compact static menus (Home/Settings/Commands) sit on a full grey-glass backdrop.
- **Small-caps styling:** menu titles and icon display-names render in small-caps unicode (e.g. `sʜᴏᴘ ᴍᴇɴᴜ`). Lore stays normal readable text, and all dynamic `[token]` placeholders are unchanged.
- **Close & back buttons:** every menu has a close (✕) button; every sub-menu also has a back button. Page arrows are at the bottom of browse menus (previous / next).
- **Click sounds:** clicking an interactive icon plays a configurable sound. Filler glass and empty slots are inert (no sound, no interaction).
- **ItemsAdder soft-dependency:** an icon's `type:` may be **either** a vanilla `Material` name **or** an ItemsAdder namespaced id (contains a `:`, e.g. `_iainternal:icon_search`). Each such icon may also set a `fallback:` vanilla `Material`. When ItemsAdder is not installed (or an id can't be resolved), the icon renders from `fallback:` instead — the plugin runs fully without ItemsAdder. If neither resolves, a `BARRIER` is shown and a single warning is logged. The five nav icons (back, previous/next page, search, close) default to ItemsAdder ids with vanilla fallbacks. `/shop reload` re-resolves ItemsAdder ids and rebuilds the icon cache without a restart.

### Disable Shop Types
Server owners can stop players from **creating** specific shop types via a `shopTypes` block in `config.yml`:
```yaml
shopTypes:
   sell: true
   buy: true
   barter: true
   combo: true
   gamble: true
```
- Set any type to `false` to block creation of that type **server-wide, for everyone including ops** (ops re-enable via config, not by bypassing).
- **Existing shops of a disabled type are unaffected** — they keep buying/selling/restocking and stay browsable in the GUI. Only new creation is blocked.
- All types default to `true` (enabled) on a fresh or upgraded config, so behaviour is unchanged until you opt in.
- Rejected creation attempts show the configurable `permission.typeDisabled` message and have no side effects (no economy charge, no sign/block change).
- Changes are picked up by `/shop reload` — no restart needed.

### Transaction Error Attribution
- A buyer who simply **cannot afford a full order** is now told *"You do not have sufficient funds to buy from this shop"* instead of the misleading *"This shop is out of stock"*. Previously a failed price negotiation (most commonly with `allowPartialSales: false`) left an invalid price behind, which skipped the buyer-funds check and blamed the shop instead.
- The shop owner is no longer DM'd a bogus "your shop is out of stock" alert in that case, and the shop's stock is untouched.
- Genuine out-of-stock / no-space owner alerts now respect the **owner's own** `NOTIFICATION_STOCK` setting. They used to be gated on the *clicking buyer's* setting, so a buyer with notifications off silenced the owner's real alerts (and a buyer with them on forced alerts onto an owner who had turned them off).

### Scoped Offline Sales Notification
- The login "Shop Sales (while offline)" summary now lists a shop only if it was **traded with during the offline window** *and* can no longer fulfil another order. Previously every empty shop you owned was re-listed on every login that had any sale anywhere.
- `BUY` shops are worded as **Out Of Funds Shop** rather than *Out Of Stock Shop*, because a buy shop's stock is `owner funds ÷ price` — a zero there means the owner ran out of money to buy with, not that a chest is empty. Configurable via the new `outOfFundsShop` key in `chatConfig.yml`.

### New Permissions
| Permission | Description | Default |
|---|---|---|
| `shop.search` | Use the anvil keyword search (GUI icon and `/shop search`) | `true` |
| `shop.trust` | Manage a trusted list with `/shop trust`, `/shop untrust`, `/shop trusted` | `true` |
| `shop.history` | View shop/player transaction history with `/shop history` | `op` |

### New Config Keys
| Key | File | Description | Default |
|---|---|---|---|
| `trustLimit` | `config.yml` | Max players on a trusted list (`0` = unlimited) | `10` |
| `shopTypes.sell/buy/barter/combo/gamble` | `config.yml` | Set a type to `false` to block **creation** of that type for everyone (ops included); existing shops keep working | all `true` |
| `permission.typeDisabled` | `chatConfig.yml` | Message shown when a player tries to create a disabled shop type | — |
| `logging.retentionDays` | `config.yml` | Days of transaction history to keep (`0` = forever) | `90` |
| `titles.search`, `icons.search.input`, `icons.search.no_results` | `guiConfig.yml` | Anvil search title, input placeholder item, and empty-results icon | — |
| `icons.menubar.close` | `guiConfig.yml` | Close (✕) button icon (`type:` + `fallback:` + small-caps name) | `_iainternal:icon_cancel` / `BARRIER` |
| `icons.menubar.filler` | `guiConfig.yml` | Grey border/backdrop glass icon | `GRAY_STAINED_GLASS_PANE` |
| per-icon `fallback:` | `guiConfig.yml` | Optional vanilla `Material` used when an ItemsAdder `type:` id can't be resolved | — |
| `gui.click-sound.enabled/sound/volume/pitch` | `config.yml` | Menu click sound (Bukkit `Sound` name); set `enabled: false` to disable | `true` / `UI_BUTTON_CLICK` / `0.6` / `1.4` |
| `trust.*`, `history.*`, `command.search/trust/untrust/trusted` | `chatConfig.yml` | All user-facing strings for the new features | — |

## Developer Resources
Check out the [Developer Documentation](https://www.spigotmc.org/wiki/shop-developer-wiki/) for API usage and integration information.

## Contributing
Interested in contributing to Shop? Check out our [CONTRIBUTING.md](CONTRIBUTING.md) guide for instructions on building the project locally and contributing to the codebase.

## Versioning
This project follows [semantic versioning](https://semver.org/)

Format: `breaking.feature.bugfix`
- `breaking`: Changes that are not backwards compatible, or complete overhaul of plugin
- `feature`: Addition of new/reworked features, or significantly refactored code
- `bugfix`: Bug was fixed

Examples:
- `v1.x.x` -> `v2.x.x`: Backwards incompatible changes
- `v1.1.x` -> `v1.2.x`: New Minecraft update or backwards compatible feature added to Shop
- `v1.1.0` -> `v1.1.1`: Bug was fixed

## Support
Join our [Discord server](https://discord.gg/GpSwEWS) for support, discussions, and updates.

For bug reports and feature requests, please use our [GitHub Issues](https://github.com/snowgears/shop/issues) tracker.
