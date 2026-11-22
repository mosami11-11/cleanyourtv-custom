package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** A compact Home card for media playing locally on this TV. */
public class NowPlayingCard {
    private final Activity act;
    private final FrameLayout slot;
    private final float d;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ComponentName listenerComponent;
    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { main.post(NowPlayingCard.this::refresh); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { main.post(NowPlayingCard.this::refresh); }
        @Override public void onAudioInfoChanged(MediaController.PlaybackInfo info) { main.post(NowPlayingCard.this::refresh); }
        @Override public void onSessionDestroyed() { main.post(NowPlayingCard.this::refresh); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = controllers -> refresh();
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (card.getVisibility() == View.VISIBLE) card.postDelayed(this, 1000L);
        }
    };

    private final LinearLayout card;
    private final ImageView art;
    private final ImageView playButton;
    private final TextView title, artist, elapsed, duration;
    private final FrameLayout progressTrack;
    private final View progressFill;
    private MediaSessionManager sessionManager;
    private MediaController activeCtrl;
    private boolean listening;

    public NowPlayingCard(Activity activity, FrameLayout cardSlot) {
        act = activity;
        slot = cardSlot;
        d = activity.getResources().getDisplayMetrics().density;
        listenerComponent = new ComponentName(activity, MediaNoteService.class);

        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(9), dp(12), dp(7));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(17));
        background.setColor(0xAA202630);
        background.setStroke(dp(1), 0x40FFFFFF);
        card.setBackground(background);
        card.setElevation(dp(8));

        LinearLayout top = new LinearLayout(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        art = new ImageView(activity);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        GradientDrawable artBackground = new GradientDrawable();
        artBackground.setCornerRadius(dp(10));
        art.setBackground(artBackground);
        top.addView(art, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout details = new LinearLayout(activity);
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(11), 0, dp(8), 0);
        top.addView(details, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        title = new TextView(activity);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(14);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setFontFeatureSettings("kern");
        details.addView(title, new LinearLayout.LayoutParams(-1, -2));

        artist = new TextView(activity);
        artist.setTextColor(0xBFFFFFFF);
        artist.setTextSize(11.5f);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(artist, new LinearLayout.LayoutParams(-1, -2));

        addButton(top, R.drawable.ic_media_previous, "Previous", this::skipPrevious);
        playButton = addButton(top, R.drawable.ic_media_pause, "Pause", this::togglePlayback);
        addButton(top, R.drawable.ic_media_next, "Next", this::skipNext);

        LinearLayout progressRow = new LinearLayout(activity);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams progressRowLp = new LinearLayout.LayoutParams(-1, dp(12));
        progressRowLp.topMargin = dp(5);
        card.addView(progressRow, progressRowLp);

        elapsed = makeTimeLabel();
        progressRow.addView(elapsed, new LinearLayout.LayoutParams(dp(34), -2));
        progressTrack = new FrameLayout(activity);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(2));
        track.setColor(0x55FFFFFF);
        progressTrack.setBackground(track);
        progressRow.addView(progressTrack, new LinearLayout.LayoutParams(0, dp(3), 1f));
        progressFill = new View(activity);
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(2));
        fill.setColor(0xFFB9D6FF);
        progressFill.setBackground(fill);
        progressTrack.addView(progressFill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
        duration = makeTimeLabel();
        duration.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        progressRow.addView(duration, new LinearLayout.LayoutParams(dp(38), -2));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(dp(430), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        card.setVisibility(View.GONE);
        slot.addView(card, cardLp);
    }

    private int dp(float value) { return (int) (value * d + 0.5f); }

    private TextView makeTimeLabel() {
        TextView label = new TextView(act);
        label.setTextColor(0x99FFFFFF);
        label.setTextSize(9);
        label.setSingleLine(true);
        return label;
    }

    private ImageView addButton(LinearLayout row, int icon, String description, Runnable action) {
        ImageView button = new ImageView(act);
        button.setImageResource(icon);
        button.setColorFilter(0xF2FFFFFF);
        button.setContentDescription(description);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setFocusable(true);
        button.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x20FFFFFF);
        button.setBackground(bg);
        button.setOnFocusChangeListener((view, focused) -> {
            bg.setColor(focused ? 0xFFFFFFFF : 0x20FFFFFF);
            button.setColorFilter(focused ? 0xFF18202A : 0xF2FFFFFF);
            view.animate().scaleX(focused ? 1.12f : 1f).scaleY(focused ? 1.12f : 1f).setDuration(140).start();
        });
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(button, lp);
        return button;
    }

    public void start() {
        if (listening) { refresh(); return; }
        try {
            sessionManager = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (sessionManager != null) {
                sessionManager.addOnActiveSessionsChangedListener(sessionsChanged, listenerComponent,
                        new Handler(Looper.getMainLooper()));
                listening = true;
            }
        } catch (Exception ignored) {
        }
        refresh();
    }

    public void stop() {
        if (listening && sessionManager != null) {
            try { sessionManager.removeOnActiveSessionsChangedListener(sessionsChanged); }
            catch (Exception ignored) {}
        }
        listening = false;
        setController(null);
        card.removeCallbacks(progressTick);
        slot.setVisibility(View.GONE);
    }

    private MediaController.TransportControls transport() {
        return activeCtrl == null ? null : activeCtrl.getTransportControls();
    }

    private void togglePlayback() {
        if (activeCtrl == null) return;
        PlaybackState state = activeCtrl.getPlaybackState();
        MediaController.TransportControls controls = transport();
        if (controls == null) return;
        if (state != null && state.getState() == PlaybackState.STATE_PLAYING) controls.pause();
        else controls.play();
        card.postDelayed(this::refresh, 250L);
    }

    private void skipPrevious() {
        MediaController.TransportControls controls = transport();
        if (controls != null) controls.skipToPrevious();
    }

    private void skipNext() {
        MediaController.TransportControls controls = transport();
        if (controls != null) controls.skipToNext();
    }

    private void setController(MediaController next) {
        boolean same = activeCtrl == next;
        if (!same && activeCtrl != null && next != null) {
            same = activeCtrl.getSessionToken().equals(next.getSessionToken());
        }
        if (same) return;
        if (activeCtrl != null) {
            try { activeCtrl.unregisterCallback(controllerCallback); } catch (Exception ignored) {}
        }
        activeCtrl = next;
        if (activeCtrl != null) {
            try { activeCtrl.registerCallback(controllerCallback, new Handler(Looper.getMainLooper())); }
            catch (Exception ignored) {}
        }
    }

    public void refresh() {
        MediaController selected = null;
        MediaMetadata selectedMetadata = null;
        PlaybackState selectedState = null;
        try {
            MediaSessionManager manager = sessionManager != null ? sessionManager
                    : (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> controllers = manager == null ? null : manager.getActiveSessions(listenerComponent);
            if (controllers != null) for (MediaController controller : controllers) {
                MediaController.PlaybackInfo info = controller.getPlaybackInfo();
                if (info == null || info.getPlaybackType() != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) continue;
                PlaybackState state = controller.getPlaybackState();
                if (!isActiveLocalState(state)) continue;
                MediaMetadata metadata = controller.getMetadata();
                if (metadata == null || TextUtils.isEmpty(metadata.getText(MediaMetadata.METADATA_KEY_TITLE))) continue;
                selected = controller;
                selectedMetadata = metadata;
                selectedState = state;
                break;
            }
        } catch (Exception ignored) {
        }

        if (selected == null) {
            setController(null);
            card.setVisibility(View.GONE);
            slot.setVisibility(View.GONE);
            card.removeCallbacks(progressTick);
            return;
        }

        setController(selected);
        title.setText(selectedMetadata.getText(MediaMetadata.METADATA_KEY_TITLE));
        CharSequence by = selectedMetadata.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (TextUtils.isEmpty(by)) by = selectedMetadata.getText(MediaMetadata.METADATA_KEY_ALBUM);
        artist.setText(TextUtils.isEmpty(by) ? selected.getPackageName() : by);
        Bitmap bitmap = selectedMetadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (bitmap == null) bitmap = selectedMetadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (bitmap == null) bitmap = selectedMetadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (bitmap != null) art.setImageBitmap(bitmap); else art.setImageResource(R.drawable.ic_music_note);

        boolean playing = selectedState != null && selectedState.getState() == PlaybackState.STATE_PLAYING;
        playButton.setImageResource(playing ? R.drawable.ic_media_pause : R.drawable.ic_media_play);
        playButton.setContentDescription(playing ? "Pause" : "Play");
        card.setVisibility(View.VISIBLE);
        slot.setVisibility(View.VISIBLE);
        card.removeCallbacks(progressTick);
        updateProgress();
        card.postDelayed(progressTick, 1000L);
    }

    private boolean isActiveLocalState(PlaybackState state) {
        if (state == null) return false;
        switch (state.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_PAUSED:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
                return true;
            default:
                return false;
        }
    }

    private void updateProgress() {
        if (activeCtrl == null) return;
        MediaMetadata metadata = activeCtrl.getMetadata();
        PlaybackState state = activeCtrl.getPlaybackState();
        long total = metadata == null ? 0L : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        long position = state == null ? 0L : Math.max(0L, state.getPosition());
        if (state != null && state.getState() == PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime() > 0) {
            position += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
        }
        position = total > 0 ? Math.min(total, position) : position;
        elapsed.setText(formatTime(position));
        duration.setText(formatTime(total));
        int width = progressTrack.getWidth();
        int fill = total > 0 && width > 0 ? (int) (width * Math.min(1f, position / (float) total)) : 0;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
        if (lp.width != fill) {
            lp.width = fill;
            progressFill.setLayoutParams(lp);
        }
    }

    private String formatTime(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60L, seconds % 60L);
    }
}
