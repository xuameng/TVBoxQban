package com.github.tvbox.osc.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.ui.fragment.PlayFragment;
import com.github.tvbox.osc.util.ImgUtilMusic;
import com.github.tvbox.osc.util.ScreenUtils;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.base.App;

import java.lang.ref.WeakReference;

public class MusicPlaybackService extends Service {
    private static final String CHANNEL_ID = "music_playback";
    private static final int NOTIFICATION_ID = 1001;
    private static final String ACTION_UPDATE = "com.github.tvbox.osc.music.UPDATE";
    private static final String ACTION_PLAY = "com.github.tvbox.osc.music.PLAY";
    private static final String ACTION_PAUSE = "com.github.tvbox.osc.music.PAUSE";
    private static final String ACTION_PREVIOUS = "com.github.tvbox.osc.music.PREVIOUS";
    private static final String ACTION_NEXT = "com.github.tvbox.osc.music.NEXT";
    private static final String ACTION_PLACEHOLDER = "com.github.tvbox.osc.music.PLACEHOLDER";
    private static final String ACTION_STOP = "com.github.tvbox.osc.music.STOP";
    private static final String ACTION_SEEK = "com.github.tvbox.osc.music.SEEK";
    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_SUBTITLE = "subtitle";
    private static final String EXTRA_ARTWORK = "artwork";
    private static final String EXTRA_POSITION = "position";
    private static final String EXTRA_DURATION = "duration";
    private static final String EXTRA_PLAYING = "playing";
    private static final String EXTRA_SEEK = "seek";
    //xuameng 回到正在播放的页面用的 action，供宿主 Activity 识别（不改宿主也不影响下面的实例复用）
    private static final String ACTION_SHOW_PLAY_PAGE = "com.github.tvbox.osc.action.SHOW_PLAY_PAGE";
    //xuameng 小窗/媒体会话点击来源标记
    public static final String EXTRA_FROM_MUSIC = "com.github.tvbox.osc.music.FROM_MUSIC";
    //xuameng 承载 PlayFragment 的播放页 Activity 候选，运行时按 Manifest 注册情况自动选
    private static final String PLAY_PAGE_ACTIVITY_DETAIL = ".ui.activity.DetailActivity";
    private static final String PLAY_PAGE_ACTIVITY_VIDEO = ".ui.activity.VideoActivity";

    private static MusicPlaybackService instance;
    private static WeakReference<PlayFragment> owner;

    private MediaSessionCompat mediaSession;
    private PendingIntent sessionActivity;
    private String title = "聚汇影视";
    private String subtitle = "";
    private String artworkUrl = "";
    private Bitmap artwork;
    private long position;
    private long duration;
    private boolean playing;
    private CustomTarget<Bitmap> artworkTarget;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    public static boolean isSupported(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
        return !ScreenUtils.isTv(context);
    }

