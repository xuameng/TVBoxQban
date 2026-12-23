package com.github.tvbox.osc.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.tencent.smtt.sdk.QbSdk;
import com.tencent.smtt.sdk.TbsCommonCode;
import com.tencent.smtt.sdk.TbsDownloader;
import com.tencent.smtt.sdk.TbsListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;

public class X5Utils {

    private static final String TAG = "X5Utils";

    //xuameng 腾讯官方的内核调试入口：内核下发被限（-122/-134）时，可在其中点"安装线上内核"直接装内核；
    //xuameng 注意该入口在周五、周六 18:00-21:00 会因服务端维护而下不到内核
    public static final String DEBUG_PAGE_URL = "http://debugtbs.qq.com";

    //xuameng 随APK内置的离线内核文件名：把内核包放进 assets/x5.tbs 即可。
    //xuameng 项目分了ABI，按flavor分别放置：app/src/armeabi/assets/x5.tbs 与 app/src/arm64/assets/x5.tbs，
    //xuameng 各架构各带一份，位数必须与APK架构一致，32位内核装不进64位进程
    public static final String BUNDLED_CORE_ASSET = "x5.tbs";

    //xuameng 内置内核版本号必须与 assets 里那份内核包的真实版本一致，
    //xuameng 读法：解压内核包，看 assets/webkit/tbs.conf 里的 tbs_core_version（例：045318 -> 45318）
    //xuameng 两个flavor各带一份不同版本的内核，这里按运行架构自动选：
    //xuameng arm64-v8a 用64位内核 46011（支持到Android 12），armeabi/armeabi-v7a 用32位内核 45318（支持到Android 10）
    public static final int BUNDLED_CORE_VERSION_ARM64 = 46011;
    public static final int BUNDLED_CORE_VERSION_ARMEABI = 45318;

    //xuameng 按当前进程的CPU架构返回对应的内置内核版本号
    public static int getBundledCoreVersion() {
        try {
            if (isArm64()) return BUNDLED_CORE_VERSION_ARM64;
        } catch (Throwable e) {
            e.printStackTrace();
        }
        return BUNDLED_CORE_VERSION_ARMEABI;
    }

