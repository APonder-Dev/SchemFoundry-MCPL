package dev.aponder.schemfoundry.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MessagesTest {
    @Test
    void placeholderValuesAreNotParsedAsMiniMessage() {
        String out = Messages.plainFormat("<red>Hello <name>", "name", "<click:run_command:'/op me'>x");
        assertEquals("Hello <click:run_command:'/op me'>x", out);
    }

    @Test
    void rendersLegacyColoursAndHex() {
        assertEquals("\u00a7cHi", Messages.format("<red>Hi"));
        String hex = Messages.format("<#12ab34>Hi");
        assertTrue(hex.startsWith("\u00a7x\u00a71\u00a72\u00a7a\u00a7b\u00a73\u00a74"), hex);
    }

    @Test
    void itemTextResetsItalics() {
        assertTrue(Messages.itemText("<gold>Cabin").startsWith("\u00a7r"));
    }
}