    public static void update(Context context, PlayFragment fragment, String title, String subtitle,
                              String artwork, long position, long duration, boolean playing) {
        if (!isSupported(context)) return;
        owner = new WeakReference<>(fragment);
        Intent intent = new Intent(context, MusicPlaybackService.class).setAction(ACTION_UPDATE);
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_SUBTITLE, subtitle);
        intent.putExtra(EXTRA_ARTWORK, artwork);
        intent.putExtra(EXTRA_POSITION, position);
        intent.putExtra(EXTRA_DURATION, duration);
        intent.putExtra(EXTRA_PLAYING, playing);
        if (instance != null) {
            instance.handleIntent(intent);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context, PlayFragment fragment) {
        PlayFragment current = owner == null ? null : owner.get();
        if (fragment != null && current != null && current != fragment) return;
        owner = null;
        if (instance != null) {
            instance.stopPlaybackService();
        } else if (context != null) {
            context.stopService(new Intent(context, MusicPlaybackService.class));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        // xuameng关键修复：立刻前台化 防止崩溃
        startForeground(NOTIFICATION_ID, buildPlaceholderNotification());

        mediaSession = new MediaSessionCompat(this, "聚汇影视");
        mediaSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                PlayFragment fragment = getOwner();
                if (fragment != null) fragment.resumeFromMediaSession();
            }

            @Override
            public void onPause() {
                PlayFragment fragment = getOwner();
                if (fragment != null) fragment.pauseFromMediaSession();
            }

            @Override
            public void onSkipToPrevious() {
                PlayFragment fragment = getOwner();
                if (fragment != null) {
                    if (fragment.hasPre()){
                        pauseForSwitch();
                        fragment.playPrevious();
                    } else { 
                        App.showToastShort(getApplicationContext(), "已经是第一集了！");
                    }
                }
            }

            @Override
            public void onSkipToNext() {
                PlayFragment fragment = getOwner();
                if (fragment != null) {
                    if (fragment.hasNext()){
                        pauseForSwitch();
                        fragment.playNext(false);
                    } else { 
                        App.showToastShort(getApplicationContext(), "已经是最后一集了！");
                    }
                }
            }

            @Override
            public void onStop() {
                PlayFragment fragment = getOwner();
                if (fragment != null) fragment.stopFromMediaSession();
                stopPlaybackService();
            }

            @Override
            public void onSeekTo(long pos) {
                PlayFragment fragment = getOwner();
                if (fragment != null) fragment.seekFromMediaSession(pos);
            }
        }, new Handler(Looper.getMainLooper()));
        //xuameng 点击小窗/媒体面板统一回到正在播放的页面，不再用 App 启动入口 Intent（那是桌面图标语义，系统会重置任务栈，表现为重启）
        Intent launchIntent = buildSessionActivityIntent();
        if (launchIntent != null) {
            //xuameng requestCode 换成 1001，系统里的旧 PendingIntent 记录（启动入口版）不会被复用，新 flags 才会真正生效
            //xuameng 用 CANCEL_CURRENT：FLAG_UPDATE_CURRENT 只替换 extras，不更新已存在记录的 flags
            int flags = PendingIntent.FLAG_CANCEL_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            sessionActivity = PendingIntent.getActivity(this, 1001, launchIntent, flags);
            mediaSession.setSessionActivity(sessionActivity);
        }
    }

    //xuameng 构造回到正在播放的页面的 Intent：优先指向承载 PlayFragment 的播放页 Activity，全部候选都没命中才退回入口页面
    private Intent buildSessionActivityIntent() {
        String pkg = getPackageName();
        Intent intent = null;
        for (String cls : new String[]{pkg + PLAY_PAGE_ACTIVITY_DETAIL, pkg + PLAY_PAGE_ACTIVITY_VIDEO}) {
            try {
                //xuameng 只有已注册在 Manifest 里的 Activity 才查得到，避免点击时 ActivityNotFound
                getPackageManager().getActivityInfo(new ComponentName(pkg, cls), 0);
                intent = new Intent();
                intent.setClassName(pkg, cls);
                break;
            } catch (Exception ignore) {
                //xuameng 该候选不存在，继续试下一个
            }
        }
        if (intent == null) {
            //xuameng 才退回入口 Intent，避免点击完全没有反应
            intent = getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent == null) return null;
            //xuameng 退回入口页也要去掉桌面图标语义，否则系统仍按启动应用处理任务栈
            intent.removeCategory(Intent.CATEGORY_LAUNCHER);
            intent.setAction(ACTION_SHOW_PLAY_PAGE);
        }
        //xuameng 复用栈内已有实例：SINGLE_TOP 命中已有实例走 onNewIntent，REORDER_TO_FRONT 把已在后台的实例提到前台，都不重建
        //xuameng 不加 CLEAR_TOP：standard 模式下它会销毁播放页及其上页面并重建，表现就是重启 App
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(EXTRA_FROM_MUSIC, true);
        return intent;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (mediaSession == null) return START_NOT_STICKY;
        if (intent != null) handleIntent(intent);
        return START_NOT_STICKY;
    }

    private void handleIntent(Intent intent) {
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) fragment.stopFromMediaSession();
            stopPlaybackService();
            return;
        }
        if (ACTION_PLAY.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) fragment.resumeFromMediaSession();
            return;
        }
        if (ACTION_PAUSE.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) fragment.pauseFromMediaSession();
            return;
        }
        if (ACTION_PREVIOUS.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) {
                if (fragment.hasPre()){
                    pauseForSwitch();
                    fragment.playPrevious();
                } else { 
                    App.showToastShort(getApplicationContext(), "已经是第一集了！");
                }
            }
            return;
        }
        if (ACTION_NEXT.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) {
                if (fragment.hasNext()){
                    pauseForSwitch();
                    fragment.playNext(false);
                } else { 
                    App.showToastShort(getApplicationContext(), "已经是最后一集了！");
                }
            }
            return;
        }
        if (ACTION_SEEK.equals(action)) {
            PlayFragment fragment = getOwner();
            if (fragment != null) fragment.seekFromMediaSession(intent.getLongExtra(EXTRA_SEEK, 0));
            return;
        }
        if (ACTION_UPDATE.equals(action)) {
            acquirePlaybackLocks();
            title = intent.getStringExtra(EXTRA_TITLE);
            subtitle = intent.getStringExtra(EXTRA_SUBTITLE);
            String newArtworkUrl = intent.getStringExtra(EXTRA_ARTWORK);
            position = intent.getLongExtra(EXTRA_POSITION, 0);
            duration = intent.getLongExtra(EXTRA_DURATION, 0);
            playing = intent.getBooleanExtra(EXTRA_PLAYING, false);
            updateArtwork(newArtworkUrl);
            updateSession();
            startForeground(NOTIFICATION_ID, buildNotification());
        }
    }

    private void updateArtwork(String url) {
        if (TextUtils.equals(artworkUrl, url)) return;
        artworkUrl = url == null ? "" : url;
        artwork = null;
        if (TextUtils.isEmpty(artworkUrl)) return;
        if (artworkTarget != null) Glide.with(this).clear(artworkTarget);
        artworkTarget = new CustomTarget<Bitmap>() {
            @Override
            public void onResourceReady(Bitmap resource, Transition<? super Bitmap> transition) {
                artwork = resource;
                updateSession();
                NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
            }

            @Override
            public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
            }
        };
        Glide.with(this).asBitmap().load(ImgUtilMusic.getImageModel(artworkUrl)).override(256, 256).into(artworkTarget);
    }

    private void updateSession() {
        if (mediaSession == null) return;
        MediaMetadataCompat.Builder metadata = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, subtitle);
        if (duration > 0) metadata.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration);
        if (!TextUtils.isEmpty(artworkUrl)) {
            metadata.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artworkUrl);
        }
        //xuameng 解决投屏图标不显示图片
        //if (artwork != null) metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork);
        if (artwork != null) {
            metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork);
            metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, artwork);
        } else {
            // xuameng没图用 app_music 图标 bitmap
            Bitmap def = BitmapFactory.decodeResource(getResources(), R.drawable.app_music);
            metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, def);   //xuameng封面图标
            metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, def); //xuameng投屏图标
        }
        mediaSession.setMetadata(metadata.build());
        long action = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SEEK_TO
                | PlaybackStateCompat.ACTION_STOP;
        int state = playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(action)
                .setState(state, position, playing ? 1f : 0f)
                .build());
        //xuameng 每次刷新会话时同步一次点击入口，避免系统侧长期持旧对象
        if (sessionActivity != null) mediaSession.setSessionActivity(sessionActivity);
        mediaSession.setActive(true);
    }

    private void pauseForSwitch() {
        playing = false;
        position = 0;
        updateSession();
        startForeground(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        if (mediaSession == null) return new NotificationCompat.Builder(this, CHANNEL_ID).build();
        NotificationCompat.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new NotificationCompat.Builder(this, CHANNEL_ID)
                : new NotificationCompat.Builder(this);
        builder.setSmallIcon(R.drawable.app_icon)  //xuameng 图标中右下角的小图标
                .setContentTitle(title)
                .setContentText(subtitle)
                .setContentIntent(sessionActivity)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .setDeleteIntent(actionIntent(ACTION_STOP))
                .setStyle(new MediaStyle().setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(1, 2, 3));
        if (artwork != null) builder.setLargeIcon(artwork);
        builder.addAction(new NotificationCompat.Action(R.drawable.media_action_placeholder, "", actionIntent(ACTION_PLACEHOLDER)));
        builder.addAction(new NotificationCompat.Action(R.drawable.exo_icon_previous, "上一首", actionIntent(ACTION_PREVIOUS)));
        builder.addAction(new NotificationCompat.Action(playing ? R.drawable.exo_icon_pause : R.drawable.exo_icon_play,
                playing ? "暂停" : "播放", actionIntent(playing ? ACTION_PAUSE : ACTION_PLAY)));
        builder.addAction(new NotificationCompat.Action(R.drawable.exo_icon_next, "下一首", actionIntent(ACTION_NEXT)));
        return builder.build();
    }

    private PendingIntent actionIntent(String action) {
        Intent intent = new Intent(this, MusicPlaybackService.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(this, action.hashCode(), intent, flags);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "音乐播放", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("音乐后台播放控制");
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    private void acquirePlaybackLocks() {
        try {
            if (wakeLock == null) {
                PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
                if (powerManager != null) {
                    wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TVBox:MusicPlayback");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire();
                LOG.i("echo-music wake lock acquired");
            }
        } catch (Throwable th) {
            LOG.i("echo-music wake lock acquire failed: " + th.getMessage());
        }
        try {
            if (wifiLock == null) {
                WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wifiManager != null) {
                    wifiLock = wifiManager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "TVBox:MusicPlayback");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
                LOG.i("echo-music wifi lock acquired");
            }
        } catch (Throwable th) {
            LOG.i("echo-music wifi lock acquire failed: " + th.getMessage());
        }
    }

    private void releasePlaybackLocks() {
        try {
            if (wifiLock != null && wifiLock.isHeld()) {
                wifiLock.release();
                LOG.i("echo-music wifi lock released");
            }
        } catch (Throwable th) {
            LOG.i("echo-music wifi lock release failed: " + th.getMessage());
        } finally {
            wifiLock = null;
        }
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
                LOG.i("echo-music wake lock released");
            }
        } catch (Throwable th) {
            LOG.i("echo-music wake lock release failed: " + th.getMessage());
        } finally {
            wakeLock = null;
        }
    }

    private PlayFragment getOwner() {
        return owner == null ? null : owner.get();
    }

    private void stopPlaybackService() {
        playing = false;
        releasePlaybackLocks();
        if (artworkTarget != null) Glide.with(this).clear(artworkTarget);
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopPlaybackService();
        instance = null;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    //xuameng 新增占位通知防止初始化晚崩溃
    private Notification buildPlaceholderNotification() {
        NotificationCompat.Builder builder =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? new NotificationCompat.Builder(this, CHANNEL_ID)
                        : new NotificationCompat.Builder(this);

        builder.setSmallIcon(R.drawable.app_icon)
                .setContentTitle("聚汇影视")
                .setContentText("正在准备音乐播放...")
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true);

        return builder.build();
    }

}
