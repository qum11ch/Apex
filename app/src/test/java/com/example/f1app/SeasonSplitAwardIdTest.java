package com.example.f1app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SeasonSplitAwardIdTest {
    private Map<String,Object> item(String id) {Map<String,Object> result=new HashMap<>();result.put("id",id);return result;}
    @Test public void parsesSplitPlaces() {
        seasonAwardId first=seasonAwardId.parse("season_2027_s1_place_2");
        assertEquals(2027,first.year);
        assertEquals(2,first.rank);
        assertEquals(seasonAwardId.SPLIT_1,first.part);
        assertEquals(seasonAwardId.SPLIT_2,seasonAwardId.parse("season_2026_s2_place_3").part);
        assertEquals(seasonAwardId.WHOLE,seasonAwardId.parse("season_2027_place_1").part);
        assertEquals(seasonAwardId.WHOLE,seasonAwardId.parse("season_2027_participant").part);
    }
    @Test public void rejectsMalformedSplitIds() {
        assertNull(seasonAwardId.parse("season_2027_s1_participant"));
        assertNull(seasonAwardId.parse("season_2027_s3_place_1"));
        assertNull(seasonAwardId.parse("season_2027_s1_place_4"));
        assertNull(seasonAwardId.parse("season_2027_s1"));
        assertNull(seasonAwardId.parse("season_2025_s1_place_1"));
        assertNull(seasonAwardId.parse("season_2027_s1_place_1x"));
        assertNull(seasonAwardId.parse("season_2027_s12_place_1"));
    }
    @Test public void splitPlacesHaveTheirOwnTitlesAndArt() {
        assertNotEquals(profileAwardPresentation.title("season_2027_place_1"),profileAwardPresentation.title("season_2027_s1_place_1"));
        assertNotEquals(profileAwardPresentation.title("season_2027_s1_place_1"),profileAwardPresentation.title("season_2027_s2_place_1"));
        assertNotEquals(profileAwardPresentation.drawable("season_2027_place_1"),profileAwardPresentation.drawable("season_2027_s1_place_1"));
        assertNotEquals(profileAwardPresentation.drawable("season_2027_s1_place_1"),profileAwardPresentation.drawable("season_2027_s2_place_1"));
        assertEquals(0,profileAwardPresentation.drawable("season_2027_s1_participant"));
    }
    @Test public void splitsOf2026KeepTheOriginalArt() {
        assertEquals(profileAwardPresentation.drawable("season_2026_place_1"),profileAwardPresentation.drawable("season_2026_s1_place_1"));
        assertEquals(profileAwardPresentation.drawable("season_2026_place_3"),profileAwardPresentation.drawable("season_2026_s2_place_3"));
    }
    @Test public void withinAYearWholeSeasonThenSecondSplitThenFirstSplit() {
        List<Map<String,Object>> result=profileAwardPresentation.normalize(Arrays.asList(
                item("season_2027_s1_place_1"),item("season_2027_place_1"),item("season_2027_s2_place_1")));
        assertEquals("season_2027_place_1",result.get(0).get("id"));
        assertEquals("season_2027_s2_place_1",result.get(1).get("id"));
        assertEquals("season_2027_s1_place_1",result.get(2).get("id"));
    }
    @Test public void newerSplitComesBeforeOlderWholeSeason() {
        List<Map<String,Object>> result=profileAwardPresentation.normalize(Arrays.asList(
                item("season_2026_place_1"),item("season_2027_s1_place_3"),item("correct_100")));
        assertEquals("season_2027_s1_place_3",result.get(0).get("id"));
        assertEquals("season_2026_place_1",result.get(1).get("id"));
        assertEquals("correct_100",result.get(2).get("id"));
    }
    @Test public void catalogueHoldsTheWholeSeason2027AndItsSplits() {
        assertEquals(23,awardCatalogue.ALL.size());
        int season2027=0;
        for(awardCatalogue.Entry entry:awardCatalogue.ALL) {
            if("2027".equals(profileAwardPresentation.seasonYear(entry.id)))season2027++;
        }
        assertEquals(10,season2027);
        awardCatalogue.Entry s1=awardCatalogue.find("season_2027_s1_place_2");
        assertNotNull(s1);
        assertEquals(awardCatalogue.SEASON,s1.category);
        assertEquals(2,s1.target);
        assertEquals(R.string.award_condition_place_s1,s1.condition);
        assertEquals(R.string.award_condition_place_s2,awardCatalogue.find("season_2027_s2_place_1").condition);
        assertEquals(R.string.award_condition_place_any,awardCatalogue.find("season_2027_place_1").condition);
        assertEquals(R.string.award_condition_participant_any,awardCatalogue.find("season_2027_participant").condition);
        assertNull(awardCatalogue.find("season_2027_s1_participant"));
    }
    @Test public void splitsOfAnUnlistedSeasonResolveOnDemand() {
        awardCatalogue.Entry entry=awardCatalogue.find("season_2026_s2_place_1");
        assertNotNull(entry);
        assertEquals(R.string.award_condition_place_s2,entry.condition);
        assertNotNull(awardCatalogue.find("season_2028_s1_place_3"));
    }
    @Test public void yearOfSplitIdIsTheSeasonYear() {
        assertEquals("2027",profileAwardPresentation.seasonYear("season_2027_s2_place_1"));
    }
}
