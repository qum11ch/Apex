package com.example.f1app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ModernSeasonArtTest {
    private Map<String,Object> item(String id) {Map<String,Object> result=new HashMap<>();result.put("id",id);return result;}
    @Test public void season2026KeepsTheOriginalArtForEveryAward() {
        assertEquals(R.drawable.pit_pass_season_participant_2026,profileAwardPresentation.drawable("season_2026_participant"));
        assertEquals(R.drawable.pit_pass_season_place_1,profileAwardPresentation.drawable("season_2026_place_1"));
        assertEquals(R.drawable.pit_pass_season_place_2,profileAwardPresentation.drawable("season_2026_place_2"));
        assertEquals(R.drawable.pit_pass_season_place_3,profileAwardPresentation.drawable("season_2026_place_3"));
        assertEquals(R.drawable.pit_pass_season_place_1,profileAwardPresentation.drawable("season_2026_s1_place_1"));
        assertEquals(R.drawable.pit_pass_season_place_2,profileAwardPresentation.drawable("season_2026_s2_place_2"));
    }
    @Test public void season2027UsesTheShieldAndTheSplitMedals() {
        assertEquals(R.drawable.pit_pass_season27_place_1,profileAwardPresentation.drawable("season_2027_place_1"));
        assertEquals(R.drawable.pit_pass_season27_place_3,profileAwardPresentation.drawable("season_2027_place_3"));
        assertEquals(R.drawable.pit_pass_split1_place_2,profileAwardPresentation.drawable("season_2027_s1_place_2"));
        assertEquals(R.drawable.pit_pass_split2_place_3,profileAwardPresentation.drawable("season_2027_s2_place_3"));
    }
    @Test public void laterSeasonsShareTheNewArt() {
        assertEquals(profileAwardPresentation.drawable("season_2027_place_1"),profileAwardPresentation.drawable("season_2028_place_1"));
        assertEquals(profileAwardPresentation.drawable("season_2027_s2_place_1"),profileAwardPresentation.drawable("season_2035_s2_place_1"));
    }
    @Test public void participantBadgeIsTheSameForEverySeason() {
        assertEquals(R.drawable.pit_pass_season_participant_2026,profileAwardPresentation.drawable("season_2027_participant"));
        assertEquals(R.drawable.pit_pass_season_participant_2026,profileAwardPresentation.drawable("season_2030_participant"));
    }
    @Test public void nineNewDrawablesAreDistinctAndNotTheOriginals() {
        Set<Integer> ids=new HashSet<>();
        for(int rank=1;rank<=3;rank++) {
            ids.add(profileAwardPresentation.drawable("season_2027_place_"+rank));
            ids.add(profileAwardPresentation.drawable("season_2027_s1_place_"+rank));
            ids.add(profileAwardPresentation.drawable("season_2027_s2_place_"+rank));
        }
        assertEquals(9,ids.size());
        assertFalse(ids.contains(0));
        assertFalse(ids.contains(R.drawable.pit_pass_season_place_1));
        assertFalse(ids.contains(R.drawable.pit_pass_season_participant_2026));
    }
    @Test public void everyNewAwardIsSupportedAndSorted() {
        List<Map<String,Object>> result=profileAwardPresentation.normalize(Arrays.asList(
                item("season_2027_s1_place_3"),item("season_2027_place_2"),item("season_2026_s2_place_1"),item("season_2027_s2_place_1")));
        assertEquals(4,result.size());
        assertEquals("season_2027_place_2",result.get(0).get("id"));
        assertEquals("season_2027_s2_place_1",result.get(1).get("id"));
        assertEquals("season_2027_s1_place_3",result.get(2).get("id"));
        assertEquals("season_2026_s2_place_1",result.get(3).get("id"));
    }
}
