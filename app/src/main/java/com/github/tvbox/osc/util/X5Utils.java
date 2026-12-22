package com.github.tvbox.osc.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.util.Log;

import com.tencent.smtt.sdk.QbSdk;
import com.tencent.smtt.sdk.TbsListener;

import java.util.HashMap;

public class X5Utils {

    private static final String TAG = "X5Utils";

    public interface X5State {
        void success();

        void fail();

        void ignore();
    }

    //xuameng 本机是否已经存在可用的腾讯X5内核（版本号大于0即表示可用）
    public static boolean canUseX5(Context context) {
        return QbSdk.getTbsVersion(context) > 0;
    }

    public static int getTbsVersion(Context context) {
        return QbSdk.getTbsVersion(context);
    }

    //xuameng 存储权限：X5内核需要把内核文件写入存储后再加载，Android 10以后分区存储收紧，缺权限会直接失败
    public static boolean hasStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            if (context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        } catch (Exception e) {
            e.printStackTrace();
            return true;
        }
        return true;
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
                    Log.d(TAG, "onDownloadFinish code=" + code);
                }

                @Override
                public void onDownloadProgress(int percent) {
                    Log.d(TAG, "onDownloadProgress=" + percent + "%");
                }

                @Override
                public void onInstallFinish(int code) {
                    Log.d(TAG, "onInstallFinish code=" + code);
                }
            });
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    //xuameng 启动预热：尽早让SDK开始下载内核，不阻塞启动
    public static void preInit(Context context) {
        try {
            initTbsSettings();
            setTbsListener();
            QbSdk.preInit(context.getApplicationContext(), null);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * 初始化腾讯X5内核。
     * X5内核由TBS SDK在后台自动下载并安装，不再需要手动下载zip再解压：
     * 已有可用内核直接回调 success；
     * 无网络、无存储权限等无需或无法下载的情况回调 ignore，由调用方回落系统WebView；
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
        initTbsSettings();
        setTbsListener();
        //xuameng 允许在移动网络下静默下载内核，提升内核安装成功率
        QbSdk.setDownloadWithoutWifi(true);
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
}
