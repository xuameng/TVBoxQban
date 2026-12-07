package xyz.doikki.videoplayer.exo;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.util.Log;  //xuameng 错误日志
import android.view.Surface;
import android.view.SurfaceHolder;
import androidx.annotation.NonNull;  //xuameng用于显示字幕等

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.analytics.DefaultAnalyticsCollector;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.TrackGroupArray;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.MappingTrackSelector;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;
import com.google.android.exoplayer2.util.Clock;
import com.google.android.exoplayer2.util.EventLogger;
import com.google.android.exoplayer2.video.VideoSize;
import com.google.android.exoplayer2.ui.SubtitleView;  //xuameng用于显示字幕
import com.google.android.exoplayer2.text.Cue;  //xuameng用于显示字幕
import com.google.android.exoplayer2.ui.CaptionStyleCompat;  //xuameng用于显示字幕
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;

import android.graphics.Color;     //xuameng用于显示字幕
import com.github.tvbox.osc.util.HawkConfig;  //xuameng EXO解码
import com.orhanobut.hawk.Hawk; //xuameng EXO解码
import com.github.tvbox.osc.util.AudioTrackMemory;  //xuameng记忆选择音轨
import com.github.tvbox.osc.base.App;  //xuameng 提示消息

import java.util.List;   //xuameng用于显示字幕
import java.util.Map;
import java.util.ArrayList;

import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.player.VideoViewManager;
import xyz.doikki.videoplayer.util.PlayerUtils;

public class ExoMediaPlayer extends AbstractPlayer implements Player.Listener {

    protected Context mAppContext;
    protected SimpleExoPlayer mMediaPlayer;
    protected MediaSource mMediaSource;
    protected ExoMediaSourceHelper mMediaSourceHelper;
    private PlaybackParameters mSpeedPlaybackParameters;
    private boolean mIsPreparing;
    private DefaultLoadControl mLoadControl;
    private DefaultRenderersFactory mRenderersFactory;
    private DefaultTrackSelector mTrackSelector;
    protected ExoTrackNameProvider trackNameProvider;
    private static AudioTrackMemory memory;    //xuameng记忆选择音轨
    private SubtitleView mExoSubtitleView; // 用于显示ExoPlayer内置字幕

    private int errorCode = -100;   //xuameng错误日志
    private String mLastUri;   //xuameng 上次播放地址
    private Map<String, String> mLastHeaders;  //xuameng 上次头部
    private int mRetryCount = 0; // xuameng当前重试次数
    private static final int MAX_RETRY_COUNT = 3; // xuameng最大重试次数

    public ExoMediaPlayer(Context context) {
        mAppContext = context.getApplicationContext();
        mMediaSourceHelper = ExoMediaSourceHelper.getInstance(context);
    }

    @Override
    public void initPlayer() {
        // xuameng释放旧实例
        if (mMediaPlayer != null) {
            mMediaPlayer.removeListener(this);
            mMediaPlayer.release();
        }

        // xuameng渲染器配置  自动exoDecode=true为软解  false为硬解  手动exoSelect 0为没记录 1为硬解 2为软解。exoSelect优先
        boolean exoDecode = Hawk.get(HawkConfig.EXO_PLAYER_DECODE, false);
        int exoSelect = Hawk.get(HawkConfig.EXO_PLAY_SELECTCODE, 0);

        // ExoPlayer 解码模式选择逻辑
        boolean useSoftDecode;

        if (exoSelect > 0) {
            // 手动选择模式
            useSoftDecode = (exoSelect == 2); // 1=硬解，2=软解
        } else {
            // 自动模式：由 exoDecode 决定
            useSoftDecode = exoDecode;
        }

        // 用自定义 MediaCodecSelector 主要用于 DV → HEVC转换 尽量可以显示出图像
        MediaCodecSelector mediaCodecSelector =
                new DvFallbackMediaCodecSelector(useSoftDecode);

        // 构建 RendererFactory
        if (useSoftDecode) {
            mRenderersFactory = new DefaultRenderersFactory(mAppContext)
                    .setMediaCodecSelector(mediaCodecSelector)  // MediaCodecSelector
                    .setEnableDecoderFallback(true)
                    .setExtensionRendererMode(
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                    );
        } else {
            mRenderersFactory = new DefaultRenderersFactory(mAppContext)
                    .setEnableDecoderFallback(true)
                    .setExtensionRendererMode(
                            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                    );
        }

        // xuameng轨道选择器配置
        mTrackSelector = new DefaultTrackSelector(mAppContext);

        //xuameng加载策略控制  
        mLoadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                    DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                    DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                    DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                    DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS)
            .setBackBuffer(0, false)
            .build();

