package com.example.f1app;

import java.time.LocalDate;

final class seasonPhotos {

    private seasonPhotos() {
    }

    /** The season whose photos stand in while the new one has none yet; 0 for a finished season. */
    static int fallbackSeason(String season) {
        if (season == null) {
            return 0;
        }

        try {
            int year = Integer.parseInt(season.trim());

            return year >= LocalDate.now().getYear() ? year - 1 : 0;
        } catch (NumberFormatException error) {
            return 0;
        }
    }
}