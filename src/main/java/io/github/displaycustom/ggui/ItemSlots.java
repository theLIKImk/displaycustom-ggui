package io.github.displaycustom.ggui;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

final class ItemSlots {
    private final GguiPlugin plugin;
    private final Player player;
    private final NamespacedKey[] keys;
    private final ItemStack[] stacks;
    private final boolean[] unreadable;

    ItemSlots(GguiPlugin plugin, Player player, String form, String control, int size) {
        this.plugin = plugin;
        this.player = player;
        keys = new NamespacedKey[size];
        stacks = new ItemStack[size];
        unreadable = new boolean[size];
        var data = player.getPersistentDataContainer();
        for (int i = 0; i < size; i++) {
            var key = new NamespacedKey(plugin, "grid/" + form.replace(':', '/') + "/" + control + "/" + i);
            keys[i] = key;
            try {
                byte[] bytes = data.get(key, PersistentDataType.BYTE_ARRAY);
                if (bytes != null) stacks[i] = ItemStack.deserializeBytes(bytes);
            } catch (RuntimeException error) {
                unreadable[i] = true;
                plugin.getLogger().warning("物品格读取失败 " + player.getUniqueId() + " " + key + " " + error.getMessage());
            }
        }
    }

    ItemStack item(int slot) {
        return stacks[slot];
    }

    boolean unreadable(int slot) {
        return unreadable[slot];
    }

    boolean exchange(int slot) {
        if (unreadable[slot]) {
            player.sendMessage(net.kyori.adventure.text.Component.text("该物品格的数据暂时无法读取。"));
            return false;
        }
        var inventory = player.getInventory();
        ItemStack hand = inventory.getItemInMainHand().clone();
        ItemStack stored = stacks[slot];
        if (hand.isEmpty() && (stored == null || stored.isEmpty())) return false;
        var data = player.getPersistentDataContainer();
        NamespacedKey key = keys[slot];
        byte[] before = data.get(key, PersistentDataType.BYTE_ARRAY);
        try {
            if (hand.isEmpty()) data.remove(key);
            else data.set(key, PersistentDataType.BYTE_ARRAY, hand.serializeAsBytes());
            inventory.setItemInMainHand(stored == null ? ItemStack.empty() : stored.clone());
        } catch (RuntimeException error) {
            if (before == null) data.remove(key);
            else data.set(key, PersistentDataType.BYTE_ARRAY, before);
            plugin.getLogger().warning("物品格交换失败 " + player.getUniqueId() + " " + key + " " + error.getMessage());
            player.sendMessage(net.kyori.adventure.text.Component.text("物品交换失败。"));
            return false;
        }
        stacks[slot] = hand.isEmpty() ? null : hand.clone();
        return true;
    }
}
