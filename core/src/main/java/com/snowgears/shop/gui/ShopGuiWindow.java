package com.snowgears.shop.gui;


import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public abstract class ShopGuiWindow {

    public enum GUIArea{
        TOP_BAR, BOTTOM_BAR, BODY;
    }

    /** Populatable inner slots for a 54-slot browse window: the 28 slots inside the grey frame (28 per page). */
    protected static final int[] BROWSE_BODY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    protected static final int BROWSE_PAGE_SIZE = BROWSE_BODY_SLOTS.length; // 28

    private static final Set<Integer> BROWSE_BODY_SLOT_SET = new HashSet<>();
    static {
        for(int slot : BROWSE_BODY_SLOTS)
            BROWSE_BODY_SLOT_SET.add(slot);
    }

    // Fixed control slots on a 54-slot browse window frame.
    protected static final int SLOT_BACK = 0;
    protected static final int SLOT_PREV_PAGE = 46;
    protected static final int SLOT_CLOSE = 49;
    protected static final int SLOT_NEXT_PAGE = 52;

    protected int INV_SIZE = 54;
    protected String title;
    protected Inventory page;
    protected ShopGuiWindow prevWindow;
    protected UUID player;
    private int bodySlotIndex;
    protected int pageIndex;
    /** True when the current page did not fit all remaining items (a next page exists). */
    protected boolean hasNextPage;

    public ShopGuiWindow(UUID player){
        this.player = player;
        page = null;
        prevWindow = null;
        bodySlotIndex = 0;
    }

    /**
     * Creates this window's backing inventory with a {@link ShopGuiHolder} attached, so the click
     * guard can identify it as a Shop menu regardless of tracking state.
     */
    protected Inventory createPage(int size, String inventoryTitle){
        ShopGuiHolder holder = new ShopGuiHolder(this);
        Inventory inventory = Bukkit.createInventory(holder, size, inventoryTitle);
        holder.setInventory(inventory);
        return inventory;
    }

    /** The inventory slot the back button occupies for this window (browse default: 0). */
    protected int getBackSlot(){
        return SLOT_BACK;
    }

    /** The inventory slot the close button occupies for this window (browse default: 49). */
    protected int getCloseSlot(){
        return SLOT_CLOSE;
    }

    /** True for paginated browse windows (they use the prev/next page arrows at slots 46/52). */
    public boolean isPaged(){
        return false;
    }

    public boolean scrollPageNext(){
        if(!hasNextPage)
            return false;
        this.pageIndex++;
        initInvContents();
        return true;
    }

    public boolean scrollPagePrev(){
        if(pageIndex <= 0)
            return false;
        this.pageIndex--;
        initInvContents();
        return true;
    }

    public void setPrevWindow(ShopGuiWindow prevWindow){
        this.prevWindow = prevWindow;
        page.setItem(getBackSlot(), this.getBackIcon());
    }

    public boolean hasPrevWindow(){
        return prevWindow != null;
    }

    /**
     * Adds an icon into the next free inner browse slot (of the 28-slot inner grid).
     * @return false when the current page's inner slots are full.
     */
    protected boolean addIcon(ItemStack icon){
        if(bodySlotIndex >= BROWSE_BODY_SLOTS.length)
            return false;

        page.setItem(BROWSE_BODY_SLOTS[bodySlotIndex], icon);
        bodySlotIndex++;
        return true;
    }

    public boolean open(){
        Player p = this.getPlayer();
        if(p != null){
            p.openInventory(this.page);
            return true;
        }
        return false;
    }

    //override in subclasses
    protected void initInvContents(){
        bodySlotIndex = 0;
    }

    /** Clears only the 28 populatable inner slots (never the frame/controls). */
    protected void clearInvBody(){
        for(int slot : BROWSE_BODY_SLOTS){
            page.setItem(slot, null);
        }
    }

    protected void makeMenuBarUpper(){/* override in subclasses */}

    /** Base browse lower bar: place the close button on the frame. */
    protected void makeMenuBarLower(){
        placeCloseButton();
    }

    // ---- Shared restyle helpers ------------------------------------------------------------------

    private static boolean isEmpty(ItemStack item){
        return item == null || item.getType() == Material.AIR;
    }

    private ItemStack getFillerIcon(){
        return Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_FILLER, null, null);
    }

    private ItemStack getCloseIcon(){
        return Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_CLOSE, null, null);
    }

    /** Places the close button at this window's close slot. */
    protected void placeCloseButton(){
        ItemStack close = getCloseIcon();
        if(close != null)
            page.setItem(getCloseSlot(), close);
    }

    /**
     * Fills every currently-empty slot of the inventory with filler glass. Call LAST so glass never
     * overwrites real content. Used by the compact static menus.
     */
    protected void fillEmptyWithGlass(){
        ItemStack glass = getFillerIcon();
        if(glass == null)
            return;
        for(int i = 0; i < page.getSize(); i++){
            if(isEmpty(page.getItem(i)))
                page.setItem(i, glass);
        }
    }

    /**
     * Fills every empty frame slot (all slots outside the inner 28) of a 54-slot browse window with filler
     * glass. Only empty slots are filled, so already-placed controls/back/close/page arrows are never
     * overwritten. Call after all controls are placed.
     */
    protected void frameBorderWithGlass(){
        ItemStack glass = getFillerIcon();
        if(glass == null)
            return;
        for(int i = 0; i < page.getSize(); i++){
            if(BROWSE_BODY_SLOT_SET.contains(i))
                continue; //never glass the inner content area
            if(isEmpty(page.getItem(i)))
                page.setItem(i, glass);
        }
    }

    /** Places the prev/next page arrows on the frame according to current paging state. */
    protected void renderPageArrows(){
        if(pageIndex > 0)
            page.setItem(SLOT_PREV_PAGE, this.getPrevPageIcon());
        else
            page.setItem(SLOT_PREV_PAGE, null);

        if(hasNextPage)
            page.setItem(SLOT_NEXT_PAGE, this.getNextPageIcon());
        else
            page.setItem(SLOT_NEXT_PAGE, null);
    }

    public Player getPlayer(){
        return Bukkit.getPlayer(player);
    }

    public Inventory getInventory(){
        return this.page;
    }

    public String getTitle(){
        return this.title;
    }

    protected ItemStack getPrevPageIcon(){
        return Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_LAST_PAGE, null, null);
    }

    protected ItemStack getNextPageIcon(){
        return Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_NEXT_PAGE, null, null);
    }

    protected ItemStack getBackIcon(){
        return Shop.getPlugin().getGuiHandler().getIcon(ShopGuiHandler.GuiIcon.MENUBAR_BACK, null, null);
    }
}
