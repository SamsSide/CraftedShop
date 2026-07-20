package com.snowgears.shop.gui;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.util.ItemListType;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class CommandsWindow extends ShopGuiWindow {

    private static final int MENU_SIZE = 27; // 3 rows (up to 7 command icons fit the middle row 10..16)
    private static final int BACK_SLOT = 18;
    private static final int CLOSE_SLOT = 26;

    public CommandsWindow(UUID player){
        super(player);
        this.title = Shop.getPlugin().getGuiHandler().getTitle(ShopGuiHandler.GuiTitle.COMMANDS);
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

        ItemStack currencyIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_CURRENCY, null, null);
        page.setItem(10, currencyIcon);


        ItemStack setCurrencyIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_SET_CURRENCY, null, null);
        page.setItem(11, setCurrencyIcon);


        ItemStack setGambleIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_SET_GAMBLE, null, null);
        page.setItem(12, setGambleIcon);


        ItemStack refreshDisplaysIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_REFRESH_DISPLAYS, null, null);
        page.setItem(13, refreshDisplaysIcon);


        ItemStack reloadIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_RELOAD, null, null);
        page.setItem(14, reloadIcon);

        if(Shop.getPlugin().getItemListType() == ItemListType.DENY_LIST){
            ItemStack denyListAdd = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_DENY_ADD, null, null);
            page.setItem(15, denyListAdd);

            ItemStack denyListRemove = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_DENY_REMOVE, null, null);
            page.setItem(16, denyListRemove);
        }
        else if(Shop.getPlugin().getItemListType() == ItemListType.ALLOW_LIST){
            ItemStack allowListAdd = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_ALLOW_ADD, null, null);
            page.setItem(15, allowListAdd);

            ItemStack allowListRemove = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.COMMANDS_ITEMLIST_ALLOW_REMOVE, null, null);
            page.setItem(16, allowListRemove);
        }

        //close cross (back is placed by setPrevWindow at slot 18), then grey-glass backdrop
        placeCloseButton();
        fillEmptyWithGlass();
    }
}
