package com.snowgears.shop.util;

import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

/**
 * Immutable, config-backed holder for the GUI menu click sound (config.yml {@code gui.click-sound}).
 *
 * <p>Resolves the configured Bukkit {@link Sound} once at load time. An invalid sound name is logged a single
 * time and the sound is disabled rather than throwing on every click.</p>
 */
public final class GuiClickSound {

    private final boolean enabled;
    private final Sound sound;
    private final float volume;
    private final float pitch;

    private GuiClickSound(boolean enabled, Sound sound, float volume, float pitch){
        this.enabled = enabled;
        this.sound = sound;
        this.volume = volume;
        this.pitch = pitch;
    }

    /**
     * Builds a click-sound holder from the {@code gui.click-sound} config section.
     * Falls back to a disabled holder when the section is missing or the sound name is invalid.
     */
    public static GuiClickSound fromConfig(ConfigurationSection section, Logger logger){
        if(section == null)
            return new GuiClickSound(false, null, 0f, 0f);

        boolean enabled = section.getBoolean("enabled", true);
        float volume = (float) section.getDouble("volume", 0.6);
        float pitch = (float) section.getDouble("pitch", 1.4);
        String soundName = section.getString("sound", "UI_BUTTON_CLICK");

        Sound sound = null;
        if(enabled){
            try {
                sound = Sound.valueOf(soundName.toUpperCase());
            } catch (IllegalArgumentException | NullPointerException e){
                if(logger != null)
                    logger.warning("Invalid gui.click-sound.sound '" + soundName
                            + "' in config.yml; disabling the menu click sound.");
                enabled = false;
            }
        }
        return new GuiClickSound(enabled && sound != null, sound, volume, pitch);
    }

    /** Plays the configured click sound to the player, or does nothing when disabled/unresolved. */
    public void play(Player player){
        if(!enabled || sound == null || player == null)
            return;
        player.playSound(player.getLocation(), sound, volume, pitch);
    }

    public boolean isEnabled(){
        return enabled;
    }
}
