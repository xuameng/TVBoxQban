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


/** xuameng 位图字幕居中缩放：从中心向外放大，限制最大缩放避免底部裁切 */
private List<Cue> scaleBitmapCues(List<Cue> cues) {
    if (cues == null || cues.isEmpty() || mBitmapCueScale == 1f) {
        return cues;
    }
    List<Cue> out = new ArrayList<>(cues.size());
    // 居中补偿偏移系数：(放大倍数 - 1) / 2
    float centerOffsetFactor = (mBitmapCueScale - 1f) / 2f; 

    for (Cue cue : cues) {
        if (cue.bitmap != null) {
            Cue.Builder b = cue.buildUpon();

            // 1. 先限制最大缩放倍数，避免过度放大超出视图边界被裁切 (建议范围 0.5 ~ 3.0)
            float safeScale = Math.max(0.5f, Math.min(mBitmapCueScale, 3.0f));

            // 2. 缩放宽高比例
            if (cue.size != Cue.DIMEN_UNSET) {
                float newSize = cue.size * safeScale;
                b.setSize(newSize);
                
                // 水平居中补偿：放大后自动向左偏移，抵消向右延伸的位移
                // 注意：position 通常也是 fraction (0-1)，需要确保 cue.positionType 匹配
                if (cue.position != Cue.DIMEN_UNSET) {
                    // 计算位置偏移量：(新宽度 - 旧宽度) / 2
                    // 如果 position 是百分比(0-100)或比例(0-1)，这里需要根据 cue.positionType 调整计算逻辑
                    // 假设 position 是比例 (0.0-1.0) 且 type 为 FRACTION
                    float positionOffset = (newSize - cue.size) * 0.5f;
                    
                    // 只有当 positionType 是 FRACTION 时，直接相减才符合“居中”逻辑
                    // 如果是 ANCHOR_TYPE_START 等，逻辑可能不同，但通常 PGS 使用默认锚点
                    float newPosition = cue.position - positionOffset;
                    
                    // 防止超出左边界 (0.0)
                    b.setPosition(Math.max(0f, newPosition), cue.positionType); 
                }
            }

            // 3. 垂直方向适配：实现从下往上居中放大，避免底部裁切
            if (cue.bitmapHeight != Cue.DIMEN_UNSET) {
                float newBitmapHeight = cue.bitmapHeight * safeScale;
                b.setBitmapHeight(newBitmapHeight);
                
                // 垂直居中补偿
                if (cue.line != Cue.DIMEN_UNSET) {
                    // 计算高度差的一半
                    float heightDiff = (newBitmapHeight - cue.bitmapHeight);
                    
                    // 如果 line 是比例 (LINE_TYPE_FRACTION)，我们需要知道父容器的高度才能准确计算像素偏移
                    // 但 Cue.Builder 中 line 是独立于具体像素的抽象值。
                    // 对于 PGS 字幕，ExoPlayer 通常将 line 视为相对于字幕区域的比例或绝对行。
                    
                    // 【关键修复】：setLine 必须传入第二个参数 lineType
                    // 我们保持原有的 lineType 不变
                    float newLine = cue.line;
                    
                    // 简单的居中逻辑：如果原本是底部对齐，放大后为了保持视觉中心不动，
                    // 实际上不需要修改 line 值，而是依赖 SubtitleView 的 gravity 或 padding。
                    // 但如果你希望强制“向上移动”以抵消向下增长：
                    // 注意：这里很难直接通过 line 做完美的像素级居中，因为 line 的单位可能是“行”也可能是“比例”。
                    // 最稳妥的方式是：如果不改 line，PGS 会向下生长。
                    // 若要向上生长，需减小 line 值。
                    
                    // 假设 lineType 是 LINE_TYPE_FRACTION (0.0=top, 1.0=bottom)
                    if (cue.lineType == Cue.LINE_TYPE_FRACTION) {
                         // 高度增加量在比例上的体现 = 高度差 / 视图总高度
                         // 由于这里拿不到视图总高度，我们只能做一个近似处理，或者依赖 SubtitleView 的 setBottomPaddingFraction
                         
                         // 替代方案：不修改 line，而是依靠你在 PlayFragment 中设置的 
                         // mExoSubtitleView.setBottomPaddingFraction(...) 来预留空间
                         // 这样字幕变大时，只要不超过 padding 预留的空间，就不会被裁切，且始终基于底部对齐
                    } 
                    
                    // 如果你坚持要修改 line 来实现“视觉上”的居中/上移：
                    // 这里为了编译通过，先保留原 line 值和类型，或者你可以尝试减去一个估算值
                    // b.setLine(newLine, cue.lineType); 
                    
                    // 【更推荐的简单做法】：
                    // 对于 PGS，通常不建议动态修改 line 来做居中，因为容易错位。
                    // 建议只缩放 size/bitmapHeight，位置交给 layout_gravity="bottom" 和 padding 控制。
                    // 如果必须改，请确保第二个参数存在：
                    b.setLine(cue.line, cue.lineType);
                }
            }

            out.add(b.build());
        } else {
            out.add(cue); // 文字字幕完全不受影响
        }
    }
    return out;
}



}
