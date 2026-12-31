package dev.paperstream.murder.config;

import dev.paperstream.murder.util.Items;
import dev.paperstream.murder.util.Tags;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Map;

public final class ItemService {

    private final ConfigManager configs;

    public ItemService(ConfigManager configs) {
        this.configs = configs;
    }

    public ConfigurationSection section(String path) {
        return configs.items().getConfigurationSection(path);
    }

    public int slot(String path, int def) {
        ConfigurationSection section = section(path);
        return section == null ? def : section.getInt("slot", def);
    }

    public ItemStack build(String path, Material fallback) {
        return build(path, fallback, Map.of());
    }

    public ItemStack build(String path, Material fallback, Map<String, String> placeholders) {
        return Items.fromSection(section(path), fallback, placeholders);
    }

    public ItemStack knife(Material skin) {
        ItemStack stack = build("knife", Material.IRON_SWORD);
        if (skin != null) {
            stack.setType(skin);
        }
        attackSpeed(stack, configs.settings().getDouble(null, "knife.attack-speed", 24D));
        return Tags.tag(stack, Tags.ROLE_ITEM, "knife");
    }

    private static void attackSpeed(ItemStack stack, double speed) {
        // Vor 1.21.2 hieß das Attribut noch generic.attack_speed
        Attribute attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("attack_speed"));
        if (attribute == null) {
            attribute = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.attack_speed"));
        }
        ItemMeta meta = stack.getItemMeta();
        if (attribute == null || meta == null || speed <= 0) {
            return;
        }
        meta.addAttributeModifier(attribute, new AttributeModifier(new NamespacedKey("murdermystery", "knife_speed"),
                speed - 4D, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        stack.setItemMeta(meta);
    }

    public ItemStack bow(Material skin) {
        ItemStack stack = build("bow", Material.BOW);
        if (skin != null) {
            stack.setType(skin);
        }
        return Tags.tag(stack, Tags.ROLE_ITEM, "bow");
    }

    public ItemStack arrow() {
        return build("arrow", Material.ARROW);
    }

    public ItemStack wand() {
        return Tags.tag(build("wand", Material.GOLDEN_AXE), Tags.WAND, "1");
    }
}
