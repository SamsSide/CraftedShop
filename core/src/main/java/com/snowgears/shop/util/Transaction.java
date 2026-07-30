package com.snowgears.shop.util;

import com.snowgears.shop.Shop;
import com.snowgears.shop.event.PlayerExchangeShopEvent;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.shop.ComboShop;
import com.snowgears.shop.shop.GambleShop;
import com.snowgears.shop.shop.ShopType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

public class Transaction {
    boolean TX_DEBUG_LOGGING = false;

    private Player player;
    private AbstractShop shop;
    private ShopType transactionType;

    private TransactionError error;

    // The buyer in the transaction
    private TransactionParty buyer;
    // The seller in the transaction
    private TransactionParty seller;

    // The original price of the transaction in currency (single qty)
    private double originalPrice;
    // The current price of the tx, might be a higher or lower quantity than originalPrice
    private double price;

    // The item that is being sold in the transaction
    private ItemStack itemBeingSold;
    // The original amount of the item being sold (single qty)
    private int originalAmountBeingSold;
    // The amount of the item being sold in the tx, might be a higher or lower quantity than originalAmountBeingSold
    private int amountBeingSold;

    public Transaction(Player player, AbstractShop shop, ShopType transactionType) {
        this.error = null;
        if (!TX_DEBUG_LOGGING) { TX_DEBUG_LOGGING = Shop.getPlugin().getDebug_transactionDebugLogs(); }

        this.player = player;
        this.shop = shop;
        this.transactionType = transactionType;

        this.price = shop.getPrice();
        this.itemBeingSold = shop.getItemStack();
        this.amountBeingSold = shop.getAmount();

        if (shop instanceof ComboShop) {
            // From players perspective, they are selling to the shop
            if (transactionType == ShopType.BUY) {
                this.buyer = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory());
                this.seller = new TransactionParty(true, false, player, player.getInventory());
                // Player is selling to shop, so shop pays the buy price
                this.price = ((ComboShop)shop).getPriceBuy();
            } 
            // From players perspective, they are buying from the shop
            else if (transactionType == ShopType.SELL) {
                this.buyer = new TransactionParty(true, false, player, player.getInventory());
                this.seller = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory());
                // Player is buying from shop, so player pays the sell price
                this.price = ((ComboShop)shop).getPriceSell();
            }
        }
        else if (transactionType == ShopType.GAMBLE) {
            this.buyer = new TransactionParty(true, false, player, player.getInventory());
            this.seller = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory());

            ((GambleShop)shop).setGambleItem();
            this.itemBeingSold = ((GambleShop) shop).getGambleItem();
            this.amountBeingSold = ((GambleShop) shop).getGambleItem().getAmount();
        }
        else if (shop.getType() == ShopType.BARTER) {
            // Player is buying from the shop!
            // The buyer is going to use an item for their currency/payment
            this.buyer = new TransactionParty(true, false, player, player.getInventory(), shop.getSecondaryItemStack());
            this.seller = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory(), shop.getSecondaryItemStack());
        }
        else if (transactionType == ShopType.BUY) {
            // Shop is buying from the player
            this.buyer = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory());
            this.seller = new TransactionParty(true, false, player, player.getInventory());
        }
        else if (transactionType == ShopType.SELL) {
            // Shop is selling to the player
            this.buyer = new TransactionParty(true, false, player, player.getInventory());
            this.seller = new TransactionParty(false, shop.isAdmin(), shop.getOwner(), shop.getInventory());
        }

        // Store the original values for the price/amount that comes from the shop directly
        // the price and amountBeingSold variables will change if there is a higher or lower qty being transacted
        // i.e. a partial sale, or a sale of a full stack of items
        this.originalPrice = this.price;
        this.originalAmountBeingSold = this.amountBeingSold;
    }

    public void negotiatePurchase() {
        this.negotiatePurchase(-1);
    }

    // Calculate the maximum amount the transaction can spend/purchase
    public void negotiatePurchase(int desiredAmount) {
        // Don't perform this processing if we are a gamble shop!
        if (shop.getType() == ShopType.GAMBLE) { return; }
        // Handle free transactions - test the price actually resolved for THIS side of the trade
        // (originalPrice), not shop.getPrice() (the raw buy price). A combo shop with buy=0, sell=100
        // resolves originalPrice=100 on the sell side, so it must not be treated as free.
        if (this.originalPrice == 0) {
            this.price = 0;
            this.amountBeingSold = this.shop.getAmount();
            return;
        }

        PriceNegotiator negotiator = new PriceNegotiator(
            TX_DEBUG_LOGGING, 
            this.originalPrice, 
            this.originalAmountBeingSold, 
            Shop.getPlugin().getAllowFractionalCurrency()
        );

        negotiator.negotiatePurchase(
                Shop.getPlugin().getAllowPartialSales(),
                this.buyer.getAvailableFunds(),
                this.seller.getInventoryQuantity(this.itemBeingSold),
                desiredAmount
        );

        this.amountBeingSold = negotiator.getAmountBeingSold();
        this.price = negotiator.getPrice();

        if (TX_DEBUG_LOGGING) {
            System.out.println("-* amountBeingSold: " + this.amountBeingSold);
            System.out.println("-* price: " + this.price);
            System.out.println("-* originalAmountBeingSold: " + this.originalAmountBeingSold);
            System.out.println("-* originalPrice: " + this.originalPrice);
        }
    }

    // Verify there are no errors with the transaction, note, you must run negotiatePurchase before verifying!
    // This public entry point fires the cancellable PlayerExchangeShopEvent exactly once per trade.
    public TransactionError verify() {
        return this.verify(true);
    }

    // Internal verification. execute() re-checks with fireExchangeEvent=false so the cancellable
    // PlayerExchangeShopEvent is never fired twice for a single successful transaction.
    private TransactionError verify(boolean fireExchangeEvent) {
        // Check if the transaction has already been cancelled
        if (this.error == TransactionError.CANCELLED) { return this.error; }

        // Don't process another transaction if there is one in progress!
        if (shop.isPerformingTransaction()) { return this.setError(TransactionError.CANCELLED); }

        // Check if the buyer has enough funds to pay for the tx
        if (this.buyer.getAvailableFunds() < this.price) {
            // Failed Verification: The buyer does not have enough funds to pay for the transaction!
            if (this.buyer.isPlayer()) {
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER);
            } else {
                // Failed Verification: The buyer does not have enough funds to pay for the transaction!
                shop.updateStock(); // Update sign to show out of stock in case we were out of sync and the shop showed as in-stock
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }
        }

        // Check if seller has enough items to sell
        if (this.seller.getInventoryQuantity(this.itemBeingSold) < this.amountBeingSold) {
            // Failed Verification: There was not enough items in the sellers inventory to cover the transaction
            if (this.seller.isPlayer()) {
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER);
            } else {
                shop.updateStock(); // Update sign to show out of stock in case we were out of sync and the shop showed as in-stock
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }
        }

        // Create the item being sold and set the amount we are selling in the tx
        ItemStack itemToBeAdded = this.itemBeingSold.clone();
        itemToBeAdded.setAmount(this.amountBeingSold);
        // Check if the buyer has inventory space to receive the item
        if (!this.buyer.hasRoomForItem(itemToBeAdded)) {
            // Failed Verification: The buyer does not have space to receive the item being bought
            if (this.buyer.isPlayer()) { return this.setError(TransactionError.INVENTORY_FULL_PLAYER); }
            else {  return this.setError(TransactionError.INVENTORY_FULL_SHOP); }
        }

        // Check if the seller can accept the payment amount, aka if they have space for a currency item to be place into their inventory
        if (!this.seller.canAcceptPayment(this.price)) {
            // Failed Verification: The buyer does not have space to receive the item being bought
            if (this.seller.isPlayer()) { return this.setError(TransactionError.INVENTORY_FULL_PLAYER); }
            else { return this.setError(TransactionError.INVENTORY_FULL_SHOP); }
        }

        // Check if the negotiation resulted in invalid values (-1, indicating insufficient inventory/funds)
        // This check comes after the specific checks above, so it handles cases where PriceNegotiator
        // determined the transaction was invalid for other reasons (e.g., partial sales restrictions)
        // Allow (price == 0) for "free" price transactions
        //
        // The negotiation could not produce a usable price/amount. Work out who is actually short
        // rather than always blaming the shop, which produced a bogus "shop is out of stock" message
        // for a buyer who simply could not afford a full order.
        if (this.price < 0 || this.amountBeingSold <= 0) {
            if (this.buyer.getAvailableFunds() < this.originalPrice) {
                if (this.buyer.isPlayer()) { return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER); }
                shop.updateStock();
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }
            if (this.seller.getInventoryQuantity(this.itemBeingSold) < this.originalAmountBeingSold) {
                if (this.seller.isPlayer()) { return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER); }
                shop.updateStock();
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }
            shop.updateStock();
            return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
        }

        // Check if any other plugins want to cancel the transaction.
        // Only fire the cancellable event during the verify phase (not again inside execute()) so hooks
        // see exactly one event per successful trade.
        if (fireExchangeEvent) {
            PlayerExchangeShopEvent e = new PlayerExchangeShopEvent(player, shop);
            Bukkit.getPluginManager().callEvent(e);
            if(e.isCancelled()) {
                if (TX_DEBUG_LOGGING) { System.out.println("!!! CANCELLED because of plugin hooking into shop!"); }
                return this.setError(TransactionError.CANCELLED);
            }
        }

        // There were no errors, so we are good to proceed!
        if (TX_DEBUG_LOGGING) { System.out.println("Transaction Verified Successfully!"); }
        return this.setError(TransactionError.NONE);
    }

    public TransactionError execute() {
        // Re-verify without re-firing the exchange event (the caller's verify() already fired it once).
        if (this.verify(false) != TransactionError.NONE) { return this.error; }

        // Perform the transaction, we are fully verified, so we can just directly run through the transaction
        ItemStack itemSold = this.itemBeingSold.clone();
        itemSold.setAmount(this.amountBeingSold);

        final boolean isGamble = (shop.getType() == ShopType.GAMBLE);

        // Engage the per-shop transaction lock for the whole swap so no concurrent transaction can
        // interleave. For gamble shops the lock is handed off to the display-cycle task (which clears
        // it later), so we must not release it here - releaseLock tracks that ownership.
        shop.setPerformingTransaction(true);
        boolean releaseLock = true;
        try {
            // Step 1: take payment from the buyer
            if (!this.buyer.deductFunds(this.price)) {
                if (this.buyer.isPlayer()) { return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER); }
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }

            // Step 2: pay the seller. On failure, roll back step 1 (refund the buyer).
            if (!this.seller.depositFunds(this.price)) {
                this.buyer.depositFunds(this.price);
                if (this.seller.isPlayer()) { return this.setError(TransactionError.INVENTORY_FULL_PLAYER); }
                return this.setError(TransactionError.INVENTORY_FULL_SHOP);
            }

            // Step 3: take the item from the seller. On failure, roll back the funds swap.
            if (!this.seller.deductItem(itemSold)) {
                this.seller.deductFunds(this.price); // reclaim what we just paid the seller
                this.buyer.depositFunds(this.price); // refund the buyer
                if (this.seller.isPlayer()) { return this.setError(TransactionError.INSUFFICIENT_FUNDS_PLAYER); }
                return this.setError(TransactionError.INSUFFICIENT_FUNDS_SHOP);
            }

            // Step 4: give the item to the buyer. On failure, roll back everything.
            if (!this.buyer.depositItem(itemSold)) {
                this.seller.depositItem(itemSold); // return the item to the seller
                this.seller.deductFunds(this.price); // reclaim what we paid the seller
                this.buyer.depositFunds(this.price); // refund the buyer
                if (this.buyer.isPlayer()) { return this.setError(TransactionError.INVENTORY_FULL_PLAYER); }
                return this.setError(TransactionError.INVENTORY_FULL_SHOP);
            }

            // Special handling for Gamble shops!
            if (isGamble) {
                // Cycle display to show won item. shuffleGambleItem holds the lock and schedules its own
                // release once the display cycle finishes, so don't release it in the finally below.
                if (shop instanceof GambleShop) {
                    ((GambleShop) shop).shuffleGambleItem(player);
                    releaseLock = false;
                }
                // Exit early
                return this.setError(TransactionError.NONE);
            }

            shop.updateStock();

            // Successful!
            return this.setError(TransactionError.NONE);
        } finally {
            if (releaseLock) { shop.setPerformingTransaction(false); }
        }
    }

    public Player getPlayer() {
        return player;
    }

    public AbstractShop getShop() {
        return shop;
    }

    public ShopType getType() {
        return transactionType;
    }

    public ItemStack getItemStack() {
        ItemStack item = this.itemBeingSold.clone();
        item.setAmount(this.amountBeingSold);
        return item;
    }

    public int getAmount() {
        return this.amountBeingSold;
    }

    public TransactionError getError(){
        return error;
    }

    public double getPrice(){
        return price;
    }

    // Gets a Map of both items in the transaction, for logging purposes
    public Map<ItemStack, Integer> getItems() {
        Map<ItemStack, Integer> items = new HashMap<>();
        items.put(this.itemBeingSold, this.amountBeingSold);
        if (shop.getSecondaryItemStack() != null) { items.put(shop.getSecondaryItemStack(), (int) this.price); }
        return items;
    }

    public TransactionError setError(TransactionError error){
        if (TX_DEBUG_LOGGING) { System.out.println("TX setError: TransactionError." + error.toString().toUpperCase()); }
        this.error = error;
        return this.error;
    }

    @Override
    public String toString() {
        return "Transaction{" +
                "type=" + transactionType +
                (price != originalPrice ? ", originalPrice=" + originalPrice : "") +
                (amountBeingSold != originalAmountBeingSold ? ", originalAmountBeingSold=" + originalAmountBeingSold : "") +
                ", price=" + price +
                ", amountBeingSold=" + amountBeingSold +
                ", itemBeingSold=" + itemBeingSold +
                ", buyer=" + buyer +
                ", seller=" + seller +
                ", player=" + player +
                ", shop=" + shop +
                '}';
    }
}
