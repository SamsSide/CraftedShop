package com.snowgears.shop.handler;

import com.snowgears.shop.Shop;
import com.snowgears.shop.gui.*;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.util.ConfigUpdater;
import com.snowgears.shop.util.PlayerSettings;
import com.snowgears.shop.util.ShopMessage;
import com.snowgears.shop.util.UtilMethods;
import net.md_5.bungee.api.ChatColor;
import net.wesjd.anvilgui.AnvilGUI;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

public class ShopGuiHandler {

    public enum GuiIcon {
        MENUBAR_BACK, HOME_SEARCH, MENUBAR_LAST_PAGE, MENUBAR_NEXT_PAGE,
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
    private HashMap<UUID, ShopGuiWindow> playerGuiWindows = new HashMap<>();
    private HashMap<UUID, PlayerSettings> playerSettings = new HashMap<>();

    private HashMap<GuiIcon, ItemStack> guiIcons = new HashMap<>();
    private HashMap<GuiTitle, String> guiWindowTitles = new HashMap<>();

    private HashMap<UUID, ItemStack> playerHeads = new HashMap<>();

    public ShopGuiHandler(Shop instance){
        plugin = instance;
    }

    public ShopGuiWindow getWindow(Player player){
        if(playerGuiWindows.get(player.getUniqueId()) != null){
            return playerGuiWindows.get(player.getUniqueId());
        }
        HomeWindow window = new HomeWindow(player.getUniqueId());
        playerGuiWindows.put(player.getUniqueId(), window);
        return window;
    }

    public void setWindow(Player player, ShopGuiWindow window){
        playerGuiWindows.put(player.getUniqueId(), window);

        window.open();
    }

    public void closeWindow(Player player){
        if(playerGuiWindows.get(player.getUniqueId()) != null){
            playerGuiWindows.remove(player.getUniqueId());
        }
        player.closeInventory();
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
        return !plugin.usePerms() || player.hasPermission("shop.search");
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

        ItemStack inputIcon = getIcon(GuiIcon.SEARCH_INPUT, null, null);
        if(inputIcon == null)
            inputIcon = new ItemStack(Material.PAPER);
        else
            inputIcon = inputIcon.clone();

        String placeholder = "keyword...";
        if(inputIcon.getItemMeta() != null && inputIcon.getItemMeta().getDisplayName() != null && !inputIcon.getItemMeta().getDisplayName().isEmpty())
            placeholder = ChatColor.stripColor(inputIcon.getItemMeta().getDisplayName());
        final String placeholderText = placeholder;

        //tracks whether the anvil was closed by a confirmed search (so onClose does not reopen the old window)
        final AtomicBoolean searchConfirmed = new AtomicBoolean(false);

        try {
            AnvilGUI.Builder builder = new AnvilGUI.Builder()
                    .plugin(plugin)
                    .title(title)
                    .itemLeft(inputIcon)
                    .text(placeholderText)
                    .onClick((slot, stateSnapshot) -> {
                        if (slot != AnvilGUI.Slot.OUTPUT) {
                            return Collections.emptyList();
                        }
                        String keyword = cleanSearchKeyword(stateSnapshot.getText());
                        if (keyword.isEmpty()) {
                            //empty or whitespace-only input: keep the anvil open with the placeholder, no error spam
                            return Collections.singletonList(AnvilGUI.ResponseAction.replaceInputText(placeholderText));
                        }
                        searchConfirmed.set(true);
                        return Arrays.asList(
                                AnvilGUI.ResponseAction.close(),
                                AnvilGUI.ResponseAction.run(() ->
                                        plugin.getFoliaLib().getScheduler().runAtEntity(player, task ->
                                                openSearchResults(player, keyword, returnWindow)))
                        );
                    })
                    .onClose(stateSnapshot -> {
                        //closed without confirming a search: return to the window the player came from
                        if (!searchConfirmed.get() && returnWindow != null) {
                            plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
                                if (player.isOnline()) {
                                    setWindow(player, returnWindow);
                                }
                            });
                        }
                    });

            //this may be called from inside an InventoryClickEvent, so open the anvil on the next tick
            plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
                if (!player.isOnline()) return;
                try {
                    builder.open(player);
                } catch (Error | Exception e) {
                    plugin.getLogger().warning("Unable to open the anvil search GUI: " + e.getMessage());
                }
            });
        } catch (Error | Exception e) {
            //AnvilGUI could not open (e.g. unsupported server implementation) - fail gracefully
            plugin.getLogger().warning("Unable to open the anvil search GUI: " + e.getMessage());
            plugin.getLogger().debug("Anvil search open failure", e instanceof Exception ? (Exception) e : new Exception(e));
        }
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

    public void loadIconsAndTitles(){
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
                icon = new ItemStack(Material.valueOf(type.toUpperCase()));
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
