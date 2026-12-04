package com.example.f1app;

import android.net.Uri;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;

import java.io.FileNotFoundException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The download URL of a Storage file, asked once per app session.
 *
 * A path that is known is answered at once, without a request. A path that Storage said does not
 * exist (the photo is not uploaded) is remembered too, so the candidates of a team or a driver
 * are not probed again on every visit. Only "object not found" is remembered: a network error or
 * a timeout is not a verdict, the next call asks again.
 *
 * Nothing is written to disk: a new session starts with an empty cache, so a replaced photo is
 * picked up on the next start.
 */
final class storageUrlCache {

    private static final ConcurrentHashMap<String, Uri> URLS = new ConcurrentHashMap<>();
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();

    private storageUrlCache() {
    }

    /** The URL of the file at the path, or a failed task when it is missing or cannot be read. */
    static Task<Uri> resolve(final String path) {
        Uri known = URLS.get(path);

        if (known != null) {
            return Tasks.forResult(known);
        }

        if (MISSING.contains(path)) {
            return Tasks.forException(new FileNotFoundException(path));
        }

        return FirebaseStorage.getInstance().getReference().child(path).getDownloadUrl()
                .addOnSuccessListener(uri -> URLS.put(path, uri))
                .addOnFailureListener(error -> {
                    if (error instanceof StorageException
                            && ((StorageException) error).getErrorCode()
                            == StorageException.ERROR_OBJECT_NOT_FOUND) {
                        MISSING.add(path);
                    }
                });
    }
}
