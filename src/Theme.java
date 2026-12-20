package net.stellafield.lumintap;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Material Design 3 Expressive tonal palette, typography, edge-to-edge helpers,
 * and shared icon/theme mappings.
 */
final class Theme {
    final boolean dark;
    final int bg;
    final int surfaceLow;
    final int surface;
    final int surfaceHigh;
    final int surfaceHighest;
    final int primary;
    final int onPrimary;
    final int primaryCont;
    final int onPrimaryCont;
    final int tertiaryCont;
    final int onTertiaryCont;
    final int onSurface;
    final int onSurfaceVar;
    final int outline;
    final int outlineVar;
    final int error;
    final int errorCont;
    final int onErrorCont;
    final int warnCont;
    final int onWarnCont;
    final int okCont;
    final int onOkCont;
    final int snackBg;
    final int snackFg;

    static final int[][] FALLBACK_THEMES = {
        {0xFF005A50, 0xFF0B2F2B, 0xFF8EF5E4},
        {0xFF1F4E79, 0xFF0D253D, 0xFF9FCAFF},
        {0xFF3E5A2C, 0xFF1B2B12, 0xFFC5E8A2},
        {0xFF7D3B2B, 0xFF3C1B14, 0xFFFFB5A0},
        {0xFF6B4E16, 0xFF332308, 0xFFFAD27C},
        {0xFF5A335C, 0xFF281529, 0xFFEDB8F0},
        {0xFF34416E, 0xFF171E38, 0xFFB8C6FF},
        {0xFF2F3837, 0xFF151919, 0xFFB7CBC8}
    };

    static final String[] FALLBACK_THEME_NAMES = {
        "Teal", "Blue", "Moss", "Clay", "Amber", "Violet", "Indigo", "Graphite"
    };

    static final int[] ICON_RES = {
        R.drawable.ic_cat_door,
        R.drawable.ic_cat_campus,
        R.drawable.ic_cat_transit,
        R.drawable.ic_cat_home,
        R.drawable.ic_cat_work,
        R.drawable.ic_cat_park,
        R.drawable.ic_cat_key,
        R.drawable.ic_cat_card
    };

    static final int[] ICON_NAME_RES = {
        R.string.cat_door,
        R.string.cat_campus,
        R.string.cat_transit,
        R.string.cat_home,
        R.string.cat_work,
        R.string.cat_park,
        R.string.cat_key,
        R.string.cat_card
    };

    static final int[] PATTERN_NAME_RES = {
        R.string.pattern_waves,
        R.string.pattern_minimal,
        R.string.pattern_grid,
        R.string.pattern_diagonal
    };

    static int iconFor(int iconId) {
        return ICON_RES[Math.abs(iconId) % ICON_RES.length];
    }

