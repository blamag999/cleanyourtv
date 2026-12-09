package com.gathin.tvhome;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Unified Apple TV (tvOS)-style frosted glass dialog replacing raw Android AlertDialogs.
 * Supports 2-column selection lists, confirmation sheets, and progress sheets with zero external deps.
 */
final class TvDialog {

    static final class Row {
        final CharSequence title;
        final CharSequence value;

        Row(CharSequence title, CharSequence value) {
            this.title = title;
            this.value = value;
        }
    }

    interface OnRowClick {
        void onClick(Dialog dialog, int index);
    }

    static final class ProgressHandle {
        final Dialog dialog;
        private final TextView messageView;
        private final ProgressBar progressBar;

        ProgressHandle(Dialog dialog, TextView messageView, ProgressBar progressBar) {
            this.dialog = dialog;
            this.messageView = messageView;
            this.progressBar = progressBar;
        }

        void update(int percent, CharSequence message) {
            if (messageView != null && message != null) {
                messageView.setText(message);
                messageView.setVisibility(View.VISIBLE);
            }
            if (progressBar != null && !progressBar.isIndeterminate()) {
                progressBar.setProgress(Math.max(0, Math.min(100, percent)));
            }
        }

        void dismiss() {
            if (dialog.isShowing()) dialog.dismiss();
        }
    }

    private TvDialog() {}

    static Dialog showList(Context context, CharSequence title, CharSequence subtitle,
                           List<Row> rows, int focusIndex, OnRowClick onClick,
                           CharSequence cancelLabel, Runnable onCancel) {
        Dialog dialog = baseDialog(context);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_tv, null);
        TextView titleView = root.findViewById(R.id.dialogTitle);
        titleView.setText(title);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView sub = root.findViewById(R.id.dialogMessage);
            sub.setText(subtitle);
            sub.setVisibility(View.VISIBLE);
        }

        ScrollView scroll = root.findViewById(R.id.dialogScroll);
        LinearLayout container = root.findViewById(R.id.dialogRows);
        scroll.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(context);
        View focusTarget = null;
        for (int i = 0; i < rows.size(); i++) {
            final int index = i;
            Row item = rows.get(i);
            View rowView = inflater.inflate(R.layout.item_tv_dialog_row, container, false);
            TextView rowTitle = rowView.findViewById(R.id.rowTitle);
            TextView rowValue = rowView.findViewById(R.id.rowValue);
            rowTitle.setText(item.title);
            if (!TextUtils.isEmpty(item.value)) {
                rowValue.setText(item.value);
                rowValue.setVisibility(View.VISIBLE);
            }
            rowView.setOnClickListener(v -> {
                if (onClick != null) onClick.onClick(dialog, index);
            });
            container.addView(rowView);
            if (i == focusIndex || (focusTarget == null && i == 0)) {
                focusTarget = rowView;
            }
        }

        // Cap scroll height for long lists (e.g. 14 wallpapers or all installed apps) so the sheet stays balanced.
        float density = context.getResources().getDisplayMetrics().density;
        int maxListHeight = Math.round(336 * density);
        if (rows.size() > 6) {
            ViewGroup.LayoutParams slp = scroll.getLayoutParams();
            slp.height = maxListHeight;
            scroll.setLayoutParams(slp);
        }

        if (!TextUtils.isEmpty(cancelLabel)) {
            root.findViewById(R.id.dialogActions).setVisibility(View.VISIBLE);
            TextView neg = root.findViewById(R.id.dialogNegative);
            neg.setText(cancelLabel);
            neg.setVisibility(View.VISIBLE);
            neg.setOnClickListener(v -> {
                dialog.dismiss();
                if (onCancel != null) onCancel.run();
            });
        }
        if (onCancel != null) {
            dialog.setOnCancelListener(d -> onCancel.run());
        }

        dialog.setContentView(root);
        styleWindow(dialog, context);
        dialog.show();

        final View toFocus = focusTarget;
        if (toFocus != null) {
            scroll.post(() -> {
                toFocus.requestFocus();
                int top = toFocus.getTop();
                if (top > maxListHeight / 2) {
                    scroll.scrollTo(0, Math.max(0, top - maxListHeight / 3));
                }
            });
        }
        return dialog;
    }

    static Dialog showConfirm(Context context, CharSequence title, CharSequence message,
                              CharSequence positiveLabel, Runnable onPositive,
                              CharSequence negativeLabel, Runnable onNegative) {
        Dialog dialog = baseDialog(context);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_tv, null);
        ((TextView) root.findViewById(R.id.dialogTitle)).setText(title);
        if (!TextUtils.isEmpty(message)) {
            TextView msg = root.findViewById(R.id.dialogMessage);
            msg.setText(message);
            msg.setVisibility(View.VISIBLE);
        }

        root.findViewById(R.id.dialogActions).setVisibility(View.VISIBLE);
        TextView neg = root.findViewById(R.id.dialogNegative);
        TextView pos = root.findViewById(R.id.dialogPositive);
        View focusTarget = null;

        if (!TextUtils.isEmpty(negativeLabel)) {
            neg.setText(negativeLabel);
            neg.setVisibility(View.VISIBLE);
            neg.setOnClickListener(v -> {
                dialog.dismiss();
                if (onNegative != null) onNegative.run();
            });
            focusTarget = neg;
        }
        if (!TextUtils.isEmpty(positiveLabel)) {
            pos.setText(positiveLabel);
            pos.setVisibility(View.VISIBLE);
            pos.setOnClickListener(v -> {
                dialog.dismiss();
                if (onPositive != null) onPositive.run();
            });
            focusTarget = pos;
        }

        dialog.setContentView(root);
        styleWindow(dialog, context);
        dialog.show();
        if (focusTarget != null) focusTarget.requestFocus();
        return dialog;
    }

    static ProgressHandle showProgress(Context context, CharSequence title, CharSequence message,
                                       boolean indeterminate, CharSequence cancelLabel, Runnable onCancel) {
        Dialog dialog = baseDialog(context);
        dialog.setCancelable(onCancel != null);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_tv, null);
        ((TextView) root.findViewById(R.id.dialogTitle)).setText(title);
        TextView msg = root.findViewById(R.id.dialogMessage);
        if (!TextUtils.isEmpty(message)) {
            msg.setText(message);
            msg.setVisibility(View.VISIBLE);
        }
        ProgressBar bar = root.findViewById(R.id.dialogProgress);
        bar.setIndeterminate(indeterminate);
        bar.setVisibility(View.VISIBLE);

        if (!TextUtils.isEmpty(cancelLabel)) {
            root.findViewById(R.id.dialogActions).setVisibility(View.VISIBLE);
            TextView neg = root.findViewById(R.id.dialogNegative);
            neg.setText(cancelLabel);
            neg.setVisibility(View.VISIBLE);
            neg.setOnClickListener(v -> {
                dialog.dismiss();
                if (onCancel != null) onCancel.run();
            });
        }
        if (onCancel != null) {
            dialog.setOnCancelListener(d -> onCancel.run());
        }

        dialog.setContentView(root);
        styleWindow(dialog, context);
        dialog.show();
        return new ProgressHandle(dialog, msg, bar);
    }

    private static Dialog baseDialog(Context context) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private static void styleWindow(Dialog dialog, Context context) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams lp = window.getAttributes();
        lp.dimAmount = 0.64f;
        lp.gravity = Gravity.CENTER;
        lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        window.setAttributes(lp);
        if (context.getResources().getBoolean(R.bool.rtl_menu_bar)) {
            window.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }
    }
}
