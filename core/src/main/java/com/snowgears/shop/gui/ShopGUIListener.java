package com.snowgears.shop.gui;


import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Method;
import java.util.UUID;

public class ShopGUIListener implements Listener {

    private Shop plugin;

    public ShopGUIListener(Shop instance) {
        plugin = instance;
    }

    /** Reads a view's title reflectively (return-type of getView() varies across API versions). */
    private String getViewTitle(Object view) {
        try {
            Method getTitle = view.getClass().getMethod("getTitle");
            getTitle.setAccessible(true);
            return (String) getTitle.invoke(view);
        } catch (Exception e) {
            return null;
        }
    }

    public String getInventoryViewTitle(InventoryClickEvent event) {
        return getViewTitle(event.getView());
    }

    /** Plays the configured GUI click sound for an accepted interaction. */
    private void playClick(Player player) {
        GuiClickSound sound = plugin.getGuiClickSound();
        if (sound != null)
            sound.play(player);
    }

    /** True when the clicked stack is the inert filler glass (never an interactive icon). */
    private boolean isFiller(ItemStack clicked) {
        ItemStack filler = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILLER, null, null);
        return filler != null && clicked.isSimilar(filler);
    }

    private ShopGuiHandler.GuiIcon getNextOptionIcon(ItemStack[] iconItems, ShopGuiHandler.GuiIcon[] icons, ShopGuiHandler.GuiIcon current) {
        int currentIndex = -1;
        // Find the current index of the icon
        for (int i = 0; i < icons.length; i++) {
            if (icons[i] == current) {
                currentIndex = i;
                break;
            }
        }

        // If current icon is not found, return itself (sanity check)
        if (currentIndex == -1) {
            return current;
        }

        // Iterate through the list starting from the next element
        for (int i = 1; i < icons.length; i++) {
            int nextIndex = (currentIndex + i) % icons.length;
            if (iconItems[nextIndex] != null) { // Check if the next icon is available
                return icons[nextIndex];
            }
        }

        // If no other option is available, return the current icon
        return current;
    }

    /**
     * Cancels every drag that touches the top (menu) inventory while a Shop menu is open.
     * Prevents items from being smeared into menu slots.
     */
    @EventHandler
    public void onInvDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player))
            return;
        ShopGuiWindow window = plugin.getGuiHandler().getWindow(player);
        if (window == null)
            return;
        String title = getViewTitle(event.getView());
        if (title == null || !title.equals(window.getTitle()))
            return;

        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInvClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player))
            return;

        ShopGuiWindow window = plugin.getGuiHandler().getWindow(player);
        if (window == null)
            return;

        String viewTitle = getInventoryViewTitle(event);
        if (viewTitle == null || !viewTitle.equals(window.getTitle()))
            return;

        //gate on inventory identity too, not just the (spoofable/duplicable) title string: only route clicks
        //that actually landed in THIS window's inventory
        if (!event.getView().getTopInventory().equals(window.getInventory()))
            return;

        //A Shop menu is open. Make it fully read-only.
        int topSize = event.getView().getTopInventory().getSize();
        int rawSlot = event.getRawSlot();
        boolean clickInMenu = rawSlot >= 0 && rawSlot < topSize;

        if (!clickInMenu) {
            //click landed in the player's own inventory: only block actions that move items into/out of the menu
            InventoryAction action = event.getAction();
            if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY || action == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
            }
            return;
        }

        //any interaction with the menu inventory itself is cancelled unconditionally (even AIR/filler slots)
        event.setCancelled(true);

        ItemStack clicked = event.getCurrentItem();
        //filler glass and empty frame slots are completely inert (no action, no sound)
        if (clicked == null || clicked.getType() == Material.AIR)
            return;
        if (isFiller(clicked))
            return;

        //---- shared navigation: back / close / page arrows ----
        if (window.hasPrevWindow() && rawSlot == window.getBackSlot()) {
            playClick(player);
            plugin.getGuiHandler().setWindow(player, window.prevWindow);
            return;
        }
        if (rawSlot == window.getCloseSlot()) {
            playClick(player);
            plugin.getGuiHandler().closeWindow(player);
            return;
        }
        if (window.isPaged()) {
            if (rawSlot == ShopGuiWindow.SLOT_PREV_PAGE) {
                if (window.scrollPagePrev())
                    playClick(player);
                return;
            }
            if (rawSlot == ShopGuiWindow.SLOT_NEXT_PAGE) {
                if (window.scrollPageNext())
                    playClick(player);
                return;
            }
        }

        //---- per-window icon actions ----
        if (window instanceof HomeWindow) {
            ItemStack listOwnShopsIcon = plugin.getGuiHandler().getPlayerHeadIcon(player.getUniqueId());
            ItemStack listAllShopsIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_LIST_ALL_SHOPS, null, null);
            ItemStack listPlayersIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_LIST_PLAYERS, null, null);
            ItemStack searchIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_SEARCH, null, null);
            ItemStack settingsIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_SETTINGS, null, null);
            ItemStack commandsIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_COMMANDS, null, null);

            if (clicked.getType() == listOwnShopsIcon.getType() && clicked.getItemMeta().getDisplayName().equals(listOwnShopsIcon.getItemMeta().getDisplayName())) {
                playClick(player);
                ListPlayerShopsWindow ownShopsWindow = new ListPlayerShopsWindow(player.getUniqueId(), player.getUniqueId());
                ownShopsWindow.setPrevWindow(window);
                plugin.getGuiHandler().setWindow(player, ownShopsWindow);
                return;
            } else if (clicked.isSimilar(listAllShopsIcon)) {
                playClick(player);
                ListShopsWindow shopsWindow = new ListShopsWindow(player.getUniqueId());
                shopsWindow.setPrevWindow(window);
                plugin.getGuiHandler().setWindow(player, shopsWindow);
                return;
            } else if (clicked.isSimilar(listPlayersIcon)) {
                playClick(player);
                ListPlayersWindow playersWindow = new ListPlayersWindow(player.getUniqueId());
                playersWindow.setPrevWindow(window);
                plugin.getGuiHandler().setWindow(player, playersWindow);
                return;
            } else if (searchIcon != null && clicked.isSimilar(searchIcon)) {
                playClick(player);
                plugin.getGuiHandler().openAnvilSearch(player, window);
                return;
            } else if (clicked.isSimilar(settingsIcon)) {
                playClick(player);
                PlayerSettingsWindow settingsWindow = new PlayerSettingsWindow(player.getUniqueId());
                settingsWindow.setPrevWindow(window);
                plugin.getGuiHandler().setWindow(player, settingsWindow);
                return;
            } else if (clicked.isSimilar(commandsIcon)) {
                playClick(player);
                CommandsWindow commandsWindow = new CommandsWindow(player.getUniqueId());
                commandsWindow.setPrevWindow(window);
                plugin.getGuiHandler().setWindow(player, commandsWindow);
                return;
            }
        } else if (window instanceof ListPlayersWindow) {

            String playerUUIDString = clicked.getItemMeta().getPersistentDataContainer().get(plugin.getPlayerUUIDNameSpacedKey(), PersistentDataType.STRING);
            UUID uuid;
            try {
                uuid = UUID.fromString(playerUUIDString);
            } catch (IllegalArgumentException | NullPointerException e) {
                return;
            }

            playClick(player);
            ListPlayerShopsWindow shopsWindow = new ListPlayerShopsWindow(player.getUniqueId(), uuid);
            shopsWindow.setPrevWindow(window);
            plugin.getGuiHandler().setWindow(player, shopsWindow);
            return;
        } else if (window instanceof ListPlayerShopsWindow || window instanceof ListSearchResultsWindow || window instanceof ListShopsWindow) {

            String signLocation = clicked.getItemMeta().getPersistentDataContainer().get(plugin.getSignLocationNameSpacedKey(), PersistentDataType.STRING);
            if (signLocation != null) {
                Location loc = UtilMethods.getLocation(signLocation);
                AbstractShop shop = plugin.getShopHandler().getShop(loc);

                if (shop != null) {
                    if (Shop.getPlugin().usePerms()) {
                        if (player.hasPermission("shop.operator") || player.hasPermission("shop.gui.teleport")) {
                            if (!player.isOp()) {
                                if (plugin.getTeleportCost() > 0) {
                                    if (EconomyUtils.hasSufficientFunds(player, player.getInventory(), plugin.getTeleportCost())) {
                                        EconomyUtils.removeFunds(player, player.getInventory(), plugin.getTeleportCost());
                                    } else {
                                        ShopMessage.sendMessage("interactionIssue", "teleportInsufficientFunds", player, shop);
                                        plugin.getGuiHandler().closeWindow(player);
                                        return;
                                    }
                                }
                                if (plugin.getTeleportCooldown() > 0) {
                                    int secondsRemaining = plugin.getShopListener().getTeleportCooldownRemaining(player);
                                    if (secondsRemaining > 0) {
                                        ShopMessage.sendMessage("interactionIssue", "teleportInsufficientCooldown", player, shop);
                                        plugin.getGuiHandler().closeWindow(player);
                                        return;
                                    }
                                }
                            }
                            playClick(player);
                            shop.teleportPlayer(player);
                            plugin.getGuiHandler().closeWindow(player);
                        }
                    } else {
                        if (player.isOp()) {
                            playClick(player);
                            shop.teleportPlayer(player);
                            plugin.getGuiHandler().closeWindow(player);
                        }
                    }
                    return;
                }
            }

            if (window instanceof ListShopsWindow) {

                //SORTING

                ItemStack sortNameLow = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_LOW, null, null);
                ItemStack sortNameHigh = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_HIGH, null, null);
                ItemStack sortPriceLow = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_LOW, null, null);
                ItemStack sortPriceHigh = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_HIGH, null, null);

                ShopGuiHandler.GuiIcon[] sortOptions = new ShopGuiHandler.GuiIcon[]{
                        ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_LOW,
                        ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_HIGH,
                        ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_LOW,
                        ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_HIGH,
                };
                ItemStack[] sortItems = new ItemStack[]{
                        sortNameLow,
                        sortNameHigh,
                        sortPriceLow,
                        sortPriceHigh
                };
                boolean reloadPage = false;
                if (clicked.isSimilar(sortNameLow)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_SORT, getNextOptionIcon(sortItems, sortOptions, ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_LOW));
                    reloadPage = true;
                } else if (clicked.isSimilar(sortNameHigh)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_SORT, getNextOptionIcon(sortItems, sortOptions, ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_HIGH));
                    reloadPage = true;
                } else if (clicked.isSimilar(sortPriceLow)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_SORT, getNextOptionIcon(sortItems, sortOptions, ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_LOW));
                    reloadPage = true;
                } else if (clicked.isSimilar(sortPriceHigh)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_SORT, getNextOptionIcon(sortItems, sortOptions, ShopGuiHandler.GuiIcon.MENUBAR_SORT_PRICE_HIGH));
                    reloadPage = true;
                }

                //FILTERING SHOP TYPES

                ItemStack filterTypeAll = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_ALL, null, null);
                ItemStack filterTypeSell = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_SELL, null, null);
                ItemStack filterTypeBuy = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_BUY, null, null);
                ItemStack filterTypeBarter = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_BARTER, null, null);
                ItemStack filterTypeGamble = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_GAMBLE, null, null);

                if (clicked.isSimilar(filterTypeAll)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_SELL);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterTypeSell)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_BUY);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterTypeBuy)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_BARTER);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterTypeBarter)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_GAMBLE);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterTypeGamble)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_ALL);
                    reloadPage = true;
                }

                //FILTERING SHOP STOCK

                ItemStack filterStockAll = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_ALL, null, null);
                ItemStack filterStockIn = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_IN, null, null);
                ItemStack filterStockOut = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_OUT, null, null);

                if (clicked.isSimilar(filterStockAll)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_STOCK, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_IN);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterStockIn)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_STOCK, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_OUT);
                    reloadPage = true;
                } else if (clicked.isSimilar(filterStockOut)) {
                    plugin.getGuiHandler().setIconForOption(player, PlayerSettings.Option.GUI_FILTER_SHOP_STOCK, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_ALL);
                    reloadPage = true;
                }

                //reload the page with new sorts and filters applied
                if (reloadPage) {
                    //changing a filter/sort resets to the first page so results are never skipped
                    window.pageIndex = 0;
                    window.initInvContents();
                    playClick(player);
                    return;
                }

                //SEARCHING

                ItemStack searchIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_SEARCH, null, null);

                //if they click the search icon, open the anvil keyword search
                if (searchIcon != null && clicked.getType() == searchIcon.getType()) {
                    playClick(player);
                    plugin.getGuiHandler().openAnvilSearch(player, window);
                    return;
                }

            }
        } else if (window instanceof PlayerSettingsWindow) {
            ItemStack ownerIconOn = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_ON, null, null);
            ItemStack ownerIconOff = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_OFF, null, null);

            ItemStack userIconOn = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_ON, null, null);
            ItemStack userIconOff = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_OFF, null, null);

            ItemStack stockIconOn = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_ON, null, null);
            ItemStack stockIconOff = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_OFF, null, null);

            PlayerSettings.Option option;

            if (clicked.isSimilar(ownerIconOn)) {
                option = PlayerSettings.Option.NOTIFICATION_SALE_OWNER;
                event.getInventory().setItem(event.getRawSlot(), ownerIconOff);
            } else if (clicked.isSimilar(ownerIconOff)) {
                option = PlayerSettings.Option.NOTIFICATION_SALE_OWNER;
                event.getInventory().setItem(event.getRawSlot(), ownerIconOn);
            } else if (clicked.isSimilar(userIconOn)) {
                option = PlayerSettings.Option.NOTIFICATION_SALE_USER;
                event.getInventory().setItem(event.getRawSlot(), userIconOff);
            } else if (clicked.isSimilar(userIconOff)) {
                option = PlayerSettings.Option.NOTIFICATION_SALE_USER;
                event.getInventory().setItem(event.getRawSlot(), userIconOn);
            } else if (clicked.isSimilar(stockIconOn)) {
                option = PlayerSettings.Option.NOTIFICATION_STOCK;
                event.getInventory().setItem(event.getRawSlot(), stockIconOff);
            } else if (clicked.isSimilar(stockIconOff)) {
                option = PlayerSettings.Option.NOTIFICATION_STOCK;
                event.getInventory().setItem(event.getRawSlot(), stockIconOn);
            } else {
                //clicked something that is not a toggle (e.g. a decorative slot): do nothing
                return;
            }

            Shop.getPlugin().getGuiHandler().toggleNotificationSetting(player, option);
            playClick(player);
            player.updateInventory();
            return;
        } else if (window instanceof CommandsWindow) {
            String command = Shop.getPlugin().getCommandAlias() + " ";

            ItemStack currencyIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_CURRENCY, null, null);
            ItemStack setCurrencyIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_SET_CURRENCY, null, null);
            ItemStack setGambleIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_SET_GAMBLE, null, null);
            ItemStack refreshIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_REFRESH_DISPLAYS, null, null);
            ItemStack reloadIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_RELOAD, null, null);

            ItemStack itemListAddIcon = null;
            ItemStack itemListRemoveIcon = null;

            if (plugin.getItemListType() == ItemListType.DENY_LIST) {
                itemListAddIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_DENY_ADD, null, null);
                itemListRemoveIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_DENY_REMOVE, null, null);
            } else if (plugin.getItemListType() == ItemListType.ALLOW_LIST) {
                itemListAddIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_ALLOW_ADD, null, null);
                itemListRemoveIcon = plugin.getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_ALLOW_REMOVE, null, null);
            }

            boolean matched = false;
            if (clicked.isSimilar(currencyIcon)) {
                command += "currency";
                matched = true;
            } else if (clicked.isSimilar(setCurrencyIcon)) {
                command += "setcurrency";
                matched = true;
            } else if (clicked.isSimilar(setGambleIcon)) {
                command += "setgamble";
                matched = true;
            } else if (clicked.isSimilar(refreshIcon)) {
                command += "item refresh";
                matched = true;
            } else if (clicked.isSimilar(reloadIcon)) {
                command += "reload";
                matched = true;
            }

            if (plugin.getItemListType() != ItemListType.NONE) {
                if (clicked.isSimilar(itemListAddIcon)) {
                    command += "itemlist add";
                    matched = true;
                } else if (clicked.isSimilar(itemListRemoveIcon)) {
                    command += "itemlist remove";
                    matched = true;
                }
            }

            //only dispatch (and close) when an actual command icon was clicked
            if (!matched)
                return;

            playClick(player);
            plugin.getGuiHandler().closeWindow(player);
            Bukkit.getServer().dispatchCommand(player, command);
            return;
        }
    }

    /**
     * Clears the tracked window when its inventory is closed (Esc or programmatic close) so the window map
     * doesn't leak full inventories and a reconnecting player never reopens a stale cached snapshot.
     * Identity-matched in {@link ShopGuiHandler#clearWindowIfClosed} so same-tick navigation is untouched.
     */
    @EventHandler
    public void onInvClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player))
            return;
        plugin.getGuiHandler().clearWindowIfClosed(player, event.getInventory());
    }

    /** Drop any tracked window on quit so nothing stale survives into the next session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.getGuiHandler().clearWindow(event.getPlayer().getUniqueId());
    }
}