        mTrackSelector.setParameters(
        mTrackSelector.getParameters().buildUpon()
            .setPreferredTextLanguages("zh", "chi", "zh-CN", "zh-TW", "en")      // 设置首选字幕语言为中文
            .setPreferredAudioLanguages("zh", "chi", "zh-CN", "zh-TW", "en")     // 设置首选音频语言为中文
        .build());                         // 必须调用build()完成构建

        mMediaPlayer = new SimpleExoPlayer.Builder(
                mAppContext,
                mRenderersFactory,  // xuameng使用已配置的实例
                mTrackSelector,
                new DefaultMediaSourceFactory(mAppContext),
                mLoadControl,
                DefaultBandwidthMeter.getSingletonInstance(mAppContext),
                new DefaultAnalyticsCollector(Clock.DEFAULT))
                .build();
        setOptions();

        //播放器日志
        if (VideoViewManager.getConfig().mIsEnableLog && mTrackSelector instanceof MappingTrackSelector) {
            mMediaPlayer.addAnalyticsListener(new EventLogger((MappingTrackSelector) mTrackSelector, "ExoPlayer"));
        }

        mMediaPlayer.addListener(this);
    }
    public DefaultTrackSelector getTrackSelector() {
        return mTrackSelector;
    }

    @Override
    public void onTracksChanged(@NonNull Tracks tracks) {
        Player.Listener.super.onTracksChanged(tracks);
        trackNameProvider = new ExoTrackNameProvider(mAppContext.getResources());
    }

    @Override
    public void setDataSource(String path, Map<String, String> headers) {
        mLastUri = path;   //xuameng 记录上次播放地址
        mLastHeaders = headers;  //xuameng 记录上次头部
        mMediaSource = mMediaSourceHelper.getMediaSource(path, headers, false, errorCode);
    }

    @Override
    public void setDataSource(AssetFileDescriptor fd) {
        //no support
    }

    @Override
    public void start() {
        if (mMediaPlayer == null)
            return;
        mMediaPlayer.setPlayWhenReady(true);
    }

    @Override
    public void pause() {
        if (mMediaPlayer == null)
            return;
        mMediaPlayer.setPlayWhenReady(false);
    }

    @Override
    public void stop() {
        if (mMediaPlayer == null)
            return;
        mMediaPlayer.stop();
    }

    @Override
    public void prepareAsync() {
        if (mMediaPlayer == null)
            return;
        if (mMediaSource == null) return;
        if (mSpeedPlaybackParameters != null) {
            mMediaPlayer.setPlaybackParameters(mSpeedPlaybackParameters);
        }
        mIsPreparing = true;
        mMediaPlayer.setMediaSource(mMediaSource, getStartPosition());
        markStartPositionApplied();
        mMediaPlayer.prepare();
    }

    @Override
    public void reset() {
        if (mMediaPlayer != null) {
            mMediaPlayer.stop();
            mMediaPlayer.clearMediaItems();
            mMediaPlayer.setVideoSurface(null);
            mIsPreparing = false;
        }
        mLastCues = null;        // ★ xuameng 换片清掉旧字幕缓存
        mPgsLift = 0f;           // ★ 归位，防下一部片继承抬升值
        mBitmapCueScale = 1f;
    }

    @Override
    public boolean isPlaying() {
        if (mMediaPlayer == null)
            return false;
        int state = mMediaPlayer.getPlaybackState();
        switch (state) {
            case Player.STATE_BUFFERING:
            case Player.STATE_READY:
                return mMediaPlayer.getPlayWhenReady();
            case Player.STATE_IDLE:
            case Player.STATE_ENDED:
            default:
                return false;
        }
    }

    @Override
    public void seekTo(long time) {
        if (mMediaPlayer == null)
            return;
        mMediaPlayer.seekTo(PlayerUtils.safeTimeMs(time));
    }

    @Override
    public void release() {
        if (mMediaPlayer != null) {
            mMediaPlayer.removeListener(this);
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        mIsPreparing = false;
        mSpeedPlaybackParameters = null;
mLastCues = null;
    }

    @Override
    public long getCurrentPosition() {
        if (mMediaPlayer == null)
            return 0;
        return mMediaPlayer.getCurrentPosition();
    }

    @Override
    public long getDuration() {
        if (mMediaPlayer == null)
            return 0;
        return mMediaPlayer.getDuration();
    }

    @Override
    public int getBufferedPercentage() {
        return mMediaPlayer == null ? 0 : mMediaPlayer.getBufferedPercentage();
    }

    @Override
    public int getAudioSessionId() {       //XUAMENG 获取音频ID
        return mMediaPlayer.getAudioSessionId();
    }

    @Override
    public void setSurface(Surface surface) {
        if (mMediaPlayer != null) {
            mMediaPlayer.setVideoSurface(surface);
        }
    }

    @Override
    public void setDisplay(SurfaceHolder holder) {
        if (holder == null)
            setSurface(null);
        else
            setSurface(holder.getSurface());
    }

    @Override
    public void setVolume(float leftVolume, float rightVolume) {
        if (mMediaPlayer != null)
            mMediaPlayer.setVolume((leftVolume + rightVolume) / 2);
    }

    @Override
    public void setLooping(boolean isLooping) {
       if (mMediaPlayer != null)
            mMediaPlayer.setRepeatMode(isLooping ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF);
    }

    @Override
    public void setOptions() {
        //准备好就开始播放
        mMediaPlayer.setPlayWhenReady(true);
    }

    @Override
    public void setSpeed(float speed) {
        PlaybackParameters playbackParameters = new PlaybackParameters(speed);
        mSpeedPlaybackParameters = playbackParameters;
        if (mMediaPlayer != null) {
            mMediaPlayer.setPlaybackParameters(playbackParameters);
        }
    }

    @Override
    public float getSpeed() {
        if (mSpeedPlaybackParameters != null) {
            return mSpeedPlaybackParameters.speed;
        }
        return 1f;
    }

    @Override
    public long getTcpSpeed() {
        return PlayerUtils.getNetSpeed(mAppContext);
    }

    @Override
    public void onPlaybackStateChanged(int playbackState) {
        if (mPlayerEventListener == null) return;
        if (mIsPreparing) {
            if (playbackState == Player.STATE_READY) {
                mPlayerEventListener.onPrepared();
                mPlayerEventListener.onInfo(MEDIA_INFO_RENDERING_START, 0);
                mIsPreparing = false;
            }
            return;
        }
        switch (playbackState) {
            case Player.STATE_BUFFERING:
                mPlayerEventListener.onInfo(MEDIA_INFO_BUFFERING_START, getBufferedPercentage());
                break;
            case Player.STATE_READY:
                mPlayerEventListener.onInfo(MEDIA_INFO_BUFFERING_END, getBufferedPercentage());
                break;
            case Player.STATE_ENDED:
                mPlayerEventListener.onCompletion();
                break;
            case Player.STATE_IDLE:
                break;
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        String progressKey = Hawk.get(HawkConfig.EXO_PROGRESS_KEY, "");
        errorCode = error.errorCode;
        Log.e("EXOPLAYER", "" + error.errorCode);      //xuameng音频出错后尝试重播

        if (errorCode == 5001 || errorCode == 5002 || errorCode == 4001 || errorCode == 4002 || errorCode == 4003){
            memory.getInstance(mAppContext).deleteExoTrack(progressKey);   //xuameng删除记忆音轨
        }

        // ====== xuameng 新增：处理 BehindLiveWindowException 错误======
        if (errorCode == 1002) {
            // 将播放器定位到直播窗口的默认（实时）位置
            if (mMediaPlayer != null) {
                mMediaPlayer.seekToDefaultPosition();
                // 可选：重新准备并开始播放
                mMediaPlayer.prepare();
                mMediaPlayer.setPlayWhenReady(true);
            }
            // 重置通用重试计数器，避免与下面的重试逻辑冲突
            mRetryCount = 0;
            return; // 直接返回，不触发外层的 onError 回调
        }
        // ====== 新增结束 ======

        if (errorCode == 3001 || errorCode == 3002 || errorCode == 3003 || errorCode == 3004 || errorCode == 2000) {   //出现错误直播用M3U8方式解码
            if (mRetryCount < MAX_RETRY_COUNT) {                // xuameng检查是否超过最大重试次数
                mRetryCount++;                                  // xuameng未超过，执行重试 增加重试计数
                if (mMediaPlayer != null) {                     // xuameng重置播放器状态
                    mMediaPlayer.stop();
                    mMediaPlayer.clearMediaItems();
                    mIsPreparing = false;                       // xuameng可选：重置一些状态变量
                }
                // xuameng重新尝试播放
                if (mLastUri != null) {
                    setDataSource(mLastUri, mLastHeaders);
                    prepareAsync();
                    start();
                    return; // 避免触发外层 onError 回调
                }
            } else {
                mRetryCount = 0;    // 重置重试次数，避免影响下一次播放
            }
        }
        if (mPlayerEventListener != null) {
            mPlayerEventListener.onError();
        }
    }

    @Override
    public void onVideoSizeChanged(VideoSize videoSize) {
        if (mPlayerEventListener != null) {
            mPlayerEventListener.onVideoSizeChanged(videoSize.width, videoSize.height);
            if (videoSize.unappliedRotationDegrees > 0) {
                mPlayerEventListener.onInfo(MEDIA_INFO_VIDEO_ROTATION_CHANGED, videoSize.unappliedRotationDegrees);
            }
        }
    }

private float mBitmapCueScale = 1f;
private List<Cue> mLastCues;
private boolean  mForceCenterBitmap = true;   // xuameng PGS 一律按画面中心对齐
private float mPgsLift = 0f;                   // xuameng ★ 垂直抬高量(fraction)，0=完全用 PGS 默认位置

    public void setSubtitleView(SubtitleView subtitleView) {       // 用于显示ExoPlayer内置字幕
        this.mExoSubtitleView = subtitleView;
        // 设置字幕样式，添加黑色边框效果
        if (subtitleView != null) {
            CaptionStyleCompat style = new CaptionStyleCompat(
            Color.WHITE,        // 文字颜色
            Color.TRANSPARENT,  // 背景颜色（透明）
            Color.TRANSPARENT,  // 窗口颜色（也设为透明）
            CaptionStyleCompat.EDGE_TYPE_OUTLINE, // 边缘类型为轮廓
            Color.BLACK,        // 边缘颜色（黑色边框）
            null                // 字体族
            );
            subtitleView.setApplyEmbeddedFontSizes(false);  //xuameng 可以调整字体大小
            subtitleView.setStyle(style);
        }
    }

// ===================== xuameng PGS 位图字幕缩放 =====================
    private float mBitmapCueScale = 1f;                 // 当前缩放倍数
    private float mPgsLift = 0f;                        // 垂直抬高量(fraction)，0 = 完全用片源位置
    private List<Cue> mLastCues;                        // 永远存"原始"cue，避免多次缩放叠加
    private boolean mForceCenterBitmap = true;          // xuameng PGS 一律按画面中心对齐（治全屏放大跑右侧）

    public void setSubtitleView(SubtitleView subtitleView) {       // 用于显示ExoPlayer内置字幕
        this.mExoSubtitleView = subtitleView;
        // 设置字幕样式，添加黑色边框效果
        if (subtitleView != null) {
            CaptionStyleCompat style = new CaptionStyleCompat(
                    Color.WHITE,                        // 文字颜色
                    Color.TRANSPARENT,                  // 背景颜色（透明）
                    Color.TRANSPARENT,                  // 窗口颜色（也设为透明）
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, // 边缘类型为轮廓
                    Color.BLACK,                        // 边缘颜色（黑色边框）
                    null                                // 字体族
            );
            subtitleView.setApplyEmbeddedFontSizes(false);  // xuameng 可以调整字体大小
            subtitleView.setStyle(style);
            // 注意：setBottomPaddingFraction 对 PGS 无效（PGS 的 cue.line 永远有值），
            //       垂直位置一律由 scaleBitmapCues 里的 Cue.line 决定，别在 XML/这里折腾 padding。
        }
    }

    /**
     * xuameng 位图字幕(PGS)缩放：
     * scale==1 也做一次水平居中归一化；
     * lift==0 时垂直原封不动（片源怎么摆就怎么摆），lift>0 才从片源 line 往上让一点。
     */
    private List<Cue> scaleBitmapCues(List<Cue> cues) {
        if (cues == null || cues.isEmpty()) return cues;

        float s = mBitmapCueScale;
        if (s <= 0f) s = 1f;
        if (s < 0.5f) s = 0.5f;
        if (s > 3.0f) s = 3.0f;

        final float lift = mPgsLift;     // ★ 0 = 一律用片源 line，一个像素都不挪

        List<Cue> out = new ArrayList<>(cues.size());

        for (Cue cue : cues) {
            if (cue.bitmap == null) {
                out.add(cue);            // 文字字幕交给 setFixedTextSize 管，别动
                continue;
            }

            // ===== 水平：显式 int，绝不让 float 混进来 =====
            final int anchor = Cue.ANCHOR_TYPE_MIDDLE;

            // 原宽：片源没给就兜底 0.75（留够放大余量，别一放大就横贯全屏）
            float w = cue.size;
            if (w == Cue.DIMEN_UNSET || w <= 0f) w = 0.75f;

            float newW = w * s;
            if (newW > 0.95f) newW = 0.95f;             // 留边，防贴边被裁

            float pos = 0.5f;                           // 强制居中
            if (!mForceCenterBitmap) {
                float c = cue.position;
                if (c == Cue.DIMEN_UNSET) c = 0.5f;
                if (c < newW / 2f) c = newW / 2f;
                if (c > 1f - newW / 2f) c = 1f - newW / 2f;
                pos = c;
            }

            Cue.Builder b = cue.buildUpon()
                    .setSize(newW)
                    .setPosition(pos)
                    .setPositionAnchor(anchor);

            // ========== ★ 垂直：lift==0 → 一字不碰；lift>0 → 才往上抬 ==========
            if (lift > 0f && cue.line != Cue.DIMEN_UNSET) {
                float line = cue.line - lift;           // END 锚点下：减 = 往上抬
                if (line < 0.70f) line = 0.70f;         // 别抬过头顶
                b.setLine(line, Cue.LINE_TYPE_FRACTION);
                b.setLineAnchor(Cue.ANCHOR_TYPE_END);   // 抬的时候才统一成底锚，算得准
            }
            // ==================================================================

            if (cue.bitmapHeight != Cue.DIMEN_UNSET) {
                b.setBitmapHeight(cue.bitmapHeight * s);
            }
            out.add(b.build());
        }
        return out;
    }

    /** xuameng 设置位图字幕(PGS)缩放倍数（垂直不抬，保持片源位置） */
    public void setBitmapSubtitleScale(float scale) {
        setBitmapSubtitleScale(scale, 0f);
    }

    /** xuameng 设置位图字幕(PGS)缩放倍数 + 垂直抬高量 */
    public void setBitmapSubtitleScale(float scale, float lift) {
        if (scale <= 0f) scale = 1f;
        if (scale < 0.5f) scale = 0.5f;
        if (scale > 3.0f) scale = 3.0f;
        if (lift < 0f) lift = 0f;
        if (lift > 0.20f) lift = 0.20f;                 // 硬封顶，再大字幕飘到半屏

        boolean changed = Math.abs(scale - mBitmapCueScale) >= 0.001f
                || Math.abs(lift - mPgsLift) >= 0.001f;
        mBitmapCueScale = scale;
        mPgsLift = lift;

        // ★ 只认 changed。原来那个 "|| mLastCues != null" 删了：
        //   它在播片期恒为 true，等于早退失效，还会在 prepare 前闪上一部的旧字幕
        if (changed) {
            repostBitmapCues();
        }
    }

    /** xuameng 全屏/小窗切换后必须调一次：用缓存原始 cue 按当前倍数重绘，治"回全屏又偏右" */
    public void repostBitmapCues() {
        if (mExoSubtitleView != null && mLastCues != null) {
            mExoSubtitleView.setCues(scaleBitmapCues(mLastCues));
        }
    }

    @Override
    public void onCues(@NonNull List<Cue> cues) {
        mLastCues = cues;                     // 存"原始"cue，永远从原始再算，避免多次缩放叠加
        if (mExoSubtitleView != null) {
            mExoSubtitleView.setCues(scaleBitmapCues(cues));
        }
    }

    /** xuameng 切轨道/切清晰度会清空字幕，补发一次，防切换后掉回片源默认位置 */
    public void refreshSubtitle() {
        repostBitmapCues();
    }
    // ===================== PGS 缩放 END ==================================

}
