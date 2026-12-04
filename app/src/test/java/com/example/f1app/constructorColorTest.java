package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class constructorColorTest {

    private static Map<String, Object> team(Object color) {
        Map<String, Object> team = new HashMap<>();
        team.put("color", color);
        return team;
    }

    private static Map<String, Object> node() {
        Map<String, Object> node = new HashMap<>();
        node.put("red_bull", team("3671C6"));
        node.put("aston_martin", team("#229971"));
        node.put("ferrari", team("E80020"));
        node.put("rb", team("6692FF"));
        node.put("audi", team("not a color"));
        node.put("cadillac", team(null));
        node.put("broken", "not a map");
        return node;
    }

    @Test
    public void normalizeIgnoresUnderscoreDashSpaceAndCase() {
        assertEquals("redbull", constructorColor.normalize("red_bull"));
        assertEquals("redbull", constructorColor.normalize("Red_Bull"));
        assertEquals("redbull", constructorColor.normalize("redbull"));
        assertEquals("redbull", constructorColor.normalize("red-bull"));
        assertEquals("redbull", constructorColor.normalize(" Red Bull "));
        assertEquals("astonmartin", constructorColor.normalize("aston_martin"));
        assertEquals("", constructorColor.normalize(null));
    }

    @Test
    public void canonicalIdGivesTheKeyOfTheDatabase() {
        assertEquals("red_bull", constructorColor.canonicalId("redbull"));
        assertEquals("red_bull", constructorColor.canonicalId("Red_Bull"));
        assertEquals("aston_martin", constructorColor.canonicalId("astonmartin"));
        assertEquals("aston_martin", constructorColor.canonicalId("aston_martin"));
        assertEquals("rb", constructorColor.canonicalId("RB"));
    }

    @Test
    public void everyKeyOfTheDatabaseStaysItself() {
        String[] keys = {"alpine", "aston_martin", "audi", "cadillac", "ferrari", "haas",
                "mclaren", "mercedes", "rb", "red_bull", "williams"};

        for (String key : keys) {
            assertEquals(key, constructorColor.canonicalId(key));
        }
    }

    @Test
    public void unknownIdIsReturnedAsWritten() {
        assertEquals("sauber", constructorColor.canonicalId("sauber"));
        assertEquals("Toro_Rosso", constructorColor.canonicalId(" Toro_Rosso "));
        assertEquals("", constructorColor.canonicalId(null));
    }

    @Test
    public void cleanHexAcceptsSixHexDigits() {
        assertEquals("#1F2E3D", constructorColor.cleanHex("1f2e3d"));
        assertEquals("#1F2E3D", constructorColor.cleanHex("#1F2E3D"));
        assertEquals("#1F2E3D", constructorColor.cleanHex("  #1f2e3d "));
        assertEquals("#123456", constructorColor.cleanHex(123456L));
    }

    @Test
    public void cleanHexRejectsEverythingElse() {
        assertNull(constructorColor.cleanHex(null));
        assertNull(constructorColor.cleanHex(""));
        assertNull(constructorColor.cleanHex("#"));
        assertNull(constructorColor.cleanHex("12345"));
        assertNull(constructorColor.cleanHex("1234567"));
        assertNull(constructorColor.cleanHex("12345G"));
        assertNull(constructorColor.cleanHex("null"));
    }

    @Test
    public void indexKeepsOnlyTeamsWithAGoodColor() {
        Map<String, String> index = constructorColor.index(node());

        assertEquals("#3671C6", index.get("redbull"));
        assertEquals("#229971", index.get("astonmartin"));
        assertEquals("#E80020", index.get("ferrari"));
        assertEquals("#6692FF", index.get("rb"));
        assertNull(index.get("audi"));
        assertNull(index.get("cadillac"));
        assertNull(index.get("broken"));
        assertEquals(4, index.size());
    }

    @Test
    public void indexOfNothingIsEmpty() {
        assertTrue(constructorColor.index(null).isEmpty());
        assertTrue(constructorColor.index("nope").isEmpty());
    }

    @Test
    public void hexFindsRedBullAndAstonMartinByAnyWayOfWriting() {
        Map<String, String> index = constructorColor.index(node());

        assertEquals("#3671C6", constructorColor.hex(index, "red_bull"));
        assertEquals("#3671C6", constructorColor.hex(index, "redbull"));
        assertEquals("#3671C6", constructorColor.hex(index, "RedBull"));
        assertEquals("#229971", constructorColor.hex(index, "aston_martin"));
        assertEquals("#229971", constructorColor.hex(index, "astonmartin"));
        assertEquals("#E80020", constructorColor.hex(index, "Ferrari"));
    }

    @Test
    public void hexFallsBackToGreyNeverToACrash() {
        Map<String, String> index = constructorColor.index(node());

        assertEquals("#808080", constructorColor.hex(index, "unknown_team"));
        assertEquals("#808080", constructorColor.hex(index, "audi"));
        assertEquals("#808080", constructorColor.hex(index, ""));
        assertEquals("#808080", constructorColor.hex(index, null));
        assertEquals("#808080", constructorColor.hex(null, "ferrari"));
        assertEquals("#808080", constructorColor.hex(new HashMap<String, String>(), "red_bull"));
    }

    @Test
    public void sauberKeepsItsOldGreen() {
        assertEquals("#01E801", constructorColor.hex(new HashMap<String, String>(), "sauber"));
        assertEquals("#01E801", constructorColor.hex(constructorColor.index(node()), "Sauber"));
    }
}
