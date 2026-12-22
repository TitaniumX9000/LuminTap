package net.stellafield.lumintap

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.*

internal class CardFace(
    val id: String, val name: String, var styleId: Int, var iconId: Int, var patternId: Int,
    val identity: AccessIdentity? = null, val protocol: String = "", val detail: String = "", val locked: Boolean = false
) {
    companion object {
        fun uid(c: AccessIdentity) = CardFace(c.id,c.name,c.styleId,c.iconId,c.patternId,c)

        fun profile(ctx: Context, p: HceProfiles.Entry): CardFace {
            val data = HceProfiles.data(ctx,p.id)
            val apdu = p.type == HceProfiles.APDU
            val detail = if (apdu) data.getString("aid","").orEmpty()
                else when (data.getInt("format",0)) {
                    1 -> "URL"
                    2 -> ctx.getString(R.string.ndef_contact)
                    else -> ctx.getString(R.string.ndef_text)
                }
            val style = ctx.getSharedPreferences("lumintap_cards",0).getString("face_"+p.id,"").orEmpty().split(",")
            fun value(i: Int, fallback: Int) = style.getOrNull(i)?.toIntOrNull()?.takeIf { it in 0..255 } ?: fallback
            return CardFace(p.id,p.name,value(0,if(apdu) 2 else 4),value(1,0),value(2,0),
                protocol=p.type,detail=detail,locked=apdu && data.getInt("auth",0) != 0)
        }
    }
}

