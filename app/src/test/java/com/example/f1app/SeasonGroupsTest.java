package com.example.f1app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SeasonGroupsTest {
    private List<String> sorted(String... ids) {
        List<awardCatalogue.Entry> list=new ArrayList<>();
        for(String id:ids)list.add(awardCatalogue.find(id));
        Collections.sort(list,awardCatalogue.SEASON_ORDER);
        List<String> result=new ArrayList<>();
        for(awardCatalogue.Entry entry:list)result.add(entry.id);
        return result;
    }
    @Test public void groupKeyIsYearAndPart() {
        assertEquals(20270,awardCatalogue.seasonGroup("season_2027_participant"));
        assertEquals(20270,awardCatalogue.seasonGroup("season_2027_place_3"));
        assertEquals(20271,awardCatalogue.seasonGroup("season_2027_s1_place_1"));
        assertEquals(20262,awardCatalogue.seasonGroup("season_2026_s2_place_2"));
        assertEquals(-1,awardCatalogue.seasonGroup("tenure_1"));
        assertEquals(-1,awardCatalogue.seasonGroup(null));
    }
    @Test public void seasonEntriesAreOrderedByYearThenSplitThenRank() {
        assertEquals(java.util.Arrays.asList(
                "season_2028_place_1","season_2027_place_2","season_2027_participant",
                "season_2027_s1_place_1","season_2027_s2_place_3","season_2026_place_1","season_2026_s2_place_1"),
                sorted("season_2026_s2_place_1","season_2027_place_2","season_2027_s1_place_1","season_2028_place_1",
                        "season_2027_participant","season_2027_s2_place_3","season_2026_place_1"));
    }
    @Test public void participantComesLastInsideSeason2027AndLaterButFirstIn2026() {
        assertEquals(java.util.Arrays.asList("season_2027_place_1","season_2027_place_2","season_2027_place_3","season_2027_participant"),
                sorted("season_2027_participant","season_2027_place_3","season_2027_place_1","season_2027_place_2"));
        assertEquals(java.util.Arrays.asList("season_2026_participant","season_2026_place_1"),
                sorted("season_2026_place_1","season_2026_participant"));
    }
    @Test public void catalogueSeasonEntriesAreAlreadyInThatOrder() {
        List<awardCatalogue.Entry> season=new ArrayList<>();
        for(awardCatalogue.Entry entry:awardCatalogue.ALL)if(entry.category==awardCatalogue.SEASON)season.add(entry);
        List<awardCatalogue.Entry> sorted=new ArrayList<>(season);
        Collections.sort(sorted,awardCatalogue.SEASON_ORDER);
        for(int i=0;i<season.size();i++)assertEquals(season.get(i).id,sorted.get(i).id);
    }
}
