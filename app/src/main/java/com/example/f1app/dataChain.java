package com.example.f1app;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The cascade Firebase RTDB -> Jolpica -> OpenF1 for one piece of data.
 *
 * Sources are asked one after another. A COMPLETE answer ends the chain at once, a PARTIAL one
 * is kept while the next source is tried, an empty answer (a real answer that holds nothing,
 * for example Jolpica before the season starts) is kept as the last resort. The result is
 * delivered once, through the poster (the main thread in the app).
 */
final class dataChain {

    enum Quality {COMPLETE, PARTIAL, NONE}

    static final class Outcome<T> {
        final T value;
        final Quality quality;
        final String source;

        private Outcome(T value, Quality quality, String source) {
            this.value = value;
            this.quality = quality;
            this.source = source;
        }

        static <T> Outcome<T> complete(T value, String source) {
            return new Outcome<>(value, Quality.COMPLETE, source);
        }

        static <T> Outcome<T> partial(T value, String source) {
            return new Outcome<>(value, Quality.PARTIAL, source);
        }

        /** A real answer that holds nothing: used only when nothing better was found. */
        static <T> Outcome<T> empty(T value, String source) {
            return new Outcome<>(value, Quality.NONE, source);
        }

        /** No answer at all (no data, an error, a timeout). */
        static <T> Outcome<T> none(String source) {
            return new Outcome<>(null, Quality.NONE, source);
        }
    }

    interface Callback<T> {
        void onOutcome(Outcome<T> outcome);
    }

    interface Source<T> {
        String name();

        void load(Callback<T> callback);
    }

    interface Poster {
        void post(Runnable task);
    }

    /** The main thread. The handler is created on the first post, so unit tests never touch it. */
    static final class Main implements Poster {
        private Handler handler;

        @Override
        public synchronized void post(Runnable task) {
            if (handler == null) {
                handler = new Handler(Looper.getMainLooper());
            }

            handler.post(task);
        }
    }

    static final Poster MAIN = new Main();

    private dataChain() {
    }

    static <T> void run(List<Source<T>> sources, Poster poster, Callback<T> done) {
        step(new ArrayList<>(sources), 0, null, null, poster, done);
    }

    private static <T> void step(List<Source<T>> sources, int index, Outcome<T> partial,
                                 Outcome<T> empty, Poster poster, Callback<T> done) {
        if (index >= sources.size()) {
            final Outcome<T> last = partial != null ? partial
                    : empty != null ? empty : Outcome.<T>none("none");
            poster.post(() -> done.onOutcome(last));
            return;
        }

        final Source<T> source = sources.get(index);
        final AtomicBoolean answered = new AtomicBoolean(false);

        Callback<T> next = outcome -> {
            if (!answered.compareAndSet(false, true)) {
                return;
            }

            final Outcome<T> got = outcome == null ? Outcome.<T>none(source.name()) : outcome;

            if (got.quality == Quality.COMPLETE && got.value != null) {
                poster.post(() -> done.onOutcome(got));
                return;
            }

            Outcome<T> keptPartial = partial;
            Outcome<T> keptEmpty = empty;

            if (got.quality == Quality.PARTIAL && got.value != null && keptPartial == null) {
                keptPartial = got;
            }

            if (got.quality == Quality.NONE && got.value != null && keptEmpty == null) {
                keptEmpty = got;
            }

            step(sources, index + 1, keptPartial, keptEmpty, poster, done);
        };

        try {
            source.load(next);
        } catch (RuntimeException error) {
            next.onOutcome(Outcome.<T>none(source.name()));
        }
    }
}
