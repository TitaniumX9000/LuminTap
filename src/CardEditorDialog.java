package net.stellafield.lumintap;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Live-preview Material Design 3 bottom-sheet editor for:
 * - Saving a newly scanned NFC-A card
 * - Manually creating a card with UID / ATQA / SAK hex (validated by Rust)
 * - Editing an existing card's name, note, parameters, MD3 color theme & icon
 */
final class CardEditorDialog {
    interface OnSave {
        void onSaved(AccessIdentity card);
    }

    static void show(Context ctx, String title, AccessIdentity seed, boolean allowEditParams, OnSave callback) {
        Theme t = Theme.of(ctx);
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int[] styleSel = {seed != null ? seed.styleId : 0};
        final int[] iconSel = {seed != null ? seed.iconId : (seed != null ? AccessIdentity.guessIconId(seed.name) : 0)};
        final int patternKeep = seed != null ? seed.patternId : 0;

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(Theme.rounded(ctx, t.surfaceLow, 28));
        sheet.setPadding(Theme.dp(ctx, 22), Theme.dp(ctx, 14), Theme.dp(ctx, 22), Theme.dp(ctx, 22));

        // Drag handle
        View handle = new View(ctx);
        handle.setBackground(Theme.rounded(ctx, Theme.withAlpha(t.onSurfaceVar, 90), 100));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Theme.dp(ctx, 38), Theme.dp(ctx, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = Theme.dp(ctx, 14);
        sheet.addView(handle, hlp);

        TextView head = Theme.text(ctx, title, 21, t.onSurface, true);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                LayoutParamsMatch(), LayoutParamsWrap());
        headLp.bottomMargin = Theme.dp(ctx, 14);
        sheet.addView(head, headLp);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        sheet.addView(scroll, new LinearLayout.LayoutParams(LayoutParamsMatch(), 0, 1f));

        // Live preview card container
        FrameLayout previewBox = new FrameLayout(ctx);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(LayoutParamsMatch(), LayoutParamsWrap());
        pbLp.bottomMargin = Theme.dp(ctx, 16);
        body.addView(previewBox, pbLp);

        EditText nameIn = styledInput(ctx, t, ctx.getString(R.string.editor_name_hint),
                seed != null && !"新卡片".equals(seed.name) ? seed.name : "", false);
        body.addView(fieldLabel(ctx, t, ctx.getString(R.string.detail_name)));
        body.addView(nameIn, marginBottom(ctx, 12));

        EditText uidIn = styledInput(ctx, t, ctx.getString(R.string.editor_uid_hint),
                seed != null ? seed.uidFormatted() : "", true);
        EditText atqaIn = styledInput(ctx, t, "0400",
                seed != null ? seed.atqaHex() : "0400", true);
        EditText sakIn = styledInput(ctx, t, "08",
                seed != null ? seed.sakHex() : "08", true);

        TextView errTv = Theme.text(ctx, "", 12, t.error, true);
        errTv.setVisibility(View.GONE);

        if (allowEditParams) {
            body.addView(fieldLabel(ctx, t, ctx.getString(R.string.editor_uid)));
            body.addView(uidIn, marginBottom(ctx, 10));

            LinearLayout pairRow = new LinearLayout(ctx);
            pairRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout c1 = new LinearLayout(ctx);
            c1.setOrientation(LinearLayout.VERTICAL);
            c1.addView(fieldLabel(ctx, t, ctx.getString(R.string.editor_atqa)));
            c1.addView(atqaIn);
            LinearLayout.LayoutParams c1Lp = new LinearLayout.LayoutParams(0, LayoutParamsWrap(), 1f);
            c1Lp.rightMargin = Theme.dp(ctx, 10);
            pairRow.addView(c1, c1Lp);

            LinearLayout c2 = new LinearLayout(ctx);
            c2.setOrientation(LinearLayout.VERTICAL);
            c2.addView(fieldLabel(ctx, t, ctx.getString(R.string.editor_sak)));
            c2.addView(sakIn);
            pairRow.addView(c2, new LinearLayout.LayoutParams(0, LayoutParamsWrap(), 1f));
            body.addView(pairRow, marginBottom(ctx, 8));
            body.addView(errTv, marginBottom(ctx, 10));
        } else if (seed != null) {
            TextView ro = Theme.text(ctx, seed.summaryLine(), 12, t.onSurfaceVar, false);
            ro.setTypeface(Theme.mono());
            ro.setPadding(Theme.dp(ctx, 4), 0, Theme.dp(ctx, 4), Theme.dp(ctx, 12));
            body.addView(ro);
        }

        // Theme color swatch picker
        body.addView(fieldLabel(ctx, t, ctx.getString(R.string.detail_theme)));
        HorizontalScrollView colorScroll = new HorizontalScrollView(ctx);
        colorScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colorRow = new LinearLayout(ctx);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 12));
        colorScroll.addView(colorRow);
        body.addView(colorScroll);

        // Icon category picker
        body.addView(fieldLabel(ctx, t, ctx.getString(R.string.detail_icon)));
        HorizontalScrollView iconScroll = new HorizontalScrollView(ctx);
        iconScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout iconRow = new LinearLayout(ctx);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setPadding(0, Theme.dp(ctx, 4), 0, Theme.dp(ctx, 12));
        iconScroll.addView(iconRow);
        body.addView(iconScroll);

        // Note input
        EditText noteIn = styledInput(ctx, t, ctx.getString(R.string.detail_note_hint),
                seed != null ? seed.note : "", false);
        body.addView(fieldLabel(ctx, t, ctx.getString(R.string.detail_note)));
        body.addView(noteIn, marginBottom(ctx, 10));

        // Helper to refresh live preview
        final Runnable refreshPreview = () -> {
            String nm = nameIn.getText().toString().trim();
            if (nm.isEmpty()) nm = ctx.getString(R.string.ui_card);
            byte[] uid = {0x04, (byte) 0xA1, (byte) 0xB2, (byte) 0xC3};
            byte[] atqa = {0x04, 0x00};
            int sak = 0x08;
            try {
                if (allowEditParams) {
                    String u = uidIn.getText().toString();
                    String a = atqaIn.getText().toString();
                    String s = sakIn.getText().toString().trim();
                    int parsedSak = Integer.parseInt(s.replaceAll("[^0-9A-Fa-f]", ""), 16);
                    String err = NativeCore.safeValidate(u, a, parsedSak);
                    if (err.isEmpty()) {
                        uid = AccessIdentity.parseHexFallback(u);
                        atqa = AccessIdentity.parseHexFallback(a);
                        sak = parsedSak;
                        if (NativeCore.safeIsRandomRidPrefix(uid)) {
                            errTv.setText(ctx.getString(R.string.hint_random_rid_08));
                            errTv.setTextColor(t.onWarnCont);
                            errTv.setVisibility(View.VISIBLE);
                        } else {
                            errTv.setTextColor(t.error);
                            errTv.setVisibility(View.GONE);
                        }
                    } else {
                        errTv.setText(err);
                        errTv.setTextColor(t.error);
                        errTv.setVisibility(View.VISIBLE);
                    }
                } else if (seed != null) {
                    uid = seed.uid;
                    atqa = seed.atqa;
                    sak = seed.sak;
                }
            } catch (Exception ignored) {
                if (allowEditParams) {
                    errTv.setText(R.string.editor_bad_hex);
                    errTv.setVisibility(View.VISIBLE);
                }
            }
            previewBox.removeAllViews();
            AccessIdentity prev = new AccessIdentity(
                    seed != null ? seed.id : "preview", nm, uid, atqa, sak, "", 0L, styleSel[0], iconSel[0], patternKeep);
            previewBox.addView(new VirtualCardView(ctx, prev, false, false, false, null, null, null));
        };

        final Runnable[] renderSwatches = new Runnable[1];
        renderSwatches[0] = () -> {
            colorRow.removeAllViews();
            for (int i = 0; i < 8; i++) {
                final int idx = i;
                boolean sel = styleSel[0] == i;
                FrameLayout sw = new FrameLayout(ctx);
                int cStart = NativeCore.safeThemeStart(i);
                sw.setBackground(sel
                        ? Theme.roundedStroke(ctx, cStart, t.onSurface, 2.5f, 100)
                        : Theme.rounded(ctx, cStart, 100));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Theme.dp(ctx, 40), Theme.dp(ctx, 40));
                lp.rightMargin = Theme.dp(ctx, 10);
                if (sel) {
                    ImageView ck = new ImageView(ctx);
                    ck.setImageResource(R.drawable.ic_check);
                    ck.setColorFilter(Color.WHITE);
                    sw.addView(ck, new FrameLayout.LayoutParams(Theme.dp(ctx, 20), Theme.dp(ctx, 20), Gravity.CENTER));
                }
                sw.setOnClickListener(v -> {
                    styleSel[0] = idx;
                    renderSwatches[0].run();
                    refreshPreview.run();
                });
                colorRow.addView(sw, lp);
            }
        };

        final Runnable[] renderIcons = new Runnable[1];
        renderIcons[0] = () -> {
            iconRow.removeAllViews();
            for (int i = 0; i < Theme.ICON_RES.length; i++) {
                final int idx = i;
                boolean sel = iconSel[0] == i;
                LinearLayout chip = new LinearLayout(ctx);
                chip.setOrientation(LinearLayout.VERTICAL);
                chip.setGravity(Gravity.CENTER);
                chip.setMinimumWidth(Theme.dp(ctx, 66));
                chip.setBackground(Theme.rippleRounded(
                        ctx, sel ? t.primaryCont : t.surface, Theme.withAlpha(t.primary, 0x28), 16));
                chip.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 9), Theme.dp(ctx, 10), Theme.dp(ctx, 9));
                ImageView iv = new ImageView(ctx);
                iv.setImageResource(Theme.ICON_RES[i]);
                iv.setColorFilter(sel ? t.onPrimaryCont : t.onSurfaceVar);
                chip.addView(iv, new LinearLayout.LayoutParams(Theme.dp(ctx, 20), Theme.dp(ctx, 20)));
                TextView lbl = Theme.text(ctx, Theme.iconName(ctx, i), 11,
                        sel ? t.onPrimaryCont : t.onSurfaceVar, sel);
                lbl.setSingleLine(true);
                lbl.setGravity(Gravity.CENTER);
                lbl.setPadding(0, Theme.dp(ctx, 3), 0, 0);
                chip.addView(lbl, new LinearLayout.LayoutParams(
                        LayoutParamsWrap(), LayoutParamsWrap()));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParamsWrap(), LayoutParamsWrap());
                lp.rightMargin = Theme.dp(ctx, 8);
                chip.setOnClickListener(v -> {
                    iconSel[0] = idx;
                    renderIcons[0].run();
                    refreshPreview.run();
                });
                iconRow.addView(chip, lp);
            }
        };

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { refreshPreview.run(); }
        };
        nameIn.addTextChangedListener(watcher);
        if (allowEditParams) {
            uidIn.addTextChangedListener(watcher);
            atqaIn.addTextChangedListener(watcher);
            sakIn.addTextChangedListener(watcher);
        }

        renderSwatches[0].run();
        renderIcons[0].run();
        refreshPreview.run();

        // Action row
        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(LayoutParamsMatch(), LayoutParamsWrap());
        aLp.topMargin = Theme.dp(ctx, 14);
        sheet.addView(actions, aLp);

        View cancel = Theme.pillButton(ctx, ctx.getString(R.string.btn_cancel), 0, t.surfaceHigh, t.onSurface,
                Theme.withAlpha(t.onSurface, 0x22), dialog::dismiss);
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, LayoutParamsWrap(), 1f);
        cancelLp.rightMargin = Theme.dp(ctx, 10);
        actions.addView(cancel, cancelLp);

        View save = Theme.pillButton(ctx, ctx.getString(R.string.btn_save_card), R.drawable.ic_check, t.primary, t.onPrimary,
                0x33FFFFFF, () -> {
                    String name = nameIn.getText().toString().trim();
                    String note = noteIn.getText().toString().trim();
                    try {
                        byte[] uid;
                        byte[] atqa;
                        int sak;
                        if (allowEditParams) {
                            String u = uidIn.getText().toString();
                            String a = atqaIn.getText().toString();
                            sak = Integer.parseInt(sakIn.getText().toString().trim().replaceAll("[^0-9A-Fa-f]", ""), 16);
                            String err = NativeCore.safeValidate(u, a, sak);
                            if (!err.isEmpty()) {
                                errTv.setText(err);
                                errTv.setVisibility(View.VISIBLE);
                                return;
                            }
                            uid = AccessIdentity.parseHexFallback(u);
                            atqa = AccessIdentity.parseHexFallback(a);
                        } else if (seed != null) {
                            uid = seed.uid;
                            atqa = seed.atqa;
                            sak = seed.sak;
                        } else {
                            return;
                        }
                        if (name.isEmpty()) name = "NFC-A Card";
                        String id = (seed != null && !"scan".equals(seed.id) && !"preview".equals(seed.id))
                                ? seed.id : "";
                        long ts = (seed != null && seed.createdAt > 0) ? seed.createdAt : System.currentTimeMillis();
                        AccessIdentity out = new AccessIdentity(id, name, uid, atqa, sak, note, ts, styleSel[0], iconSel[0], patternKeep);
                        dialog.dismiss();
                        if (callback != null) callback.onSaved(out);
                    } catch (Exception e) {
                        errTv.setText(ctx.getString(R.string.editor_bad_hex));
                        errTv.setVisibility(View.VISIBLE);
                    }
                });
        actions.addView(save, new LinearLayout.LayoutParams(0, LayoutParamsWrap(), 1.3f));

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.88f);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxH);
        }
        dialog.show();
    }

    private static TextView fieldLabel(Context ctx, Theme t, String s) {
        TextView tv = Theme.text(ctx, s, 12, t.primary, true);
        tv.setPadding(Theme.dp(ctx, 4), 0, 0, Theme.dp(ctx, 5));
        return tv;
    }

    private static EditText styledInput(Context ctx, Theme t, String hint, String value, boolean mono) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(Theme.withAlpha(t.onSurfaceVar, 150));
        et.setText(value);
        et.setTextColor(t.onSurface);
        et.setTextSize(15);
        et.setTypeface(mono ? Theme.mono() : Theme.font(false));
        et.setInputType(mono ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                : InputType.TYPE_CLASS_TEXT);
        et.setBackground(Theme.roundedStroke(ctx, t.surface, t.outlineVar, 1f, 16));
        et.setPadding(Theme.dp(ctx, 16), Theme.dp(ctx, 12), Theme.dp(ctx, 16), Theme.dp(ctx, 12));
        et.setSingleLine(true);
        return et;
    }

    private static LinearLayout.LayoutParams marginBottom(Context ctx, int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParamsMatch(), LayoutParamsWrap());
        lp.bottomMargin = Theme.dp(ctx, dp);
        return lp;
    }

    private static int LayoutParamsMatch() { return ViewGroup.LayoutParams.MATCH_PARENT; }
    private static int LayoutParamsWrap() { return ViewGroup.LayoutParams.WRAP_CONTENT; }
}