class FaceEditor : LocalActivity() {
    private lateinit var t: Theme
    private lateinit var card: CardFace
    private lateinit var artwork: CardArt
    private lateinit var previewBox: FrameLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val id = intent.getStringExtra("face") ?: return finish()
        card = CardStore(this).findById(id)?.let { CardFace.uid(it) }
            ?: HceProfiles.list(this,null).find { it.id == id }?.let { CardFace.profile(this,it) }
            ?: return finish()
        artwork = CardArt.load(this,id)
        t = Theme.of(this)
        Theme.applyEdgeToEdge(this,t)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(t.surface)
        }
        val pad = Theme.dp(this,16)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(pad+safe.left,safe.top,pad+safe.right,safe.bottom+pad)
            insets
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(Theme.iconCircleButton(this,R.drawable.ic_back,t.surfaceLow,t.onSurface,48,
            getString(android.R.string.cancel),Runnable { finish() }))
        bar.addView(Theme.text(this,getString(R.string.detail_customize),21f,t.onSurface,true).apply {
            setPadding(pad,0,0,0)
        },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(bar,-1,Theme.dp(this,72))
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        previewBox = FrameLayout(this)
        content.addView(previewBox,mb(16))
        val customCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad,pad,pad,pad)
            background = Theme.rounded(this@FaceEditor,t.surfaceLow,24f)
        }
        content.addView(customCard,mb(12))
        root.addView(Theme.pillButton(this,getString(R.string.btn_save),R.drawable.ic_check,
            t.primary,t.onPrimary,Theme.withAlpha(t.onPrimary,30),Runnable { save() }),-1,Theme.dp(this,54))
        setContentView(root)
        preview()
        customCard.addView(fieldLabel(getString(R.string.detail_theme)))
        val colorScroll = HorizontalScrollView(this)
        colorScroll.setHorizontalScrollBarEnabled(false)
        val colorRow = LinearLayout(this)
        colorRow.orientation = LinearLayout.HORIZONTAL
        colorRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        colorScroll.addView(colorRow)
        customCard.addView(colorScroll)
        val photo = LinearLayout(this)
        fun photoButton(id: Int, click: () -> Unit) {
            val label = Theme.text(this,getString(id),15f,t.primary,true)
            label.gravity = Gravity.CENTER
            label.background = Theme.rippleRounded(this,t.surfaceHigh,Theme.withAlpha(t.primary,32),24f)
            label.setOnClickListener { click() }
            photo.addView(label,LinearLayout.LayoutParams(0,Theme.dp(this,48),1f).apply { marginEnd = Theme.dp(this@FaceEditor,6) })
        }
        photoButton(R.string.art_pick) {
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("image/*"),4300)
        }
        photoButton(R.string.art_clear) { artwork.image = ""; previewBox.getChildAt(0)?.invalidate() }
        customCard.addView(photo,mb(10))
        val opacity = fieldLabel(getString(R.string.art_opacity))
        customCard.addView(opacity)
        val slider = android.widget.SeekBar(this)
        slider.max = 100
        slider.progress = artwork.opacity
        slider.contentDescription = getString(R.string.art_opacity)
        slider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar, value: Int, user: Boolean) {
                artwork.opacity = value
                previewBox.getChildAt(0)?.invalidate()
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar) {}
        })
        customCard.addView(slider)
        val frost = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        frost.addView(fieldLabel(getString(R.string.art_glass)),LinearLayout.LayoutParams(0,-2,1f))
        val glass = LuminSwitch(this)
        glass.contentDescription = getString(R.string.art_glass)
        glass.isChecked = artwork.glass
        glass.setOnCheckedChangeListener { _,value -> artwork.glass = value; previewBox.getChildAt(0)?.invalidate() }
        frost.addView(glass)
        customCard.addView(frost)
        customCard.addView(fieldLabel(getString(R.string.detail_pattern)))
        val patRow = LinearLayout(this)
        patRow.orientation = LinearLayout.HORIZONTAL
        patRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        customCard.addView(patRow)
        customCard.addView(fieldLabel(getString(R.string.detail_icon)))
        val iconScroll = HorizontalScrollView(this)
        iconScroll.setHorizontalScrollBarEnabled(false)
        val iconRow = LinearLayout(this)
        iconRow.orientation = LinearLayout.HORIZONTAL
        iconRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        iconScroll.addView(iconRow)
        customCard.addView(iconScroll)
        fun renderSelectors() {
            colorRow.removeAllViews()
            for (i in 0 until 8) {
                val idx = i
                val sel = card.styleId == i
                val sw = FrameLayout(this)
                val cStart = CardPalette[i].start
                sw.setBackground(
                    (if (sel) Theme.roundedStroke(this, cStart, t.onSurface, 2.5F, 100f)
                    else Theme.rounded(this, cStart, 100f))
                )
                if (sel) {
                    val ck = ImageView(this)
                    ck.setImageResource(R.drawable.ic_check)
                    ck.setColorFilter(Color.WHITE)
                    sw.addView(
                        ck,
                        FrameLayout.LayoutParams(
                            Theme.dp(this, 20f),
                            Theme.dp(this, 20f),
                            Gravity.CENTER,
                        ),
                    )
                }
                val lp = LinearLayout.LayoutParams(Theme.dp(this, 38f), Theme.dp(this, 38f))
                lp.rightMargin = Theme.dp(this, 10f)
                sw.setOnClickListener({ v ->
                    card.styleId = idx
                    preview()
                    renderSelectors()
                })
                colorRow.addView(sw, lp)
            }
            patRow.removeAllViews()
            for (i in 0 until 4) {
                val idx = i
                val sel = card.patternId == i
                val p =
                    Theme.text(
                        this,
                        Theme.patternName(this, i),
                        12.5F,
                        (if (sel) t.onPrimaryCont else t.onSurfaceVar),
                        sel,
                    )
                p.gravity = Gravity.CENTER
                p.setBackground(
                    Theme.rippleRounded(
                        this,
                        (if (sel) t.primaryCont else t.surface),
                        Theme.withAlpha(t.primary, 38),
                        14f,
                    )
                )
                p.setPadding(
                    Theme.dp(this, 6f),
                    Theme.dp(this, 10f),
                    Theme.dp(this, 6f),
                    Theme.dp(this, 10f),
                )
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i < 3) lp.rightMargin = Theme.dp(this, 8f)
                p.setOnClickListener({ v ->
                    card.patternId = idx
                    preview()
                    renderSelectors()
                })
                patRow.addView(p, lp)
            }
            iconRow.removeAllViews()
            for (i in 0 until Theme.ICON_RES.size) {
                val idx = i
                val sel = card.iconId == i
                val chip = LinearLayout(this)
                chip.orientation = LinearLayout.VERTICAL
                chip.gravity = Gravity.CENTER
                chip.setMinimumWidth(Theme.dp(this, 66f))
                chip.setBackground(
                    Theme.rippleRounded(
                        this,
                        (if (sel) t.primaryCont else t.surface),
                        Theme.withAlpha(t.primary, 38),
                        16f,
                    )
                )
                chip.setPadding(
                    Theme.dp(this, 10f),
                    Theme.dp(this, 9f),
                    Theme.dp(this, 10f),
                    Theme.dp(this, 9f),
                )
                val iv = ImageView(this)
                iv.setImageResource(Theme.ICON_RES[i])
                iv.setColorFilter((if (sel) t.onPrimaryCont else t.onSurfaceVar))
                chip.addView(
                    iv,
                    LinearLayout.LayoutParams(Theme.dp(this, 20f), Theme.dp(this, 20f)),
                )
                val lbl =
                    Theme.text(
                        this,
                        Theme.iconName(this, i),
                        11f,
                        (if (sel) t.onPrimaryCont else t.onSurfaceVar),
                        sel,
                    )
                lbl.setSingleLine(true)
                lbl.gravity = Gravity.CENTER
                lbl.setPadding(0, Theme.dp(this, 3f), 0, 0)
                chip.addView(
                    lbl,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
                val lp =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                lp.rightMargin = Theme.dp(this, 8f)
                chip.setOnClickListener({ v ->
                    card.iconId = idx
                    preview()
                    renderSelectors()
                })
                iconRow.addView(chip, lp)
            }
        }
        renderSelectors()
    }

    private fun preview() {
        val store = CardStore(this)
        previewBox.removeAllViews()
        previewBox.addView(VirtualCardView(this,card,false,false,store.isUidHidden(),
            store.hasDiyToolboxProfile(card.id),null,null,null,null).also { it.artwork = artwork })
    }

    private fun save() {
        val store = CardStore(this)
        val id = card.id
        if (card.identity != null) {
            val c = store.findById(id) ?: return finish()
            val updated = store.update(AccessIdentity(id,c.name,c.uid,c.atqa,c.sak,c.note,c.createdAt,
                card.styleId,card.iconId,card.patternId))
            if (AccessBackend(this).getActiveIdentity()?.sameHardware(updated) == true) {
                getSharedPreferences("lumintap_backend",0).edit().putInt("active_style",card.styleId)
                    .putInt("active_icon",card.iconId).putInt("active_pattern",card.patternId).apply()
                Notifier.showActive(this,updated)
            }
            artwork.save(this,id)
            CardWidget.refresh(this)
            Quick.refresh(this)
            FieldMonitorSvc.refreshNotification(this)
            StopReceiver.sendRefresh(this)
        } else {
            if (HceProfiles.list(this,null).none { it.id == id }) return finish()
            getSharedPreferences("lumintap_cards",0).edit().putString("face_"+id,listOf(card.styleId,card.iconId,card.patternId).joinToString(",")).apply()
            artwork.save(this,id)
        }
        finish()
    }

    override fun onActivityResult(request: Int,result: Int,data: android.content.Intent?) {
        super.onActivityResult(request,result,data)
        if (request != 4300 || result != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            val loaded = runCatching { CardArt.read(this,uri) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (loaded == null) Toast.makeText(this,R.string.art_failed,Toast.LENGTH_SHORT).show()
                else {
                    artwork.image = loaded
                    previewBox.getChildAt(0)?.invalidate()
                }
            }
        }.start()
    }

    protected fun fieldLabel(s: String): TextView {
        val tv = Theme.text(this, s, 11.5F, t.onSurfaceVar, true)
        tv.setPadding(Theme.dp(this, 2f), 0, 0, Theme.dp(this, 5f))
        return tv
    }

    protected fun mb(dp: Int): LinearLayout.LayoutParams {
        val lp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        lp.bottomMargin = Theme.dp(this, dp.toFloat())
        return lp
    }

}
