package io.github.marketlite;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Module-owned dialog content. The system window only handles modality and back. */
public final class ModuleDialogs {
    private ModuleDialogs() {}

    public static final class Builder {
        private final Activity activity;
        private String title, message, positive, negative, neutral;
        private DialogInterface.OnClickListener onPositive, onNegative, onNeutral;

        public Builder(Activity activity) { this.activity = activity; }
        public Builder setTitle(String value) { title = value; return this; }
        public Builder setMessage(String value) { message = value; return this; }
        public Builder setPositiveButton(String label, DialogInterface.OnClickListener listener) {
            positive = label; onPositive = listener; return this;
        }
        public Builder setNegativeButton(String label, DialogInterface.OnClickListener listener) {
            negative = label; onNegative = listener; return this;
        }
        public Builder setNeutralButton(String label, DialogInterface.OnClickListener listener) {
            neutral = label; onNeutral = listener; return this;
        }
        public Dialog show() {
            Sheet sheet = new Sheet(activity, title);
            if (message != null && !message.isEmpty()) {
                sheet.add(sheet.label(message, 16, ModuleTheme.muted(activity)), 8);
            }
            sheet.action(negative, DialogInterface.BUTTON_NEGATIVE, onNegative);
            sheet.action(neutral, DialogInterface.BUTTON_NEUTRAL, onNeutral);
            sheet.action(positive, DialogInterface.BUTTON_POSITIVE, onPositive);
            return sheet.show();
        }
    }

    /** Only an explicit enabled row click returns an index; cancellation returns nothing. */
    public static void choose(Activity a, String title, String[] labels, int selected,
                              boolean[] enabled, DialogInterface.OnClickListener listener) {
        Sheet sheet = new Sheet(a, title);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean allowed = enabled == null || (i < enabled.length && enabled[i]);
            boolean checked = i == selected;
            TextView row = sheet.control(checked ? "✓  " + labels[i] : labels[i], false,
                    selected >= 0 && selected < labels.length);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setSelected(checked);
            if (checked) {
                StateListDrawable face = new StateListDrawable();
                face.addState(new int[]{android.R.attr.state_pressed}, GlassUi.button(a, false));
                face.addState(new int[]{android.R.attr.state_focused}, GlassUi.button(a, false));
                face.addState(new int[]{}, GlassUi.pill(a));
                row.setBackground(face);
                row.setContentDescription(labels[i]); // Checked state is announced separately.
            }
            if (allowed) row.setOnClickListener(v -> sheet.accept(index, listener));
            else {
                row.setEnabled(false);
                row.setFocusable(false);
                row.setAlpha(.55f);
            }
            sheet.add(row, 8);
        }
        sheet.action("取消", DialogInterface.BUTTON_NEGATIVE, null);
        sheet.show();
    }

    private static final class Sheet {
        final Activity activity;
        final Dialog dialog;
        final LinearLayout body;
        boolean consumed;

        Sheet(Activity a, String title) {
            activity = a;
            dialog = new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            if (title != null) dialog.setTitle(title);
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);
            Window window = dialog.getWindow();
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.38f);

            FrameLayout stage = new FrameLayout(a);
            int gap = dp(12);
            stage.setPadding(gap, gap, gap, gap);
            stage.setOnClickListener(v -> dialog.cancel());
            stage.setFocusable(false);
            stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
                stage.setOnApplyWindowInsetsListener((v, insets) -> {
                    android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    v.setPadding(safe.left + gap, safe.top + gap, safe.right + gap, safe.bottom + gap);
                    return insets;
                });
            }
            // Measure within this window rather than using screen metrics (also works in split-screen).
            ScrollView panel = new ScrollView(a) {
                @Override protected void onMeasure(int width, int height) {
                    int capped = Math.min(MeasureSpec.getSize(width), dp(480));
                    super.onMeasure(MeasureSpec.makeMeasureSpec(capped, MeasureSpec.EXACTLY), height);
                }
            };
            panel.setBackground(GlassUi.panel(a, false));
            panel.setClipToOutline(true);
            panel.setClickable(true); // Touches inside the surface are not outside cancellation.
            stage.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(20), dp(20), dp(20), dp(20));
            body.setFocusableInTouchMode(true);
            panel.addView(body);
            if (title != null && !title.isEmpty()) {
                TextView heading = label(title, 23, ModuleTheme.ink(a));
                heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                add(heading, 0);
            }
            dialog.setContentView(stage);
            window.setLayout(-1, -1);
        }

        int dp(int n) { return Math.round(activity.getResources().getDisplayMetrics().density * n); }
        TextView label(String value, int sp, int color) {
            TextView text = new TextView(activity);
            text.setText(value);
            text.setTextSize(sp);
            text.setTextColor(color);
            return text;
        }
        TextView control(String value, boolean primary, boolean choice) {
            TextView text = label(value, 16, primary ? ModuleTheme.onPrimary(activity) : ModuleTheme.ink(activity));
            text.setMinHeight(dp(48));
            text.setGravity(Gravity.CENTER);
            text.setBackground(GlassUi.button(activity, primary));
            text.setPadding(dp(16), dp(9), dp(16), dp(9));
            text.setFocusable(true);
            text.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(choice ? "android.widget.RadioButton" : "android.widget.Button");
                    if (choice) { info.setCheckable(true); info.setChecked(host.isSelected()); }
                }
            });
            return text;
        }
        void add(View child, int gap) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            if (body.getChildCount() > 0) lp.topMargin = dp(gap);
            body.addView(child, lp);
        }
        void action(String label, int which, DialogInterface.OnClickListener listener) {
            if (label == null) return;
            TextView button = control(label, which == DialogInterface.BUTTON_POSITIVE, false);
            button.setOnClickListener(v -> accept(which, listener));
            add(button, 8);
        }
        void accept(int which, DialogInterface.OnClickListener listener) {
            if (consumed || !dialog.isShowing()) return;
            consumed = true;
            dialog.dismiss();
            if (listener != null) listener.onClick(dialog, which);
        }
        Dialog show() {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                body.requestFocus(); // Never pre-focus a destructive action or commit a default choice.
                dialog.show();
            }
            return dialog;
        }
    }
}
