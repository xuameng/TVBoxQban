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

        downText.setOnClickListener(new View.OnClickListener() {

            private void setTextEnable(boolean enable) {
                downText.setEnabled(enable);
                downText.setTextColor(enable ? Color.GRAY : Color.WHITE);   //xuameng颜色改变，失败灰色， 成功白色
            }

            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                setTextEnable(false);
                downText.setText("正在初始化...");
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
                        App.showToastShort(context, "腾讯X5内核初始化失败，已切换为系统自带WebView");
                        downText.setText("重新初始化");
                        setTextEnable(true);
                    }

                    @Override
                    public void ignore() {
                        App.showToastShort(context, "暂无网络，腾讯X5内核未下载，已使用系统自带WebView");
                        downText.setText("重新初始化");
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
