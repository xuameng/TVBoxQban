package com.github.tvbox.osc.ui.activity;

import android.annotation.SuppressLint;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.text.Html;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.content.ClipboardManager;
import android.content.ClipData;

import android.view.animation.BounceInterpolator;   //xuameng动画
import android.graphics.PointF;
import android.util.DisplayMetrics;
import androidx.recyclerview.widget.LinearSmoothScroller;

import androidx.fragment.app.FragmentContainerView;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.base.BaseActivity;
import com.github.tvbox.osc.bean.AbsXml;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.cache.RoomDataManger;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.picasso.RoundTransformation;
import com.github.tvbox.osc.ui.adapter.SeriesAdapter;
import com.github.tvbox.osc.ui.adapter.SeriesFlagAdapter;
import com.github.tvbox.osc.ui.dialog.QuickSearchDialog;
import com.github.tvbox.osc.ui.fragment.PlayFragment;
import com.github.tvbox.osc.util.DefaultConfig;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.MD5;
import com.github.tvbox.osc.util.SearchHelper;
import com.github.tvbox.osc.util.SubtitleHelper;
import com.github.tvbox.osc.ui.dialog.DescDialog;     //xuameng 内容简介
import com.github.tvbox.osc.ui.dialog.PushDialog;    //xuameng远程推送
import com.github.tvbox.osc.viewmodel.SourceViewModel;

import com.github.tvbox.osc.cache.VodRecordSummary;
import com.github.tvbox.osc.data.AppDataManager;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.Response;
import com.orhanobut.hawk.Hawk;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;
import com.owen.tvrecyclerview.widget.V7LinearLayoutManager;
import com.squareup.picasso.Picasso;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import me.jessyan.autosize.utils.AutoSizeUtils;

import android.graphics.Paint;
import android.text.TextPaint;
import androidx.annotation.NonNull;
import android.graphics.Typeface;
import androidx.recyclerview.widget.RecyclerView;
import com.github.tvbox.osc.util.ImgUtilDetail;   //xuameng base64图片
/**
 * @author xuameng
 * @date :2025/06/01 配置中心判断  推送判断
 * @description:
 */

public class DetailActivity extends BaseActivity {
    private static final String STATE_FULL_WINDOWS = "detail_full_windows";
    private LinearLayout llLayout;
    private FragmentContainerView llPlayerFragmentContainer;
    private View llPlayerFragmentContainerBlock;
    private View llPlayerPlace;
    private PlayFragment playFragment = null;
    private ImageView ivThumb;
    private TextView tvName;
    private TextView tvYear;
    private TextView tvSite;
    private TextView tvArea;
    private TextView tvLang;
    private TextView tvType;
    private TextView tvActor;
    private TextView tvDirector;
    private TextView tvPlayUrl;
    private TextView tvDes;
    private TextView tvDesc;  //xuameng 内容简介
    private TextView tvPush;   //xuameng 远程推送
    private TextView tvPlay;
    private TextView tvSort;
    private TextView tvQuickSearch;
    private TextView tvCollect;
    private TvRecyclerView mGridViewFlag;    //选源
    private TvRecyclerView mGridView;            //选集
    private TvRecyclerView mSeriesGroupView;      //xuameng多集组
    private LinearLayout mEmptyPlayList;
    private SourceViewModel sourceViewModel;
    private Movie.Video mVideo;
    private VodInfo vodInfo;
    private SeriesFlagAdapter seriesFlagAdapter;
    private BaseQuickAdapter<String, BaseViewHolder> seriesGroupAdapter;
    private SeriesAdapter seriesAdapter;  //选集列表
    private LinearSmoothScroller smoothScroller;   //xuameng 滚动
    public String vodId;
    public String sourceKey;
    public String firstsourceKey;
    boolean seriesSelect = false;
    boolean isPushUrl = false;   //xuameng 判断推送内容
    boolean isShowConfig = false;  //xuameng 配置中心判断
    private View seriesFlagFocus = null;
    private String preFlag="";
    private String realUrl="";
    private V7GridLayoutManager mGridViewLayoutMgr = null;
    private HashMap<String, String> mCheckSources = null;
    private final ArrayList<String> seriesGroupOptions = new ArrayList<>();
    private View currentSeriesGroupView;
    private int GroupCount;
    private Handler mHandler = new Handler();  //xuameng 新增推送
    private volatile boolean isActivityDestroyed = false;  //xuameng判断页面是否已关闭
    boolean showPreview = Hawk.get(HawkConfig.SHOW_PREVIEW, true);  //xuameng true是显示小窗口,false是不显示小窗口

    @Override
    protected int getLayoutResID() {
        return R.layout.activity_detail;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            fullWindows = savedInstanceState.getBoolean(STATE_FULL_WINDOWS, false);
        }
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void init() {
        EventBus.getDefault().register(this);
        HawkConfig.intVod = true;  //xuameng判断进入播放
        HawkConfig.saveHistory = false;  //xuameng判断存储历史记录
        initView();
        initViewModel();
        initData();
    }

    private void initView() {
        llLayout = findViewById(R.id.llLayout);
        llPlayerPlace = findViewById(R.id.previewPlayerPlace);
        llPlayerFragmentContainer = findViewById(R.id.previewPlayer);
        llPlayerFragmentContainerBlock = findViewById(R.id.previewPlayerBlock);
        ivThumb = findViewById(R.id.ivThumb);
        llPlayerPlace.setVisibility(showPreview ? View.VISIBLE : View.GONE);
        ivThumb.setVisibility(!showPreview ? View.VISIBLE : View.GONE);
        tvName = findViewById(R.id.tvName);
        tvYear = findViewById(R.id.tvYear);
        tvSite = findViewById(R.id.tvSite);
        tvArea = findViewById(R.id.tvArea);
        tvLang = findViewById(R.id.tvLang);
        tvType = findViewById(R.id.tvType);
        tvActor = findViewById(R.id.tvActor);
        tvDirector = findViewById(R.id.tvDirector);
        tvPlayUrl = findViewById(R.id.tvPlayUrl);
        tvDes = findViewById(R.id.tvDes);
        tvDesc = findViewById(R.id.tvDesc);  //xuameng 内容简介
        tvPush = findViewById(R.id.tvPush);   //xuameng 远程推送
        tvPlay = findViewById(R.id.tvPlay);
        tvSort = findViewById(R.id.tvSort);
        tvCollect = findViewById(R.id.tvCollect);
        tvQuickSearch = findViewById(R.id.tvQuickSearch);
        mEmptyPlayList = findViewById(R.id.mEmptyPlaylist);
        mGridView = findViewById(R.id.mGridView);
    //    mGridView.setHasFixedSize(true);  //xuameng固定大小用
        mGridView.setHasFixedSize(false);
        this.mGridViewLayoutMgr = new V7GridLayoutManager(this.mContext, 6);
        mGridView.setLayoutManager(this.mGridViewLayoutMgr);
//        mGridView.setLayoutManager(new V7LinearLayoutManager(this.mContext, 0, false));

        smoothScroller = new LinearSmoothScroller(mContext) {
             @Override
             protected float calculateSpeedPerPixel(DisplayMetrics displayMetrics) {
                 return 100f / displayMetrics.densityDpi;
             }
             @Override
             public PointF computeScrollVectorForPosition(int targetPosition) {
                 return mGridViewLayoutMgr.computeScrollVectorForPosition(targetPosition);
             }
         };

        seriesAdapter = new SeriesAdapter(this.mGridViewLayoutMgr);
        mGridView.setAdapter(seriesAdapter);
        mGridViewFlag = findViewById(R.id.mGridViewFlag);
        mGridViewFlag.setHasFixedSize(true);
        mGridViewFlag.setLayoutManager(new V7LinearLayoutManager(this.mContext, 0, false));
        seriesFlagAdapter = new SeriesFlagAdapter();
        mGridViewFlag.setAdapter(seriesFlagAdapter);
        preFlag = "";
        if (showPreview) {
            ensurePlayFragment();
            tvPlay.setText("全屏");
        }

        mSeriesGroupView = findViewById(R.id.mSeriesGroupView);
        mSeriesGroupView.setHasFixedSize(true);
        mSeriesGroupView.setLayoutManager(new V7LinearLayoutManager(this.mContext, 0, false));
        seriesGroupAdapter = new BaseQuickAdapter<String, BaseViewHolder>(R.layout.item_series_group, seriesGroupOptions) {
            @Override
            protected void convert(BaseViewHolder helper, String item) {
                TextView tvSeries = helper.getView(R.id.tvSeriesGroup);
                tvSeries.setText(item);
        //        if (helper.getLayoutPosition() == getData().size() - 1) {   //xuameng 选集分组
        //            helper.itemView.setNextFocusRightId(R.id.tvPlay);
        //        }
                if (helper.getLayoutPosition() == getData().size() - 1) {
                    helper.itemView.setId(View.generateViewId());
                    helper.itemView.setNextFocusRightId(helper.itemView.getId()); 
                }else {
                    helper.itemView.setNextFocusRightId(View.NO_ID);   //xuameng不超出item
                }
                if(mGridViewFlag != null && mGridViewFlag.getVisibility() == View.VISIBLE) {
                    helper.itemView.setNextFocusUpId(R.id.mGridViewFlag);
                }else{
                    helper.itemView.setNextFocusUpId(R.id.tvPlay);
                }
                if(mGridView != null && mGridView.getVisibility() == View.VISIBLE) {
                    helper.itemView.setNextFocusDownId(R.id.mGridView);
                }else{
                    helper.itemView.setNextFocusDownId(R.id.tvPlay);
                }

            }
        };
        mSeriesGroupView.setAdapter(seriesGroupAdapter);

        //xuameng 记录两个侧边列表原始的焦点下降策略，供焦点锁定期间临时屏蔽子项、解锁后还原
        mFlagDescendantFocusability = mGridViewFlag.getDescendantFocusability();
        mGroupDescendantFocusability = mSeriesGroupView.getDescendantFocusability();

        //禁用播放地址焦点
        tvPlayUrl.setFocusable(false);

        llPlayerFragmentContainerBlock.setOnClickListener(v -> {
            enterFullPreview();
        });

        tvSort.setOnClickListener(new View.OnClickListener() {
            @SuppressLint("NotifyDataSetChanged")
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                if (vodInfo != null && vodInfo.seriesMap.size() > 0) {
                    // xuameng检查当前选中的源是否是正在播放的源
                    if (vodInfo.currentPlayFlag != null && !vodInfo.playFlag.equals(vodInfo.currentPlayFlag)) {
                        // xuameng当前选中的源不是正在播放的源，禁止倒序操作
                        App.showToastShort(DetailActivity.this, "倒叙操作只可在当前正在播放的节目所在的列表中操作");
                        return;
                    }

                    vodInfo.reverseSort = !vodInfo.reverseSort;
                    if (vodInfo.reverseSort){    //XUAMENG读取记录后显示BUG
                        tvSort.setText("正序");
                    }else{
                        tvSort.setText("倒序");
                    }

                    vodInfo.reverse();
                    vodInfo.playIndex=(vodInfo.seriesMap.get(vodInfo.playFlag).size()-1)-vodInfo.playIndex;
			   
                    setSeriesGroupOptions();
                    seriesAdapter.notifyDataSetChanged();
                    isReverseXu();
                }
            }
        });

