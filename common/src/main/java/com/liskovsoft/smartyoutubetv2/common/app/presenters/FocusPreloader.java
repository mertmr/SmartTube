package com.liskovsoft.smartyoutubetv2.common.app.presenters;

import com.liskovsoft.smartyoutubetv2.common.exoplayer.controller.WarmPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import io.reactivex.disposables.Disposable;

/** Main-thread focus debounce. A stale result must never start a speculative player. */
final class FocusPreloader {
    private static final long DWELL_MS = 160;
    private static final long MIN_INTERVAL_MS = 1000;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Disposable inFlight;
    private static long nextAllowed;
    private final BasePresenter<?> owner;
    private String pendingId;
    private int generation;
    private final Runnable start = this::preload;

    FocusPreloader(BasePresenter<?> owner) {
        this.owner = owner;
    }

    void select(Video item) {
        cancel();
        WarmPlayer.cancelUnclaimed();
        if (item != null && item.hasVideo() && !item.isLive && !item.isUpcoming) {
            pendingId = item.videoId;
            HANDLER.postAtTime(start, Math.max(SystemClock.uptimeMillis() + DWELL_MS, nextAllowed));
        }
    }

    void leave() {
        cancel();
        WarmPlayer.cancelUnclaimed();
    }

    void cancel() {
        generation++;
        HANDLER.removeCallbacks(start);
        pendingId = null;
    }

    private void preload() {
        String id = pendingId;
        if (id == null || owner.getView() == null || owner.getContext() == null ||
                GeneralData.instance(owner.getContext()).isChildModeEnabled() ||
                PlaybackPresenter.instance(owner.getContext()).isPlaying()) {
            cancel();
            return;
        }

        // Keep just the latest focus when the previous lookup is slow.
        long now = SystemClock.uptimeMillis();
        if (now < nextAllowed || (inFlight != null && !inFlight.isDisposed())) {
            HANDLER.postAtTime(start, Math.max(nextAllowed, now + 100));
            return;
        }
        pendingId = null;

        // FormatInfoWrapper serializes requests and validates its single cached result.
        // Let a started lookup finish so a click can reuse it without queuing more work.
        nextAllowed = SystemClock.uptimeMillis() + MIN_INTERVAL_MS;
        int request = generation;
        inFlight = YouTubeServiceManager.instance().getMediaItemService().getFormatInfoObserve(id)
                .subscribe(info -> {
                    if (generation == request && owner.getView() != null && owner.getContext() != null &&
                            id.equals(info.getVideoId())) {
                        WarmPlayer.prepare(owner.getContext(), info);
                    }
                }, error -> { /* Playback retries on demand. */ });
    }
}