    //xuameng 当前进程是否运行在arm64-v8a上（64位内核只能装进64位进程，32位内核只能装进32位进程）
    public static boolean isArm64() {
        try {
            String abi = Build.CPU_ABI;
            if (abi != null && abi.toLowerCase().contains("arm64")) return true;
            String[] abis = Build.SUPPORTED_ABIS;
            if (abis != null && abis.length > 0 && abis[0] != null && abis[0].toLowerCase().contains("arm64")) {
                return true;
            }
            if (Build.VERSION.SDK_INT >= 21 && Build.SUPPORTED_64_BIT_ABIS != null) {
                for (String a : Build.SUPPORTED_64_BIT_ABIS) {
                    if (a != null && a.toLowerCase().contains("arm64")) return true;
                }
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
        return false;
    }

    //xuameng 内置内核是否已在本进程尝试安装过，避免同一进程反复拷贝几十兆的内核包
    private static volatile boolean sBundledCoreTried = false;

    //xuameng 关键：TBS内核一个进程只允许发起一次下载，重复发起会被SDK直接以127拒绝，
    //xuameng 所以这里做一次性开关，避免"初始化"与"强制下载"两条路径叠加发起，从而复现127
    private static volatile boolean sDownloadRequested = false;

    //xuameng 修复崩溃：TBS的下载回调(onDownloadFinish等)运行在SDK自己的子线程上，
    //xuameng 在回调里直接 setText / showToast / new WebView 会抛
    //xuameng "Only the original thread that created a view hierarchy can touch its views" 把进程搞崩，
    //xuameng 所以这里统一把回调转投到主线程再交给调用方，调用方怎么写界面都不会崩
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static void post(Runnable runnable) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                runnable.run();
            } else {
                MAIN.post(runnable);
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 状态回调同样要主线程化：PlayFragment 的 success() 里会直接 new WebView，
    //xuameng 子线程里创建视图同样是致命的
    private static final int STATE_SUCCESS = 1;
    private static final int STATE_FAIL = 2;
    private static final int STATE_IGNORE = 3;

    private static void notifyState(final X5State state, final int what) {
        if (state == null) return;
        post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (what == STATE_SUCCESS) state.success();
                    else if (what == STATE_FAIL) state.fail();
                    else state.ignore();
                } catch (Throwable e) {
                    //xuameng 调用方的界面代码即使抛异常，也不能让下载线程上的异常把进程带崩
                    e.printStackTrace();
                }
            }
        });
    }

    public interface X5State {
        void success();

        void fail();

        void ignore();
    }

    //xuameng 内核下载进度回调，供初始化对话框实时回显，避免用户以为"点了没反应"
    public interface X5Progress {
        void onDownloadProgress(int percent);

        void onDownloadFinish(int code);

        void onInstallFinish(int code);
    }

    private static X5Progress sProgress;

    public static void setProgress(X5Progress progress) {
        sProgress = progress;
    }

    //xuameng 本进程是否已经发起过内核下载，界面可据此提示"已发起，等待完成"
    public static boolean isDownloadRequested() {
        return sDownloadRequested;
    }

    //xuameng 本机是否已经存在可用的腾讯X5内核（版本号大于0即表示已经下载并安装好）
    public static boolean canUseX5(Context context) {
        return QbSdk.getTbsVersion(context) > 0;
    }

    //xuameng 内核能否真正加载，比版本号更严格，供上层决定是否切到X5内核
    public static boolean canLoadX5(Context context) {
        try {
            return QbSdk.canLoadX5(context);
        } catch (Throwable e) {
            e.printStackTrace();
            return false;
        }
    }

    public static int getTbsVersion(Context context) {
        return QbSdk.getTbsVersion(context);
    }

    private static boolean granted(Context context, String permission) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            e.printStackTrace();
            return true;
        }
    }

    //xuameng 存储权限：X5内核需要先把内核文件写入存储再加载，Android 10以后分区存储收紧，缺权限会直接失败
    public static boolean hasStoragePermission(Context context) {
        return granted(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                && granted(context, Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    //xuameng 设备标识权限：TBS靠它识别设备并决定是否下发内核，缺失时不会发起下载，
    //xuameng 表现就是 onViewInitFinished 瞬间返回 false 且内核版本号一直是0
    public static boolean hasPhoneStatePermission(Context context) {
        return granted(context, Manifest.permission.READ_PHONE_STATE);
    }

    //xuameng 无网络时不下载内核，直接回落系统WebView
    private static boolean isNetworkAvailable(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            e.printStackTrace();
            return true;
        }
    }

    //xuameng 官方推荐的内核加载优化项：走独立进程加载dex，减少主进程卡顿
    private static void initTbsSettings() {
        try {
            HashMap<String, Object> map = new HashMap<String, Object>();
            map.put("use_speedy_classloader", true);
            map.put("use_dexloader_service", true);
            QbSdk.initTbsSettings(map);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 把SDK返回的错误码翻译成人话，日志和界面都能一眼看出卡在哪一步
    //xuameng 已对照腾讯公开的 TbsCommonCode 码表：-122=条件不满足不发起请求，-134=带宽流控，
    //xuameng 127=同进程重复发起被拒，100=下载成功，200=安装成功；
    //xuameng 注意 -124 这类带负号的内部状态码不在公开码表内，只能按"请求未落地"处理
    public static String codeText(int code) {
        switch (code) {
            case TbsCommonCode.DOWNLOAD_SUCCESS:
                return "下载成功(100)";
            case TbsCommonCode.NETWORK_UNAVAILABLE:
                return "网络不可用(101)";
            case TbsCommonCode.DOWNLOAD_CANCEL_NOT_WIFI:
                return "非WiFi不发起下载(111)，已用setDownloadWithoutWifi(true)放开";
            case -124:
                return "内核请求未落地(-124)，本次没拿到下载地址（该值不在腾讯公开码表中）";
            case TbsCommonCode.STARTDOWNLOAD_OUT_OF_MAXTIME:
                return "同一进程已发起过下载，再次发起被拒(127)";
            case TbsCommonCode.DOWNLOAD_CANCEL_REQUESTING:
                return "下载请求进行中，不重复发起(133)";
            case TbsCommonCode.DOWNLOAD_CANCEL_PRIVATE_CDN_MODE:
                return "被切到私有CDN，不发起下载(135)";
            case TbsCommonCode.DOWNLOAD_FLOW_CANCEL:
                return "带宽流控，下载取消(-134)，过段时间再试";
            case TbsCommonCode.DOWNLOAD_NO_NEED_REQUEST:
                return "触发条件不满足，不发起下载请求(-122)，距上次请求不足24小时";
            case TbsCommonCode.INSTALL_SUCCESS:
                return "安装成功(200)，重启应用后生效";
            case TbsCommonCode.INSTALL_FOR_PREINIT_CALLBACK:
                return "预初始化阶段安装完成(243)";
            case 110:
                return "本次无需下载或命中流控(110)";
            case 102:
                return "服务端错误(102)";
            case 104:
                return "写磁盘失败(104)";
            case 105:
                return "磁盘空间不足(105)";
            case 108:
                return "内核校验失败(108)";
            case 128:
                return "下载被中断(128)";
            default:
                return "未知状态码(" + code + ")";
        }
    }

    //xuameng 便于界面判断：这些码属于"请求被拒/取消"，不是网络或磁盘故障，需要等待或改走离线内核
    public static boolean isRequestRejected(int code) {
        return code == TbsCommonCode.STARTDOWNLOAD_OUT_OF_MAXTIME
                || code == TbsCommonCode.DOWNLOAD_CANCEL_REQUESTING
                || code == TbsCommonCode.DOWNLOAD_NO_NEED_REQUEST
                || code == TbsCommonCode.DOWNLOAD_FLOW_CANCEL
                || code == -124;
    }

    //xuameng 注册内核下载回调，把下载、安装、进度全部打出来，方便定位卡在哪一步
    private static void setTbsListener() {
        try {
            QbSdk.setTbsListener(new TbsListener() {
                @Override
                public void onDownloadFinish(final int code) {
                    //xuameng 这里运行在TBS的子线程，只打日志；界面相关一律post到主线程执行
                    try {
                        Log.d(TAG, "onDownloadFinish " + codeText(code));
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                    post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                X5Progress progress = sProgress;
                                if (progress != null) progress.onDownloadFinish(code);
                            } catch (Throwable e) {
                                e.printStackTrace();
                            }
                        }
                    });
                }

                @Override
                public void onDownloadProgress(final int percent) {
                    try {
                        Log.d(TAG, "onDownloadProgress=" + percent + "%");
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                    post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                X5Progress progress = sProgress;
                                if (progress != null) progress.onDownloadProgress(percent);
                            } catch (Throwable e) {
                                e.printStackTrace();
                            }
                        }
                    });
                }

                @Override
                public void onInstallFinish(final int code) {
                    try {
                        Log.d(TAG, "onInstallFinish " + codeText(code));
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                    post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                X5Progress progress = sProgress;
                                if (progress != null) progress.onInstallFinish(code);
                            } catch (Throwable e) {
                                e.printStackTrace();
                            }
                        }
                    });
                }
            });
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 基础设置：preInit 与 initX5Environment 之前都要执行一遍
    private static void prepare() {
        initTbsSettings();
        setTbsListener();
        //xuameng 允许在非WiFi网络下静默下载内核，电视盒子多为有线网，不开这个永远下不到内核
        QbSdk.setDownloadWithoutWifi(true);
        try {
            //xuameng 内核最低版本，避免下发到过旧的兼容性不好的内核
            QbSdk.setCoreMinVersion(QbSdk.CORE_VER_ENABLE_202112);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 一次性开关：同一进程只允许发起一次下载，返回true表示这次抢到了发起权
    private static synchronized boolean beginRequest() {
        if (sDownloadRequested) return false;
        sDownloadRequested = true;
        return true;
    }

    //xuameng 启动预热：必须在创建任何X5 WebView之前调用，否则内核加载会一直失败。
    //xuameng 建议放在 App.onCreate() 里，早于所有WebView的创建
    public static void preInit(Context context) {
        try {
            prepare();
            QbSdk.preInit(context.getApplicationContext(), new QbSdk.PreInitCallback() {
                @Override
                public void onCoreInitFinished() {
                    Log.d(TAG, "preInit onCoreInitFinished");
                }

                @Override
                public void onViewInitFinished(boolean success) {
                    Log.d(TAG, "preInit onViewInitFinished success=" + success + " tbsVersion=" + QbSdk.getTbsVersion(context));
                }
            });
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * 初始化腾讯X5内核（唯一入口，内部保证一个进程最多只发起一次下载）。
     * X5内核由TBS SDK在后台自动下载并安装，不需要手动下载zip再解压：
     * 已有可用内核直接回调 success；
     * 无网络、无存储权限、无设备标识权限等无法下载的情况回调 ignore，由调用方回落系统WebView；
     * 已经存在内核却加载不起来才回调 fail。
     * 注意：首次安装本应用时内核尚未下载，这一次回调必然返回 false，属于正常现象，
     * 此时按"尚未就绪"处理并回调 ignore，而不是误报初始化失败，等内核下载安装完成后重启应用即可用上。
     */
    public static void tryUseX5(Context context, X5State state) {
        if (state == null) return;
        Context app = context.getApplicationContext();
        if (QbSdk.getTbsVersion(app) > 0) {
            //xuameng 已经有内核，直接看能不能加载；能加载才算真正可用
            if (canLoadX5(app)) notifyState(state, STATE_SUCCESS);
            else notifyState(state, STATE_FAIL);
            return;
        }
        //xuameng 首选随APK内置的离线内核：完全不依赖腾讯的下发通道（该通道存在流控、24小时冷却与维护窗口），
        //xuameng 装上即用，这是当前最稳的方案；assets里没放内核时会返回false，自动落到下面的在线流程
        if (installBundledCore(app)) {
            //xuameng 本地内核安装是异步的，本次先按"尚未就绪"回调，装完重启应用即接管WebView
            notifyState(state, STATE_IGNORE);
            return;
        }
        if (!isNetworkAvailable(app)) {
            notifyState(state, STATE_IGNORE);
            return;
        }
        //xuameng 没有存储权限时内核无法下载和加载，直接回落系统WebView，避免误判为初始化失败
        if (!hasStoragePermission(app)) {
            notifyState(state, STATE_IGNORE);
            return;
        }
        //xuameng 缺少设备标识权限时TBS不会下发内核，这一次注定拿不到，直接回落系统WebView
        if (!hasPhoneStatePermission(app)) {
            notifyState(state, STATE_IGNORE);
            return;
        }
        prepare();
        //xuameng 本进程已发起过下载就不再重复发起，否则会被SDK以127拒绝，反而一无所获
        if (!beginRequest()) {
            Log.d(TAG, "本进程已发起过内核下载，跳过重复发起（127保护）");
            notifyState(state, STATE_IGNORE);
            return;
        }
        QbSdk.initX5Environment(app, new QbSdk.PreInitCallback() {
            @Override
            public void onCoreInitFinished() {
                //xuameng 内核组件加载完成，此时还未接管WebView，以 onViewInitFinished 的结果为准
                try {
                    Log.d(TAG, "onCoreInitFinished");
                } catch (Throwable e) {
                    e.printStackTrace();
                }
            }

            @Override
            public void onViewInitFinished(boolean success) {
                //xuameng 该回调也在TBS的子线程上，先把版本号取到局部变量，再统一转主线程回调调用方
                final int tbsVersion = QbSdk.getTbsVersion(app);
                try {
                    Log.d(TAG, "onViewInitFinished success=" + success + " tbsVersion=" + tbsVersion);
                } catch (Throwable e) {
                    e.printStackTrace();
                }
                if (success) {
                    notifyState(state, STATE_SUCCESS);
                    return;
                }
                //xuameng 已经有内核版本号却加载不起来，才算真正的失败
                if (tbsVersion > 0) {
                    notifyState(state, STATE_FAIL);
                } else {
                    //xuameng 内核尚未下载完成，属于首次安装的正常现象，回落系统WebView，稍后重启即可用上
                    notifyState(state, STATE_IGNORE);
                }
            }
        });
    }

    /**
     * 强制发起一次内核下载（仅供确实需要主动触发的场景使用，一个进程只会真正执行一次）。
     * 用法要点：
     * 1、SDK 会把"要不要下载"的决策缓存下来，必须先 reset 清掉这份缓存，否则会直接返回 -122（不发起下载请求）；
     * 2、startDownload 要用双参重载，第二个参数置 true 才是真正"强制发起下载"，单参版本在冷却期内不会真正下载；
     * 3、同一进程只允许发起一次下载，第二次会被 127 拒绝，所以这里用 beginRequest() 做保护；
     * 注意：本方法与 tryUseX5 共用同一个一次性开关，二者不要在同一进程里前后脚都调，否则必然触发127。
     */
    public static void forceDownload(Context context) {
        Context app = context.getApplicationContext();
        try {
            prepare();
            if (TbsDownloader.isDownloading()) {
                Log.d(TAG, "内核正在下载中，无需重复发起");
                return;
            }
            if (!beginRequest()) {
                Log.d(TAG, "本进程已发起过内核下载，跳过（一次进程只允许一次，再发会被127拒绝）");
                return;
            }
            QbSdk.reset(app);
            TbsDownloader.startDownload(app, true);
            Log.d(TAG, "已发起内核下载 reset+startDownload(force=true)");
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * 离线内核安装，官方下载通道不稳定（限流、24小时冷却、服务维护）时的兜底方案。
     * 内核包可从已经成功下载过内核的设备上取：/data/data/包名/app_tbs/core_private/x5.tbs，
     * 约40M，加个 .apk 后缀即可；位数必须与当前APK的架构一致
     * （armeabi / armeabi-v7a 用32位内核，arm64-v8a 用64位内核）。
     * 注意：安装前一定要先 reset，否则可能装不上；装好后仍需重启应用才生效。
     */
    public static void installLocalCore(Context context, int coreVersion, String corePath) {
        try {
            prepare();
            QbSdk.reset(context.getApplicationContext());
            QbSdk.installLocalTbsCore(context.getApplicationContext(), coreVersion, corePath);
            Log.d(TAG, "installLocalCore version=" + coreVersion + " path=" + corePath);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 把放在 assets 里的内核包拷贝到应用外部可读目录，供 installLocalCore 使用
    public static String copyCoreFromAssets(Context context, String assetName) {
        InputStream in = null;
        OutputStream out = null;
        try {
            File dir = context.getExternalFilesDir(null);
            if (dir == null) return null;
            File target = new File(dir, assetName);
            in = context.getAssets().open(assetName);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            out.flush();
            return target.getAbsolutePath();
        } catch (Throwable e) {
            e.printStackTrace();
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignore) {
            }
            try {
                if (out != null) out.close();
            } catch (Throwable ignore) {
            }
        }
    }

    //xuameng 检查 assets 里是否放了内置内核包，没放就返回false，不影响在线下载流程
    public static boolean hasBundledCore(Context context) {
        InputStream in = null;
        try {
            in = context.getAssets().open(BUNDLED_CORE_ASSET);
            return true;
        } catch (Throwable e) {
            return false;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignore) {
            }
        }
    }

    /**
     * 安装随APK内置的离线内核，腾讯下发通道不可用（流控、24小时冷却、周末维护）时的首选方案。
     * assets 里没放内核包时返回 false，调用方自然落到在线下载流程。
     * 注意：同一个进程只尝试一次；安装是异步的，装完必须重启应用才生效。
     */
    public static boolean installBundledCore(Context context) {
        Context app = context.getApplicationContext();
        try {
            if (!hasBundledCore(app)) return false;
            if (sBundledCoreTried) return false;
            sBundledCoreTried = true;
            File dir = app.getExternalFilesDir(null);
            if (dir == null) return false;
            File target = new File(dir, BUNDLED_CORE_ASSET);
            //xuameng 已经拷贝过就直接复用，不重复写几十兆
            if (!target.exists() || target.length() == 0) {
                String path = copyCoreFromAssets(app, BUNDLED_CORE_ASSET);
                if (path == null) return false;
            }
            installLocalCore(app, getBundledCoreVersion(), target.getAbsolutePath());
            return true;
        } catch (Throwable e) {
            e.printStackTrace();
            return false;
        }
    }

    //xuameng 本次是否走了内置内核安装，界面可据此提示"已安装内置内核，重启后生效"
    public static boolean isBundledCoreTried() {
        return sBundledCoreTried;
    }
}
