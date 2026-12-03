package io.github.haswellcore.api;

import com.google.common.annotations.Beta;
import io.github.haswellcore.nbt.HaswellCore_JsonToNBT;
import net.minecraft.nbt.NBTException;
import net.minecraft.nbt.NBTTagCompound;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

/**
 * Bukkit style collection of useful methods for both mods and plugins
 */
public final class HaswellCoreAPI {
    private HaswellCoreAPI() {
        // Seal
    }

    /**
     * Encodes a compound tag to modern SNBT format
     * @param tag nbt tag to encode
     * @return SNBT formatted representation of the tag
     */
    public static String NBTTagToSNBT(NBTTagCompound tag) {
        return tag.haswell_toString();
    }

    /**
     * Parses a modern SNBT back to a compound NBT tag
     * @param tagString SNBT tag to parse
     * @return parsed compound tag
     * @throws NBTException if unable to parse the SNBT
     */
    public static NBTTagCompound NBTTagFromSNBT(String tagString) throws NBTException{
        return HaswellCore_JsonToNBT.getTagFromJson(tagString);
    }

    // TODO: Actually put the forge bukkit api to work later on

    /**
     * WIP, injects a mod defined plugin into the plugin manager.
     * @param plugin mod plugin.
     */
    @Beta
    public static void registerModPlugin(Plugin plugin) {
        PluginManager pm = Bukkit.getServer().getPluginManager();
        pm.injectModPlugin(plugin);
        pm.enablePlugin(plugin);
    }

    // ---- HaswellCore (HC-05): stable Forge -> Bukkit bridges ----
    // Public contract for mods: these signatures must never change. All are null-safe and
    // throw nothing, so a mod can call them without reflection (which breaks on Java 9+).

    /**
     * Resolves the Bukkit {@link org.bukkit.World} for an NMS world via the patched
     * {@code World#getWorld()}. Unlike a name-based {@code Bukkit.getWorld(...)} lookup this
     * is correct even with {@code useWorldRealNames=false} and for custom dimensions.
     *
     * @param world the NMS world, may be null
     * @return the Bukkit world, or null if {@code world} is null or has no Bukkit handle
     *     (client-side worlds carry none)
     */
    public static org.bukkit.World toBukkitWorld(net.minecraft.world.World world) {
        return world == null ? null : world.getWorld();
    }

    /**
     * Resolves the Bukkit {@link org.bukkit.entity.Entity} for an NMS entity.
     *
     * @param entity the NMS entity, may be null
     * @return the Bukkit entity, or null if {@code entity} is null
     */
    public static org.bukkit.entity.Entity toBukkitEntity(net.minecraft.entity.Entity entity) {
        return entity == null ? null : entity.getBukkitEntity();
    }

    /**
     * Resolves the Bukkit {@link org.bukkit.entity.Player} for an NMS player.
     *
     * @param player the NMS player, may be null
     * @return the Bukkit player, or null if {@code player} is null or its Bukkit entity is
     *     not a player
     */
    public static org.bukkit.entity.Player toBukkitPlayer(net.minecraft.entity.player.EntityPlayer player) {
        if (player == null) {
            return null;
        }
        org.bukkit.entity.Entity bukkit = player.getBukkitEntity();
        return bukkit instanceof org.bukkit.entity.Player ? (org.bukkit.entity.Player) bukkit : null;
    }

    /**
     * Wraps an NMS item stack in its Bukkit mirror ({@code CraftItemStack}). The mirror shares
     * the underlying NMS data, so mutations are visible through both stacks.
     *
     * @param stack the NMS item stack, may be null
     * @return the Bukkit item stack mirror, or null if {@code stack} is null
     */
    public static org.bukkit.inventory.ItemStack toBukkitItemStack(net.minecraft.item.ItemStack stack) {
        return stack == null ? null : org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asCraftMirror(stack);
    }

    /**
     * @return true if the current thread is the server's primary (main) thread
     */
    public static boolean isPrimaryThread() {
        return Bukkit.isPrimaryThread();
    }
}
