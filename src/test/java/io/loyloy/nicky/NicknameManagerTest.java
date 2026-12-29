package io.loyloy.nicky;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import io.loyloy.nicky.text.AmpersandColors;
import org.junit.jupiter.api.Test;

class NicknameManagerTest {

    @Test
    void keepsColoursTheRankAllows() {
        assertEquals("&cRosie", NicknameManager.shown("&cRosie", Set.of("nicky.color.c")::contains));
        assertEquals("&!rainbowRosie",
                NicknameManager.shown("&!rainbowRosie", Set.of("nicky.color.hex")::contains));
        assertEquals("Rosie", NicknameManager.shown("Rosie", Set.of()::contains));
    }

    @Test
    void escapedAmpersandNeedsNoPermission() {
        assertEquals("&c&&aRosie", NicknameManager.shown("&c&&aRosie", Set.of("nicky.color.c")::contains));
        // An escaped ampersand, then a real colour.
        assertEquals("&&Rosie", NicknameManager.shown("&&&aRosie", Set.of("nicky.color.c")::contains));
    }

    @Test
    void losesThemWithTheRank() {
        assertEquals("Rosie", NicknameManager.shown("&!rainbowRosie", Set.of()::contains));
        assertEquals("Rosie", NicknameManager.shown("&#ff0000R&losie", Set.of("nicky.color.hex")::contains));
        assertEquals("Rosie", NicknameManager.shown("&CRosie", Set.of("nicky.color.a")::contains));
    }

    @Test
    void textCannotBecomeAColourAgain() {
        String shown = NicknameManager.shown("&c&&aRosie", Set.of()::contains);
        assertEquals("&aRosie", AmpersandColors.strip(shown));
    }
}
