package com.snowgears.shop.handler;

import com.snowgears.shop.Shop;
import com.snowgears.shop.gui.*;
import com.snowgears.shop.hook.ItemsAdderHook;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.util.ConfigUpdater;
import com.snowgears.shop.util.PlayerSettings;
import com.snowgears.shop.util.ShopMessage;
import com.snowgears.shop.util.UtilMethods;
import net.md_5.bungee.api.ChatColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class ShopGuiHandler {

    public enum GuiIcon {
        MENUBAR_BACK, MENUBAR_CLOSE, MENUBAR_FILLER, HOME_SEARCH, MENUBAR_LAST_PAGE, MENUBAR_NEXT_PAGE,
        MENUBAR_SORT_PRICE_LOW, MENUBAR_SORT_PRICE_HIGH, MENUBAR_SORT_NAME_LOW, MENUBAR_SORT_NAME_HIGH,
        MENUBAR_FILTER_TYPE_ALL, MENUBAR_FILTER_TYPE_SELL, MENUBAR_FILTER_TYPE_BUY, MENUBAR_FILTER_TYPE_BARTER, MENUBAR_FILTER_TYPE_GAMBLE,
        MENUBAR_FILTER_STOCK_ALL, MENUBAR_FILTER_STOCK_IN, MENUBAR_FILTER_STOCK_OUT,
        HOME_LIST_ALL_SHOPS, HOME_LIST_PLAYERS, HOME_SETTINGS, HOME_COMMANDS,
        LIST_SHOP, LIST_PLAYER, LIST_PLAYER_ADMIN,
        SETTINGS_NOTIFY_OWNER_ON, SETTINGS_NOTIFY_OWNER_OFF, SETTINGS_NOTIFY_USER_ON, SETTINGS_NOTIFY_USER_OFF, SETTINGS_NOTIFY_STOCK_ON, SETTINGS_NOTIFY_STOCK_OFF,
        COMMANDS_CURRENCY, COMMANDS_SET_CURRENCY, COMMANDS_SET_GAMBLE, COMMANDS_REFRESH_DISPLAYS, COMMANDS_RELOAD, COMMANDS_ITEMLIST_ALLOW_ADD, COMMANDS_ITEMLIST_ALLOW_REMOVE, COMMANDS_ITEMLIST_DENY_ADD, COMMANDS_ITEMLIST_DENY_REMOVE,
        ALL_SHOP_ICON, ALL_PLAYER_ICON, ALL_ADMIN_ICON,
        SEARCH_INPUT, SEARCH_NO_RESULTS
    }

    public enum GuiTitle {
        HOME, LIST_PLAYERS, LIST_SHOPS, SETTINGS, COMMANDS, LIST_SEARCH_RESULTS, SEARCH

    }

    public Shop plugin;
    private final Map<UUID, ShopGuiWindow> playerGuiWindows = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerSettings> playerSettings = new ConcurrentHashMap<>();

    /** Last GUI-open timestamp per player, used to debounce rapid re-opens. */
    private final Map<UUID, Long> lastGuiOpen = new ConcurrentHashMap<>();

    /** Minimum gap between opening a Shop menu on top of one that is already open. */
    private static final long OPEN_DEBOUNCE_MS = 250L;

    private HashMap<GuiIcon, ItemStack> guiIcons = new HashMap<>();
    private HashMap<GuiTitle, String> guiWindowTitles = new HashMap<>();

    private HashMap<UUID, ItemStack> playerHeads = new HashMap<>();

    public ShopGuiHandler(Shop instance){
        plugin = instance;
    }

    /**
     * The window currently tracked for this player, or null when none is tracked.
     *
     * <p>This is a pure lookup: it never creates a window and never mutates the map. Fabricating a
     * window here previously produced a phantom entry that made click routing fail open.</p>
     */
    public ShopGuiWindow getWindow(Player player){
        if(player == null)
            return null;
        return playerGuiWindows.get(player.getUniqueId());
    }

    /**
     * Tracks and opens a window for the player.
     *
     * @return true when the window was actually opened; false when the open was debounced or the
     *         player could not be shown the inventory. On false, tracking is left untouched.
     */
    public boolean setWindow(Player player, ShopGuiWindow window){
        if(player == null || window == null)
            return false;

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long previousOpen = lastGuiOpen.get(uuid);

        //Debounce only re-opens that land on top of a menu that is ALREADY on screen: that is the
        //command-spam path. A first open, or a return from the anvil search, is never throttled.
        if(previousOpen != null && (now - previousOpen) < OPEN_DEBOUNCE_MS && hasShopMenuOpen(player))
            return false;

        lastGuiOpen.put(uuid, now);
        playerGuiWindows.put(uuid, window);

        if(!window.open()){
            //never leave an unopened window tracked
            playerGuiWindows.remove(uuid, window);
            return false;
        }
        return true;
    }

    /** True when the player currently has a Shop GUI menu open. */
    public boolean hasShopMenuOpen(Player player){
        if(player == null)
            return false;
        return player.getOpenInventory().getTopInventory().getHolder() instanceof ShopGuiHolder;
    }

    /**
     * Re-points this player's tracking at the window that actually owns the inventory they have open.
     * Called by the click guard whenever the holder and the tracked entry disagree, so a desync
     * repairs itself instead of leaving the menu unroutable.
     */
    public void resyncWindow(Player player, ShopGuiWindow window){
        if(player == null || window == null)
            return;
        playerGuiWindows.put(player.getUniqueId(), window);
    }

    public void closeWindow(Player player){
        if(playerGuiWindows.get(player.getUniqueId()) != null){
            playerGuiWindows.remove(player.getUniqueId());
        }
        player.closeInventory();
    }

    /**
     * Removes the player's tracked window when the inventory being closed is the one that window owns.
     * <p>Intra-plugin navigation (back/forward/page) calls {@link #setWindow} which updates the map to the
     * NEW window before the old inventory's close event fires, so the identity check below fails for those
     * and the fresh entry is preserved. A genuine Esc-close matches and clears the stale entry, preventing
     * the map leak and stale reconnect data.
     */
    public void clearWindowIfClosed(Player player, Inventory closedInventory){
        if(player == null || closedInventory == null)
            return;
        if(!(closedInventory.getHolder() instanceof ShopGuiHolder))
            return;
        ShopGuiWindow tracked = playerGuiWindows.get(player.getUniqueId());
        if(tracked == null)
            return;
        if(closedInventory.equals(tracked.getInventory()))
            playerGuiWindows.remove(player.getUniqueId());
    }

    /** Unconditionally drops the player's tracked window (used on quit so nothing stale survives a reconnect). */
    public void clearWindow(UUID playerUUID){
        playerGuiWindows.remove(playerUUID);
        lastGuiOpen.remove(playerUUID);
    }

    public void reloadPlayerHeadIcon(AbstractShop shop){
        if(shop == null || shop.getOwnerUUID() == null)
            return;

        UUID playerUUID = shop.getOwnerUUID();
        OfflinePlayer offlinePlayer = shop.getOwner();
        ItemStack playerHead = playerHeads.get(playerUUID);
        ItemMeta itemMeta;
        ItemStack placeHolderIcon;
        if(playerHead == null) {
            //playerUUID is the fake admin UUID
            if(playerUUID.equals(plugin.getShopHandler().getAdminUUID())) {
                playerHead = Shop.getPlugin().getGuiHandler().getIcon(GuiIcon.ALL_ADMIN_ICON, playerUUID, null).clone();
                itemMeta = playerHead.getItemMeta();
            }
            else{
                playerHead = new ItemStack(Material.PLAYER_HEAD);
                itemMeta = playerHead.getItemMeta();

                if (offlinePlayer != null && offlinePlayer.getName() != null)
                    ((SkullMeta)itemMeta).setOwningPlayer(offlinePlayer);
            }

        }
        else{
            itemMeta =  playerHead.getItemMeta();
        }

        if(playerUUID.equals(plugin.getShopHandler().getAdminUUID())) {
            //get the placeholder icon with all of the unformatted fields
            placeHolderIcon = Shop.getPlugin().getGuiHandler().getIcon(GuiIcon.ALL_ADMIN_ICON, playerUUID, null);
        }
        else {
            //get the placeholder icon with all of the unformatted fields
            placeHolderIcon = Shop.getPlugin().getGuiHandler().getIcon(GuiIcon.ALL_PLAYER_ICON, playerUUID, null);
        }

        String name = ShopMessage.formatMessage(placeHolderIcon.getItemMeta().getDisplayName(), shop);
        if (name == null || name.isEmpty()) {
            String shortId = playerUUID.toString();
            shortId = shortId.substring(0,3) + "..." + shortId.substring(shortId.length()-3);
            name = "Unknown Player (" + shortId + ")";
        }
        List<String> lore = new ArrayList<>();
        for(String loreLine : placeHolderIcon.getItemMeta().getLore()){
            lore.add(ShopMessage.formatMessage(loreLine, shop));
        }

        itemMeta.setDisplayName(name);
        itemMeta.setLore(lore);

        PersistentDataContainer container = itemMeta.getPersistentDataContainer();
        container.set(Shop.getPlugin().getPlayerUUIDNameSpacedKey(), PersistentDataType.STRING, playerUUID.toString());

        playerHead.setItemMeta(itemMeta);

        playerHeads.put(playerUUID, playerHead);
    }

    public ItemStack getPlayerHeadIcon(UUID playerUUID){
        if(playerHeads.containsKey(playerUUID))
            return playerHeads.get(playerUUID);
        return new ItemStack(Material.AIR);
    }

    public ArrayList<ItemStack> getShopOwnerHeads(){
        return playerHeads.values().stream().collect(
                Collectors.toCollection(ArrayList::new)
        );
    }

    /**
     * Gets the cached settings for a player, loading them from file (or creating defaults) on demand.
     * Works for offline players too, so trust checks function while the owner is offline.
     */
    public PlayerSettings getPlayerSettings(UUID playerUUID){
        PlayerSettings settings = playerSettings.get(playerUUID);
        if(settings != null)
            return settings;

        settings = PlayerSettings.loadFromFile(playerUUID);
        if(settings == null)
            settings = new PlayerSettings(playerUUID);

        playerSettings.put(playerUUID, settings);
        return settings;
    }

    /**
     * Checks whether the given owner trusts the given player with shop chest access.
     * The check happens per call (never cached per session), so untrusting takes effect
     * on the next chest open.
     */
    public boolean isTrustedBy(UUID ownerUUID, UUID playerUUID){
        if(ownerUUID == null || playerUUID == null)
            return false;
        return getPlayerSettings(ownerUUID).isTrusted(playerUUID);
    }

    public GuiIcon getIconFromOption(Player player, PlayerSettings.Option option){
        return getIconFromOption(player.getUniqueId(), option);
    }

    public GuiIcon getIconFromOption(UUID playerUUID, PlayerSettings.Option option){
        return getPlayerSettings(playerUUID).getGuiIcon(option);
    }

    public void setIconForOption(Player player, PlayerSettings.Option option, GuiIcon guiIcon){
        getPlayerSettings(player.getUniqueId()).setOption(option, guiIcon);
    }

    public void toggleNotificationSetting(Player player, PlayerSettings.Option option){
        getPlayerSettings(player.getUniqueId()).toggleNotification(option);
    }

    /**
     * Checks whether a player is allowed to use the keyword search feature.
     * Follows the plugin's existing permission model: when permissions are disabled
     * everyone may search; otherwise the shop.search node (default: true) is required.
     */
    public boolean canUseSearch(Player player){
        if(player == null)
            return false;
        //master toggle for the whole keyword-search feature (anvil GUI, search icon and /shop search)
        if(!plugin.allowAnvilSearch())
            return false;
        return !plugin.usePerms() || player.hasPermission("shop.search");
    }

    /** The persistent-data key that flags the anvil-search prompt item as a non-item text-field placeholder. */
    public NamespacedKey getSearchGhostKey(){
        return new NamespacedKey(plugin, "search_ghost");
    }

    /**
     * True when the given stack is the anvil-search prompt placeholder. Identity is determined ONLY by the
     * {@code search_ghost} persistent-data flag, never by material, so a ghost is never mistaken for real loot.
     */
    public boolean isSearchGhost(ItemStack item){
        if(item == null)
            return false;
        ItemMeta meta = item.getItemMeta();
        if(meta == null)
            return false;
        Byte flag = meta.getPersistentDataContainer().get(getSearchGhostKey(), PersistentDataType.BYTE);
        return flag != null && flag == (byte) 1;
    }

    /**
     * Opens the anvil keyword-search input for a player.
     *
     * @param returnWindow the GUI window the player searched from (used for back navigation), or null
     *                     when the search was started from a command
     */
    public void openAnvilSearch(Player player, ShopGuiWindow returnWindow){
        if(!canUseSearch(player)){
            ShopMessage.sendMessage("command", "not_authorized", player, null);
            return;
        }

        //the GUI window tracking is no longer valid once the anvil takes over the screen
        closeWindow(player);

        String title = getTitle(GuiTitle.SEARCH);
        if(title == null)
            title = "Search Shops";
        final String titleText = title;

        ItemStack inputIcon = getIcon(GuiIcon.SEARCH_INPUT, null, null);
        if(inputIcon == null)
            inputIcon = new ItemStack(Material.PAPER);
        else
            inputIcon = inputIcon.clone();
        //tag the prompt item so it can never be treated as a real item, even if a click ever slips through.
        //Identity is by this PDC flag only - never by material.
        ItemMeta inputMeta = inputIcon.getItemMeta();
        if(inputMeta != null){
            inputMeta.getPersistentDataContainer().set(getSearchGhostKey(), PersistentDataType.BYTE, (byte) 1);
            inputIcon.setItemMeta(inputMeta);
        }
        final ItemStack finalInputIcon = inputIcon;

        //this may be called from inside an InventoryClickEvent, so open the anvil on the next tick
        plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
            if (!player.isOnline()) return;
            try {
                //Paper's native anvil menu - no NMS, no version wrappers, so it survives server updates
                AnvilView view = MenuType.ANVIL.builder()
                        .title(LegacyComponentSerializer.legacySection().deserialize(titleText))
                        .build(player);
                view.getTopInventory().setItem(0, finalInputIcon);
                //bind the session to the anvil's own inventory so it can never cancel clicks elsewhere
                plugin.getAnvilSearchListener().beginSession(player, returnWindow, view.getTopInventory());
                player.openInventory(view);
            } catch (Error | Exception e) {
                //native anvil unavailable (unexpected server implementation) - fall back to a chat prompt
                plugin.getAnvilSearchListener().clearSession(player.getUniqueId());
                plugin.getLogger().warning("Unable to open the anvil search GUI, falling back to chat input: " + e.getMessage());
                openChatSearchPrompt(player, returnWindow);
            }
        });
    }

    /**
     * Fallback keyword input: prompts the player to type their search in chat.
     * Used only when the native anvil menu cannot be opened.
     */
    public void openChatSearchPrompt(Player player, ShopGuiWindow returnWindow){
        if(!canUseSearch(player)){
            ShopMessage.sendMessage("command", "not_authorized", player, null);
            return;
        }
        closeWindow(player);
        plugin.getAnvilSearchListener().beginChatPrompt(player, returnWindow);
        ShopMessage.sendMessage("command", "search_chat_prompt", player, null);
    }

    /**
     * Opens the search results window for the given keyword.
     *
     * @param returnWindow the window the results' back button should return to, or null for none
     */
    public void openSearchResults(Player player, String keyword, ShopGuiWindow returnWindow){
        if(!canUseSearch(player)){
            ShopMessage.sendMessage("command", "not_authorized", player, null);
            return;
        }
        String cleaned = cleanSearchKeyword(keyword);
        if(cleaned.isEmpty())
            return;

        ListSearchResultsWindow resultsWindow = new ListSearchResultsWindow(player.getUniqueId(), cleaned);
        if(returnWindow != null)
            resultsWindow.setPrevWindow(returnWindow);
        setWindow(player, resultsWindow);
    }

    /**
     * Normalizes a raw search keyword: strips colour codes, trims whitespace and caps the length at 50.
     * Returns an empty string when nothing searchable remains.
     */
    public static String cleanSearchKeyword(String raw){
        if(raw == null)
            return "";
        String cleaned = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', raw));
        if(cleaned == null)
            return "";
        cleaned = cleaned.trim();
        if(cleaned.length() > 50)
            cleaned = cleaned.substring(0, 50).trim();
        return cleaned;
    }

    public ItemStack getIcon(GuiIcon iconEnum, UUID playerUUID, AbstractShop shop){
        if(iconEnum == GuiIcon.LIST_SHOP){
            return shop.getGuiIcon();
        }
        else if(iconEnum == GuiIcon.LIST_PLAYER || iconEnum == GuiIcon.LIST_PLAYER_ADMIN){
            return getPlayerHeadIcon(playerUUID);
        }

        if(guiIcons.containsKey(iconEnum))
            return guiIcons.get(iconEnum);
        return null;
    }

    public String getTitle(GuiTitle title){
        return guiWindowTitles.get(title);
    }

    public String getTitle(ShopGuiWindow window){
        if(window instanceof HomeWindow){
            return guiWindowTitles.get(GuiTitle.HOME);
        }
        else if(window instanceof ListPlayersWindow){
            return guiWindowTitles.get(GuiTitle.LIST_PLAYERS);
        }
        else if(window instanceof PlayerSettingsWindow){
            return guiWindowTitles.get(GuiTitle.SETTINGS);
        }
        else if(window instanceof CommandsWindow){
            return guiWindowTitles.get(GuiTitle.COMMANDS);
        }
        return "Window";
    }

    /**
     * Builds the base ItemStack for an icon whose {@code type} may be a vanilla {@link Material} name OR an
     * ItemsAdder namespaced id (contains {@code ':'}). Falls back to the optional {@code fallback} vanilla
     * material when ItemsAdder is absent or the id cannot be resolved, and to {@link Material#BARRIER}
     * (with a single warning) when nothing resolves.
     */
    private ItemStack resolveBaseIcon(String type, String fallback, String context){
        //ItemsAdder ids look like "namespace:id"; vanilla material names never contain ':'
        if(type.contains(":")){
            ItemStack iaItem = ItemsAdderHook.getCustomItem(type);
            if(iaItem != null)
                return iaItem;
            return fallbackIcon(fallback, type, context);
        }
        Material vanilla = safeMaterial(type);
        if(vanilla != null)
            return new ItemStack(vanilla);
        return fallbackIcon(fallback, type, context);
    }

    private ItemStack fallbackIcon(String fallback, String type, String context){
        Material fallbackMat = safeMaterial(fallback);
        if(fallbackMat != null)
            return new ItemStack(fallbackMat);
        plugin.getLogger().warning("GUI icon '" + context + "' type '" + type
                + "' could not be resolved and no valid 'fallback' material is set; using BARRIER.");
        return new ItemStack(Material.BARRIER);
    }

    private static Material safeMaterial(String name){
        if(name == null)
            return null;
        try {
            return Material.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e){
            return null;
        }
    }

    public void loadIconsAndTitles(){
        //reset the ItemsAdder reflection cache so a reload re-resolves custom ids from scratch
        ItemsAdderHook.resetCache();
        File configFile = new File(plugin.getDataFolder(), "guiConfig.yml");
        if (!configFile.exists()) {
            configFile.getParentFile().mkdirs();
            UtilMethods.copy(plugin.getResource("guiConfig.yml"), configFile);
        }

        try {
            ConfigUpdater.update(plugin, "guiConfig.yml", configFile, new ArrayList<>());
        } catch (IOException e) {
            e.printStackTrace();
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(configFile);

        //load all titles first
        Set<String> titles = config.getConfigurationSection("titles").getKeys(false);

        for(GuiTitle titleEnum : GuiTitle.values()) {
            String titleString = config.getString("titles."+titleEnum.toString().toLowerCase());
            guiWindowTitles.put(titleEnum, ChatColor.translateAlternateColorCodes('&', titleString));
        }

        Set<String> icons = config.getConfigurationSection("icons").getKeys(false);

        //load all icons next
        for(GuiIcon iconEnum : GuiIcon.values()) {
            boolean translateColors = true;
            if(iconEnum == GuiIcon.ALL_SHOP_ICON || iconEnum == GuiIcon.ALL_PLAYER_ICON)
                translateColors = false;

            String iconString = iconEnum.toString().toLowerCase();
            String parentKey = iconString.substring(0, iconString.indexOf('_'));
            String childKey = iconString.substring(iconString.indexOf('_')+1);

            String type = config.getString("icons."+parentKey+"."+childKey+".type");
            String fallback = config.getString("icons."+parentKey+"."+childKey+".fallback");
            String name = config.getString("icons."+parentKey+"."+childKey+".name");

            if(name != null && translateColors)
                name = ChatColor.translateAlternateColorCodes('&', name);

            List<String> loreLines = config.getStringList("icons."+parentKey+"."+childKey+".lore");
            List<String> lore = new ArrayList<>();
            if(loreLines != null) {
                for (String line : loreLines) {
                    if(translateColors)
                        lore.add(ChatColor.translateAlternateColorCodes('&', line));
                    else
                        lore.add(line);
                }
            }

            ItemStack icon = null;
            if(type != null) {
                icon = resolveBaseIcon(type, fallback, parentKey + "." + childKey);
            }
            else if(childKey.equals("set_gamble")){
                icon = plugin.getGambleDisplayItem().clone();
            }
            else if(parentKey.equals("list")){
                if(childKey.equals("player")) {
                    icon = new ItemStack(Material.PLAYER_HEAD, 1, (short) 3);
                }
            }
            else if(childKey.equals("shop_icon")){
                icon = new ItemStack(Material.DIRT); // just a placeholder. will replace with the item shop is selling later
            }
            else if(childKey.equals("player_icon")){
                icon = new ItemStack(Material.PLAYER_HEAD); // just a placeholder. will replace with the player head of shop later
            }

            if(icon != null) {
                // Check if are set to "AIR" and if we should be disabled.
                if (icon.getItemMeta() != null) {
                    ItemMeta iconMeta = icon.getItemMeta();

                    // iconMeta will be null if the icon is "Air", only update iconMeta if it actually exists
                    if (iconMeta != null) {
                        if (name != null)
                            iconMeta.setDisplayName(name);
                        if (lore != null && !lore.isEmpty())
                            iconMeta.setLore(lore);
                        icon.setItemMeta(iconMeta);
                        guiIcons.put(iconEnum, icon);
                    }
                }
            }
        }
    }
}
