package com.github.tvbox.osc.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.util.Log;

import com.tencent.smtt.sdk.QbSdk;
import com.tencent.smtt.sdk.TbsDownloader;
import com.tencent.smtt.sdk.TbsListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;

public class X5Utils {

    private static final String TAG = "X5Utils";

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

    //xuameng 注册内核下载回调，把下载、安装、进度全部打出来，方便定位卡在哪一步
    private static void setTbsListener() {
        try {
            QbSdk.setTbsListener(new TbsListener() {
                @Override
                public void onDownloadFinish(int code) {
                    //xuameng code=110 一般是命中腾讯流控或服务维护，需要稍后重试或改用离线内核
                    Log.d(TAG, "onDownloadFinish code=" + code);
                    if (sProgress != null) sProgress.onDownloadFinish(code);
                }

                @Override
                public void onDownloadProgress(int percent) {
                    Log.d(TAG, "onDownloadProgress=" + percent + "%");
                    if (sProgress != null) sProgress.onDownloadProgress(percent);
                }

                @Override
                public void onInstallFinish(int code) {
                    Log.d(TAG, "onInstallFinish code=" + code);
                    if (sProgress != null) sProgress.onInstallFinish(code);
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
     * 初始化腾讯X5内核。
     * X5内核由TBS SDK在后台自动下载并安装，不需要手动下载zip再解压：
     * 已有可用内核直接回调 success；
     * 无网络、无存储权限、无设备标识权限等无法下载的情况回调 ignore，由调用方回落系统WebView；
     * 已经存在内核却加载不起来才回调 fail。
     * 注意：首次安装本应用时内核尚未下载，这一次回调必然返回 false，属于正常现象，
     * 此时按"尚未就绪"处理并回调 ignore，而不是误报初始化失败，等内核下载安装完成后重启应用即可用上。
     */
    public static void tryUseX5(Context context, X5State state) {
        if (state == null) return;
        if (QbSdk.getTbsVersion(context) > 0) {
            state.success();
            return;
        }
        if (!isNetworkAvailable(context)) {
            state.ignore();
            return;
        }
        //xuameng 没有存储权限时内核无法下载和加载，直接回落系统WebView，避免误判为初始化失败
        if (!hasStoragePermission(context)) {
            state.ignore();
            return;
        }
        //xuameng 缺少设备标识权限时TBS不会下发内核，这一次注定拿不到，直接回落系统WebView
        if (!hasPhoneStatePermission(context)) {
            state.ignore();
            return;
        }
        prepare();
        QbSdk.initX5Environment(context.getApplicationContext(), new QbSdk.PreInitCallback() {
            @Override
            public void onCoreInitFinished() {
                //xuameng 内核组件加载完成，此时还未接管WebView，以 onViewInitFinished 的结果为准
                Log.d(TAG, "onCoreInitFinished");
            }

            @Override
            public void onViewInitFinished(boolean success) {
                Log.d(TAG, "onViewInitFinished success=" + success + " tbsVersion=" + QbSdk.getTbsVersion(context));
                if (success) {
                    state.success();
                    return;
                }
                //xuameng 已经有内核版本号却加载不起来，才算真正的失败
                if (QbSdk.getTbsVersion(context) > 0) {
                    state.fail();
                } else {
                    //xuameng 内核尚未下载完成，属于首次安装的正常现象，回落系统WebView，稍后重启即可用上
                    state.ignore();
                }
            }
        });
    }

    /**
     * 手动强制触发一次内核下载。
     * SDK 会把"要不要下载"的决策缓存下来，同一台设备在一段时间内不会重复发起下载，
     * 先 reset 清掉这份缓存，再调用 startDownload，才会真正重新走一遍下载流程。
     */
    public static void forceDownload(Context context) {
        try {
            prepare();
            QbSdk.reset(context.getApplicationContext());
            TbsDownloader.startDownload(context.getApplicationContext());
            Log.d(TAG, "forceDownload 已强制发起内核下载");
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * 离线内核安装，官方下载通道不稳定（限流、服务维护）时的兜底方案。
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
}
