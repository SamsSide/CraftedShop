package com.snowgears.shop.util;

import com.snowgears.shop.Shop;
import com.snowgears.shop.shop.ShopType;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class OfflineTransactions {

    private UUID playerUUID;
    private long lastPlayed;
    private boolean isCalculating;
    private int numTransactions;
    private double totalProfit;
    private double totalSpent;
    private Map<ItemStack, Integer> itemsBought;
    private Map<ItemStack, Integer> itemsSold;

    private List<String> txStrings = new ArrayList<>();

    // Sign locations of the shops that had at least one logged transaction inside the offline window.
    // Written from the async database read, read from the main thread when rendering the login summary.
    private final Set<String> tradedShopKeys = ConcurrentHashMap.newKeySet();

    public OfflineTransactions(UUID playerUUID, long lastPlayed){
        this.playerUUID = playerUUID;
        this.lastPlayed = lastPlayed;
        calculate();
    }

    public void addTx(Location location, ShopType transactionType, double price, OfflinePlayer purchaser, int amount, ItemStack itemSold, ItemStack barterItem) {
        // load message and perform initial formatting
        String formattedMessage = ShopMessage.getMessageFromOrders(transactionType, "owner", price, amount);
        // Add rest of the formatting
        PlaceholderContext context = new PlaceholderContext();
        context.setOfflinePlayer(purchaser);
        context.setItem(itemSold);
        context.setBarterItem(barterItem);
        context.setLocation(location);
        formattedMessage = ShopMessage.format("• " + formattedMessage, context).toLegacyText();
        txStrings.add(formattedMessage);
    }

    /**
     * Records that a shop at this sign location had at least one logged transaction inside the
     * offline window. Called from the async database read.
     */
    public void addTradedShop(String worldName, int x, int y, int z) {
        if (worldName == null || worldName.isEmpty()) return;
        tradedShopKeys.add(shopKey(worldName, x, y, z));
    }

    /** True if the shop with this sign location traded during the offline window. */
    public boolean tradedWhileOffline(Location signLocation) {
        if (signLocation == null || signLocation.getWorld() == null) return false;
        return tradedShopKeys.contains(shopKey(signLocation.getWorld().getName(),
                signLocation.getBlockX(), signLocation.getBlockY(), signLocation.getBlockZ()));
    }

    // Key by world NAME, never a resolved World object: the logged world may no longer exist, and
    // Location.equals compares yaw/pitch as well as coordinates.
    private static String shopKey(String worldName, int x, int y, int z) {
        return worldName + "_" + x + "_" + y + "_" + z;
    }

    public String getTransactionsLore(){
        return String.join("\n", txStrings);
    }

    private void calculate(){
        isCalculating = true;
        Shop.getPlugin().getLogHandler().calculateOfflineTransactions(this);
    }

    public UUID getPlayerUUID(){
        return playerUUID;
    }

    public long getLastPlayed(){
        return lastPlayed;
    }

    public boolean isCalculating(){
        return isCalculating;
    }
    public void setIsCalculating(boolean isCalculating){
        this.isCalculating = isCalculating;
    }
    public int getNumTransactions(){
        return numTransactions;
    }
    public void setNumTransactions(int numTransactions){
        this.numTransactions = numTransactions;
    }
    public double getTotalProfit(){
        return totalProfit;
    }
    public void setTotalProfit(double totalProfit){
        this.totalProfit = totalProfit;
    }
    public double getTotalSpent(){
        return totalSpent;
    }
    public void setTotalSpent(double totalSpent){
        this.totalSpent = totalSpent;
    }
    public Map<ItemStack, Integer> getItemsBought(){
        return itemsBought;
    }
    public void setItemsBought(Map<ItemStack, Integer> itemsBought){
        this.itemsBought = itemsBought;
    }
    public Map<ItemStack, Integer> getItemsSold(){
        return itemsSold;
    }
    public void setItemsSold(Map<ItemStack, Integer> itemsSold){
        this.itemsSold = itemsSold;
    }
}
