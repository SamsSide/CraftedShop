package com.snowgears.shop.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marks an Inventory as a Shop GUI menu and carries the window that owns it.
 *
 * <p>This holder — not the view title and not object equality on the tracked window — is the single
 * source of truth for "is this a Shop menu, and which window is it?". Menu identity therefore
 * survives any desync between the plugin's tracking map and what the player actually has open.</p>
 */
public final class ShopGuiHolder implements InventoryHolder {

    private final ShopGuiWindow window;
    private Inventory inventory;

    public ShopGuiHolder(ShopGuiWindow window){
        this.window = window;
    }

    /** The window that owns this inventory. Never null for a live menu. */
    public ShopGuiWindow getWindow(){
        return window;
    }

    void setInventory(Inventory inventory){
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory(){
        return inventory;
    }
}
