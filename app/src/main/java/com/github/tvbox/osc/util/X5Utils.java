package com.github.tvbox.osc.util;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

import com.tencent.smtt.sdk.QbSdk;

public class X5Utils {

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

    /**
     * 初始化腾讯X5内核。
     * X5内核由TBS SDK在后台自动下载并安装，不再需要像XWalk那样手动下载zip再解压：
     * 已有可用内核直接回调 success；初始化失败回调 fail；无网络等无需下载的情况回调 ignore，由调用方回落系统WebView。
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
        //xuameng 允许在移动网络下静默下载内核，提升内核安装成功率
        QbSdk.setDownloadWithoutWifi(true);
        QbSdk.initX5Environment(context.getApplicationContext(), new QbSdk.PreInitCallback() {
            @Override
            public void onCoreInitFinished() {
                //xuameng 内核组件加载完成，此时还未接管WebView，以 onViewInitFinished 的结果为准
            }

            @Override
            public void onViewInitFinished(boolean success) {
                //success 为 true 表示X5内核加载成功，false 表示失败，TBS会自动降级为系统内核
                if (success) {
                    state.success();
                } else {
                    state.fail();
                }
            }
        });
    }
}
