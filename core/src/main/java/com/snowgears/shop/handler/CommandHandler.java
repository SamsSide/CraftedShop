package com.snowgears.shop.handler;

import com.snowgears.shop.Shop;
import com.snowgears.shop.gui.HomeWindow;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.util.CurrencyType;
import com.snowgears.shop.util.ItemListType;
import com.snowgears.shop.util.PlayerNameCache;
import com.snowgears.shop.util.PlayerSettings;
import com.snowgears.shop.util.ShopMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.defaults.BukkitCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.StringUtil;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class CommandHandler extends BukkitCommand {

    private Shop plugin;

    public CommandHandler(Shop instance, String permission, String name, String description, String usageMessage, List<String> aliases) {
        super(name, description, usageMessage, aliases);
        this.setPermission(permission);
        plugin = instance;
        try {
            register();
        } catch (Exception e){
            e.printStackTrace();
        }
    }

    private void sendCommandMessage(String subType, Player player) {
        ShopMessage.sendMessage("command", subType, player, null);
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                Player player = (Player) sender;

                if(plugin.useGUI()) {
                    //always a fresh Home window through setWindow(): never re-open a live inventory onto itself
                    plugin.getGuiHandler().setWindow(player, new HomeWindow(player.getUniqueId()));
                }
                else {
                    //these are commands all players have access to
                    sendCommandMessage("list", player);
                    sendCommandMessage("currency", player);
                    if(plugin.getGuiHandler().canUseSearch(player)){
                        sendCommandMessage("search", player);
                    }
                    if(canUseTrust(player)){
                        sendCommandMessage("trust", player);
                        sendCommandMessage("untrust", player);
                        sendCommandMessage("trusted", player);
                    }

                    //these are commands only operators have access to
                    if (player.hasPermission("shop.operator") || player.isOp()) {
                        sendCommandMessage("setcurrency", player);
                        sendCommandMessage("setgamble", player);
                        sendCommandMessage("itemrefresh", player);
                        if(plugin.getItemListType() != ItemListType.NONE){
                            sendCommandMessage("itemlist", player);
                        }
                        sendCommandMessage("reload", player);
                    }
                }
            }
            //these are commands that can be executed from the console
            else{
                sender.sendMessage("/"+this.getName()+" list - list all shops on server");
                sender.sendMessage("/"+this.getName()+" currency - information about currency being used on server");
                sender.sendMessage("/"+this.getName()+" item refresh - refresh display items on all shops");
                sender.sendMessage("/"+this.getName()+" reload - reload Shop plugin");
            }
        } else if (args[0].equalsIgnoreCase("search")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("[Shop] This command can only be run as a player.");
                return true;
            }
            Player player = (Player) sender;
            if (!plugin.getGuiHandler().canUseSearch(player)) {
                sendCommandMessage("not_authorized", player);
                return true;
            }
            if (args.length == 1) {
                //no keyword given: open the anvil text input
                plugin.getGuiHandler().openAnvilSearch(player, null);
            } else {
                //inline keyword given: skip the anvil and open results directly
                String keyword = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                plugin.getGuiHandler().openSearchResults(player, keyword, null);
            }
        } else if (args[0].equalsIgnoreCase("history")) {
            handleHistoryCommand(sender, args);
        } else if (args[0].equalsIgnoreCase("trust") || args[0].equalsIgnoreCase("untrust") || args[0].equalsIgnoreCase("trusted")) {
            handleTrustCommand(sender, args);
        } else if (args.length == 1) {
            if (args[0].equalsIgnoreCase("list")) {
                if (sender instanceof Player) {
                    Player player = (Player)sender;
                    sendCommandMessage("list_output_total", player);
                    if(plugin.usePerms())
                        sendCommandMessage("list_output_perms", player);
                    else
                        sendCommandMessage("list_output_noperms", player);
                }
                else
                    sender.sendMessage("[Shop] There are " + plugin.getShopHandler().getNumberOfShops() + " shops registered on the server.");
            }
            else if (args[0].equalsIgnoreCase("reload")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && !player.hasPermission("shop.operator")) || (!plugin.usePerms() && !player.isOp())) {
                        sendCommandMessage("not_authorized", player);
                        return true;
                    }
                    plugin.reload();
                    sendCommandMessage("reload_output", player);
                } else {
                    plugin.reload();
                    sender.sendMessage("[Shop] Reloaded plugin.");
                }

                for(Player p : Bukkit.getOnlinePlayers()){
                    if(p != null){
                        p.closeInventory();
                    }
                }
                plugin.getShopHandler().removeLegacyDisplays();

            }
            else if (args[0].equalsIgnoreCase("currency")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && player.hasPermission("shop.operator")) || player.isOp()) {

                        sendCommandMessage("currency_output", player);
                        sendCommandMessage("currency_output_tip", player);
                        return true;
                    }
                } else {
                    sender.sendMessage("The server is using "+plugin.getCurrencyName()+" as currency.");
                }
            }
            else if (args[0].equalsIgnoreCase("setcurrency")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && player.hasPermission("shop.operator")) || player.isOp()) {
                        if(plugin.getCurrencyType() != CurrencyType.ITEM){
                            sendCommandMessage("error_novault", player);
                            return true;
                        }
                        else{
                            ItemStack handItem = player.getInventory().getItemInMainHand();
                            if(handItem == null || handItem.getType() == Material.AIR){
                                sendCommandMessage("error_nohand", player);
                                return true;
                            }
                            handItem.setAmount(1);
                            plugin.setItemCurrency(handItem);
                            sendCommandMessage("setcurrency_output", player);
                        }
                        return true;
                    }
                } else {
                    sender.sendMessage("The server is using "+plugin.getItemNameUtil().getName(plugin.getItemCurrency()).toPlainText()+" as currency.");
                }
            }
            else if(args[0].equalsIgnoreCase("setgamble")){
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && !player.hasPermission("shop.operator")) || (!plugin.usePerms() && !player.isOp())) {
                        sendCommandMessage("not_authorized", player);
                        return true;
                    }
                    if(player.getInventory().getItemInMainHand() != null && player.getInventory().getItemInMainHand().getType() != Material.AIR)
                        plugin.setGambleDisplayItem(player.getInventory().getItemInMainHand());
                    else {
                        sendCommandMessage("error_nohand", player);
                        return true;
                    }
                }
            }
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("item") && args[1].equalsIgnoreCase("refresh")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && !player.hasPermission("shop.operator")) || (!plugin.usePerms() && !player.isOp())) {
                        sendCommandMessage("not_authorized", player);
                        return true;
                    }
                    plugin.getShopHandler().removeLegacyDisplays();
                    sendCommandMessage("itemrefresh_output", player);
                } else {
                    plugin.getShopHandler().removeLegacyDisplays();
                    sender.sendMessage("[Shop] The display items on all of the shops have been refreshed.");
                }
            }
            else if (args[0].equalsIgnoreCase("itemlist")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if ((plugin.usePerms() && !player.hasPermission("shop.operator")) || (!plugin.usePerms() && !player.isOp())) {
                        sendCommandMessage("not_authorized", player);
                        return true;
                    }
                    if(args[1].equalsIgnoreCase("add")){
                        plugin.getShopHandler().addInventoryToItemList(player.getInventory());
                        sendCommandMessage("itemlist_add", player);
                    }
                    else if(args[1].equalsIgnoreCase("remove")){
                        plugin.getShopHandler().removeInventoryFromItemList(player.getInventory());
                        sendCommandMessage("itemlist_remove", player);
                    }
                } else {
                    sender.sendMessage("[Shop] This command can only be run as a player.");
                }
            }
            else if (args[0].equalsIgnoreCase("notify")) {
                if (sender instanceof Player) {
                    Player player = (Player) sender;
                    if(args[1].equalsIgnoreCase("user")) {
                        toggleOptionAndNotifyPlayer(player, PlayerSettings.Option.NOTIFICATION_SALE_USER);
                    }
                    else if(args[1].equalsIgnoreCase("owner")) {
                        toggleOptionAndNotifyPlayer(player, PlayerSettings.Option.NOTIFICATION_SALE_OWNER);
                    }
                    else if(args[1].equalsIgnoreCase("stock")) {
                        toggleOptionAndNotifyPlayer(player, PlayerSettings.Option.NOTIFICATION_STOCK);
                    }
                } else {
                    sender.sendMessage("[Shop] This command can only be run as a player.");
                }
            }
        }
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) throws IllegalArgumentException {
        List<String> results = new ArrayList<>();
        if (args.length == 0) {
            results.add(this.getName());
        }
        else if (args.length == 1) {
            results.add("list");
            results.add("currency");

            boolean showOperatorCommands = false;
            if(sender instanceof Player){
                Player player = (Player)sender;

                if(Shop.getPlugin().getGuiHandler().canUseSearch(player)) {
                    results.add("search");
                }

                if(canUseHistory(player)) {
                    results.add("history");
                }

                if(canUseTrust(player)) {
                    results.add("trust");
                    results.add("untrust");
                    results.add("trusted");
                }

                if(player.hasPermission("shop.operator") || player.isOp()) {
                    showOperatorCommands = true;
                }
            }
            else{
                showOperatorCommands = true;
                results.add("history");
            }

            if(showOperatorCommands){
                results.add("setcurrency");
                results.add("setgamble");
                results.add("item");
                results.add("notify");
                if(Shop.getPlugin().getItemListType() != ItemListType.NONE){
                    results.add("itemlist");
                }
                results.add("reload");
            }
            return sortedResults(args[0], results);
        }
        else if (args.length == 2) {
            if(args[0].equalsIgnoreCase("notify")){
                results.add("user");
                results.add("owner");
                results.add("stock");
            }
            else if(args[0].equalsIgnoreCase("history")){
                if(canUseHistory(sender)){
                    for(Player onlinePlayer : Bukkit.getOnlinePlayers()){
                        results.add(onlinePlayer.getName());
                    }
                }
                return sortedResults(args[1], results);
            }
            else if(args[0].equalsIgnoreCase("trust")){
                if(sender instanceof Player && canUseTrust((Player) sender)){
                    for(Player onlinePlayer : Bukkit.getOnlinePlayers()){
                        if(!onlinePlayer.getUniqueId().equals(((Player) sender).getUniqueId())){
                            results.add(onlinePlayer.getName());
                        }
                    }
                }
                return sortedResults(args[1], results);
            }
            else if(args[0].equalsIgnoreCase("untrust")){
                if(sender instanceof Player && canUseTrust((Player) sender)){
                    PlayerSettings settings = plugin.getGuiHandler().getPlayerSettings(((Player) sender).getUniqueId());
                    for(UUID trustedUUID : settings.getTrusted()){
                        results.add(PlayerNameCache.getName(trustedUUID));
                    }
                }
                return sortedResults(args[1], results);
            }

            boolean showOperatorCommands = false;
            if(sender instanceof Player){
                Player player = (Player)sender;

                if(player.hasPermission("shop.operator") || player.isOp()) {
                    showOperatorCommands = true;
                }
            }
            else{
                showOperatorCommands = true;
            }

            if(showOperatorCommands){
                if(Shop.getPlugin().getItemListType() != ItemListType.NONE){
                    if(args[0].equalsIgnoreCase("itemlist")) {
                        results.add("add");
                        results.add("remove");
                    }
                }
                if(args[0].equalsIgnoreCase("item")) {
                    results.add("refresh");
                }
            }
            return sortedResults(args[1], results);
        }
        return results;
    }

    /**
     * Checks whether a sender may use the /shop history commands.
     * Console is always allowed; players need the shop.history node (default: OP).
     */
    private boolean canUseHistory(CommandSender sender) {
        if (!(sender instanceof Player)) {
            return true;
        }
        Player player = (Player) sender;
        if (plugin.usePerms()) {
            return player.hasPermission("shop.history");
        }
        return player.isOp();
    }

    private void sendHistoryMessage(String subKey, CommandSender sender) {
        String message = ShopMessage.getUnformattedMessage("history", subKey);
        if (message == null || message.isEmpty()) {
            return;
        }
        if (sender instanceof Player) {
            ShopMessage.sendMessage(message, (Player) sender);
        } else {
            sender.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', message));
        }
    }

    private int parseHistoryPage(String pageArg) {
        try {
            return Math.max(1, Integer.parseInt(pageArg));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private void handleHistoryCommand(CommandSender sender, String[] args) {
        if (!canUseHistory(sender)) {
            sendCommandMessage("not_authorized", (Player) sender);
            return;
        }

        // /shop history - show the history of the shop the player is looking at
        if (args.length == 1) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("[Shop] This command can only be run as a player.");
                return;
            }
            Player player = (Player) sender;

            AbstractShop shop = null;
            RayTraceResult rayTrace = player.rayTraceBlocks(6);
            if (rayTrace != null && rayTrace.getHitBlock() != null) {
                Block hitBlock = rayTrace.getHitBlock();
                if (hitBlock.getBlockData() instanceof WallSign) {
                    shop = plugin.getShopHandler().getShop(hitBlock.getLocation());
                } else if (plugin.getShopHandler().isChest(hitBlock)) {
                    shop = plugin.getShopHandler().getShopByChest(hitBlock);
                }
            }

            if (shop == null || shop.getId() == null) {
                sendHistoryMessage("notLookingAtShop", sender);
                return;
            }

            plugin.getLogHandler().queryHistoryByShop(sender, shop.getId(), shop.getOwnerName() + "'s shop", 1);
            return;
        }

        // /shop history shop <shopUuid> [page] - paged continuation of the look-at variant
        if (args[1].equalsIgnoreCase("shop")) {
            if (args.length < 3) {
                sendHistoryMessage("invalidShopUuid", sender);
                return;
            }
            UUID shopUUID;
            try {
                shopUUID = UUID.fromString(args[2]);
            } catch (IllegalArgumentException e) {
                sendHistoryMessage("invalidShopUuid", sender);
                return;
            }
            int page = args.length >= 4 ? parseHistoryPage(args[3]) : 1;

            //if the shop is still loaded, use a friendly label; deleted shops fall back to the uuid
            AbstractShop shop = plugin.getShopHandler().getShopById(shopUUID);
            String label = shop != null ? shop.getOwnerName() + "'s shop" : "shop " + args[2];

            plugin.getLogHandler().queryHistoryByShop(sender, shopUUID, label, page);
            return;
        }

        // /shop history <player> [page]
        String targetName = args[1];
        OfflinePlayer target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            target = Bukkit.getOfflinePlayer(targetName);
        }
        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
            sendHistoryMessage("unknownPlayer", sender);
            return;
        }
        int page = args.length >= 3 ? parseHistoryPage(args[2]) : 1;
        String label = target.getName() != null ? target.getName() : targetName;

        plugin.getLogHandler().queryHistoryByPlayer(sender, target.getUniqueId(), label, page);
    }

    /**
     * Checks whether a player may use the /shop trust commands (shop.trust node, default: true).
     */
    private boolean canUseTrust(Player player) {
        return !plugin.usePerms() || player.hasPermission("shop.trust");
    }

    private void sendTrustMessage(String subKey, Player player, String targetName) {
        String message = ShopMessage.getUnformattedMessage("trust", subKey);
        if (message == null || message.isEmpty()) {
            return;
        }
        message = message.replace("[target]", targetName != null ? targetName : "?")
                .replace("[limit]", String.valueOf(plugin.getTrustLimit()));
        ShopMessage.sendMessage(message, player);
    }

    private void handleTrustCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("[Shop] This command can only be run as a player.");
            return;
        }
        Player player = (Player) sender;
        if (!canUseTrust(player)) {
            sendCommandMessage("not_authorized", player);
            return;
        }

        PlayerSettings settings = plugin.getGuiHandler().getPlayerSettings(player.getUniqueId());

        // /shop trusted - list the sender's trusted players
        if (args[0].equalsIgnoreCase("trusted")) {
            List<UUID> trusted = settings.getTrusted();
            if (trusted.isEmpty()) {
                sendTrustMessage("listEmpty", player, null);
                return;
            }
            List<String> names = new ArrayList<>();
            for (UUID trustedUUID : trusted) {
                names.add(PlayerNameCache.getName(trustedUUID));
            }
            String message = ShopMessage.getUnformattedMessage("trust", "listHeader");
            if (message != null && !message.isEmpty()) {
                ShopMessage.sendMessage(message.replace("[trusted list]", String.join(", ", names)), player);
            }
            return;
        }

        // /shop trust <player> and /shop untrust <player> both need a target
        if (args.length < 2) {
            sendCommandMessage(args[0].equalsIgnoreCase("trust") ? "trust" : "untrust", player);
            return;
        }

        String targetName = args[1];
        OfflinePlayer target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            target = Bukkit.getOfflinePlayer(targetName);
        }
        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
            sendTrustMessage("unknownPlayer", player, targetName);
            return;
        }
        String resolvedName = target.getName() != null ? target.getName() : targetName;

        if (args[0].equalsIgnoreCase("trust")) {
            if (target.getUniqueId().equals(player.getUniqueId())) {
                sendTrustMessage("selfTrust", player, resolvedName);
                return;
            }
            if (settings.isTrusted(target.getUniqueId())) {
                sendTrustMessage("alreadyTrusted", player, resolvedName);
                return;
            }
            int trustLimit = plugin.getTrustLimit();
            if (trustLimit > 0 && settings.getTrusted().size() >= trustLimit) {
                sendTrustMessage("limitReached", player, resolvedName);
                return;
            }
            settings.addTrusted(target.getUniqueId());
            sendTrustMessage("trusted", player, resolvedName);
        } else {
            if (!settings.removeTrusted(target.getUniqueId())) {
                sendTrustMessage("notTrusted", player, resolvedName);
                return;
            }
            sendTrustMessage("untrusted", player, resolvedName);
        }
    }

    private void toggleOptionAndNotifyPlayer(Player player, PlayerSettings.Option option) {
        Shop.getPlugin().getGuiHandler().toggleNotificationSetting(player, option);

        switch (option) {
            case NOTIFICATION_SALE_USER:
                sendCommandMessage("notify_user", player);
                break;
            case NOTIFICATION_SALE_OWNER:
                sendCommandMessage("notify_owner", player);
                break;
            case NOTIFICATION_STOCK:
                sendCommandMessage("notify_stock", player);
                break;
        }
    }

    private void register()
            throws ReflectiveOperationException {
        final Field bukkitCommandMap = Bukkit.getServer().getClass().getDeclaredField("commandMap");
        bukkitCommandMap.setAccessible(true);

        CommandMap commandMap = (CommandMap) bukkitCommandMap.get(Bukkit.getServer());
        commandMap.register(this.getName(), this);
    }

    // Sorts possible results to provide true tab auto complete based off of what is already typed.
    public List <String> sortedResults(String arg, List<String> results) {
        final List < String > completions = new ArrayList < > ();
        StringUtil.copyPartialMatches(arg, results, completions);
        Collections.sort(completions);
        results.clear();
        for (String s: completions) {
            results.add(s);
        }
        return results;
    }
}
