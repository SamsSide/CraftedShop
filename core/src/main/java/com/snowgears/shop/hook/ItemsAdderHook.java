package com.snowgears.shop.hook;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.logging.Level;

/**
 * Soft hook into ItemsAdder for custom GUI icons.
 *
 * <p>ItemsAdder's API is plain Bukkit-facing (no NMS), but to keep this fork completely self-contained and
 * guaranteed to build without a network-fetched provided dependency, the hook resolves the
 * {@code dev.lone.itemsadder.api.CustomStack} API purely through reflection. If ItemsAdder is not installed
 * (or its API changes), every call falls back cleanly to {@code null} and the icon loader uses the vanilla
 * {@code fallback:} material instead. No hard class references, so the plugin loads fully on servers without
 * ItemsAdder.</p>
 */
public class ItemsAdderHook {

    public static final String PLUGIN_NAME = "ItemsAdder";
    private static final String CUSTOM_STACK_CLASS = "dev.lone.itemsadder.api.CustomStack";

    // Resolved lazily on first use, then cached. `resolved` guards against repeatedly re-resolving on failure.
    private static boolean resolved = false;
    private static Method getInstanceMethod;   // static CustomStack getInstance(String namespacedId)
    private static Method getItemStackMethod;  // ItemStack getItemStack()
    private static boolean reflectionWarned = false;

    private ItemsAdderHook() {
    }

    /** @return true only when the ItemsAdder plugin is present and enabled on this server. */
    public static boolean isEnabled() {
        return Bukkit.getPluginManager().isPluginEnabled(PLUGIN_NAME);
    }

    /**
     * Resolves an ItemsAdder namespaced id (e.g. {@code _iainternal:icon_search}) to a real ItemStack.
     *
     * @param namespacedId the ItemsAdder id
     * @return a clone of the resolved custom item, or {@code null} if ItemsAdder is absent, the id is unknown,
     *         or the API cannot be reached.
     */
    public static ItemStack getCustomItem(String namespacedId) {
        if (namespacedId == null || namespacedId.isEmpty())
            return null;
        if (!isEnabled())
            return null;
        if (!ensureReflection())
            return null;

        try {
            Object customStack = getInstanceMethod.invoke(null, namespacedId);
            if (customStack == null)
                return null; //unknown id
            Object item = getItemStackMethod.invoke(customStack);
            if (item instanceof ItemStack itemStack)
                return itemStack.clone();
        } catch (Throwable t) {
            //never let a hook failure crash icon loading - log once and fall back
            if (!reflectionWarned) {
                Bukkit.getLogger().log(Level.WARNING,
                        "[Shop] Failed to resolve ItemsAdder item '" + namespacedId + "': " + t.getMessage());
                reflectionWarned = true;
            }
        }
        return null;
    }

    /** Lazily resolves the reflective CustomStack API handles. @return true when both handles are available. */
    private static boolean ensureReflection() {
        if (resolved)
            return getInstanceMethod != null && getItemStackMethod != null;
        resolved = true;
        try {
            Class<?> customStackClass = Class.forName(CUSTOM_STACK_CLASS);
            getInstanceMethod = customStackClass.getMethod("getInstance", String.class);
            getItemStackMethod = customStackClass.getMethod("getItemStack");
            return true;
        } catch (Throwable t) {
            if (!reflectionWarned) {
                Bukkit.getLogger().log(Level.WARNING,
                        "[Shop] ItemsAdder is present but its CustomStack API could not be resolved; "
                                + "falling back to vanilla icon materials. (" + t.getMessage() + ")");
                reflectionWarned = true;
            }
            getInstanceMethod = null;
            getItemStackMethod = null;
            return false;
        }
    }

    /** Clears the cached reflection + warning state so {@code /shop reload} re-resolves the API afresh. */
    public static void resetCache() {
        resolved = false;
        getInstanceMethod = null;
        getItemStackMethod = null;
        reflectionWarned = false;
    }
}
