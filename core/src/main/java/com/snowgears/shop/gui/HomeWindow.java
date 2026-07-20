package com.snowgears.shop.gui;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class HomeWindow extends ShopGuiWindow {

    private static final int MENU_SIZE = 27; // 3 rows
    private static final int ROW_START = 10;  // middle-row content area is slots 10..16
    private static final int ROW_SLOTS = 7;
    private static final int CLOSE_SLOT = 22;  // bottom-centre

    public HomeWindow(UUID player){
        super(player);
        this.title = Shop.getPlugin().getGuiHandler().getTitle(ShopGuiHandler.GuiTitle.HOME);
        this.page = Bukkit.createInventory(null, MENU_SIZE, title);
        initInvContents();
    }

    @Override
    protected int getCloseSlot(){
        return CLOSE_SLOT;
    }

    @Override
    protected void initInvContents(){

        ItemStack listShopsIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_LIST_ALL_SHOPS, null, null);
        ItemStack listOwnShopsIcon = Shop.getPlugin().getGuiHandler().getPlayerHeadIcon(player);
        ItemStack listPlayersIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_LIST_PLAYERS, null, null);
        ItemStack searchIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_SEARCH, null, null);
        ItemStack settingsIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_SETTINGS, null, null);

        boolean canSearch = Shop.getPlugin().getGuiHandler().canUseSearch(this.getPlayer());

        //build the icon set in display order; the search icon is only present when the player can search
        List<ItemStack> icons = new ArrayList<>();
        icons.add(listShopsIcon);
        icons.add(listOwnShopsIcon);
        icons.add(listPlayersIcon);
        if(canSearch && searchIcon != null)
            icons.add(searchIcon);
        icons.add(settingsIcon);

        //list the commands icon if they have operator permission
        Player p = this.getPlayer();
        if(p != null && ((Shop.getPlugin().usePerms() && p.hasPermission("shop.operator")) || p.isOp())){
            ItemStack commandsIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.HOME_COMMANDS, null, null);
            if(commandsIcon != null)
                icons.add(commandsIcon);
        }

        //centre the icon set within the middle-row content area (slots 10..16)
        int count = Math.min(icons.size(), ROW_SLOTS);
        int start = ROW_START + (ROW_SLOTS - count) / 2;
        for(int i = 0; i < count; i++){
            page.setItem(start + i, icons.get(i));
        }

        //close cross (Home is the root: close only, no back), then grey-glass backdrop
        placeCloseButton();
        fillEmptyWithGlass();
    }
}
