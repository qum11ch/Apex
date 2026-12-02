package com.example.f1app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SeasonAwardIdTest {
    private Map<String,Object> item(String id) {Map<String,Object> result=new HashMap<>();result.put("id",id);return result;}
    @Test public void parsesParticipantAndPlaces() {
        assertEquals(0,seasonAwardId.parse("season_2027_participant").rank);
        assertEquals(2027,seasonAwardId.parse("season_2027_participant").year);
        assertEquals(3,seasonAwardId.parse("season_2026_place_3").rank);
    }
    @Test public void rejectsMalformedIds() {
        assertNull(seasonAwardId.parse(null));
        assertNull(seasonAwardId.parse(""));
        assertNull(seasonAwardId.parse("season_2025_place_1"));
        assertNull(seasonAwardId.parse("season_2026_place_4"));
        assertNull(seasonAwardId.parse("season_2026_place_1x"));
        assertNull(seasonAwardId.parse("season_20260_participant"));
        assertNull(seasonAwardId.parse("season_2101_participant"));
        assertNull(seasonAwardId.parse("correct_10"));
    }
    @Test public void season2027UsesNewArtButKeepsTheParticipantBadge() {
        assertNotEquals(profileAwardPresentation.drawable("season_2026_place_1"),profileAwardPresentation.drawable("season_2027_place_1"));
        assertEquals(profileAwardPresentation.drawable("season_2026_participant"),profileAwardPresentation.drawable("season_2027_participant"));
        assertEquals(profileAwardPresentation.title("season_2026_participant"),profileAwardPresentation.title("season_2027_participant"));
        assertEquals(profileAwardPresentation.title("season_2026_place_1"),profileAwardPresentation.title("season_2027_place_1"));
        assertEquals(0,profileAwardPresentation.drawable("season_1999_place_1"));
    }
    @Test public void newerSeasonPlaceComesFirst() {
        List<Map<String,Object>> result=profileAwardPresentation.normalize(Arrays.asList(item("correct_100"),item("season_2026_place_1"),item("season_2027_place_3")));
        assertEquals("season_2027_place_3",result.get(0).get("id"));
        assertEquals("season_2026_place_1",result.get(1).get("id"));
        assertEquals("correct_100",result.get(2).get("id"));
    }
    @Test public void unknownSeasonIsDropped() {
        assertTrue(profileAwardPresentation.normalize(Arrays.asList(item("season_1999_participant"))).isEmpty());
    }
    @Test public void catalogueListsSeasons2027And2026AndResolvesOthersOnDemand() {
        assertEquals(23,awardCatalogue.ALL.size());
        assertNotNull(awardCatalogue.find("season_2027_place_2"));
        assertEquals(2,awardCatalogue.find("season_2027_place_2").target);
        assertNotNull(awardCatalogue.find("season_2028_place_2"));
        assertNull(awardCatalogue.find("season_1999_participant"));
    }
    @Test public void yearOfSeasonalIdOnly() {
        assertEquals("2027",profileAwardPresentation.seasonYear("season_2027_participant"));
        assertNull(profileAwardPresentation.seasonYear("tenure_1"));
    }
}
