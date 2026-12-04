package com.example.f1app;

import android.os.Handler;
import android.os.Looper;

/**
 * Counts the answers a block waits for. The block opens when all of them are in, or when the time
 * limit is over, so a shimmer never runs for ever when one answer does not come.
 */
final class loadingGate {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable open;
    private int waiting;
    private boolean opened;

    loadingGate(int parts, long limitMs, Runnable open) {
        this.waiting = parts;
        this.open = open;
        handler.postDelayed(this::openNow, limitMs);
    }

    /** One answer is in: data, an empty answer and a failure all count. */
    void part() {
        if (!opened && --waiting <= 0) {
            openNow();
        }
    }

    void openNow() {
        if (opened) {
            return;
        }

        opened = true;
        handler.removeCallbacksAndMessages(null);
        open.run();
    }
}
