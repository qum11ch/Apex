package com.example.f1app;

import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;

import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class seasonPhotos {

    private seasonPhotos() {
    }

    private static final Pattern PATH = Pattern.compile("^(.*_)(\\d{4})(\\.png)$");

    /** "teams/ferrari_2027.png" -> "teams/ferrari_2026.png" while 2027 is the new season; else null. */
    static String fallbackPath(String path) {
        Matcher m = PATH.matcher(path == null ? "" : path);

        if (!m.matches()) {
            return null;
        }

        int previous = fallbackSeason(m.group(2));

        return previous > 0 ? m.group(1) + previous + m.group(3) : null;
    }

    static void load(ImageView target, String path, @DrawableRes int placeholder) {
        if (path == null || path.trim().isEmpty()) {
            target.setImageResource(placeholder);
            return;
        }

        StorageReference root = FirebaseStorage.getInstance().getReference();

        RequestBuilder<Drawable> request = GlideApp.with(target)
                .load(root.child(path))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(placeholder);

        String previous = fallbackPath(path);

        request = previous == null
                ? request.error(placeholder)
                : request.error(GlideApp.with(target)
                .load(root.child(previous))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .error(placeholder));

        request.into(target);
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