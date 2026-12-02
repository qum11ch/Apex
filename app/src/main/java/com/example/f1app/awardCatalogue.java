package com.example.f1app;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class awardCatalogue {
    static final int
            PREDICTIONS = 0,
            TENURE = 1,
            SEASON = 2,
            FANCLUB = 3;
    static final class Entry {
        final String id;
        final int category,condition,target;

        Entry(String id, int category, int condition, int target) {
            this.id=id;
            this.category=category;
            this.condition=condition;
            this.target=target;
        }
    }
    static final List<Entry> ALL=java.util.Collections.unmodifiableList(Arrays.asList(
        new Entry("first_correct",PREDICTIONS,R.string.award_condition_first,1),
        new Entry("correct_10",PREDICTIONS,R.string.award_condition_correct,10),
        new Entry("correct_50",PREDICTIONS,R.string.award_condition_correct,50),
        new Entry("correct_100",PREDICTIONS,R.string.award_condition_correct,100),
        new Entry("tenure_1",TENURE,R.string.award_condition_tenure,1),
        new Entry("tenure_3",TENURE,R.string.award_condition_tenure,3),
        new Entry("tenure_5",TENURE,R.string.award_condition_tenure,5),
        // Newest season first. Season 2027: places 1-3, then the participant badge, then the splits.
        new Entry("season_2027_place_1",SEASON,R.string.award_condition_place_any,1),
        new Entry("season_2027_place_2",SEASON,R.string.award_condition_place_any,2),
        new Entry("season_2027_place_3",SEASON,R.string.award_condition_place_any,3),
        new Entry("season_2027_participant",SEASON,R.string.award_condition_participant_any,0),
        new Entry("season_2027_s1_place_1",SEASON,R.string.award_condition_place_s1,1),
        new Entry("season_2027_s1_place_2",SEASON,R.string.award_condition_place_s1,2),
        new Entry("season_2027_s1_place_3",SEASON,R.string.award_condition_place_s1,3),
        new Entry("season_2027_s2_place_1",SEASON,R.string.award_condition_place_s2,1),
        new Entry("season_2027_s2_place_2",SEASON,R.string.award_condition_place_s2,2),
        new Entry("season_2027_s2_place_3",SEASON,R.string.award_condition_place_s2,3),
        // Season 2026 keeps its original order and art.
        new Entry("season_2026_participant",SEASON,R.string.award_condition_participant,0),
        new Entry("season_2026_place_1",SEASON,R.string.award_condition_place,1),
        new Entry("season_2026_place_2",SEASON,R.string.award_condition_place,2),
        new Entry("season_2026_place_3",SEASON,R.string.award_condition_place,3),
        new Entry("fan_driver",FANCLUB,R.string.award_condition_driver,0),
        new Entry("fan_team",FANCLUB,R.string.award_condition_team,0)
    ));
    static int categoryTitle(int category) {
        switch(category) {
            case PREDICTIONS:return R.string.awards_category_predictions;
            case TENURE:return R.string.awards_category_tenure;
            case SEASON:return R.string.awards_category_seasons;
            default:return R.string.awards_category_fanclubs;
        }
    }
    /**
     * The catalogue lists the seasons 2027 and 2026 (2027 with its splits). Awards of other
     * seasons, including the splits of 2026, get an entry on demand when the user has earned
     * them; their texts do not name a year because the caption already shows it.
     */
    static Entry find(String id) {
        for(Entry e:ALL)if(e.id.equals(id))return e;
        seasonAwardId season=seasonAwardId.parse(id);
        if(season==null)return null;
        if(season.rank==0)return new Entry(id,SEASON,R.string.award_condition_participant_any,0);
        int condition=season.part==seasonAwardId.SPLIT_1?R.string.award_condition_place_s1
                :season.part==seasonAwardId.SPLIT_2?R.string.award_condition_place_s2
                :R.string.award_condition_place_any;
        return new Entry(id,SEASON,condition,season.rank);
    }
    /** Group of a seasonal entry: year*10+part (part 0 is the whole season), or -1 for any other id. */
    static int seasonGroup(String id) {
        seasonAwardId season=seasonAwardId.parse(id);
        return season==null?-1:season.year*10+season.part;
    }
    /** Inside a year: from 2027 the participant badge comes after the places; for 2026 it stays first. */
    private static int rankKey(seasonAwardId s) {
        return s.rank==0&&s.modernArt()?4:s.rank;
    }
    /** Seasonal entries: the newest year first; inside a year the whole season, split 1, split 2; then the rank. */
    static final Comparator<Entry> SEASON_ORDER=(a,b)->{
        seasonAwardId x=seasonAwardId.parse(a.id),y=seasonAwardId.parse(b.id);
        if(x==null||y==null)return x==y?0:x==null?1:-1;
        if(x.year!=y.year)return Integer.compare(y.year,x.year);
        if(x.part!=y.part)return Integer.compare(x.part,y.part);
        return Integer.compare(rankKey(x),rankKey(y));
    };
}
