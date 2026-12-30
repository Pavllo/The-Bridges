package com.mineplexbridges.localization;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.utilities.Formats;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.logging.Logger;

/** The only way text reaches a player. */
public final class MessageService {

    public static final List<String> LANGUAGES = List.of("hr", "en");

    private final ConfigManager config;
    private final Logger logger;
    private final Function<UUID, String> languageOf;
    private volatile Map<String, Map<String, List<String>>> texts = Map.of();
    private volatile BiFunction<Player, String, String> external = null;

    public MessageService(ConfigManager config, Logger logger, Function<UUID, String> languageOf) {
        this.config = config;
        this.logger = logger;
        this.languageOf = languageOf;
    }

    /** Lets PlaceholderAPI resolve %placeholders% written in the language files. */
    public void external(BiFunction<Player, String, String> resolver) {
        external = resolver;
    }

    public void load() throws IOException {
        Map<String, Map<String, List<String>>> loaded = new HashMap<>();
        for (String language : LANGUAGES) {
            String file = "lang_" + language + ".yml";
            YamlConfiguration yaml = config.yaml(file, true);
            Map<String, List<String>> map = new LinkedHashMap<>();
            flatten(yaml.getDefaults(), "", map);
            flatten(yaml, "", map);
            loaded.put(language, map);
        }
        texts = loaded;
        for (String language : LANGUAGES) {
            Set<String> missing = missing(language);
            if (!missing.isEmpty()) {
                logger.warning("lang_" + language + ".yml is missing " + missing.size() + " texts, the other language is used: " + missing.stream().limit(10).toList());
            }
        }
    }

    private static void flatten(ConfigurationSection section, String prefix, Map<String, List<String>> into) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            if (value instanceof ConfigurationSection child) {
                flatten(child, prefix + key + ".", into);
            } else if (value instanceof List<?> list) {
                into.put(prefix + key, list.stream().map(String::valueOf).toList());
            } else if (value != null) {
                into.put(prefix + key, List.of(String.valueOf(value)));
            }
        }
    }

    public Set<String> missing(String language) {
        Set<String> keys = new TreeSet<>();
        texts.values().forEach(map -> keys.addAll(map.keySet()));
        keys.removeAll(texts.get(language).keySet());
        return keys;
    }

    public boolean has(String key) {
        return texts.values().stream().anyMatch(map -> map.containsKey(key));
    }

    private List<String> template(String language, String key) {
        List<String> found = texts.getOrDefault(language, Map.of()).get(key);
        if (found != null) {
            return found;
        }
        for (String other : List.of(defaultLanguage(), "hr", "en")) {
            found = texts.getOrDefault(other, Map.of()).get(key);
            if (found != null) {
                return found;
            }
        }
        return List.of(key);
    }

    public String defaultLanguage() {
        String language = config.get().general().getString("general.default-language", "hr").toLowerCase(Locale.ROOT);
        return LANGUAGES.contains(language) ? language : "hr";
    }

    public String language(CommandSender viewer) {
        String language = viewer instanceof Player player ? languageOf.apply(player.getUniqueId()) : null;
        return language == null ? defaultLanguage() : language;
    }

    private Component value(Player viewer, String language, Object value) {
        return switch (value) {
            case Component component -> component;
            case Text text -> line(viewer, language, text.key(), text.args());
            case Long n -> Component.text(Formats.number(language, n));
            case Integer n -> Component.text(Formats.number(language, n));
            case null -> Component.text("-");
            default -> Component.text(value.toString());
        };
    }

    private Component line(Player viewer, String language, String key, Object... args) {
        return lines(viewer, language, key, args).stream().reduce((a, b) -> a.append(Component.newline()).append(b)).orElse(Component.empty());
    }

    private List<Component> lines(Player viewer, String language, String key, Object... args) {
        List<Component> result = new ArrayList<>();
        for (String raw : template(language, key)) {
            result.add(parse(viewer, language, raw, args));
        }
        return result;
    }

    private Component parse(Player viewer, String language, String raw, Object... args) {
        String text = raw;
        BiFunction<Player, String, String> placeholders = external;
        Map<String, Component> extra = new HashMap<>();
        if (placeholders != null && viewer != null && text.indexOf('%') >= 0) {
            var matcher = java.util.regex.Pattern.compile("%[A-Za-z0-9_.:-]+%").matcher(text);
            StringBuilder out = new StringBuilder();
            while (matcher.find()) {
                String name = "papi_" + (char) ('a' + extra.size() % 26);
                extra.put(name, net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(placeholders.apply(viewer, matcher.group())));
                matcher.appendReplacement(out, "{" + name + "}");
            }
            text = matcher.appendTail(out).toString();
        }
        return TemplateParser.parse(text, language, name -> {
            for (int i = 0; i + 1 < args.length; i += 2) {
                if (args[i].equals(name)) {
                    return value(viewer, language, args[i + 1]);
                }
            }
            if (name.equals("prefix")) {
                return TemplateParser.parse(template(language, "prefix").get(0), language, Map.of());
            }
            return extra.get(name);
        }, name -> {
            for (int i = 0; i + 1 < args.length; i += 2) {
                if (args[i].equals(name) && args[i + 1] instanceof Number number) {
                    return number.longValue();
                }
            }
            return null;
        });
    }

    public Component get(CommandSender viewer, String key, Object... args) {
        return line(viewer instanceof Player player ? player : null, language(viewer), key, args);
    }

    public List<Component> list(CommandSender viewer, String key, Object... args) {
        return lines(viewer instanceof Player player ? player : null, language(viewer), key, args);
    }

    /** Text in a fixed language, for holograms that exist once per language. */
    public Component in(String language, String key, Object... args) {
        return line(null, language, key, args);
    }

    /** Text without a viewer, for holograms and other things everybody sees. */
    public Component shared(String key, Object... args) {
        return line(null, defaultLanguage(), key, args);
    }

    public void send(CommandSender viewer, String key, Object... args) {
        list(viewer, key, args).forEach(viewer::sendMessage);
    }

    public void send(Collection<? extends CommandSender> viewers, String key, Object... args) {
        viewers.forEach(viewer -> send(viewer, key, args));
    }

    public void actionBar(Player player, String key, Object... args) {
        player.sendActionBar(get(player, key, args));
    }

    /** Shows {@code key.title} and {@code key.subtitle}. */
    public void title(Player player, String key, int staySeconds, Object... args) {
        title(player, player, key, staySeconds, args);
    }

    private void title(Audience audience, Player viewer, String key, int staySeconds, Object... args) {
        audience.showTitle(Title.title(get(viewer, key + ".title", args), get(viewer, key + ".subtitle", args),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(staySeconds), Duration.ofMillis(400))));
    }
}
