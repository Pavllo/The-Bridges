package com.mineplexbridges.localization;

import com.mineplexbridges.utilities.Plural;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a language file template into a component. Templates may mix ampersand codes and MiniMessage. Values are
 * inserted as finished components, never as text, so nothing a player types can become a tag or a colour code.
 */
public final class TemplateParser {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+)(?:\\|([^{}]*))?}");
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final String CODES = "0123456789abcdefklmnor";
    private static final String[] TAGS = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray", "blue", "green",
            "aqua", "red", "light_purple", "yellow", "white", "obfuscated", "bold", "strikethrough", "underlined", "italic", "reset"};

    private TemplateParser() {
    }

    /** Legacy colour codes also end bold and italic, which is why they reset first. */
    static String legacyToMini(String text) {
        String withHex = HEX.matcher(text).replaceAll("<reset><#$1>");
        StringBuilder out = new StringBuilder(withHex.length() + 32);
        for (int i = 0; i < withHex.length(); i++) {
            char c = withHex.charAt(i);
            int code = c == '&' && i + 1 < withHex.length() ? CODES.indexOf(Character.toLowerCase(withHex.charAt(i + 1))) : -1;
            if (code < 0) {
                out.append(c);
                continue;
            }
            if (code < 16) {
                out.append("<reset>");
            }
            out.append('<').append(TAGS[code]).append('>');
            i++;
        }
        return out.toString();
    }

    /**
     * @param language used for plural forms, written as {@code {amount|sekunda|sekunde|sekundi}}
     * @param values   returns the component for a name, or null if there is none
     * @param numbers  returns the amount used to choose a plural form
     */
    public static Component parse(String template, String language, Function<String, Component> values, Function<String, Long> numbers) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder prepared = new StringBuilder();
        TagResolver.Builder resolver = TagResolver.builder();
        int index = 0;
        while (matcher.find()) {
            String name = matcher.group(1);
            String replacement;
            if (matcher.group(2) != null) {
                Long amount = numbers.apply(name);
                replacement = amount == null ? matcher.group() : Plural.choose(language, amount, matcher.group(2));
            } else {
                Component value = values.apply(name);
                if (value == null) {
                    replacement = matcher.group();
                } else {
                    String tag = "v" + index++;
                    resolver.resolver(TagResolver.resolver(tag, Tag.selfClosingInserting(value)));
                    replacement = "<" + tag + ">";
                }
            }
            matcher.appendReplacement(prepared, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(prepared);
        return MINI.deserialize(legacyToMini(prepared.toString()), resolver.build());
    }

    public static Component noItalic(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static Component parse(String template, String language, Map<String, Component> values) {
        return parse(template, language, values::get, name -> null);
    }
}
