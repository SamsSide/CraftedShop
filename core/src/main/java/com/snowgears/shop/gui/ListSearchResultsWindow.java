package com.snowgears.shop.gui;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.util.ComparatorShopType;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class ListSearchResultsWindow extends ShopGuiWindow {

    private final String keyword;

    public ListSearchResultsWindow(UUID player, String keyword){
        super(player);

        this.title = Shop.getPlugin().getGuiHandler().getTitle(ShopGuiHandler.GuiTitle.LIST_SEARCH_RESULTS);

        this.page = Bukkit.createInventory(null, INV_SIZE, this.title);
        this.keyword = keyword;
        initInvContents();
    }

    @Override
    protected void initInvContents() {
        super.initInvContents();
        this.clearInvBody();

        makeMenuBarUpper();
        makeMenuBarLower();

        List<AbstractShop> shops = Shop.getPlugin().getShopHandler().getShopsByKeyword(this.keyword);
        Collections.sort(shops, new ComparatorShopType());

        //no matches: show a single (non-interactive) label icon in the first body slot
        if(shops.isEmpty()){
            ItemStack noResultsIcon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.SEARCH_NO_RESULTS, null, null);
            if(noResultsIcon != null){
                this.addIcon(noResultsIcon);
            }
            this.hasNextPage = false;
            renderPageArrows();
            frameBorderWithGlass();
            return;
        }

        int startIndex = pageIndex * BROWSE_PAGE_SIZE; //28 shops fill one page (the inner grid)
        ItemStack icon;
        boolean added = true;

        for (int i=startIndex; i< shops.size(); i++) {
            AbstractShop shop = shops.get(i);
            icon = Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.LIST_SHOP, null, shop);

            if(!this.addIcon(icon)){
                added = false;
                break;
            }
        }

        this.hasNextPage = !added;
        renderPageArrows();
        frameBorderWithGlass();
    }

    @Override
    public boolean isPaged(){
        return true;
    }
}
