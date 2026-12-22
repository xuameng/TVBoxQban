package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.graphics.Color;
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
                //xuameng code=110 一般是命中腾讯流控或服务维护，过一段时间重试即可
                if (code == 110) {
                    showTip("内核下载被腾讯限流(code=110)，稍后重试即可");
                } else {
                    showTip("内核下载结束(code=" + code + ")");
                }
            }

            @Override
            public void onInstallFinish(int code) {
                showTip("内核安装结束(code=" + code + ")，重启应用后生效");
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
                //xuameng 内核既要写存储，又要靠设备标识权限才能被腾讯下发，缺一个都会"一点就失败"
                if (!X5Utils.hasStoragePermission(context)) {
                    App.showToastShort(context, "缺少存储权限，请先授予存储权限再初始化");
                    return;
                }
                if (!X5Utils.hasPhoneStatePermission(context)) {
                    App.showToastShort(context, "缺少读取电话状态权限，请先授予该权限再初始化");
                    return;
                }
                setTextEnable(false);
                downText.setText("正在初始化...");
                //xuameng 手动点击时先强制发起一次下载，清掉SDK缓存的下载决策，避免"点了也不下载"
                X5Utils.forceDownload(context);
                X5Utils.tryUseX5(context, new X5Utils.X5State() {
                    @Override
                    public void success() {
                        downText.setText("重新初始化");
                        downTip.setText("初始化腾讯X5内核\n当前内核版本:" + X5Utils.getTbsVersion(context));
                        setTextEnable(true);
                        if (listener != null)
                            listener.onchange();
                        dismiss();
                    }

                    @Override
                    public void fail() {
                        App.showToastShort(context, "腾讯X5内核加载失败，已切换为系统自带WebView");
                        downText.setText("重新初始化");
                        setTextEnable(true);
                    }

                    @Override
                    public void ignore() {
                        //xuameng 这里不代表失败：多数是内核还在下载或本次尚未就绪，重启应用后生效
                        if (X5Utils.canUseX5(context)) {
                            App.showToastShort(context, "腾讯X5内核已下载，重启应用后生效");
                        } else {
                            App.showToastShort(context, "腾讯X5内核正在下载，下载完成后重启应用生效，暂时使用系统自带WebView");
                        }
                        downText.setText("重新初始化");
                        downTip.setText("初始化腾讯X5内核\n当前内核版本:" + X5Utils.getTbsVersion(context));
                        setTextEnable(true);
                    }
                });
            }
        });
    }

    public X5InitDialog setOnListener(OnListener listener) {
        this.listener = listener;
        return this;
    }

    public interface OnListener {
        void onchange();
    }
}
