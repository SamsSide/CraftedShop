package com.snowgears.shop.util;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PlayerSettings {

    public enum Option{
        NOTIFICATION_SALE_OWNER, NOTIFICATION_SALE_USER, NOTIFICATION_STOCK,
        GUI_SORT, GUI_FILTER_SHOP_TYPE, GUI_FILTER_SHOP_STOCK
    }

    private UUID player;
    private HashMap<Option, ShopGuiHandler.GuiIcon> optionsMap;
    private ArrayList<UUID> trusted = new ArrayList<>();

    public PlayerSettings (Player player){
        this.player = player.getUniqueId();
        initOptionsMap();
    }

    public PlayerSettings (UUID playerUUID){
        this.player = playerUUID;
        initOptionsMap();
    }

    public void initOptionsMap(){
        this.optionsMap = new HashMap<>();
        this.optionsMap.put(Option.NOTIFICATION_SALE_OWNER, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_ON);
        this.optionsMap.put(Option.NOTIFICATION_SALE_USER, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_ON);
        this.optionsMap.put(Option.NOTIFICATION_STOCK, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_ON);

        this.optionsMap.put(Option.GUI_SORT, ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_LOW);
        this.optionsMap.put(Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_ALL);
        this.optionsMap.put(Option.GUI_FILTER_SHOP_STOCK, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_ALL);
    }

    private PlayerSettings (UUID player, HashMap<Option, ShopGuiHandler.GuiIcon> optionsMap, ArrayList<UUID> trusted){
        this.player = player;
        this.optionsMap = optionsMap;
        this.trusted = trusted != null ? trusted : new ArrayList<>();
    }

    /**
     * Returns an unmodifiable view of the players this player trusts with shop chest access.
     */
    public List<UUID> getTrusted(){
        return Collections.unmodifiableList(trusted);
    }

    public boolean isTrusted(UUID playerUUID){
        return playerUUID != null && trusted.contains(playerUUID);
    }

    /**
     * Adds a player to the trusted list and saves. Returns false if they were already trusted.
     */
    public boolean addTrusted(UUID playerUUID){
        if(playerUUID == null || trusted.contains(playerUUID))
            return false;
        trusted.add(playerUUID);
        saveToFile();
        return true;
    }

    /**
     * Removes a player from the trusted list and saves. Returns false if they were not trusted.
     */
    public boolean removeTrusted(UUID playerUUID){
        if(playerUUID == null || !trusted.remove(playerUUID))
            return false;
        saveToFile();
        return true;
    }

    public void setOption(Option option, ShopGuiHandler.GuiIcon guiIcon){
        optionsMap.put(option, guiIcon);
        saveToFile();
    }

    public ShopGuiHandler.GuiIcon getGuiIcon(Option option){
        return optionsMap.get(option);
    }

    public boolean toggleNotification(Option option){
        ShopGuiHandler.GuiIcon icon = getGuiIcon(option);
        if(icon == null)
            return false;
        switch (icon){
            case SETTINGS_NOTIFY_OWNER_ON:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_OFF);
                return true;
            case SETTINGS_NOTIFY_OWNER_OFF:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_ON);
                return true;
            case SETTINGS_NOTIFY_USER_ON:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_OFF);
                return true;
            case SETTINGS_NOTIFY_USER_OFF:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_ON);
                return true;
            case SETTINGS_NOTIFY_STOCK_ON:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_OFF);
                return true;
            case SETTINGS_NOTIFY_STOCK_OFF:
                this.setOption(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_ON);
                return true;
            default:
                return false;
        }
    }

    private void saveToFile(){
        try {
            File fileDirectory = new File(Shop.getPlugin().getDataFolder(), "Data");

            File settingsDirectory = new File(fileDirectory, "PlayerSettings");
            if (!settingsDirectory.exists())
                settingsDirectory.mkdir();

            File playerSettingsFile = new File(settingsDirectory, this.player.toString() + ".yml");
            if (!playerSettingsFile.exists())
                playerSettingsFile.createNewFile();

            YamlConfiguration config = YamlConfiguration.loadConfiguration(playerSettingsFile);

            config.set("player.UUID", this.player.toString());
            for(Map.Entry<Option, ShopGuiHandler.GuiIcon> entry : optionsMap.entrySet()){
                config.set("player."+entry.getKey().toString(), entry.getValue().toString());
            }

            List<String> trustedStrings = new ArrayList<>();
            for(UUID trustedUUID : trusted){
                trustedStrings.add(trustedUUID.toString());
            }
            config.set("player.trusted", trustedStrings);

            config.save(playerSettingsFile);
        } catch(Exception e){
            e.printStackTrace();
        }
    }

    public static PlayerSettings loadFromFile(Player player){
        if(player == null)
            return null;
        return loadFromFile(player.getUniqueId());
    }

    public static PlayerSettings loadFromFile(UUID playerUUID){
        if(playerUUID == null)
            return null;
        File fileDirectory = new File(Shop.getPlugin().getDataFolder(), "Data");

        File settingsDirectory = new File(fileDirectory, "PlayerSettings");
        if (!settingsDirectory.exists())
            settingsDirectory.mkdir();

        File playerSettingsFile = new File(settingsDirectory, playerUUID.toString() + ".yml");

        if (playerSettingsFile.exists()) {

            YamlConfiguration config = YamlConfiguration.loadConfiguration(playerSettingsFile);

            UUID uuid;
            try {
                uuid = UUID.fromString(config.getString("player.UUID"));
            } catch (Exception e) {
                //corrupt settings file: warn and fall back to defaults rather than crashing
                Shop.getPlugin().getLogger().warning("Player settings file " + playerSettingsFile.getName() + " is corrupt, using default settings (empty trusted list).");
                return null;
            }
            HashMap<Option, ShopGuiHandler.GuiIcon> optionsMap = new HashMap<>();

            for(Option option : Option.values()){
                String guiIconString = config.getString("player."+option.toString());
                try{
                    optionsMap.put(option, ShopGuiHandler.GuiIcon.valueOf(guiIconString));
                } catch(Exception e){
                    switch (option){
                        case NOTIFICATION_STOCK:
                            optionsMap.put(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_STOCK_ON);
                            break;
                        case NOTIFICATION_SALE_OWNER:
                            optionsMap.put(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_OWNER_ON);
                            break;
                        case NOTIFICATION_SALE_USER:
                            optionsMap.put(option, ShopGuiHandler.GuiIcon.SETTINGS_NOTIFY_USER_ON);
                            break;
                        case GUI_SORT:
                            optionsMap.put(option, ShopGuiHandler.GuiIcon.MENUBAR_SORT_NAME_LOW);
                            break;
                        case GUI_FILTER_SHOP_TYPE:
                            optionsMap.put(Option.GUI_FILTER_SHOP_TYPE, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_TYPE_ALL);
                            break;
                        case GUI_FILTER_SHOP_STOCK:
                            optionsMap.put(Option.GUI_FILTER_SHOP_STOCK, ShopGuiHandler.GuiIcon.MENUBAR_FILTER_STOCK_ALL);
                            break;
                        default:
                            break;
                    }
                }
            }

            //load the trusted player list; corrupt entries are skipped with a warning rather than crashing
            ArrayList<UUID> trusted = new ArrayList<>();
            for(String trustedString : config.getStringList("player.trusted")){
                try {
                    UUID trustedUUID = UUID.fromString(trustedString);
                    if(!trusted.contains(trustedUUID))
                        trusted.add(trustedUUID);
                } catch (IllegalArgumentException e){
                    Shop.getPlugin().getLogger().warning("Ignoring corrupt trusted-list entry '" + trustedString + "' in player settings file " + playerSettingsFile.getName());
                }
            }

            PlayerSettings settings = new PlayerSettings(uuid, optionsMap, trusted);
            return settings;
        }
        return null;
    }
}
