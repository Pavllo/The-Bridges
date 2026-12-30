package com.mineplexbridges.platform;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;

import java.util.Locale;

/** Applies and removes keyed attribute modifiers owned by the plugin. */
public final class AttributeResolver {

    private final String namespace;

    public AttributeResolver(String namespace) {
        this.namespace = namespace;
    }

    public Attribute find(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return key == null ? null : Registry.ATTRIBUTE.get(key);
    }

    /** Adds or replaces the modifier with this id. */
    public void apply(LivingEntity entity, String attribute, String id, double amount, boolean multiply) {
        Attribute type = find(attribute);
        AttributeInstance instance = type == null ? null : entity.getAttribute(type);
        if (instance == null) {
            return;
        }
        NamespacedKey key = new NamespacedKey(namespace, id);
        instance.removeModifier(key);
        instance.addTransientModifier(new AttributeModifier(key, amount, multiply ? AttributeModifier.Operation.ADD_SCALAR : AttributeModifier.Operation.ADD_NUMBER));
    }

    /** Removes every modifier this plugin added. */
    public void clear(LivingEntity entity) {
        for (Attribute attribute : Registry.ATTRIBUTE) {
            AttributeInstance instance = entity.getAttribute(attribute);
            if (instance != null) {
                instance.getModifiers().stream().filter(m -> m.getKey().getNamespace().equals(namespace)).toList().forEach(instance::removeModifier);
            }
        }
    }

    public double maxHealth(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attribute.MAX_HEALTH);
        return instance == null ? 20 : instance.getValue();
    }
}
