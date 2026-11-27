package dev.aponder.schemfoundry.config;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * messages.yml backed MiniMessage templates, rendered to legacy section-sign text so the same code works on Spigot
 * (no Adventure) and Paper. MiniMessage is bundled and relocated inside the plugin jar. Placeholder values are
 * inserted unparsed, so player-controlled text can never inject formatting or click events.
 */
public final class Messages {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character(LegacyComponentSerializer.SECTION_CHAR).hexColors().useUnusualXRepeatedCharacterHexFormat()
            .build();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    /** Prefix for item names/lore: an explicit reset turns off Minecraft's default italic for custom names. */
    private static final String ITEM_RESET = "§r";

    private final YamlConfiguration messages;
    private final YamlConfiguration defaults;

    public Messages(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        this.messages = YamlConfiguration.loadConfiguration(file);
        YamlConfiguration def = new YamlConfiguration();
        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in != null) {
                def = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (java.io.IOException ignored) {
            // defaults unavailable; keys fall back to the key name
        }
        this.defaults = def;
    }

    public String raw(String key) {
        String v = messages.getString(key);
        if (v == null) {
            v = defaults.getString(key);
        }
        return v == null ? "<red>" + key : v;
    }

    /** @param kv alternating placeholder names and values */
    public String get(String key, Object... kv) {
        return format(raw(key), kv);
    }

    /** Plain text without colours (for logs). */
    public String plain(String key, Object... kv) {
        return PLAIN.serialize(component(raw(key), kv));
    }

    /** Non-italic legacy text for item names and lore. */
    public String item(String key, Object... kv) {
        return ITEM_RESET + get(key, kv);
    }

    private static Component component(String template, Object... kv) {
        TagResolver.Builder b = TagResolver.builder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            b.resolver(Placeholder.unparsed(String.valueOf(kv[i]), String.valueOf(kv[i + 1])));
        }
        return MM.deserialize(template, b.build());
    }

    public static String format(String template, Object... kv) {
        return LEGACY.serialize(component(template, kv));
    }

    public static String plainFormat(String template, Object... kv) {
        return PLAIN.serialize(component(template, kv));
    }

    /** MiniMessage to non-italic legacy text, for configured item names and lore lines. */
    public static String itemText(String template) {
        return ITEM_RESET + format(template);
    }

    public static List<String> itemLines(List<String> templates) {
        List<String> out = new ArrayList<>(templates.size());
        for (String t : templates) {
            out.add(itemText(t));
        }
        return out;
    }

    public void send(CommandSender to, String key, Object... kv) {
        to.sendMessage(format(raw("prefix")) + get(key, kv));
    }

    public void actionBarText(Player to, String legacy) {
        to.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(legacy));
    }

    public void actionBar(Player to, String key, Object... kv) {
        to.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(get(key, kv)));
    }
}
