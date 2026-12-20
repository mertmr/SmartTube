package com.liskovsoft.smartyoutubetv2.common.exoplayer.controller;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.renderer.CustomOverridesRenderersFactory;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.selector.RestoreTrackSelector;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;

/** One main-thread-owned paused engine. Never attach a surface or playback listeners while browsing. */
public final class WarmPlayer {
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = WarmPlayer::discard;
    private static WarmPlayer slot;

    public final ExoPlayerInitializer initializer;
    public final ExoPlayerController controller;
    public final SimpleExoPlayer player;
    private final MediaItemFormatInfo info;
    private Video requested;

    private WarmPlayer(Context context, PlaybackPresenter presenter, MediaItemFormatInfo info) {
        this.info = info;
        initializer = new ExoPlayerInitializer(context);
        controller = new ExoPlayerController(context, presenter);
        RestoreTrackSelector selector = new RestoreTrackSelector(new AdaptiveTrackSelection.Factory());
        controller.setTrackSelector(selector);
        player = initializer.createPlayer(context, new CustomOverridesRenderersFactory(context), selector);
        initializer.setPreloading(true);
    }

    public static void prepare(Context context, MediaItemFormatInfo info) {
        PlaybackPresenter presenter = PlaybackPresenter.instance(context);
        if (presenter.isEngineInitialized() || GeneralData.instance(context).isChildModeEnabled() ||
                info.isLive() || info.isUnplayable() || info.containsDashFormats() ||
                !info.containsSabrFormats() || (slot != null && slot.requested != null)) {
            return;
        }
        discard();
        try {
            slot = new WarmPlayer(context.getApplicationContext(), presenter, info);
            slot.controller.preparePaused(slot.player, info);
            HANDLER.postDelayed(EXPIRE, 15_000);
            Log.d("FastStart", "Preparing paused stream");
        } catch (RuntimeException e) {
            discard();
            Log.w("FastStart", "Skipped speculative preparation", e);
        }
    }

    public static void reserve(Video item) {
        if (slot == null) return;
        if (item.hasVideo() && item.videoId.equals(slot.info.getVideoId()) &&
                !item.isLive && !item.isUpcoming && slot.player.getPlaybackError() == null) {
            slot.requested = item;
        } else {
            discard();
        }
    }

    public static WarmPlayer take(Context context, Video item) {
        if (slot == null) return null;
        if (item == null || slot.requested != item || slot.player.getPlaybackError() != null ||
                GeneralData.instance(context).isChildModeEnabled()) {
            discard();
            return null;
        }
        WarmPlayer result = slot;
        slot = null;
        HANDLER.removeCallbacks(EXPIRE);
        result.controller.attachPaused(result.player, result.info, result.initializer);
        return result;
    }

    public static void cancelUnclaimed() {
        if (slot != null && slot.requested == null) discard();
    }

    public static void discard() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            HANDLER.post(EXPIRE);
            return;
        }
        HANDLER.removeCallbacks(EXPIRE);
        WarmPlayer old = slot;
        slot = null;
        if (old != null) {
            old.initializer.release();
            old.player.release();
            old.controller.release();
        }
    }
}
