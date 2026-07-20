package com.snowgears.shop.gui;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.util.PlayerSettings;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class PlayerSettingsWindow extends ShopGuiWindow {

    private static final int MENU_SIZE = 27; // 3 rows
    private static final int BACK_SLOT = 18;
    private static final int CLOSE_SLOT = 26;

    public PlayerSettingsWindow(UUID player){
        super(player);
        this.title = Shop.getPlugin().getGuiHandler().getTitle(ShopGuiHandler.GuiTitle.SETTINGS);
        this.page = Bukkit.createInventory(null, MENU_SIZE, title);
        initInvContents();
    }

    @Override
    protected int getBackSlot(){
        return BACK_SLOT;
    }

    @Override
    protected int getCloseSlot(){
        return CLOSE_SLOT;
    }

    @Override
    protected void initInvContents(){

        Player p = this.getPlayer();
        if(p != null) {

            ShopGuiHandler.GuiIcon guiIcon = Shop.getPlugin().getGuiHandler().getIconFromOption(p, PlayerSettings.Option.NOTIFICATION_SALE_OWNER);
            ItemStack ownerNotifyIcon = Shop.getPlugin().getGuiHandler().getIcon(guiIcon, p.getUniqueId(), null);
            page.setItem(11, ownerNotifyIcon);

            guiIcon = Shop.getPlugin().getGuiHandler().getIconFromOption(p, PlayerSettings.Option.NOTIFICATION_SALE_USER);
            ItemStack userNotifyIcon = Shop.getPlugin().getGuiHandler().getIcon(guiIcon, p.getUniqueId(), null);
            page.setItem(13, userNotifyIcon);

            guiIcon = Shop.getPlugin().getGuiHandler().getIconFromOption(p, PlayerSettings.Option.NOTIFICATION_STOCK);
            ItemStack stockNotifyIcon = Shop.getPlugin().getGuiHandler().getIcon(guiIcon, p.getUniqueId(), null);
            page.setItem(15, stockNotifyIcon);
        }

        //close cross (back is placed by setPrevWindow at slot 18), then grey-glass backdrop
        placeCloseButton();
        fillEmptyWithGlass();
    }

}