        bindBottomButtonFocus(tvSort);
        //xuameng : end
        ivThumb.setOnClickListener(new View.OnClickListener() {         //xuameng播放窗口点击图片播放视频
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                jumpToPlay();
            }
        });
		
        tvPush.setOnClickListener(new View.OnClickListener() {  //xuameng播放窗口中的远程推送
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                PushDialog pushDialog = new PushDialog(mContext);
                pushDialog.show();
            }
        });

        bindBottomButtonFocus(tvPush);
        //xuameng : end

        tvPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                if (showPreview) {
                    enterFullPreview();
                } else {
                    jumpToPlay();
                }
            }
        });

        //xuameng : 长按播放滚动
        tvPlay.setOnLongClickListener(new View.OnLongClickListener() {       //xuameng长按播放滚动
            @Override
            public boolean onLongClick(View v) {
                FastClickCheckUtil.check(v);
                // 调用提取的方法
                switchToPlayingSourceAndScroll();   //xuameng长按播放滚动
                App.showToastShort(DetailActivity.this, "已滚动到当前播放剧集！");
                return true;
            }
        });

        //xuameng长按推送复制播放地址
        tvPush.setOnLongClickListener(new View.OnLongClickListener() {  
            @Override
            public boolean onLongClick(View v) {
                FastClickCheckUtil.check(v);
                //获取剪切板管理器
                ClipboardManager cm = (ClipboardManager)getSystemService(mContext.CLIPBOARD_SERVICE);
                //设置内容到剪切板
                cm.setPrimaryClip(ClipData.newPlainText(null, tvPlayUrl.getText().toString().replace("播放地址：","")));
                App.showToastShort(DetailActivity.this, "播放地址已复制！");
                return true;
            }
        });

        bindBottomButtonFocus(tvPlay);
        //xuameng : end

        tvQuickSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                startQuickSearch();
                QuickSearchDialog quickSearchDialog = new QuickSearchDialog(DetailActivity.this);
                EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH, quickSearchData));
                EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_WORD, quickSearchWord));
                quickSearchDialog.show();
                if (pauseRunnable != null && pauseRunnable.size() > 0) {
                    searchExecutorService = Executors.newFixedThreadPool(5);
                    for (Runnable runnable : pauseRunnable) {
                        searchExecutorService.execute(runnable);
                    }
                    pauseRunnable.clear();
                    pauseRunnable = null;
                }
                quickSearchDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        try {
                            if (searchExecutorService != null) {
                                pauseRunnable = searchExecutorService.shutdownNow();
                                searchExecutorService = null;
                            }
                        } catch (Throwable th) {
                            th.printStackTrace();
                        }
                    }
                });
            }
        });

        bindBottomButtonFocus(tvQuickSearch);
        //xuameng : end

        tvCollect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                String text = tvCollect.getText().toString();
                if ("☆收藏".equals(text)) {
                    RoomDataManger.insertVodCollect(sourceKey, vodInfo);
                    App.showToastShort(DetailActivity.this, "已加入收藏夹");
                    tvCollect.setText("★收藏");
                } else {
                    RoomDataManger.deleteVodCollect(sourceKey, vodInfo);
                    App.showToastShort(DetailActivity.this, "已移除收藏夹");
                    tvCollect.setText("☆收藏");
                }
            }
        });

        bindBottomButtonFocus(tvCollect);
        //xuameng : end

        tvPlayUrl.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                //获取剪切板管理器
                ClipboardManager cm = (ClipboardManager)getSystemService(mContext.CLIPBOARD_SERVICE);
                //设置内容到剪切板
                cm.setPrimaryClip(ClipData.newPlainText(null, tvPlayUrl.getText().toString().replace("播放地址：","")));
                App.showToastShort(DetailActivity.this, "播放地址已复制！");
            }
        });

        tvDesc.setOnClickListener(new View.OnClickListener() {      //xuameng内容简介
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        DescDialog dialog = new DescDialog(mContext);
                        //  dialog.setTip("内容简介");
                        dialog.setDescribe(removeHtmlTag(mVideo.des));
                        dialog.show();
                    }
                });
            }
        });

        bindBottomButtonFocus(tvDesc);
        //xuameng : end

        tvDesc.setOnLongClickListener(new View.OnLongClickListener() {  //xuameng内容简介长按复制
            @Override
            public boolean onLongClick(View v) {
                FastClickCheckUtil.check(v);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        FastClickCheckUtil.check(v);
                        ClipboardManager clipprofile = (ClipboardManager)getSystemService(mContext.CLIPBOARD_SERVICE);
                        String cpContent = removeHtmlTag(mVideo.des);
                        ClipData clipData = ClipData.newPlainText(null, cpContent);
                        clipprofile.setPrimaryClip(clipData);
                        App.showToastShort(DetailActivity.this, "简介内容已复制：" + cpContent);
                    }
                });
                return true;
            }
        });

        mGridView.setOnItemListener(new TvRecyclerView.OnItemListener() {
            @Override
            public void onItemPreSelected(TvRecyclerView parent, View itemView, int position) {
                seriesSelect = false;
            }

            @Override
            public void onItemSelected(TvRecyclerView parent, View itemView, int position) {
                seriesSelect = true;
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) {
            }
        });

        mGridViewFlag.setOnItemListener(new TvRecyclerView.OnItemListener() {
            private void refresh(View itemView, int position) {
                if (vodInfo == null || vodInfo.seriesMap == null || vodInfo.playFlag == null) {  //XUAMENG 防空
                    return;
                }
                //xuameng 焦点锁定期间，源列表这边只是被系统误补了焦点，并不是用户主动选择；
                //此时绝不能刷新，否则会形成“误补焦点→刷新→重排丢焦→再次误补”的死循环
                if (mGridFocusHolding) {
                    return;
                }
                String newFlag = seriesFlagAdapter.getData().get(position).name;
                // 保存旧的显示源
                String oldFlag = vodInfo.playFlag;
        
                // 重要：只更新显示源，绝对不更新 currentPlayFlag
                // currentPlayFlag 应该只在用户点击播放时更新（在 jumpToPlay() 中）
                vodInfo.playFlag = newFlag;
        
                // 清除旧显示源的高亮状态
                if (vodInfo.seriesMap.containsKey(oldFlag) && vodInfo.playIndex < vodInfo.seriesMap.get(oldFlag).size()) {
                    vodInfo.seriesMap.get(oldFlag).get(vodInfo.playIndex).selected = false;
                }
        
                // 更新选中状态
                for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                    VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                    if (flag.name.equals(oldFlag)) {
                        flag.selected = false;
                        seriesFlagAdapter.notifyItemChanged(i);
                        break;
                    }
                }
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(position);
                flag.selected = true;
                seriesFlagAdapter.notifyItemChanged(position);
        
                // 重要：不再检查是否切换播放源，因为用户只是查看，不是播放
                // 播放源的切换应该在 jumpToPlay() 中处理
                // 刷新列表，这会根据当前显示源和播放源的关系设置正确的高亮
                safeRefreshList(); 

                seriesFlagFocus = itemView;
            }

            @Override
            public void onItemPreSelected(TvRecyclerView parent, View itemView, int position) {
//                seriesSelect = false;
            }

            @Override
            public void onItemSelected(TvRecyclerView parent, View itemView, int position) {
                refresh(itemView, position);
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) {
                refresh(itemView, position);
            }
        });
        seriesAdapter.setOnItemClickListener(new BaseQuickAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(BaseQuickAdapter adapter, View view, int position) {
                FastClickCheckUtil.check(view);
                if (vodInfo != null && vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
                    boolean reload = false;
                    for (int j = 0; j < vodInfo.seriesMap.get(vodInfo.playFlag).size(); j++) {
                        seriesAdapter.getData().get(j).selected = false;
                        seriesAdapter.notifyItemChanged(j);
                    }
                    //解决倒叙不刷新
                    if (vodInfo.playIndex != position) {
                        seriesAdapter.getData().get(position).selected = true;
                        seriesAdapter.notifyItemChanged(position);
                        vodInfo.playIndex = position;

                        reload = true;
                    }
                    //解决当前集不刷新的BUG
                    if (!TextUtils.isEmpty(preFlag) && !vodInfo.playFlag.equals(preFlag)) {
                        reload = true;
                    }

                    seriesAdapter.getData().get(vodInfo.playIndex).selected = true;
                    seriesAdapter.notifyItemChanged(vodInfo.playIndex);
                    //选集全屏 想选集不全屏的注释下面一行
                    if (showPreview && !fullWindows){
                        enterFullPreview();
                    }
                    if (!showPreview || reload) {
                        jumpToPlay();
                    }
                }
            }
        });

        mSeriesGroupView.setOnItemListener(new TvRecyclerView.OnItemListener() {
            @Override
            public void onItemPreSelected(TvRecyclerView parent, View itemView, int position) {
                TextView txtView = itemView.findViewById(R.id.tvSeriesGroup);
                txtView.setTextColor(Color.WHITE);
//                currentSeriesGroupView = null;
            }

            @Override
            public void onItemSelected(TvRecyclerView parent, View itemView, int position) {
                if (mGridFocusHolding) return;   //xuameng 锁定期间误补上来的焦点不算用户选择，避免触发刷新
                TextView txtView = itemView.findViewById(R.id.tvSeriesGroup);
                txtView.setTextColor(mContext.getResources().getColor(R.color.color_02F8E1));
                if (vodInfo != null && vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
                    int targetPos = position * GroupCount+1;
                    customSeriesScrollPos(targetPos);
                }
                currentSeriesGroupView = itemView;
                currentSeriesGroupView.isSelected();
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) { }
        });

        seriesGroupAdapter.setOnItemClickListener(new BaseQuickAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(BaseQuickAdapter adapter, View view, int position) {
                FastClickCheckUtil.check(view);
                TextView newTxtView = view.findViewById(R.id.tvSeriesGroup);
                newTxtView.setTextColor(mContext.getResources().getColor(R.color.color_02F8E1));
                if (vodInfo != null && vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
                    int targetPos =  position * GroupCount+1;
//                    mGridView.scrollToPosition(targetPos);
                    customSeriesScrollPos(targetPos);
                }
                if(currentSeriesGroupView != null) {
                    TextView txtView = currentSeriesGroupView.findViewById(R.id.tvSeriesGroup);
                    txtView.setTextColor(Color.WHITE);
                }
                currentSeriesGroupView = view;
                currentSeriesGroupView.isSelected();
            }
        });
        mGridView.setOnFocusChangeListener((view, b) -> onGridViewFocusChange(view, b));
        //xuameng 锁定期兜底：焦点万一被系统补到网格外面，延迟一帧再拉回选集网格。
        //【绝对不能在焦点变化回调里同步调用 clearFocus() / requestFocus()】
        //一次焦点变化还没分发完就又发起一次新的焦点变化，会形成
        //“清除→补焦→再清除”的无限嵌套，进页面即 StackOverflowError / OutOfMemoryError
        //（上一版就是在监听里同步 clearFocus，导致一进页面就崩）。
        //这里只放心跳式的延迟任务，配合去重与次数上限，最多拉回有限次，不构成递归。
        mGridView.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            //锁定期内 + 开闸后的守护期内：焦点被补到选集网格之外就延迟一帧拉回。
            //守护期结束即放手，不会影响用户正常导航到底部按键。
            boolean guarding = mGridFocusHolding
                    || android.os.SystemClock.uptimeMillis() < mGridFocusGuardUntil;
            if (!guarding) return;
            if (newFocus == null || isInGridView(newFocus)) return;
            if (!isFocusOnGrid()) {
                mFocusHandler.removeCallbacks(mPullFocusBackRunnable);
                mFocusHandler.post(mPullFocusBackRunnable);
            }
        });

        setLoadSir(llLayout);
        if (fullWindows) {
            setFullPreview(true);
        }
    }

    //解决类似海贼王的超长动漫 焦点滚动失败的问题
    void customSeriesScrollPos(int targetPos) {   //xuameng 确保一定滚动
        // 如果 LayoutManager 为空，延迟重试
        if (mGridViewLayoutMgr == null || mGridView == null) {
            mGridView.postDelayed(new Runnable() {
                @Override
                public void run() {
                    customSeriesScrollPos(targetPos);
                }
            }, 100); // 延迟100ms重试
            return;
        }
    
        // 正常执行滚动逻辑
        mGridViewLayoutMgr.scrollToPositionWithOffset(targetPos>10?targetPos - 10:0, 0);
        mGridView.postDelayed(() -> {
            if (mGridViewLayoutMgr != null && smoothScroller != null) {
                smoothScroller.setTargetPosition(targetPos);
                mGridViewLayoutMgr.startSmoothScroll(smoothScroller);
                mGridView.smoothScrollToPosition(targetPos);
            }
        }, 50);
    }

    private void onGridViewFocusChange(View view, boolean hasFocus) {
        if (llPlayerFragmentContainerBlock.getVisibility() != View.VISIBLE) return;
        if (mGridFocusHolding) {
            //锁定期间不允许播放区容器变成可聚焦，避免选集网格短暂失焦时它被系统补焦。
            //锁定结束时网格已持焦，此时的稳态值本来就应是 false，与本行结果一致，不会留下副作用。
            llPlayerFragmentContainerBlock.setFocusable(false);
            return;
        }
        llPlayerFragmentContainerBlock.setFocusable(!hasFocus);
    }

    // ==================== xuameng 焦点防闪跳处理 ====================
    // 原因：View 从“不可聚焦”变成“可聚焦”时，如果这一瞬间窗口里没有任何 View 持焦，
    // 系统会把焦点直接补给这个刚变可聚焦的 View。退全屏时选集网格刚可见、还没拿到焦点，
    // 此时若给底部按键开闸，排在第一个的 tvPlay 就会被补上焦点，网格随后再抢回来 → 闪跳。
    // 解决：底部按键的开闸一律推迟到“网格已持焦点、且列表不滚动不布局”之后再执行。

    private final Handler mFocusHandler = new Handler(Looper.getMainLooper());

    private boolean mGridFocusHolding = false;   // 是否正处于“把焦点锁回选集网格”的过程中

    private int mPullFocusBackCount = 0;         //xuameng 兜底拉回次数上限
    private int mGridFocusHoldRetry = 0;
    private int mGridFocusHoldStable = 0;
    //xuameng 源列表 / 分组列表原始的焦点下降策略；锁定焦点时临时改成 BLOCK_DESCENDANTS，
    //解锁时按这里记录的值还原，避免破坏原有的方向键导航
    private int mFlagDescendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS;
    private int mGroupDescendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS;

    //xuameng 【硬上限】不再依赖 isScrolling()/getScrollState() 判断“滚完没”：
    //自定义 TvRecyclerView 有可能长期返回非 IDLE，轮询就永远等不到“稳定”，
    //底部按键一直开不了闸（也就是“焦点落在 mGridView 后 tvPlay 等获取不到焦点”）。
    //现在改成单调计数 + 硬上限，到点无条件开闸，绝不把底部按键锁死。
    private static final int FOCUS_HOLD_MAX_RETRY = 150;     // 硬上限：最长约 3 秒，到点必开闸
    private static final long FOCUS_HOLD_INTERVAL = 20L;
    private static final int FOCUS_HOLD_STABLE_NEED = 3;     // 连续 3 帧（约 60ms）稳定即开闸
    private static final long FOCUS_GUARD_AFTER_OPEN = 320L;  // 开闸后继续守 320ms，挡住“开闸后重排又丢焦”

    private long mGridFocusGuardUntil = 0L;   // 焦点守护截止时刻：在此之前焦点被补到网格外一律拉回
    private int mGateOpenDefer = 0;           // 开闸前再等焦点落位的次数，避免在无焦点时开闸

    /** 详情页底部按键统一开关焦点（对应原先 setFullPreview 里那一批 setFocusable） */
    private void setDetailButtonsFocusable(boolean focusable) {
        if (tvPlay != null) tvPlay.setFocusable(focusable);
        if (tvSort != null) tvSort.setFocusable(focusable);
        if (tvCollect != null) tvCollect.setFocusable(focusable);
        if (tvQuickSearch != null) tvQuickSearch.setFocusable(focusable);
        if (tvDesc != null) tvDesc.setFocusable(focusable);
        if (tvPush != null) tvPush.setFocusable(focusable);
        if (ivThumb != null) ivThumb.setFocusable(focusable);
        if (llPlayerFragmentContainerBlock != null) {
            //与 onGridViewFocusChange 的规则保持一致：网格不持焦且播放区可见时才可聚焦
            llPlayerFragmentContainerBlock.setFocusable(focusable
                    && llPlayerFragmentContainerBlock.getVisibility() == View.VISIBLE
                    && (mGridView == null || !mGridView.hasFocus()));
        }
    }

    /**
     * 底部按键的焦点监听：只保留原来的放大动画。
     * 【不要在这里抢焦点】锁定期间这些按键本身就被 setFocusable(false) 关掉了，
     * 焦点根本落不上来；开闸之后落到这里属于用户正常导航，也不该被抢走。
     * 在焦点变化回调里同步 requestFocus() 会引发新的焦点分发，是递归隐患，必须去掉。
     */
    private void bindBottomButtonFocus(final View v) {
        v.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus) {
                view.animate().scaleX(1.10f).scaleY(1.10f).setDuration(300)
                        .setInterpolator(new BounceInterpolator()).start();
            } else {
                view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(300)
                        .setInterpolator(new BounceInterpolator()).start();
            }
        });
    }

    /**
     * 源列表 / 分组列表的焦点开关。
     * 【本次修复的关键】mGridViewFlag、mSeriesGroupView 与选集网格是同级控件，
     * 只要它们是可聚焦的，在“窗口暂时没有焦点”的那几帧同样会被系统补上焦点。
     * 早先能正常工作的版本，在刷新 / 退全屏前会先把它们关掉，这一版漏掉了，
     * 于是锁定期间焦点被补到 mGridViewFlag，守护再把焦点拉回 mGridView，
     * 刷新重排又丢一次焦点……来回就成了“mGridView 与 mGridViewFlag 之间反复跳”。
     */
    private void setSideListsFocusable(boolean focusable) {
        //xuameng 【关键修复】只 setFocusable(false) 是关不住焦点的：
        //RecyclerView 的 itemView 自身是可聚焦的，容器不可聚焦后，焦点仍会被系统补到它的子项上；
        //源列表 item 一旦被选中就会回调 onItemSelected → safeRefreshList()，刷新又让选集网格丢焦，
        //于是“误补焦点到源列表 → 刷新 → 选集网格丢焦 → 焦点再次被补到源列表”来回几十下。
        //所以这里连同“子项可聚焦性”一起屏蔽，锁定期间焦点根本进不了这两个列表。
        if (mGridViewFlag != null) {
            mGridViewFlag.setFocusable(focusable);
            mGridViewFlag.setDescendantFocusability(focusable
                    ? safeFocusability(mFlagDescendantFocusability)
                    : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
        if (mSeriesGroupView != null) {
            mSeriesGroupView.setFocusable(focusable);
            mSeriesGroupView.setDescendantFocusability(focusable
                    ? safeFocusability(mGroupDescendantFocusability)
                    : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }
    }

    /**
     * 还原焦点下降策略时兜一层：万一记录到的原始值本身就是 BLOCK_DESCENDANTS
     * （例如记录动作恰好发生在某次锁定期间），直接还原会把这两个列表永久锁死，
     * 方向键再也进不去。这里统一回退成 FOCUS_AFTER_DESCENDANTS，保证一定能恢复。
     */
    private int safeFocusability(int value) {
        if (value == ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
            return ViewGroup.FOCUS_AFTER_DESCENDANTS;
        }
        return value;
    }

    /**
     * 焦点是否已经在选集网格这一侧：网格自身持焦，或焦点落在它的任意子 item 上都算。
     * 【为什么两个都要判】自定义 TvRecyclerView 有可能把焦点直接放进子 item，
     * 这时只靠 hasFocus() 判断并不总是可靠；一旦判不准，开闸条件就永远不成立，
     * 底部按键会一直不可聚焦。
     */
    private boolean isFocusOnGrid() {
        if (mGridView == null) return false;
        if (mGridView.hasFocus()) return true;
        return mGridView.findFocus() != null;
    }

    /**
     * 把焦点锁回选集网格：锁定期间让底部按键和两个侧边列表都不可聚焦，
     * 使窗口里唯一能聚焦的只有选集网格；等网格真正持焦、且列表不再滚动 / 布局之后，
     * 再统一开闸。这样无论哪一帧短暂失去焦点，系统都只有一个候选可补，不会来回跳。
     * 【注意】网格本身不可见时（例如仍在全屏）直接返回，绝不改动底部按键的焦点状态，
     * 否则会留下“关了闸却没人再开”的死状态，底部按键从此按不动。
     */
    private void holdFocusOnGrid() {
        if (mGridView == null || mGridView.getVisibility() != View.VISIBLE) {
            mGridFocusHolding = false;
            mGridFocusHoldStable = 0;
            return;
        }
        //xuameng 【关键】已经在锁定中就不要重置计时：一次刷新链路里
        //updateSeriesAdapterData / safeRefreshList / onWindowFocusChanged /
        //switchToPlayingSourceAndScroll 可能反复调用本方法，
        //每次都把 retry 归零会让“到点必开闸”的兜底永远等不到，底部按键就再也开不了闸。
        if (!mGridFocusHolding) {
            mGridFocusHolding = true;
            mGridFocusHoldRetry = 0;
            mGridFocusHoldStable = 0;
            mPullFocusBackCount = 0;
        }
        mGridView.setFocusable(true);
        //能拿到就先拿住（此刻窗口通常仍有焦点，这一步不会引发系统补焦）；
        //万一网格还没布局完拿不到，交给下面的轮询任务继续尝试。
        if (!isFocusOnGrid()) {
            mGridView.requestFocus();
        }
        //锁定期间底部按键和两个侧边列表一律不可聚焦：窗口里只剩选集网格一个候选，
        //系统即使遇到短暂无焦点也无处可补，不会闪到 tvPlay / mGridViewFlag。
        setDetailButtonsFocusable(false);
        setSideListsFocusable(false);
        mFocusHandler.removeCallbacks(mGridFocusHoldRunnable);
        mFocusHandler.removeCallbacks(mPullFocusBackRunnable);
        mFocusHandler.post(mGridFocusHoldRunnable);
    }

    private final Runnable mGridFocusHoldRunnable = new Runnable() {
        @Override
        public void run() {
            if (mGridView == null || mGridView.getVisibility() != View.VISIBLE) {
                //网格不可见（例如仍然处于全屏）：解除锁定，并且绝不开闸
                mGridFocusHolding = false;
                mGridFocusHoldStable = 0;
                return;
            }
            if (isActivityDestroyed || isFinishing()) {
                mGridFocusHolding = false;
                mGridFocusHoldStable = 0;
                return;
            }
            if (!isFocusOnGrid()) {
                mGridView.requestFocus();
            }
            //【开闸条件】只保留三件真正可靠的事：
            //1) 焦点确实已经在选集网格这一侧；
            //2) 窗口当前有焦点（无焦点时 setFocusable(true) 正是系统补焦、闪 tvPlay 的触发条件）；
            //3) 网格没有在计算布局。
            //【不再看 isScrolling()/getScrollState()】自定义 TvRecyclerView 有可能长期返回非 IDLE，
            //那样轮询永远等不到“稳定”，底部按键就一直开不了闸（也就是“tvPlay 等获取不到焦点”）。
            boolean focusOnGrid = isFocusOnGrid();
            boolean windowOk = mGridView.hasWindowFocus();
            boolean computing = mGridView.isComputingLayout();
            if (mGridFocusHoldRetry == 0) {
                android.util.Log.d("focusGuard", "poll first: focusOnGrid=" + focusOnGrid
                        + ", windowOk=" + windowOk
                        + ", computing=" + computing
                        + ", child=" + mGridView.getChildCount());
            }
            if (focusOnGrid && windowOk && !computing) {
                mGridFocusHoldStable++;
            } else {
                mGridFocusHoldStable = 0;
            }
            if (mGridFocusHoldStable >= FOCUS_HOLD_STABLE_NEED) {
                //网格焦点已经稳定、窗口也有焦点，此刻开闸不会触发系统补焦
                openGridGate();
                return;
            }
            //【硬上限】retry 单调递增，且只有这一条推进链，任何分支都不会绕过它，
            //到点无条件开闸，绝不会再出现“轮询一直转、闸一直不开”的死循环。
            mGridFocusHoldRetry++;
            if (mGridFocusHoldRetry >= FOCUS_HOLD_MAX_RETRY) {
                android.util.Log.d("focusGuard", "hold timeout, force open");
                openGridGate();
                return;
            }
            mFocusHandler.removeCallbacks(this);
            mFocusHandler.postDelayed(this, FOCUS_HOLD_INTERVAL);
        }
    };

    /**
     * 开闸：恢复底部按键与两个侧边列表的焦点。
     * 开闸前先把焦点安置在选集网格这一侧，确保“窗口里有焦点”这一条成立，
     * 这样 setFocusable(true) 不会触发系统的补焦逻辑，不会再闪到 tvPlay。
     */
    private void openGridGate() {
        //开闸前先确认“窗口里有焦点”：无焦点状态下给按钮 setFocusable(true)
        //正是系统补焦（闪 tvPlay）的触发条件。所以先请求一次焦点、下一帧再开闸，
        //最多多等 3 帧（约 60ms）；窗口本身没焦点时等也没用，直接开。
        boolean windowOk = (mGridView != null && mGridView.hasWindowFocus());
        boolean focusReady = isFocusOnGrid() || getCurrentFocus() != null;
        if (!focusReady && windowOk && mGateOpenDefer < 3) {
            mGateOpenDefer++;
            if (mGridView != null) {
                mGridView.requestFocus();
            }
            mFocusHandler.removeCallbacks(mGridFocusHoldRunnable);
            mFocusHandler.postDelayed(mGridFocusHoldRunnable, FOCUS_HOLD_INTERVAL);
            return;
        }
        mGateOpenDefer = 0;
        mGridFocusHolding = false;
        mGridFocusHoldStable = 0;
        mGridFocusHoldRetry = 0;
        if (!isFocusOnGrid()) {
            mGridView.requestFocus();
        }
        //开闸后继续守一小段时间：刷新/重排的余震还会再丢一次焦点，
        //这期间焦点被补到网格外，一律由 mPullFocusBackRunnable 延迟拉回。
        mGridFocusGuardUntil = android.os.SystemClock.uptimeMillis() + FOCUS_GUARD_AFTER_OPEN;
        android.util.Log.d("focusGuard", "open gate: focusOnGrid=" + isFocusOnGrid()
                + ", windowFocus=" + (mGridView != null && mGridView.hasWindowFocus())
                + ", findFocus=" + (mGridView == null ? null : mGridView.findFocus()));
        setDetailButtonsFocusable(true);
        setSideListsFocusable(true);
    }

    /**
     * 锁定期把焦点拉回选集网格的兜底任务。
     * 【重点】这里只做“下一帧 requestFocus”，绝不做 clearFocus：
     * 在焦点变化回调里同步 clearFocus 会再次触发焦点变化，形成无限嵌套并崩溃。
     */
    private final Runnable mPullFocusBackRunnable = new Runnable() {
        @Override
        public void run() {
            //锁定期内、以及开闸后的短暂守护期内都生效；守护期一过就放手，
            //用户能正常把焦点移到 tvPlay 等底部按键上。
            boolean guarding = mGridFocusHolding
                    || android.os.SystemClock.uptimeMillis() < mGridFocusGuardUntil;
            if (!guarding) return;
            if (mGridView == null || mGridView.getVisibility() != View.VISIBLE) return;
            if (isFocusOnGrid()) return;
            if (mPullFocusBackCount++ > 60) return;   //最多拉回 60 次，异常情况下也不会无限拉
            mGridView.requestFocus();
        }
    };

    /** 是否是方向键 / 确定键 */
    private boolean isDpadKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER;
    }

    /** 判断某个 View 是否位于选集网格这棵子树里 */
    private boolean isInGridView(View v) {
        View cur = v;
        while (cur != null) {
            if (cur == mGridView) return true;
            android.view.ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return false;
    }

    private void initCheckedSourcesForSearch() {
        mCheckSources = SearchHelper.getSourcesForSearch();
    }

    private List<Runnable> pauseRunnable = null;

    private void jumpToPlay() {
        if (vodInfo != null && vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
            preFlag = vodInfo.playFlag;
            //更新播放地址
            setTextShow(tvPlayUrl, "播放地址：", vodInfo.seriesMap.get(vodInfo.playFlag).get(vodInfo.playIndex).url);
            // 新增：记录当前播放的源和剧集索引
            vodInfo.currentPlayFlag = vodInfo.playFlag;
            vodInfo.currentPlayIndex = vodInfo.playIndex;
            Bundle bundle = new Bundle();
            if (!TextUtils.isEmpty(realUrl) && !realUrl.startsWith("push://")) {
                HISTORY_EXECUTOR.execute(() -> insertVod(firstsourceKey, vodInfo)); //xuameng 历史保存用线程池 解决卡顿
            }
            bundle.putString("sourceKey", sourceKey);
            bundle.putString("videoPic", mVideo.pic);   //xuameng 新增给vod显示旋转图片用
//            bundle.putSerializable("VodInfo", vodInfo);
            App.getInstance().setVodInfo(vodInfo);
            if (showPreview) {
                ensurePlayFragment();
                updatePreviewVodInfo();
                App.getInstance().setVodInfo(previewVodInfo);
                if (playFragment != null) playFragment.setData(bundle);
            } else {
                ensurePlayFragment();
                if (playFragment != null) playFragment.setData(bundle);
                enterFullPreview();
            }
        }
    }

    private void updatePreviewVodInfo() {
        if (previewVodInfo == null) {
            previewVodInfo = new VodInfo();
        }
        previewVodInfo.id = vodInfo.id;
        previewVodInfo.name = vodInfo.name;
        previewVodInfo.pic = vodInfo.pic;
        previewVodInfo.sourceKey = vodInfo.sourceKey;
        previewVodInfo.playNote = vodInfo.playNote;
        previewVodInfo.seriesFlags = vodInfo.seriesFlags;
        previewVodInfo.seriesMap = vodInfo.seriesMap;
        previewVodInfo.playerCfg = vodInfo.playerCfg;
        previewVodInfo.playFlag = vodInfo.playFlag;
        previewVodInfo.playIndex = vodInfo.playIndex;
    }

    private void isReverseXu() {       //xuameng 解决倒叙剧集播放错误问题
        if (vodInfo != null && vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
            preFlag = vodInfo.playFlag;
            // 新增：记录当前播放的源和剧集索引
            vodInfo.currentPlayFlag = vodInfo.playFlag;
            vodInfo.currentPlayIndex = vodInfo.playIndex;
            Bundle bundle = new Bundle();
            if (!TextUtils.isEmpty(realUrl) && !realUrl.startsWith("push://")) {
                HISTORY_EXECUTOR.execute(() -> insertVod(firstsourceKey, vodInfo)); //xuameng 历史保存用线程池 解决卡顿
            }
            bundle.putString("sourceKey", sourceKey);
            App.getInstance().setVodInfo(vodInfo);
            if (showPreview) {
                updatePreviewVodInfo();
                App.getInstance().setVodInfo(previewVodInfo); 
            }
            // xuameng刷新列表，这会根据当前显示源和播放源的关系设置正确的高亮
            safeRefreshList(); 
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    void refreshList() {     //xuameng 不同源选集不准确及 自动播放源不对等问题 切换回正在播放的源可以恢复到正确状态等BUG

        if (vodInfo == null || vodInfo.seriesMap == null || vodInfo.playFlag == null) {  //XUAMENG 防空
            return;
        }

        if (!TextUtils.isEmpty(realUrl) && realUrl.startsWith("push://") && ApiConfig.get().getSource("push_agent") != null) {
            vodInfo.playIndex = 0;
        }	

        if (vodInfo.seriesMap.get(vodInfo.playFlag).size() <= vodInfo.playIndex) {
            vodInfo.playIndex = 0;
        }

        if (vodInfo.seriesMap.get(vodInfo.playFlag) != null) {
            // 清除当前显示源的所有高亮状态
            for (int j = 0; j < vodInfo.seriesMap.get(vodInfo.playFlag).size(); j++) {
                vodInfo.seriesMap.get(vodInfo.playFlag).get(j).selected = false;
            }
    
            // 判断当前显示源是否是正在播放的源
            if (vodInfo.playFlag.equals(vodInfo.currentPlayFlag)) {
                // 如果是正在播放的源，高亮当前播放索引
                if (vodInfo.currentPlayIndex < vodInfo.seriesMap.get(vodInfo.playFlag).size()) {
                    vodInfo.playIndex = vodInfo.currentPlayIndex;
                    vodInfo.seriesMap.get(vodInfo.playFlag).get(vodInfo.playIndex).selected = true;
                }
            } else {
                // 如果不是正在播放的源，检查是否有对应的剧集索引
                // 简单实现：如果当前显示源有足够多的剧集，使用相同的索引
                if (vodInfo.currentPlayIndex < vodInfo.seriesMap.get(vodInfo.playFlag).size()) {
                    vodInfo.playIndex = vodInfo.currentPlayIndex;
                    vodInfo.seriesMap.get(vodInfo.playFlag).get(vodInfo.playIndex).selected = true;
                } else {
                    // 如果没有对应的索引，不清除高亮（保持现状）
                    vodInfo.playIndex = 0;
                    // 修复：确保至少有一个剧集被高亮 第一集被高亮
                    if (vodInfo.seriesMap.get(vodInfo.playFlag).size() > 0) {
                        vodInfo.seriesMap.get(vodInfo.playFlag).get(0).selected = true;
                    }
                }
            }
        }

        Paint pFont = new Paint();
//        pFont.setTypeface(Typeface.DEFAULT );
        Rect rect = new Rect();

        List<VodInfo.VodSeries> list = vodInfo.seriesMap.get(vodInfo.playFlag);
        int listSize = list.size();
        int w = 1;
        for(int i =0; i < listSize; ++i){
            String name = list.get(i).name;
            pFont.getTextBounds(name, 0, name.length(), rect);
            if(w < rect.width()){
                w = rect.width();
            }
        }
        w += 32;
        int screenWidth = getWindowManager().getDefaultDisplay().getWidth()/3;
        int offset = screenWidth/w;
        if(offset <=2) offset =2;
        if(offset > 6) offset =6;
        mGridViewLayoutMgr.setSpanCount(offset);
        seriesAdapter.setNewData(vodInfo.seriesMap.get(vodInfo.playFlag));

        setSeriesGroupOptions();

        customSeriesScrollPos(vodInfo.playIndex);  //xuameng 直接滚动
    }

    private void safeRefreshList() {     //xuameng 修复我的收藏滚动闪退   频道高亮
        // 检查 RecyclerView 是否处于安全状态
        if (mGridView.isComputingLayout() || mGridView.isScrolling()) {
            // 延迟执行，避免在布局计算或滚动过程中操作
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    safeRefreshList(); 
                }
            }, 20);
            return;
        }
        //xuameng 统一收口：刷新选集列表一定会 setNewData 重建 item，重建瞬间网格必丢焦点。
        //只要此刻底部按键 / 两个侧边列表还是可聚焦的，系统就会把焦点补给排在最前的 tvPlay。
        //所以刷新前先锁一次焦点（已经在锁定期内就不要重复触发，避免不断重置等待计时）。
        if (!mGridFocusHolding && !fullWindows
                && mGridView != null && mGridView.getVisibility() == View.VISIBLE) {
            holdFocusOnGrid();
        }
        refreshList(); 
    }

    private void safeSelectMGridView(int i) {     //xuameng 修复我的收藏滚动闪退   频道高亮
        // 检查 RecyclerView 是否处于安全状态
        if (mGridView.isComputingLayout() || mGridView.isScrolling()) {
            // 延迟执行，避免在布局计算或滚动过程中操作
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    safeSelectMGridView(i); 
                }
            }, 20);
            return;
        }
        mGridView.setSelection(i);
    }

    private void safeSelectMGridViewFlag(int i) {     //xuameng 修复我的收藏滚动闪退   频道高亮
        // 检查 RecyclerView 是否处于安全状态
        if (mGridView.isComputingLayout() || mGridView.isScrolling()) {
            // 延迟执行，避免在布局计算或滚动过程中操作
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    safeSelectMGridViewFlag(i); 
                }
            }, 20);
            return;
        }
        mGridViewFlag.setSelection(i);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void setSeriesGroupOptions(){
        List<VodInfo.VodSeries> list = vodInfo.seriesMap.get(vodInfo.playFlag);
        int listSize = list.size();
        int offset = mGridViewLayoutMgr.getSpanCount();
        seriesGroupOptions.clear();
        GroupCount=(offset==3 || offset==6)?30:20;
        if(listSize>100 && listSize<=400)GroupCount=60;
        if(listSize>400)GroupCount=120;
        if(listSize > GroupCount) {
            mSeriesGroupView.setVisibility(View.VISIBLE);
            int remainedOptionSize = listSize % GroupCount;
            int optionSize = listSize / GroupCount;

            for(int i = 0; i < optionSize; i++) {
                if(vodInfo.reverseSort)
//                    seriesGroupOptions.add(String.format("%d - %d", i * GroupCount + GroupCount, i * GroupCount + 1));
                    seriesGroupOptions.add(String.format("%d - %d", listSize - (i * GroupCount + 1)+1, listSize - (i * GroupCount + GroupCount)+1));
                else
                    seriesGroupOptions.add(String.format("%d - %d", i * GroupCount + 1, i * GroupCount + GroupCount));
            }
            if(remainedOptionSize > 0) {
                if(vodInfo.reverseSort)
//                    seriesGroupOptions.add(String.format("%d - %d", optionSize * GroupCount + remainedOptionSize, optionSize * GroupCount + 1));
                    seriesGroupOptions.add(String.format("%d - %d", listSize - (optionSize * GroupCount + 1)+1, listSize - (optionSize * GroupCount + remainedOptionSize)+1));
                else
                    seriesGroupOptions.add(String.format("%d - %d", optionSize * GroupCount + 1, optionSize * GroupCount + remainedOptionSize));
            }
//            if(vodInfo.reverseSort) Collections.reverse(seriesGroupOptions);

            seriesGroupAdapter.notifyDataSetChanged();
        }else {
            mSeriesGroupView.setVisibility(View.GONE);
        }
    }

    private void setTextShow(TextView view, String tag, String info) {
        if (TextUtils.isEmpty(info)) {
            view.setVisibility(View.GONE);
            return;
        }
        view.setVisibility(View.VISIBLE);
        view.setText(Html.fromHtml(getHtml(tag, info)));
    }

    private String removeHtmlTag(String info) {
        if (TextUtils.isEmpty(info))
            return "";
        String text = info.replaceAll("\\[a=cr:(?:\\{.*?\\}|\\[.*?\\])\\/](.*?)\\[\\/a]", "$1");
        text = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                ? Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString()
                : Html.fromHtml(text).toString();
        return text.replaceAll("\\s", "");
    }

    private void initViewModel() {
        sourceViewModel = new ViewModelProvider(this).get(SourceViewModel.class);
        sourceViewModel.detailResult.observe(this, new Observer<AbsXml>() {
            @Override
            public void onChanged(AbsXml absXml) {
                if (absXml != null && absXml.movie != null && absXml.movie.videoList != null && absXml.movie.videoList.size() > 0) {
                    showSuccess();
                    if(!TextUtils.isEmpty(absXml.msg) && !absXml.msg.equals("数据列表")){
                        App.showToastShort(DetailActivity.this, absXml.msg);
                        showEmpty();
                        return;
                    }
                    mVideo = absXml.movie.videoList.get(0);
                    mVideo.id = vodId;

                    if (mVideo.sourceKey.contains("配置中心") 
                        || mVideo.sourceKey.toLowerCase().contains("config")) {  //xuameng 配置中心判断如是就返回
                        showConfig();
                        return;
                    }
                    if (TextUtils.isEmpty(mVideo.name))mVideo.name = vod_name;  //xuameng 视频名称
                    if (TextUtils.isEmpty(mVideo.name))mVideo.name = "🥇聚汇影视";
                    vodInfo = new VodInfo();
                    if(TextUtils.isEmpty(mVideo.pic) && !vod_picture.isEmpty()){    //xuameng某些网站图片部显示
                        mVideo.pic=vod_picture;  //xuameng 视频图片
                    }
                    vodInfo.setVideo(mVideo);
                    vodInfo.sourceKey = mVideo.sourceKey;
                    sourceKey = mVideo.sourceKey;

                    //tvName.setText(mVideo.name);
                    tvName.setText(removeHtmlTag(mVideo.name));
                    setTextShow(tvSite, "来源：", ApiConfig.get().getSource(firstsourceKey).getName());
                    setTextShow(tvYear, "年份：", mVideo.year == 0 ? "" : String.valueOf(mVideo.year));
                    setTextShow(tvArea, "地区：", mVideo.area);
                    setTextShow(tvLang, "语言：", mVideo.lang);
                    if (!firstsourceKey.equals(sourceKey)) {
                        SourceBean typeBean = ApiConfig.get().getSource(sourceKey);
                        String typeName = typeBean != null ? typeBean.getName() : "🥇聚汇影视";  //xuameng 防空指针
                        setTextShow(tvType, "类型：", "[" + typeName + "] 解析");
                    } else {
                        setTextShow(tvType, "类型：", mVideo.type);
                    }
                    setTextShow(tvActor, "演员：", removeHtmlTag(mVideo.actor));
                    setTextShow(tvDirector, "导演：", removeHtmlTag(mVideo.director));
                    setTextShow(tvDes, "内容简介：", removeHtmlTag(mVideo.des));

                    int radius = AutoSizeUtils.mm2px(mContext, 5);  //xuameng Base64 图片 圆角设置

                    if (!TextUtils.isEmpty(mVideo.pic)) {
                        if(ImgUtilDetail.isBase64Image(mVideo.pic)){
                            // xuameng 如果是 Base64 图片，解码并设置
                            ivThumb.setImageBitmap(
                                ImgUtilDetail.decodeBase64ToRoundBitmap(mVideo.pic, radius)   //xuameng 用这个方法进行圆角设置
                            );
                        }else {
                            Picasso.get()
                                    .load(DefaultConfig.checkReplaceProxy(mVideo.pic))
                                    .transform(new RoundTransformation(MD5.string2MD5(mVideo.pic))
                                            .centerCorp(true)
                                            .override(AutoSizeUtils.mm2px(mContext, ImgUtilDetail.defaultWidth), AutoSizeUtils.mm2px(mContext, ImgUtilDetail.defaultHeight))
                                            .roundRadius(AutoSizeUtils.mm2px(mContext, 10), RoundTransformation.RoundType.ALL))
                                    .placeholder(R.drawable.img_loading_placeholder)
                                    .noFade()
                                //  .error(R.drawable.img_loading_placeholder)
	                                .error(ImgUtilDetail.createTextDrawable(mVideo.name))
                                    .into(ivThumb);
                        }
                    } else {
                      //  ivThumb.setImageResource(R.drawable.img_loading_placeholder);
                          ivThumb.setImageDrawable(ImgUtilDetail.createTextDrawable(mVideo.name));
                    }

                    if (vodInfo.seriesMap != null && vodInfo.seriesMap.size() > 0) {
                        mGridViewFlag.setVisibility(View.VISIBLE);
                        mGridView.setVisibility(View.VISIBLE);
                        tvPlay.setVisibility(View.VISIBLE);
                        tvSort.setVisibility(View.VISIBLE);  //xuameng修复无播放数据倒序空指针
                        mEmptyPlayList.setVisibility(View.GONE);

                        VodInfo vodInfoRecord = RoomDataManger.getVodInfo(sourceKey, vodId);
                        // xuameng读取历史记录：从摘要表读播放状态（不读大字段）
                        VodRecordSummary recordSummary = AppDataManager.get().getVodRecordDao().getVodRecordSummary(sourceKey, vodId);
                        if (recordSummary != null) {
                            if (recordSummary.currentPlayFlag != null && recordSummary.currentPlayIndex >= 0) {
                                vodInfo.playIndex = recordSummary.currentPlayIndex;
                                vodInfo.playFlag = recordSummary.currentPlayFlag;
                                vodInfo.currentPlayFlag = recordSummary.currentPlayFlag;
                                vodInfo.currentPlayIndex = recordSummary.currentPlayIndex;
                            } else {
                                vodInfo.playIndex = 0;
                                vodInfo.playFlag = null;
                                vodInfo.currentPlayFlag = null;
                                vodInfo.currentPlayIndex = 0;
                            }
                            vodInfo.playerCfg = recordSummary.playerCfg != null ? recordSummary.playerCfg : "";
                            vodInfo.reverseSort = recordSummary.reverseSort == 1;
                        } else {
                            vodInfo.playIndex = 0;
                            vodInfo.playFlag = null;
                            vodInfo.currentPlayFlag = null;
                            vodInfo.currentPlayIndex = 0;
                            vodInfo.playerCfg = "";
                            vodInfo.reverseSort = false;
                        }

                        if (vodInfo.reverseSort) {      //XUAMENG读取记录后显示BUG
                            vodInfo.reverse();
                            tvSort.setText("正序");
                        }else{
                            tvSort.setText("倒序");
                        }

                        if (vodInfo.playFlag == null || !vodInfo.seriesMap.containsKey(vodInfo.playFlag))
                            vodInfo.playFlag = (String) vodInfo.seriesMap.keySet().toArray()[0];

                        int flagScrollTo = 0;
                        for (int j = 0; j < vodInfo.seriesFlags.size(); j++) {
                            VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(j);
                            if (flag.name.equals(vodInfo.playFlag)) {
                                flagScrollTo = j;
                                flag.selected = true;
                            } else
                                flag.selected = false;
                        }
                        //设置播放地址
                        setTextShow(tvPlayUrl, "播放地址：", vodInfo.seriesMap.get(vodInfo.playFlag).get(0).url);
                        realUrl = vodInfo.seriesMap.get(vodInfo.playFlag).get(0).url;

                        //xuameng 刷新前先把焦点锁回选集网格（底部按键、源列表、分组列表一起关闸），
                        //并且一定要早于源列表 setNewData：源列表重建瞬间同样会出现“无焦点”空档，
                        //提前锁定后焦点进不了源列表 item，就不会触发 onItemSelected → 再次刷新
                        holdFocusOnGrid();
                        seriesFlagAdapter.setNewData(vodInfo.seriesFlags);
                        mGridViewFlag.scrollToPosition(flagScrollTo);
                        safeRefreshList();   //xuameng返回键、长按播放刷新滚动到剧集
                        mGridView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                            @Override
                            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                                super.onScrollStateChanged(recyclerView, newState);
                                if (newState == mGridView.SCROLL_STATE_IDLE) {   //xuameng剧集滚动完成后焦点选择为剧集
                                    // 滚动已经停止，执行你需要的操作
                                    //	mGridView.requestFocus();
                                    safeSelectMGridView(vodInfo.playIndex);
                                    mGridView.removeOnScrollListener(this);    //xuameng删除滚动监听
                                }
                            }
                        });
                        safeSelectMGridView(vodInfo.playIndex);

                        tvPlay.setNextFocusUpId(R.id.mGridView);   //xuameng上面焦点是选剧集
                        tvQuickSearch.setNextFocusUpId(R.id.mGridView); 
                        tvSort.setNextFocusUpId(R.id.mGridView); 
                        tvCollect.setNextFocusUpId(R.id.mGridView); 
                        tvDesc.setNextFocusUpId(R.id.mGridView); 
                        tvPush.setNextFocusUpId(R.id.mGridView); 
                        //llPlayerFragmentContainerBlock.setNextFocusUpId(R.id.mGridView); 

                        if (showPreview) {
                            jumpToPlay();
                            llPlayerFragmentContainer.setVisibility(View.VISIBLE);
                            llPlayerFragmentContainerBlock.setVisibility(View.VISIBLE);
                            toggleSubtitleTextSize();
                            setMusicImageSize(false);  //xuameng 音柱、音乐图标全屏与小窗口时大小变化
                        }else{
                            if (isPushUrl && fullWindows) {  //xuameng 判断推送内容 如是 不执行保存 播放成功后会自动保存
                                jumpToPlay();
                            }
                        }
                        // startQuickSearch();
                    } else {
                        if (isPushUrl) {  //xuameng 判断推送恢复初始
                            isPushUrl = false;
                            App.showToastShort(DetailActivity.this, "接收到推送数据错误！");
                            EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_PLAY_PUSH_ERROR, null));   //xuameng远程推送解析数据为空判断
                        }
                        if (fullWindows) {
                            exitFullPreview();
                        }
                        mGridViewFlag.setVisibility(View.GONE);
                        mGridView.setVisibility(View.GONE);
                        mSeriesGroupView.setVisibility(View.GONE);
                        tvPlay.setVisibility(View.GONE);
						tvSort.setVisibility(View.GONE);  //xuameng修复无播放数据倒序空指针
                        ivThumb.setEnabled(false);
                        ivThumb.setFocusable(false);
                        tvPush.setEnabled(false);
                        tvPush.setFocusable(false);
                        tvPlayUrl.setEnabled(false);
                        tvPlayUrl.setFocusable(false);
                        mEmptyPlayList.setVisibility(View.VISIBLE);
                    }
                } else {
                    if (isPushUrl) {  //xuameng 判断推送恢复初始
                        isPushUrl = false;
                        App.showToastShort(DetailActivity.this, "接收到推送数据为空！");
                        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_PLAY_PUSH_ERROR, null));   //xuameng远程推送解析数据为空判断
                    }
                    if (fullWindows) {
                        exitFullPreview();
                    }
                    if (isShowConfig){ //xuameng 配置中心判断
                        showConfig();
                        isShowConfig = false;
                    } else {
                        showEmpty();
                    }
                    mGridViewFlag.setFocusable(false);
                    mGridView.setFocusable(false);
                    mSeriesGroupView.setFocusable(false);
                    tvPlay.setFocusable(false);
                    tvSort.setFocusable(false);
                    tvCollect.setFocusable(false);
                    tvQuickSearch.setFocusable(false);
                    tvDesc.setFocusable(false); 
                    tvPush.setFocusable(false);
                    llPlayerFragmentContainerBlock.setFocusable(false);
                    ivThumb.setFocusable(false);
                    mGridViewFlag.setVisibility(View.GONE);
                    mGridView.setVisibility(View.GONE);
                    mSeriesGroupView.setVisibility(View.GONE);
                    tvPlay.setVisibility(View.GONE);
                    tvSort.setVisibility(View.GONE);  //xuameng修复无播放数据倒序空指针
                    tvCollect.setVisibility(View.GONE);
                    tvQuickSearch.setVisibility(View.GONE);
                    tvDesc.setVisibility(View.GONE);   
                    tvPush.setVisibility(View.GONE);
                    llPlayerFragmentContainer.setVisibility(View.GONE);
                    llPlayerFragmentContainerBlock.setVisibility(View.GONE);
                    ivThumb.setVisibility(View.GONE); 
                }
            }
        });
    }

    private String getHtml(String label, String content) {
        if (content == null) {
            content = "";
        }
        return label + "<font color=\"#FFFFFF\">" + content + "</font>";
    }

    private String  vod_picture="";    //xuameng 视频图片
    private String  vod_name="";  //xuameng 视频名称
    private void initData() {
        Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {
            Bundle bundle = intent.getExtras();
            vod_picture=bundle.getString("picture", ""); //xuameng 视频图片
            vod_name=bundle.getString("title", "");  //xuameng 视频名称
            loadDetail(bundle.getString("id", null), bundle.getString("sourceKey", ""));
        }
    }

    private void loadDetail(String vid, String key) {
        if (vid != null) {
            vodId = vid;
            sourceKey = key;
            firstsourceKey = key;
            if (sourceKey.contains("配置中心") 
                || sourceKey.toLowerCase().contains("config")) {  //xuameng 配置中心判断
                isShowConfig = true;   
            }
            showLoading();
            sourceViewModel.getDetail(sourceKey, vodId);
            boolean isVodCollect = RoomDataManger.isVodCollect(sourceKey, vodId);
            if (isVodCollect) {
                tvCollect.setText("★收藏");
            } else {
                tvCollect.setText("☆收藏");
            }
        }
    }

    private void loadDetailXu(String vid, String key) {   //xuameng 这个方法目的主要是为了好看showLoading的话屏幕上的内容就被覆盖了
        if (vid != null) {
            vodId = vid;
            sourceKey = key;
            firstsourceKey = key;
            sourceViewModel.getDetail(sourceKey, vodId);
            boolean isVodCollect = RoomDataManger.isVodCollect(sourceKey, vodId);
            if (isVodCollect) {
                tvCollect.setText("★收藏");
            } else {
                tvCollect.setText("☆收藏");
            }
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
        public void refresh(RefreshEvent event) {
            if (event.type == RefreshEvent.TYPE_REFRESH) {
                if (event.obj != null) {
                    if (event.obj instanceof Integer) {
                        int newIndex = (int) event.obj;
                        if (vodInfo != null) {
                            // 1. 保存当前显示源，用于后续UI更新
                            String originalDisplayFlag = vodInfo.playFlag;
                    
                            // 2. 重要：绝对不改变 currentPlayFlag，保持原来的播放源
                            if (vodInfo.currentPlayFlag == null) {
                                vodInfo.currentPlayFlag = vodInfo.playFlag;
                            }
                    
                            // 3. 更新当前播放源的索引
                            vodInfo.currentPlayIndex = newIndex;
                    
                            // 4. 清除播放源中所有剧集的高亮状态
                            if (vodInfo.seriesMap.containsKey(vodInfo.currentPlayFlag)) {
                                List<VodInfo.VodSeries> currentSeriesList = vodInfo.seriesMap.get(vodInfo.currentPlayFlag);
                                if (currentSeriesList != null) {
                                    for (VodInfo.VodSeries series : currentSeriesList) {
                                        series.selected = false;
                                    }
                                }
                            }
                    
                            // 5. 为播放源设置新的高亮
                            if (vodInfo.seriesMap.containsKey(vodInfo.currentPlayFlag)) {
                                List<VodInfo.VodSeries> currentSeriesList = vodInfo.seriesMap.get(vodInfo.currentPlayFlag);
                                int safeIndex = newIndex;
                                if (safeIndex >= currentSeriesList.size()) {
                                    safeIndex = currentSeriesList.size() - 1;
                                }
                                if (safeIndex >= 0 && safeIndex < currentSeriesList.size()) {
                                    currentSeriesList.get(safeIndex).selected = true;
                                }
                            }
                    
                            // 6. 处理显示源的高亮 - 修复关键问题
                            // 如果显示源和播放源相同，更新playIndex
                            if (vodInfo.currentPlayFlag.equals(vodInfo.playFlag)) {
                                vodInfo.playIndex = newIndex;
                            } else {
                                // 显示源和播放源不同，需要为显示源设置合理的高亮
                                if (vodInfo.seriesMap.containsKey(vodInfo.playFlag)) {
                                    List<VodInfo.VodSeries> displaySeriesList = vodInfo.seriesMap.get(vodInfo.playFlag);
                                    if (displaySeriesList != null) {
                                        // 清除显示源的高亮
                                        for (VodInfo.VodSeries series : displaySeriesList) {
                                            series.selected = false;
                                        }
                                
                                        // 设置显示源的高亮（映射到相同索引或第一集）
                                        int displaySafeIndex = newIndex;
                                        if (displaySafeIndex >= displaySeriesList.size() || displaySafeIndex < 0) {
                                            displaySafeIndex = 0;
                                        }
                                        if (!displaySeriesList.isEmpty()) {
                                            displaySeriesList.get(displaySafeIndex).selected = true;
                                            vodInfo.playIndex = displaySafeIndex;
                                        }
                                    }
                                }
                            }
                    
                            // 7. 关键修复：确保UI刷新 - 无论显示源和播放源是否相同，都要刷新UI
                            updateSeriesAdapterData();
                    
                            // 8. 关键修复：保存历史记录时使用临时变量确保正确性
                            // 创建临时VodInfo副本，确保保存时使用正确的播放源信息
                            VodInfo saveVodInfo = new VodInfo();
                            try {
                                // 深拷贝vodInfo的基本属性
                                saveVodInfo.setVideo(vodInfo.getVideo());
                                saveVodInfo.sourceKey = vodInfo.sourceKey;
                                saveVodInfo.seriesMap = vodInfo.seriesMap;
                                saveVodInfo.seriesFlags = vodInfo.seriesFlags;
                                saveVodInfo.playerCfg = vodInfo.playerCfg;
                                saveVodInfo.reverseSort = vodInfo.reverseSort;
                        
                                // 关键：保存时使用播放源的信息，而不是显示源
                                saveVodInfo.playFlag = vodInfo.currentPlayFlag;  // 使用播放源
                                saveVodInfo.playIndex = vodInfo.currentPlayIndex; // 使用播放索引
                                saveVodInfo.currentPlayFlag = vodInfo.currentPlayFlag;
                                saveVodInfo.currentPlayIndex = vodInfo.currentPlayIndex;
                        
                                // 恢复显示源状态，不影响UI
                                vodInfo.playFlag = originalDisplayFlag;
                        
                            } catch (Exception e) {
                                e.printStackTrace();
                                saveVodInfo = vodInfo;
                            }
                    
                            if (isPushUrl) {  //xuameng 判断推送内容 如是 不执行保存 播放成功后会自动保存
                                mHandler.post(mPushUrlRunnable); //xuameng 推送地址解析成功
                            }
                            if (!TextUtils.isEmpty(realUrl) && !realUrl.startsWith("push://")) {
                                final String saveSourceKey = firstsourceKey;
                                final VodInfo finalVodInfo = saveVodInfo;
                                HISTORY_EXECUTOR.execute(() -> insertVod(saveSourceKey, finalVodInfo)); //xuameng 历史保存用线程池 解决卡顿
                            }
                        }
                    } else if (event.obj instanceof JSONObject) {    //xuameng保存播放器配置
                        vodInfo.playerCfg = ((JSONObject) event.obj).toString();
                        //保存历史
                        if (!TextUtils.isEmpty(realUrl) && !realUrl.startsWith("push://")) {
                            HISTORY_EXECUTOR.execute(() -> insertVod(firstsourceKey, vodInfo)); //xuameng 历史保存用线程池 解决卡顿
                        }
                    } else if (event.obj instanceof String) {
                        String url = event.obj.toString();
                        //设置更新播放地址
                        setTvPlayUrl(url);
                        realUrl = url;
                        if (url.startsWith("push://") && ApiConfig.get().getSource("push_agent") != null) {  //xuameng 如果是推送链接 通过sourceViewModel 改成"push_agent"源重新解析
                            App.showToastShort(DetailActivity.this, "正在解析推送地址！");
                            deleteOldSourceHistoryIfNeeded(firstsourceKey, "push_agent", vodInfo);  //xuameng 删除firstsourceKey存储历史因为源变成 push_agent了
                            loadDetailXu(url, "push_agent");  //通过sourceViewModel.getDetail方法去push头并更改源为push_agent 因为type 4源不支持解析
                            isPushUrl = true;
                        }
                    }
                }
            } else if (event.type == RefreshEvent.TYPE_QUICK_SEARCH_SELECT) {
                if (event.obj != null) {
                    Movie.Video video = (Movie.Video) event.obj;
                    vod_name = video.name; //xuameng 视频名称
                    vod_picture = video.pic; //xuameng 视频图片
                    loadDetailXu(video.id, video.sourceKey);
                }
            } else if (event.type == RefreshEvent.TYPE_QUICK_SEARCH_WORD_CHANGE) {
                if (event.obj != null) {
                    String word = (String) event.obj;
                    switchSearchWord(word);
                }
            } else if (event.type == RefreshEvent.TYPE_QUICK_SEARCH_RESULT) {
                try {
                    searchData(event.obj == null ? null : (AbsXml) event.obj);
                } catch (Exception e) {
                    searchData(null);
            }
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)              //xuameng远程推送
    public void pushVod(RefreshEvent event) {
        if (event.type == RefreshEvent.TYPE_PUSH_VOD) {
            if (event.obj != null) {
                List<String> data = (List<String>) event.obj;
                OkGo.getInstance().cancelTag("pushVod");
                OkGo.<String>post("http://" + data.get(0) + ":" + data.get(1) + "/action")
                        .tag("pushVod")
                        .params("id", vodId)
                        .params("sourceKey", sourceKey)
                        .params("do", "mirror")
                        .execute(new AbsCallback<String>() {
                            @Override
                            public String convertResponse(okhttp3.Response response) throws Throwable {
                                if (response.body() != null) {
                                    return response.body().string();
                                } else {
                                    App.showToastShort(DetailActivity.this, "推送失败，地址可能填写错误！");
                                    throw new IllegalStateException("网络请求错误");
                                }
                            }

                            @Override
                            public void onSuccess(Response<String> response) {
                                String r = response.body();
                                if ("mirrored".equals(r))
                                    App.showToastShort(DetailActivity.this, "推送成功！");
                                else
                                    App.showToastShort(DetailActivity.this, "推送失败，远端聚汇影视版本不支持！");
                            }

                            @Override
                            public void onError(Response<String> response) {
                                super.onError(response);
                                App.showToastShort(DetailActivity.this, "推送失败，地址可能填写错误！");
                            }
                        });
            }
        }
    }                //xuameng远程推送END

    private String searchTitle = "";
    private boolean hadQuickStart = false;
    private String quickSearchVodKey = "";
    private final List<Movie.Video> quickSearchData = new ArrayList<>();
    private final List<String> quickSearchWord = new ArrayList<>();
    private ExecutorService searchExecutorService = null;

    private void switchSearchWord(String word) {
        OkGo.getInstance().cancelTag("quick_search");
        quickSearchData.clear();
        searchTitle = word;
        searchResult();
    }

    private void startQuickSearch() {
        initCheckedSourcesForSearch();
        String currentVodKey = sourceKey + ":" + vodId;
        if (hadQuickStart && TextUtils.equals(quickSearchVodKey, currentVodKey))
            return;
        hadQuickStart = true;
        quickSearchVodKey = currentVodKey;
        pauseRunnable = null;
        OkGo.getInstance().cancelTag("quick_search");
        quickSearchWord.clear();
        searchTitle = mVideo.name;
        quickSearchData.clear();
        quickSearchWord.addAll(SearchHelper.splitWords(searchTitle));
        searchResult();
    }

    private void searchResult() {
        try {
            if (searchExecutorService != null) {
                searchExecutorService.shutdownNow();
                searchExecutorService = null;
            }
        } catch (Throwable th) {
            th.printStackTrace();
        }
        searchExecutorService = Executors.newFixedThreadPool(5);
        List<SourceBean> searchRequestList = new ArrayList<>();
        searchRequestList.addAll(ApiConfig.get().getSourceBeanList());
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        searchRequestList.remove(home);
        searchRequestList.add(0, home);

        ArrayList<String> siteKey = new ArrayList<>();
        for (SourceBean bean : searchRequestList) {
            if (!bean.isSearchable() || !bean.isQuickSearch()) {
                continue;
            }
            if (mCheckSources != null && !mCheckSources.containsKey(bean.getKey())) {
                continue;
            }
            siteKey.add(bean.getKey());
        }
        for (String key : siteKey) {
            searchExecutorService.execute(new Runnable() {
                @Override
                public void run() {
                    sourceViewModel.getQuickSearch(key, searchTitle);
                }
            });
        }
    }

    private void searchData(AbsXml absXml) {
        if (absXml != null && absXml.movie != null && absXml.movie.videoList != null && absXml.movie.videoList.size() > 0) {
            List<Movie.Video> data = new ArrayList<>();
            for (Movie.Video video : absXml.movie.videoList) {
                // 去除当前相同的影片
                if (video.sourceKey.equals(sourceKey) && video.id.equals(vodId))
                    continue;
                data.add(video);
            }
            quickSearchData.addAll(data);
            EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH, data));
        }
    }


    private void insertVod(String sourceKey, VodInfo vodInfo) {   //xuameng 更新保存逻辑修复 历史记录不正确
        try {
            // 优先使用当前播放源的信息来获取剧集名称
            String playFlagForNote;
            int playIndexForNote;
        
            if (vodInfo.currentPlayFlag != null && vodInfo.currentPlayIndex >= 0) {
                // 使用当前播放源的信息
                playFlagForNote = vodInfo.currentPlayFlag;
                playIndexForNote = vodInfo.currentPlayIndex;
            } else {
                // 兼容旧版：使用显示源的信息
                playFlagForNote = vodInfo.playFlag;
                playIndexForNote = vodInfo.playIndex;
            }
        
            vodInfo.playNote = vodInfo.seriesMap.get(playFlagForNote).get(playIndexForNote).name;
        } catch (Throwable th) {
            vodInfo.playNote = "";
        }
        RoomDataManger.insertVodRecord(sourceKey, vodInfo);
        HawkConfig.saveHistory = true;   //xuameng判断存储历史记录
        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH));
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        isActivityDestroyed = true;
        try {
            if (searchExecutorService != null) {
                searchExecutorService.shutdownNow();
                searchExecutorService = null;
            }
        } catch (Throwable th) {
            th.printStackTrace();
        }
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }
        if (mFocusHandler != null) {
            mFocusHandler.removeCallbacksAndMessages(null);
        }
        OkGo.getInstance().cancelTag("fenci");
        OkGo.getInstance().cancelTag("detail");
        OkGo.getInstance().cancelTag("quick_search");
        OkGo.getInstance().cancelTag("pushVod");      //XUAMENG远程推送
        OkGo.getInstance().cancelTag("lrc_load");  //xuameng 歌词加载
        releasePlayFragment();
        EventBus.getDefault().unregister(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_FULL_WINDOWS, fullWindows);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        //xuameng 【小窗口下重试那一下闪 tvPlay 的第二条来路】
        //播放失败重试时窗口会短暂失去焦点（错误提示 / 播放器菜单收起），
        //重新拿到窗口焦点时系统会把焦点补给树里第一个可聚焦控件，也就是 tvPlay。
        //这里在小窗口状态下重新锁一次选集网格：锁定期只剩选集网格可聚焦，
        //稳定之后再统一开闸，底部按键不受影响（用户一按方向键就会立即解除锁定）。
        if (hasFocus && !fullWindows && mGridView != null
                && mGridView.getVisibility() == View.VISIBLE && vodInfo != null) {
            holdFocusOnGrid();
        }
    }

    @Override
    public void onBackPressed() {
        if (fullWindows) {
            if (playFragment != null && playFragment.onBackPressed()) {
                //xuameng 即使返回键交给播放器 Fragment 处理，也要先把详情页这一侧的焦点候选关掉。
                //否则退全屏那一瞬间底部按键仍可聚焦，网格刚可见又没拿到焦点，焦点会被系统补到 tvPlay。
                //若此刻网格仍处于全屏不可见，holdFocusOnGrid 的轮询会自行结束且不会误开闸，无副作用。
                holdFocusOnGrid();
                return;
            }
            exitFullPreview();
            switchToPlayingSourceAndScroll();   //xuameng滚动到当前剧集
            return;
        }
        else if (seriesSelect) {
            if (seriesFlagFocus != null && !seriesFlagFocus.isFocused()) {
               // seriesFlagFocus.requestFocus();
                switchTomGridViewFlag();  //xuameng 自动滚动到当前播放源
                return;
            }else {
                tvPlay.requestFocus();        //xuameng修复播放退出到小窗口后再按返回键直接退出的问题，跳转到播放
                return;
            }
        }
        else if (showPreview && playFragment != null) {    //xuameng如果显示小窗口播放就释放视频，修复退出还显示暂停图标等图标的BUG
            try {
                playFragment.setPlayTitle(false);
                playFragment.setExitingPreview(true);
                playFragment.mVideoView.release();
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
        HawkConfig.intVod = false;  //xuameng判断进入播放
        App.HideToast();
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && playFragment != null && fullWindows) {
            if (playFragment.dispatchKeyEvent(event)) {
                return true;
            }
        }
        //xuameng 兜底：万一轮询因为某个条件判不准而迟迟没开闸，用户一按键就先把闸打开。
        //按键正在分发，说明窗口此刻必定有焦点，此时开闸不会触发系统补焦；
        //且只在选集网格已经持焦时才开，避免列表还在重建时提前开闸而闪回底部按键。
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                && mGridFocusHolding && !fullWindows
                && isDpadKey(event.getKeyCode()) && isFocusOnGrid()) {
            openGridGate();
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event != null && playFragment != null && fullWindows) {
            if (playFragment.onKeyDown(keyCode,event)) {
                return true;
            }
        }
        //xuameng 用户主动按方向键/确定键时，解除焦点锁定并打开底部按键焦点。
        //此刻窗口必定已有焦点（getCurrentFocus 不为空），此时开闸不会触发系统补焦，因此不会闪跳；
        //它同时是“网格长时间拿不到焦点”时的兜底，保证底部按键始终可用。
        if (!fullWindows && isDpadKey(keyCode) && getCurrentFocus() != null) {
            mGridFocusHolding = false;
            mGridFocusGuardUntil = 0;   //用户主动导航：立刻结束守护，不再把焦点拉回网格
            mGateOpenDefer = 0;
            mFocusHandler.removeCallbacks(mGridFocusHoldRunnable);
            mFocusHandler.removeCallbacks(mPullFocusBackRunnable);
            setDetailButtonsFocusable(true);
            setSideListsFocusable(true);
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (event != null && playFragment != null && fullWindows) {
            if (playFragment.onKeyUp(keyCode,event)) {
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    // preview
    VodInfo previewVodInfo = null;
    boolean fullWindows = false;
    ViewGroup.LayoutParams windowsPreview = null;
    ViewGroup.LayoutParams windowsFull = null;

    void enterFullPreview() {
        setFullPreview(true);
        setMusicImageSize(true); //xuameng 音柱、音乐图标全屏与小窗口时大小变化
    }

    void exitFullPreview() {
        setFullPreview(false);
        setMusicImageSize(false); //xuameng 音柱、音乐图标全屏与小窗口时大小变化
    }

    void setFullPreview(boolean full) {
        if (windowsPreview == null) {
            windowsPreview = llPlayerFragmentContainer.getLayoutParams();
        }
        if (windowsFull == null) {
            windowsFull = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        fullWindows = full;
        llPlayerFragmentContainer.setVisibility(fullWindows || showPreview ? View.VISIBLE : View.GONE);
        llPlayerFragmentContainer.setLayoutParams(fullWindows ? windowsFull : windowsPreview);
        llPlayerFragmentContainerBlock.setVisibility(!fullWindows && showPreview ? View.VISIBLE : View.GONE);
        mGridView.setVisibility(fullWindows ? View.GONE : View.VISIBLE);
        mGridViewFlag.setVisibility(fullWindows ? View.GONE : View.VISIBLE);
        mSeriesGroupView.setVisibility(fullWindows ? View.GONE : View.VISIBLE);

        if (fullWindows){
            if (playFragment != null) playFragment.isFullPreview(true);   //xuameng 非小窗口模式返回后播放BUG
        } else {
	        if (playFragment != null) playFragment.isFullPreview(false);   //xuameng 非小窗口模式返回后播放BUG
        }

        //xuameng 焦点防闪跳：退全屏时不能在“窗口还没有焦点”的状态下给底部按键开闸，
        //否则系统会把焦点补给第一个由不可聚焦变为可聚焦的控件（即 tvPlay），
        //随后选集网格再把焦点抢回来，就出现了“先闪到 tvPlay 再回到 mGridView”。
        //这里先关闸并把焦点锁回选集网格，等网格真正持焦、列表空闲之后，再延迟开闸。
        if (fullWindows) {
            //全屏下禁用详情页几个按键以及两个侧边列表的焦点 防止上键跑过来
            setDetailButtonsFocusable(false);
            setSideListsFocusable(false);
        } else {
            //退全屏：统一交给 holdFocusOnGrid。
            //它会先关掉底部按键与两个侧边列表、把焦点锁在选集网格上，
            //等网格稳定后再统一开闸，避免焦点被系统补到 mGridViewFlag / tvPlay。
            holdFocusOnGrid();
        }
        if (!showPreview && !fullWindows && playFragment != null) {    //xuameng如果不显示小窗口就释放视频，修复退出还显示暂停图标等图标的BUG
            try {
                playFragment.pauseForHidden();
                isPushUrl = false;
            } catch (Throwable th) {
                th.printStackTrace();
            }
            return;
        }
        toggleSubtitleTextSize();
    }

    void ensurePlayFragment() {
        if (playFragment != null) return;
        playFragment = new PlayFragment();
        getSupportFragmentManager().beginTransaction().add(R.id.previewPlayer, playFragment).commitNowAllowingStateLoss();
    }

    void releasePlayFragment() {
        if (playFragment == null) return;
        getSupportFragmentManager().beginTransaction().remove(playFragment).commitNowAllowingStateLoss();
        playFragment = null;
    }

    void toggleSubtitleTextSize() {
        int subtitleTextSize  = SubtitleHelper.getTextSize(this);
        if (!fullWindows) {
            subtitleTextSize *= 0.5;
        }else{
            EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_PAUSE_VOD, ""));   //xuameng 全屏时如果是暂停状态就显示暂停图标
        }
        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_SUBTITLE_SIZE_CHANGE, subtitleTextSize));
    }

    //xuameng 音柱、音乐图标全屏与小窗口时大小变化
    void setMusicImageSize(boolean full) {
        llPlayerFragmentContainer.post(() -> {
            if (playFragment != null) {
                playFragment.updateVisualizerSize(full);   //xuameng 音柱全屏与小窗口时大小变化
                playFragment.updateMusicLogoSize(full);   //xuameng 音柱全屏与小窗口时大小变化
            }
        });
    }

    public PlayFragment getPlayFragment() {  //xuameng /media方法
        return playFragment;
    }

    private void setTvPlayUrl(String url){
      if (TextUtils.isEmpty(url)) {
          url = "聚汇影视提示您：播放地址为空！";
      }	
      setTextShow(tvPlayUrl, "播放地址：", url);
    }

    //xuameng 优化后的UI刷新方法
    public void updateSeriesAdapterData() {
        if (seriesAdapter != null && vodInfo.seriesMap.containsKey(vodInfo.playFlag)) {
            //xuameng 【小窗口下“播放失败重试”闪一下 tvPlay 的根因就在这里】
            //replay 之后 PlayFragment 会 post RefreshEvent(TYPE_REFRESH, playIndex)，
            //详情页收到后只走这一条分支：没有任何锁焦点动作，直接 seriesAdapter.setNewData() 重建选集列表。
            //重建过程中持焦的剧集 item 被回收，选集网格当场丢失焦点；而此刻底部按键仍是可聚焦的，
            //系统就把焦点补给树里第一个可聚焦控件（tvPlay），随后网格才把焦点拉回来 → “先闪 tvPlay 再回网格”。
            //把焦点先锁回选集网格：底部按键、源列表、分组列表一起关闸，重建期间窗口里只剩选集网格一个候选，
            //系统无从补焦，就不会再闪。
            if (!fullWindows && mGridView != null && mGridView.getVisibility() == View.VISIBLE) {
                holdFocusOnGrid();
            }
            // 使用递归重试机制确保安全执行
            postDelayedWithRetry();
        }
    }

    private int mSeriesDataRetryCount = 0;   //xuameng 重建选集列表的有限重试计数，避免 LayoutManager 始终为空时无限 post

    private void postDelayedWithRetry() {
        if (mGridViewLayoutMgr == null || mGridView == null) {
            // 如果LayoutManager或GridView为空，延迟重试（加次数上限，异常情况下不再无限递归）
            if (mGridView == null || mSeriesDataRetryCount++ >= 20) {
                mSeriesDataRetryCount = 0;
                return;
            }
            mGridView.postDelayed(new Runnable() {
                @Override
                public void run() {
                    postDelayedWithRetry(); // 递归调用重试
                }
            }, 100); // 延迟100ms重试
            return;
        }
        mSeriesDataRetryCount = 0;
    
        // 确保在主线程中执行
        if (vodInfo != null && vodInfo.playFlag != null) {
            // 执行数据更新
            if (seriesAdapter != null && vodInfo.seriesMap.containsKey(vodInfo.playFlag)) {
                seriesAdapter.setNewData(vodInfo.seriesMap.get(vodInfo.playFlag));
                //xuameng 重建后把选集网格的选中项落回“正在播放的剧集”。
                //否则列表重建完之后没有持焦 item，防闪跳轮询会一直等不到稳定焦点，
                //一直到 4 秒兜底才开闸，底部按键会有一段按不动。
                final int index = vodInfo.playIndex;
                mGridView.post(new Runnable() {
                    @Override
                    public void run() {
                        if (vodInfo == null || mGridView == null) return;
                        customSeriesScrollPos(index);
                        safeSelectMGridView(index);
                    }
                });
            }
        }
    }

    private void switchToPlayingSourceAndScroll() {   //xuameng 支持跨源滚动到当前剧集
        // 1. 检查当前显示源是否是正在播放的源
        if (vodInfo != null && vodInfo.currentPlayFlag != null && !vodInfo.playFlag.equals(vodInfo.currentPlayFlag)) {
            // 当前显示源不是播放源，需要切换回播放源
        
            // 1.1 保存旧的显示源
            String oldFlag = vodInfo.playFlag;
        
            // 1.2 清除旧显示源的高亮状态
            if (vodInfo.seriesMap.containsKey(oldFlag) && vodInfo.playIndex < vodInfo.seriesMap.get(oldFlag).size()) {
                vodInfo.seriesMap.get(oldFlag).get(vodInfo.playIndex).selected = false;
            }
        
            // 1.3 清除旧显示源在源列表中的选中状态
            for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                if (flag.name.equals(oldFlag)) {
                    flag.selected = false;
                    seriesFlagAdapter.notifyItemChanged(i);
                    break;
                }
            }
        
            // 1.4 切换到播放源
            vodInfo.playFlag = vodInfo.currentPlayFlag;
        
            // 1.5 设置播放源在源列表中的选中状态
            for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                if (flag.name.equals(vodInfo.playFlag)) {
                    flag.selected = true;
                    seriesFlagAdapter.notifyItemChanged(i);
                    // 滚动源列表到播放源位置
                    mGridViewFlag.scrollToPosition(i);
                    break;
                }
            }
        }
    
        // 2. 刷新列表显示
        //xuameng 刷新前先把焦点锁回选集网格（底部按键、源列表、分组列表一起关闸），退回小窗口后不会闪到 tvPlay / mGridViewFlag
        holdFocusOnGrid();
        safeRefreshList(); 
    
        // 3. 确保即使不滚动也能执行选择操作
        // 添加滚动监听器确保在任何情况下都能执行选择
        mGridView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                if (newState == mGridView.SCROLL_STATE_IDLE) {
                    safeSelectMGridView(vodInfo.playIndex);
                    mGridView.removeOnScrollListener(this);
                }
            }
        });
    
        // 4. 立即检查是否需要直接执行选择（避免滚动不触发）
        safeSelectMGridView(vodInfo.playIndex); 
    }

    private void switchTomGridViewFlag() {  //xuameng 自动滚动到当前播放源
        // 1. 检查当前显示源是否是正在播放的源
        if (vodInfo != null && vodInfo.currentPlayFlag != null && !vodInfo.playFlag.equals(vodInfo.currentPlayFlag)) {
            // 当前显示源不是播放源，需要切换回播放源
    
            // 1.1 保存旧的显示源
            String oldFlag = vodInfo.playFlag;
    
            // 1.2 清除旧显示源的高亮状态
            if (vodInfo.seriesMap.containsKey(oldFlag) && vodInfo.playIndex < vodInfo.seriesMap.get(oldFlag).size()) {
                vodInfo.seriesMap.get(oldFlag).get(vodInfo.playIndex).selected = false;
            }
    
            // 1.3 清除旧显示源在源列表中的选中状态
            for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                if (flag.name.equals(oldFlag)) {
                    flag.selected = false;
                    seriesFlagAdapter.notifyItemChanged(i);
                    break;
                }
            }
    
            // 1.4 切换到播放源
            vodInfo.playFlag = vodInfo.currentPlayFlag;
    
            // 1.5 设置播放源在源列表中的选中状态
            for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                if (flag.name.equals(vodInfo.playFlag)) {
                    flag.selected = true;
                    seriesFlagAdapter.notifyItemChanged(i);
                    // 滚动源列表到播放源位置
                    mGridViewFlag.scrollToPosition(i);
                    // 选中源列表到播放源位置
                    final int finalScrollPosition = i; // 创建一个 final 局部变量副本
                    mGridViewFlag.addOnScrollListener(new RecyclerView.OnScrollListener() {
                        @Override
                        public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                            super.onScrollStateChanged(recyclerView, newState);
                            if (newState == mGridViewFlag.SCROLL_STATE_IDLE) {
                                mGridViewFlag.setSelection(finalScrollPosition);
                                mGridViewFlag.removeOnScrollListener(this);
                            }
                        }
                    });
                    // 如果当前没有滚动且没有计算布局，则直接执行选择
                    mGridViewFlag.setSelection(finalScrollPosition);
                    break;
                }
            }
        
        } else if (vodInfo != null && vodInfo.currentPlayFlag != null) {
            // 如果已经在播放源，只需要确保选中状态正确
            for (int i = 0; i < vodInfo.seriesFlags.size(); i++) {
                VodInfo.VodSeriesFlag flag = vodInfo.seriesFlags.get(i);
                if (flag.name.equals(vodInfo.currentPlayFlag)) {
                    mGridViewFlag.scrollToPosition(i);
                    // 选中源列表到播放源位置
                    final int finalScrollPosition = i; // 创建一个 final 局部变量副本
                    mGridViewFlag.addOnScrollListener(new RecyclerView.OnScrollListener() {
                        @Override
                        public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                            super.onScrollStateChanged(recyclerView, newState);
                            if (newState == mGridViewFlag.SCROLL_STATE_IDLE) {
                                safeSelectMGridViewFlag(finalScrollPosition);
                                mGridViewFlag.removeOnScrollListener(this);
                            }
                        }
                    });
    
                    // 如果当前没有滚动且没有计算布局，则直接执行选择
                    safeSelectMGridViewFlag(finalScrollPosition);
                    break;
                }
            }
        }
    }

    /**
     * xuameng删除指定源的历史记录（当源发生变更时使用）
     * 例如：从原始源切换到 push_agent 源时，清理原始源的历史记录
     *
     * @param oldSourceKey 原始源键（要删除记录的源）
     * @param vodInfo      当前的视频信息对象
     */
    private void deleteOldSourceHistoryIfNeeded(String oldSourceKey, String newSourceKey, VodInfo vodInfo) {
        // 检查源是否发生变化
        if (vodInfo != null && oldSourceKey != null && newSourceKey != null 
                && !oldSourceKey.equals(newSourceKey)) {
            try {
                // 删除旧源的历史记录
                RoomDataManger.deleteVodRecord(oldSourceKey, vodInfo);
            
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private Runnable mPushUrlRunnable = new Runnable() {  //xuameng 推送地址
        @Override
        public void run() {
            if (isActivityDestroyed) return;
            showSuccess();
            App.showToastShort(DetailActivity.this, "推送地址换源解析成功！");
            isPushUrl = false;
        }
    };

    private static final ExecutorService HISTORY_EXECUTOR = //xuameng 历史保存用线程池 解决卡顿
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "history-writer");
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });

}
