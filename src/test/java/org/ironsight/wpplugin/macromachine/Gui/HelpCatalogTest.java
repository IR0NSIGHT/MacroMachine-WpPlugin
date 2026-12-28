package org.ironsight.wpplugin.macromachine.Gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

public class HelpCatalogTest
{

    @Test
    void catalogHasFiveEntries() {
        assertEquals(5, HelpCatalog.values().length);
    }

    @Test
    void fileNamesEndWithPng() {
        for (HelpCatalog c : HelpCatalog.values()) {
            assertTrue(c.getFileName().endsWith(".png"), c + " filename should end with .png");
            assertFalse(c.getFileName().contains(" "), "filename should not contain spaces: " + c.getFileName());
        }
    }

    @Test
    void titlesAreNonBlank() {
        for (HelpCatalog c : HelpCatalog.values()) {
            assertNotNull(c.getTitle());
            assertFalse(c.getTitle().isBlank());
            assertNotNull(c.getHelpItems());
            assertFalse(c.getHelpItems().isEmpty(), "help items empty for " + c);
        }
    }

    @Test
    void toolHelpHasAllItsRows() {
        assertEquals(List.of(18, 26, 18, 19),
                Stream.of(HelpCatalog.CITY, HelpCatalog.ROAD, HelpCatalog.WATER, HelpCatalog.HEIGHT)
                        .map(help -> help.getHelpItems().size())
                        .toList());
    }

    @Test
    void threeDDelegatesToRendererPanel() {
        // 3D items are dynamic via reflection; at least delegation should not return
        // null
        assertNotNull(HelpCatalog.THREE_D.getHelpItems());
        assertFalse(HelpCatalog.THREE_D.getHelpItems().isEmpty());
    }
}
