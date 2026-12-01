package io.github.marketlite;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.regex.Pattern;

/** The window is only a container. Nothing in the draft is persisted before Apply. */
public final class ThemePicker {
    private static final String[] NAMES = {"薄荷绿", "靛蓝", "海蓝", "青绿", "紫罗兰", "暖橙", "石墨"};
    private static final int[] COLORS = {
            0xff23c699, 0xff394e9c, 0xff146ca4, 0xff197568, 0xff78499b, 0xffab5521, 0xff505765
    };
    private static final Pattern HEX = Pattern.compile("#[0-9A-Fa-f]{6}");
    private final Activity activity;
    private final Runnable onApply;
    private final Dialog dialog;
    private final LinearLayout body, editor;
    private final TextView glass, flat, preview, resetNote, error;
    private final TextView[] options = new TextView[COLORS.length];
    private final EditText hex;
    private boolean solid, resetPending;

    public static void show(Activity a, Runnable onApply) {
        new ThemePicker(a, onApply).dialog.show();
    }

    private ThemePicker(Activity a, Runnable callback) {
        activity = a;
        onApply = callback;
        solid = ModuleTheme.flat(a);
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle("模块设置主题"); // Window announcement, not system title chrome.
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.38f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        FrameLayout stage = new FrameLayout(a);
        int gap = dp(12);
        stage.setPadding(gap, gap, gap, gap);
        stage.setOnClickListener(v -> dialog.cancel());
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stage.setFocusable(false);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            stage.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left + gap, safe.top + gap, safe.right + gap, safe.bottom + gap);
                return insets;
            });
        }
        // Measure against the actual window (including split-screen and the IME).
        // Keep every control in the same scroll range, even the footer in large type.
        ScrollView panel = new ScrollView(a) {
            @Override protected void onMeasure(int width, int height) {
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(MeasureSpec.getSize(width), dp(480)),
                        MeasureSpec.EXACTLY), height);
            }
        };
        panel.setBackground(GlassUi.panel(a, false));
        panel.setClipToOutline(true);
        panel.setVerticalScrollBarEnabled(false);
        panel.setClickable(true); // Empty space inside the panel must not cancel the dialog.
        stage.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        body = column();
        body.setPadding(dp(20), dp(20), dp(20), dp(20));
        body.setFocusableInTouchMode(true);
        panel.addView(body);
        TextView title = label("模块设置主题", 23, false);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        add(body, title, 0);
        add(body, label("仅改变模块设置界面，不影响小米应用商店。", 14, true), 4);
        LinearLayout modes = row(body, 16);
        glass = button("默认玻璃", false, true);
        flat = button("清晰纯色", false, true);
        cell(modes, glass, false);
        cell(modes, flat, true);
        glass.setOnClickListener(v -> chooseMode(false));
        flat.setOnClickListener(v -> chooseMode(true));

        preview = label("", 17, false);
        preview.setGravity(Gravity.CENTER);
        preview.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        preview.setMinHeight(dp(64));
        preview.setPadding(dp(12), dp(10), dp(12), dp(10));
        add(body, preview, 14);
        editor = column();
        add(body, editor, 0);
        add(editor, label("预设主题色", 15, false), 16);
        LinearLayout swatchRow = null;
        for (int i = 0; i < COLORS.length; i++) {
            if (i % 2 == 0) swatchRow = row(editor, 6);
            final int color = COLORS[i];
            TextView option = options[i] = button(NAMES[i], false, true);
            GradientDrawable dot = shape(color, 12);
            dot.setBounds(0, 0, dp(16), dp(16));
            option.setCompoundDrawablesRelative(dot, null, null, null);
            option.setCompoundDrawablePadding(dp(6));
            option.setContentDescription(NAMES[i] + "，" + format(color));
            option.setOnClickListener(v -> {
                hexValue(color);
                hideKeyboard();
            });
            cell(swatchRow, option, i % 2 != 0);
        }
        if (COLORS.length % 2 != 0) cell(swatchRow, new View(a), true);

        TextView fieldLabel = label("自定义色值（HEX）", 15, false);
        add(editor, fieldLabel, 16);
        // Older Android does not expose cursor tinting; use a neutral legacy field theme.
        hex = new EditText(Build.VERSION.SDK_INT >= 29 ? a : new ContextThemeWrapper(a, android.R.style.Theme_Holo_Light));
        hex.setId(View.generateViewId());
        fieldLabel.setLabelFor(hex.getId());
        hex.setSingleLine(true);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        hex.setImeOptions(EditorInfo.IME_ACTION_DONE);
        hex.setHint("例如 #23C699");
        hex.setTextSize(17);
        hex.setTextColor(ModuleTheme.ink(a));
        hex.setHintTextColor(ModuleTheme.muted(a));
        hex.setHighlightColor((ModuleTheme.accent(a) & 0xffffff) | 0x40000000);
        hex.setBackgroundTintList(null);
        hex.setBackground(GlassUi.button(a, false));
        if (Build.VERSION.SDK_INT >= 29) {
            int tint = ModuleTheme.accent(a);
            hex.setTextCursorDrawable(tinted(hex.getTextCursorDrawable(), tint));
            hex.setTextSelectHandle(tinted(hex.getTextSelectHandle(), tint));
            hex.setTextSelectHandleLeft(tinted(hex.getTextSelectHandleLeft(), tint));
            hex.setTextSelectHandleRight(tinted(hex.getTextSelectHandleRight(), tint));
        }
        hex.setMinHeight(dp(48));
        hex.setPadding(dp(14), dp(8), dp(14), dp(8));
        add(editor, hex, 6);
        error = label("请输入 # 和六位十六进制数，例如 #23C699。", 14, false);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        add(editor, error, 4);
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                error.setVisibility(View.GONE);
                updatePreview();
            }
        });

        TextView reset = button("恢复默认主题", false, false);
        add(body, reset, 16);
        resetNote = label("已选择恢复默认玻璃主题和主题色，点“应用”后生效。", 14, true);
        resetNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(body, resetNote, 6);
        reset.setOnClickListener(v -> {
            resetPending = true;
            hexValue(ThemeColors.DEFAULT_SEED);
            chooseMode(false);
        });
        LinearLayout actions = row(body, 12);
        TextView cancel = button("取消", false, false), apply = button("应用", true, false);
        cell(actions, cancel, false);
        cell(actions, apply, true);
        cancel.setOnClickListener(v -> dialog.cancel());
        apply.setOnClickListener(v -> applyDraft());
        hexValue(ModuleTheme.color(a));
        chooseMode(solid);
        body.requestFocus();
        dialog.setContentView(stage);
        w.setLayout(-1, -1);
    }

    private void chooseMode(boolean useSolid) {
        if (useSolid) resetPending = false;
        if (!useSolid && hex.hasFocus()) {
            hideKeyboard();
            body.requestFocus();
        }
        solid = useSolid;
        select(glass, "默认玻璃", !solid);
        select(flat, "清晰纯色", solid);
        editor.setVisibility(solid ? View.VISIBLE : View.GONE);
        resetNote.setVisibility(resetPending ? View.VISIBLE : View.GONE);
        updatePreview();
    }

    private void hexValue(int color) {
        hex.setText(format(color));
        hex.setSelection(hex.length());
    }

    private void applyDraft() {
        if (resetPending) {
            ModuleTheme.reset(activity);
        } else {
            if (solid) {
                Integer color = draftColor();
                if (color == null) {
                    error.setVisibility(View.VISIBLE);
                    hex.requestFocus();
                    input().showSoftInput(hex, InputMethodManager.SHOW_IMPLICIT);
                    return;
                }
                ModuleTheme.setColor(activity, color);
            }
            ModuleTheme.setFlat(activity, solid);
        }
        dialog.dismiss();
        if (onApply != null) onApply.run();
    }

    private InputMethodManager input() {
        return (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
    }
    private void hideKeyboard() { input().hideSoftInputFromWindow(hex.getWindowToken(), 0); }
    private Integer draftColor() {
        String value = hex.getText().toString();
        return HEX.matcher(value).matches() ? Color.parseColor(value) : null;
    }
    private void updatePreview() {
        Integer color = draftColor();
        for (int i = 0; i < COLORS.length; i++) {
            select(options[i], NAMES[i], solid && color != null && color == COLORS[i]);
        }
        if (!solid) {
            GradientDrawable ice = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xffd4f5ff, 0xffe4eaff, 0xffd5f4ed});
            ice.setCornerRadius(dp(16));
            preview.setBackground(ice);
            preview.setTextColor(0xff172941);
            preview.setText("玻璃预览 · 冰蓝渐变");
        } else {
            preview.setBackground(shape(color == null ? 0xffedf0f4 : color, 10));
            preview.setTextColor(color == null ? ModuleTheme.ink(activity) : new ThemeColors(color).onHero);
            preview.setText(color == null ? "等待有效的 #RRGGBB" : "纯色预览 · " + format(color));
        }
    }

    private void select(TextView choice, String name, boolean selected) {
        if (choice.isSelected() == selected) return;
        choice.setSelected(selected);
        choice.setText(selected ? "✓ " + name : name);
        choice.setBackground(GlassUi.button(activity, selected));
        choice.setTextColor(selected ? ModuleTheme.onPrimary(activity) : ModuleTheme.ink(activity));
    }
    private TextView button(String name, boolean primary, boolean choice) {
        TextView v = label(name, 15, false);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(48));
        v.setMinWidth(dp(48));
        v.setPadding(dp(10), dp(8), dp(10), dp(8));
        v.setFocusable(true);
        v.setBackground(GlassUi.button(activity, primary));
        if (primary) v.setTextColor(ModuleTheme.onPrimary(activity));
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(choice ? "android.widget.CompoundButton" : "android.widget.Button");
                if (choice) { info.setCheckable(true); info.setChecked(host.isSelected()); }
            }
        });
        return v;
    }
    private static Drawable tinted(Drawable d, int color) {
        if (d != null) { d = d.mutate(); d.setTint(color); }
        return d;
    }
    private static String format(int color) { return String.format(Locale.ROOT, "#%06X", color & 0xffffff); }
    private int dp(int n) { return Math.round(n * activity.getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    private LinearLayout row(LinearLayout parent, int gap) {
        LinearLayout row = new LinearLayout(activity);
        row.setBaselineAligned(false);
        add(parent, row, gap);
        return row;
    }
    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        parent.addView(child, lp);
    }
    private void cell(LinearLayout row, View child, boolean second) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (second) lp.setMarginStart(dp(8));
        row.addView(child, lp);
    }
    private TextView label(String value, int sp, boolean muted) {
        TextView v = new TextView(activity);
        v.setText(value);
        v.setTextSize(sp);
        v.setTextColor(muted ? ModuleTheme.muted(activity) : ModuleTheme.ink(activity));
        return v;
    }
}
