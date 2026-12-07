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

private float mBitmapCueScale = 1f;   // xuameng PGS/位图字幕缩放倍数，1f 为原始大小
private List<Cue> mLastCues;   // xuameng 缓存原始字幕，缩放变化时可立即重绘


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


/** xuameng 设置位图字幕(PGS)缩放倍数：1f=原始，0.5f=一半，2f=两倍 */
public void setBitmapSubtitleScale(float scale) {
    if (scale <= 0f) {
        scale = 1f;
    }
    mBitmapCueScale = scale;
    // 倍数变化后立刻用缓存的原始字幕重绘一次
    if (mExoSubtitleView != null && mLastCues != null) {
        mExoSubtitleView.setCues(scaleBitmapCues(mLastCues));
    }
}

@Override
public void onCues(@NonNull List<Cue> cues) {   //xuameng用于显示ExoPlayer内置字幕
    mLastCues = cues;                            // 先缓存原始字幕
    if (mExoSubtitleView != null) {
        mExoSubtitleView.setCues(scaleBitmapCues(cues));   // 缩放后再显示
    }
}


/** xuameng 位图字幕居中缩放：强制水平居中，垂直向上扩展 */
private List<Cue> scaleBitmapCues(List<Cue> cues) {
    if (cues == null || cues.isEmpty() || mBitmapCueScale == 1f) {
        return cues;
    }
    List<Cue> out = new ArrayList<>(cues.size());
    
    // 限制缩放倍数
    float safeScale = Math.max(0.5f, Math.min(mBitmapCueScale, 3.0f));

    for (Cue cue : cues) {
        if (cue.bitmap != null) {
            Cue.Builder b = cue.buildUpon();

            // --- 1. 水平方向：强制居中逻辑 ---
            if (cue.size != Cue.DIMEN_UNSET) {
                float oldSize = cue.size;
                float newSize = oldSize * safeScale;
                b.setSize(newSize);
                
                // 核心修复：无论原 position 是多少，我们都尝试将其“视觉中心”对齐到屏幕中心 (0.5f)
                // ExoPlayer 中，position 0.5f 通常代表屏幕水平中心。
                // 如果原字幕是居中的，它的 position 应该接近 0.5f。
                // 如果原字幕偏左/右，我们保持其相对偏移，但确保放大时是以“当前视觉中心”为轴。
                
                // 简单有效的策略：如果原 position 存在，我们假设它是基于左侧锚点。
                // 为了让它居中放大，我们需要让它的“中心点”保持不变。
                // 原中心点 = position + oldSize / 2
                // 新 position = 原中心点 - newSize / 2
                
                if (cue.position != Cue.DIMEN_UNSET) {
                    float oldCenter = cue.position + (oldSize / 2.0f);
                    float newPosition = oldCenter - (newSize / 2.0f);
                    
                    // 边界保护：防止移出屏幕
                    // 如果 newPosition < 0，说明字幕太宽，强行居中会超出左边界。
                    // 此时我们让它靠左对齐 (position=0)，或者保持最小值。
                    if (newPosition < 0) {
                        b.setPosition(0.0f);
                    } else if (newPosition + newSize > 1.0f) {
                        // 如果超出右边界，靠右对齐
                        b.setPosition(1.0f - newSize);
                    } else {
                        b.setPosition(newPosition);
                    }
                } else {
                    // 如果没有 position，默认设为居中
                    b.setPosition(0.5f - (newSize / 2.0f));
                }
            }

            // --- 2. 垂直方向：向上扩展逻辑 ---
            if (cue.bitmapHeight != Cue.DIMEN_UNSET) {
                float oldHeight = cue.bitmapHeight;
                float newHeight = oldHeight * safeScale;
                b.setBitmapHeight(newHeight);
                
                // 垂直方向：保持 line 不变。
                // 只要 XML 中 layout_gravity="bottom" 且 height="match_parent"，
                // 字幕就会基于底部向上绘制。
                if (cue.line != Cue.DIMEN_UNSET) {
                    b.setLine(cue.line, cue.lineType);
                }
            }

            out.add(b.build());
        } else {
            out.add(cue);
        }
    }
    return out;
}






}