    static android.app.AlertDialog.Builder dialog(Context ctx) {
        Theme t = of(ctx);
        return new android.app.AlertDialog.Builder(ctx, t.dark
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert) {
            @Override public android.app.AlertDialog create() {
                android.app.AlertDialog dialog = super.create();
                dialog.setOnShowListener(d -> {
                    dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(
                            Theme.rounded(ctx, t.surfaceHigh, 28), Theme.dp(ctx, 16)));
                    for (int id : new int[]{-1, -2, -3}) {
                        android.widget.Button button = dialog.getButton(id);
                        if (button == null) continue;
                        button.setAllCaps(false);
                        button.setTextColor(t.primary);
                        button.setBackground(Theme.rippleRounded(ctx, 0, Theme.withAlpha(t.primary, 32), 24));
                    }
                });
                return dialog;
            }
        };
    }

    static String iconName(Context ctx, int iconId) {
        return ctx.getString(ICON_NAME_RES[Math.abs(iconId) % ICON_NAME_RES.length]);
    }

    static String patternName(Context ctx, int patternId) {
        return ctx.getString(PATTERN_NAME_RES[Math.abs(patternId) % PATTERN_NAME_RES.length]);
    }

    private Theme(Context ctx) {
        dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            bg = sysColor(ctx, android.R.color.system_neutral1_900, 0xFF0D1312);
            surfaceLow = blend(bg, sysColor(ctx, android.R.color.system_neutral1_800, 0xFF151D1C), 0.55f);
            surface = sysColor(ctx, android.R.color.system_neutral1_800, 0xFF192221);
            surfaceHigh = sysColor(ctx, android.R.color.system_neutral2_800, 0xFF222D2C);
            surfaceHighest = blend(surfaceHigh, 0xFFFFFFFF, 0.08f);
            primary = sysColor(ctx, android.R.color.system_accent1_200, 0xFF6FE4D2);
            onPrimary = sysColor(ctx, android.R.color.system_accent1_800, 0xFF003731);
            primaryCont = sysColor(ctx, android.R.color.system_accent1_700, 0xFF005047);
            onPrimaryCont = sysColor(ctx, android.R.color.system_accent1_100, 0xFFA2F7E9);
            tertiaryCont = sysColor(ctx, android.R.color.system_accent3_700, 0xFF2B495E);
            onTertiaryCont = sysColor(ctx, android.R.color.system_accent3_100, 0xFFC8E6FF);
            onSurface = sysColor(ctx, android.R.color.system_neutral1_50, 0xFFE1EAE8);
            onSurfaceVar = sysColor(ctx, android.R.color.system_neutral2_200, 0xFFA6B8B5);
            outline = sysColor(ctx, android.R.color.system_neutral2_500, 0xFF536663);
            outlineVar = sysColor(ctx, android.R.color.system_neutral2_700, 0xFF2E3D3B);
            error = 0xFFFFB4AB;
            errorCont = 0xFF5C1D20;
            onErrorCont = 0xFFFFDAD6;
            warnCont = 0xFF423214;
            onWarnCont = 0xFFFFDF9B;
            okCont = 0xFF173D2B;
            onOkCont = 0xFFA5F0C5;
            snackBg = 0xFFE1EAE8;
            snackFg = 0xFF141C1B;
        } else {
            bg = sysColor(ctx, android.R.color.system_neutral1_10, 0xFFF4F8F7);
            surfaceLow = 0xFFFFFFFF;
            surface = sysColor(ctx, android.R.color.system_neutral1_50, 0xFFEAF1F0);
            surfaceHigh = sysColor(ctx, android.R.color.system_neutral2_100, 0xFFDFEAE8);
            surfaceHighest = blend(surfaceHigh, 0xFF000000, 0.04f);
            primary = sysColor(ctx, android.R.color.system_accent1_600, 0xFF006A60);
            onPrimary = 0xFFFFFFFF;
            primaryCont = sysColor(ctx, android.R.color.system_accent1_100, 0xFF9DF2E3);
            onPrimaryCont = sysColor(ctx, android.R.color.system_accent1_900, 0xFF00201C);
            tertiaryCont = sysColor(ctx, android.R.color.system_accent3_100, 0xFFCDE5FF);
            onTertiaryCont = sysColor(ctx, android.R.color.system_accent3_900, 0xFF001D32);
            onSurface = sysColor(ctx, android.R.color.system_neutral1_900, 0xFF141C1B);
            onSurfaceVar = sysColor(ctx, android.R.color.system_neutral2_600, 0xFF4B5E5B);
            outline = sysColor(ctx, android.R.color.system_neutral2_400, 0xFF7B8E8B);
            outlineVar = sysColor(ctx, android.R.color.system_neutral2_200, 0xFFCBD8D6);
            error = 0xFFBA1A1A;
            errorCont = 0xFFFFDAD6;
            onErrorCont = 0xFF410002;
            warnCont = 0xFFFFEBB8;
            onWarnCont = 0xFF3E2C00;
            okCont = 0xFFD4F5E1;
            onOkCont = 0xFF0A3920;
            snackBg = 0xFF212B29;
            snackFg = 0xFFF4F8F7;
        }
    }

    static Theme of(Context ctx) {
        return new Theme(ctx);
    }

    private static int sysColor(Context ctx, int resId, int fallback) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                return ctx.getColor(resId);
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }

    static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.argb(a, r, g, b);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    static int dp(Context ctx, float n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    static void applyEdgeToEdge(Activity act, Theme t) {
        Window w = act.getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        }
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        boolean lightBg = Color.luminance(t.bg) > 0.5;
        View decor = w.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 23) {
            if (lightBg) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            if (lightBg) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    static GradientDrawable rounded(Context ctx, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    static GradientDrawable roundedStroke(Context ctx, int color, int strokeColor, float strokeDp, float radiusDp) {
        GradientDrawable d = rounded(ctx, color, radiusDp);
        d.setStroke(Math.max(1, dp(ctx, strokeDp)), strokeColor);
        return d;
    }

    static Drawable rippleRounded(Context ctx, int bgColor, int rippleColor, float radiusDp) {
        GradientDrawable content = rounded(ctx, bgColor, radiusDp);
        GradientDrawable mask = rounded(ctx, Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static Drawable rippleBordered(Context ctx, int bgColor, int strokeColor, float strokeDp, int rippleColor, float radiusDp) {
        GradientDrawable content = roundedStroke(ctx, bgColor, strokeColor, strokeDp, radiusDp);
        GradientDrawable mask = rounded(ctx, Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static Typeface font(boolean medium) {
        return Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
    }

    static Typeface mono() {
        return Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL);
    }

    static TextView text(Context ctx, String s, float sp, int color, boolean medium) {
        TextView v = new TextView(ctx);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setTypeface(font(medium));
        return v;
    }

    static android.widget.Spinner dropdown(Context ctx, String[] labels) {
        Theme t = of(ctx);
        android.widget.Spinner spinner = new android.widget.Spinner(ctx, android.widget.Spinner.MODE_DROPDOWN);
        spinner.setBackground(rippleRounded(ctx, t.surface, withAlpha(t.primary, 32), 16));
        spinner.setPopupBackgroundDrawable(rounded(ctx, t.surfaceHigh, 18));
        spinner.setAdapter(new android.widget.ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, labels) {
            private TextView item(int i, boolean menu) {
                boolean selected = menu && i == spinner.getSelectedItemPosition();
                TextView label = Theme.text(ctx, labels[i], 14, selected ? t.onPrimaryCont : t.onSurface, selected);
                label.setGravity(Gravity.CENTER_VERTICAL);
                label.setMinHeight(dp(ctx, 50));
                label.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8));
                if (!menu) {
                    android.graphics.drawable.Drawable arrow = ctx.getDrawable(android.R.drawable.arrow_down_float).mutate();
                    arrow.setTint(t.primary);
                    label.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null);
                } else if (selected) label.setBackground(rounded(ctx, t.primaryCont, 14));
                return label;
            }
            @Override public View getView(int i, View v, ViewGroup p) { return item(i, false); }
            @Override public View getDropDownView(int i, View v, ViewGroup p) { return item(i, true); }
        });
        return spinner;
    }

    static LinearLayout pillButton(Context ctx, String label, int iconRes, int bg, int fg, int ripple, Runnable onClick) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rippleRounded(ctx, bg, ripple, 100));
        b.setPadding(dp(ctx, iconRes != 0 ? 15 : 20), dp(ctx, 11), dp(ctx, 18), dp(ctx, 11));
        b.setMinimumHeight(dp(ctx, 46));
        b.setClickable(true);
        b.setFocusable(true);
        if (iconRes != 0) {
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(iconRes);
            iv.setColorFilter(fg);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18));
            ilp.rightMargin = dp(ctx, 8);
            iv.setLayoutParams(ilp);
            b.addView(iv);
        }
        TextView tv = text(ctx, label, 14, fg, true);
        tv.setSingleLine(true);
        b.addView(tv);
        b.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        return b;
    }

    static View iconCircleButton(Context ctx, int iconRes, int bg, int fg, int sizeDp, String desc, Runnable onClick) {
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER);
        box.setBackground(rippleRounded(ctx, bg, withAlpha(fg, 0x26), 100));
        box.setLayoutParams(new ViewGroup.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)));
        box.setContentDescription(desc);
        box.setClickable(true);
        box.setFocusable(true);
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(fg);
        int iconSz = Math.round(sizeDp * 0.50f);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, iconSz), dp(ctx, iconSz)));
        box.addView(iv);
        box.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        return box;
    }
}
