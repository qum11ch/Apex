package com.example.f1app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


final class profileAwardPresentation {
    private profileAwardPresentation() {}
    static String string(Map<String,Object> badge,String key) {
        Object value=badge.get(key);return value instanceof String?(String)value:"";
    }
    static int titles(Object value) {
        if(value instanceof Number) {
            double n=((Number)value).doubleValue();
            return Double.isFinite(n)&&n>=0&&n<=Integer.MAX_VALUE&&n==Math.rint(n)?(int)n:0;
        }
        if(value instanceof String) {
            try{return Math.max(0,Integer.parseInt(((String)value).trim()));}
            catch(NumberFormatException ignored){return 0;}
        }
        return 0;
    }
    /** Four-digit season year of a seasonal award id, or null for any other id. */
    static String seasonYear(String id) {
        return seasonAwardId.yearOf(id);
    }
    /** The original art of season 2026: used for 2026 (all its awards) and for every participant badge. */
    private static int legacyDrawable(int rank) {
        switch(rank) {
            case 0:return R.drawable.pit_pass_season_participant_2026;
            case 1:return R.drawable.pit_pass_season_place_1;
            case 2:return R.drawable.pit_pass_season_place_2;
            default:return R.drawable.pit_pass_season_place_3;
        }
    }
    private static int modernWhole(int rank) {
        switch(rank) {
            case 1:return R.drawable.pit_pass_season27_place_1;
            case 2:return R.drawable.pit_pass_season27_place_2;
            default:return R.drawable.pit_pass_season27_place_3;
        }
    }
    private static int modernSplit1(int rank) {
        switch(rank) {
            case 1:return R.drawable.pit_pass_split1_place_1;
            case 2:return R.drawable.pit_pass_split1_place_2;
            default:return R.drawable.pit_pass_split1_place_3;
        }
    }
    private static int modernSplit2(int rank) {
        switch(rank) {
            case 1:return R.drawable.pit_pass_split2_place_1;
            case 2:return R.drawable.pit_pass_split2_place_2;
            default:return R.drawable.pit_pass_split2_place_3;
        }
    }
    /** 2026 keeps its art; 2027 and later get a shield for the season and a winged medal for each split. */
    private static int seasonDrawable(String id) {
        seasonAwardId season=seasonAwardId.parse(id);
        if(season==null)return 0;
        if(season.rank==0||!season.modernArt())return legacyDrawable(season.rank);
        if(season.part==seasonAwardId.SPLIT_1)return modernSplit1(season.rank);
        if(season.part==seasonAwardId.SPLIT_2)return modernSplit2(season.rank);
        return modernWhole(season.rank);
    }
    static int drawable(String id) {
        switch(id) {
            case "first_correct":return R.drawable.pit_pass_first_correct;
            case "correct_10":return R.drawable.pit_pass_correct_10_v2;
            case "correct_50":return R.drawable.pit_pass_correct_50;
            case "correct_100":return R.drawable.pit_pass_correct_100;
            case "tenure_1":return R.drawable.pit_pass_one_year;
            case "tenure_3":return R.drawable.pit_pass_three_years;
            case "tenure_5":return R.drawable.pit_pass_five_years;
            default:return seasonDrawable(id);
        }
    }
    private static int seasonTitle(seasonAwardId season) {
        if(season.rank==0)return R.string.awards_preview_member;
        if(season.part==seasonAwardId.SPLIT_1) {
            switch(season.rank) {
                case 1:return R.string.awards_season_s1_place_1;
                case 2:return R.string.awards_season_s1_place_2;
                default:return R.string.awards_season_s1_place_3;
            }
        }
        if(season.part==seasonAwardId.SPLIT_2) {
            switch(season.rank) {
                case 1:return R.string.awards_season_s2_place_1;
                case 2:return R.string.awards_season_s2_place_2;
                default:return R.string.awards_season_s2_place_3;
            }
        }
        switch(season.rank) {
            case 1:return R.string.awards_season_place_1;
            case 2:return R.string.awards_season_place_2;
            default:return R.string.awards_season_place_3;
        }
    }
    static int title(String id) {
        switch(id) {
            case "first_correct":return R.string.awards_first_correct;
            case "correct_10":return R.string.awards_correct_10;
            case "correct_50":return R.string.awards_correct_50;
            case "correct_100":return R.string.awards_correct_100;
            case "tenure_1":return R.string.awards_member_1_year;
            case "tenure_3":return R.string.awards_member_3_year;
            case "tenure_5":return R.string.awards_member_5_year;
            case "fan_driver":return R.string.awards_fan_driver;
            case "fan_team":return R.string.awards_fan_team;
            default:
                seasonAwardId season=seasonAwardId.parse(id);
                return season==null?R.string.profile_awards_title:seasonTitle(season);
        }
    }
    static boolean supported(String id) {
        return drawable(id)!=0||"fan_driver".equals(id)||"fan_team".equals(id);
    }
    private static int priority(String id) {
        seasonAwardId season=seasonAwardId.parse(id);
        if(season!=null) {
            int newer=(season.year-seasonAwardId.MIN_YEAR)*10;
            if(season.rank==0)return 600+(season.year-seasonAwardId.MIN_YEAR);
            // Inside a year: the whole season first, then the second split, then the first one.
            int offset=season.part==seasonAwardId.SPLIT_2?3:season.part==seasonAwardId.SPLIT_1?6:0;
            return 1000+newer-offset-season.rank;
        }
        switch(id) {
            case "correct_100":return 900;
            case "correct_50":return 890;
            case "correct_10":return 880;
            case "tenure_5":return 800;
            case "tenure_3":return 790;
            case "tenure_1":return 780;
            case "first_correct":return 700;
            case "fan_driver":return 510;
            default:return 500;
        }
    }
    static List<Map<String,Object>> normalize(List<Map<String,Object>> raw) {
        Map<String,Map<String,Object>> unique=new LinkedHashMap<>();
        for(Map<String,Object> badge:raw) {
            if(badge==null)continue;
            String id=string(badge,"id");
            if(supported(id))unique.put(id,Collections.unmodifiableMap(new HashMap<>(badge)));
        }
        List<Map<String,Object>> result=new ArrayList<>(unique.values());
        result.sort(Comparator.comparingInt((Map<String,Object> b)->priority(string(b,"id"))).reversed());
        return Collections.unmodifiableList(result);
    }
}
