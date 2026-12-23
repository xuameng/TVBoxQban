package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.base.App;  //xuameng toast
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.X5Utils;

import org.jetbrains.annotations.NotNull;

public class X5InitDialog extends BaseDialog {
    private OnListener listener;

    public X5InitDialog(@NonNull @NotNull Context context) {
        super(context);
        setCanceledOnTouchOutside(false);
        setCancelable(true);
        setContentView(R.layout.dialog_x5);
        TextView downText = findViewById(R.id.downX5);
        TextView downTip = findViewById(R.id.downX5Arch);

        downTip.setText("初始化腾讯X5内核\n当前内核版本:" + X5Utils.getTbsVersion(context));

        //xuameng 点这一行小字打开腾讯官方内核调试页，可在其中直接用"安装线上内核"，绕开24小时冷却与流控
        downTip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDebugPage(context);
            }
        });

        if (X5Utils.canUseX5(context)) {
            downText.setText("重新初始化");
        }

        //xuameng 把内核下载进度回显到界面上，让用户看到确实在下载，而不是"点了没反应"
        X5Utils.setProgress(new X5Utils.X5Progress() {

            private void showTip(String tip) {
                downTip.setText(tip + "\n当前内核版本:" + X5Utils.getTbsVersion(context));
            }

            @Override
            public void onDownloadProgress(int percent) {
                downText.setText("正在下载内核 " + percent + "%");
                showTip("正在下载腾讯X5内核");
            }

            @Override
            public void onDownloadFinish(int code) {
                //xuameng 把SDK状态码翻译成人话：127=本进程重复发起被拒，-122=24小时冷却内不再请求，-134=流控
                showTip(X5Utils.codeText(code));
                if (X5Utils.isRequestRejected(code)) {
                    App.showToastShort(context, "内核下发被限（24小时内只下发一次），可点上方小字打开内核调试页安装，或稍后再试");
                }
            }

            @Override
            public void onInstallFinish(int code) {
                showTip(X5Utils.codeText(code) + "，重启应用后生效");
            }
        });

        downText.setOnClickListener(new View.OnClickListener() {

            private void setTextEnable(boolean enable) {
                downText.setEnabled(enable);
                downText.setTextColor(enable ? Color.GRAY : Color.WHITE);   //xuameng颜色改变，失败灰色， 成功白色
            }

            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                //xuameng 内置内核只需要能写文件；只有走腾讯在线下发时才需要设备标识权限，
                //xuameng 所以放了内置内核就不再拦截电话状态权限，避免"明明能离线装却提示缺权限"
                if (!X5Utils.hasStoragePermission(context)) {
                    App.showToastShort(context, "缺少存储权限，请先授予存储权限再初始化");
                    return;
                }
                if (!X5Utils.hasBundledCore(context) && !X5Utils.hasPhoneStatePermission(context)) {
                    App.showToastShort(context, "缺少读取电话状态权限，请先授予该权限再初始化");
                    return;
                }
                setTextEnable(false);
                downText.setText("正在初始化...");
                //xuameng 只走"初始化"这一条路，内部保证一个进程最多只发起一次下载；
                //xuameng 不要再额外单独调 forceDownload，两条路叠加会被SDK以127拒绝（这正是之前秒回失败码的原因）
                X5Utils.tryUseX5(context, new X5Utils.X5State() {
                    @Override
                    public void success() {
                        downText.setText("重新初始化");
                        downTip.setText("初始化腾讯X5内核\n当前内核版本:" + X5Utils.getTbsVersion(context));
                        setTextEnable(true);
                        App.showToastShort(context, "腾讯X5内核已就绪");
                        if (listener != null)
                            listener.onchange();
                        dismiss();
                    }

                    @Override
                    public void fail() {
                        //xuameng 已经有内核版本号却加载不起来，属于真正需要提示的情况
                        App.showToastShort(context, "腾讯X5内核加载失败，已切换为系统自带WebView，可重启应用重试");
                        downText.setText("重新初始化");
                        setTextEnable(true);
                    }

                    @Override
                    public void ignore() {
                        //xuameng 这里不代表失败：多数是内核还在下载、或本次受下发限制尚未就绪，重启应用后生效
                        if (X5Utils.isBundledCoreTried()) {
                            App.showToastShort(context, "已安装随APK内置的内核，重启应用后生效，暂时使用系统自带WebView");
                        } else if (X5Utils.canUseX5(context)) {
                            App.showToastShort(context, "腾讯X5内核已下载，重启应用后生效");
                        } else if (X5Utils.isDownloadRequested()) {
                            App.showToastShort(context, "内核正在下载，完成并重启应用后生效，暂时使用系统自带WebView");
                        } else {
                            App.showToastShort(context, "本次未能获取内核，暂时使用系统自带WebView");
                        }
                        downText.setText("重新初始化");
                        downTip.setText("初始化腾讯X5内核\n当前内核版本:" + X5Utils.getTbsVersion(context));
                        setTextEnable(true);
                    }
                });
            }
        });
    }

    //xuameng 打开腾讯官方内核调试页（debugtbs.qq.com），用于绕开内核下发的冷却与流控
    private void openDebugPage(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(X5Utils.DEBUG_PAGE_URL));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable e) {
            e.printStackTrace();
            App.showToastShort(context, "无法打开内核调试页，请手动在浏览器访问 " + X5Utils.DEBUG_PAGE_URL);
        }
    }

    public X5InitDialog setOnListener(OnListener listener) {
        this.listener = listener;
        return this;
    }

    public interface OnListener {
        void onchange();
    }
}
