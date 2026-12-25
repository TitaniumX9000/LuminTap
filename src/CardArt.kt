package net.stellafield.lumintap

import android.content.Context
import android.graphics.*
import android.net.Uri
import java.util.Base64

internal class CardArt {
    var opacity = 75
    var glass = false
        set(value) { if (field != value) { field = value; request = null } }
    var image = ""
        set(value) { field = value; request = null }
    private var request: String? = null
    private var ready: java.lang.ref.WeakReference<Bitmap>? = null
    private val dest = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun save(c: Context,id: String) {
        val edit = c.getSharedPreferences("lumintap_cards",0).edit()
        if (image.isEmpty()) edit.remove("art_"+id)
        else edit.putString("art_"+id,"$opacity:$glass:$image")
        edit.apply()
    }

    private val patPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    fun draw(canvas: Canvas, w: Int, h: Int, card: CardFace, unit: Float, active: Boolean, view: android.view.View? = null) {
        drawPhoto(canvas, w, h, view)
        val cAccent = CardPalette[card.styleId].accent
        val pat = Math.floorMod(card.patternId, 4)
        if (pat == 0) {
            val cx = w * 0.9F
            val cy = h * 0.62F
            patPaint.setStrokeWidth(2.6F * unit)
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 76 else 42)))
            for (i in 1..4) {
                val rad = h * (0.14F + i * 0.16F)
                canvas.drawArc(cx - rad, cy - rad, cx + rad, cy + rad, 130f, 110f, false, patPaint)
            }
        } else if (pat == 2) {
            val step = 24f * unit
            patPaint.setStrokeWidth(1f * unit)
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 44 else 26)))
            var x = step
            while (x < w) {
                canvas.drawLine(x, 0f, x, h.toFloat(), patPaint)
                x += step
            }
            var y = step
            while (y < h) {
                canvas.drawLine(0f, y, w.toFloat(), y, patPaint)
                y += step
            }
        } else if (pat == 3) {
            val step = 20f * unit
            patPaint.setStrokeWidth(1.3F * unit)
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 48 else 28)))
            var x = -h.toFloat()
            while (x < w + h) {
                canvas.drawLine(x, h.toFloat(), x + h * 0.85F, 0f, patPaint)
                x += step
            }
        }
    }

    private fun decode(image: String,glass: Boolean,key: String): Bitmap? =
        cache.get(key) ?: runCatching {
            val bytes = Base64.getDecoder().decode(image)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
            require(options.outWidth in 1..960 && options.outHeight in 1..960)
            val src = requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
            val result = if (glass) Bitmap.createScaledBitmap(src,(src.width/15).coerceAtLeast(1),
                (src.height/15).coerceAtLeast(1),true) else src
            cache.put(key,result)
            result
        }.getOrNull()

    private fun drawPhoto(canvas: Canvas,w: Int,h: Int,view: android.view.View?) {
        if (image.isEmpty() || opacity == 0) return
        val key = request ?: if (glass) "blur$image" else image
        val bitmap = if (view == null) decode(image,glass,key) else {
            // A weak result can disappear after eviction. Requeue it when drawn again.
            if (request == null || (ready != null && ready?.get() == null)) {
                request = key
                ready = cache.get(key)?.let { java.lang.ref.WeakReference(it) }
                if (ready == null) {
                    val source = image
                    val frost = glass
                    val target = java.lang.ref.WeakReference(view)
                    worker.execute {
                        if (target.get() == null) return@execute
                        val result = decode(source,frost,key) ?: return@execute
                        target.get()?.post {
                            if (request === key) {
                                ready = java.lang.ref.WeakReference(result)
                                target.get()?.invalidate()
                            }
                        }
                    }
                }
            }
            ready?.get()
        } ?: return
        val scale = maxOf(w.toFloat()/bitmap.width,h.toFloat()/bitmap.height)
        val left = (w-scale*bitmap.width)/2f
        val top = (h-scale*bitmap.height)/2f
        paint.alpha = opacity*255/100
        dest.set(left,top,w-left,h-top)
        canvas.drawBitmap(bitmap,null,dest,paint)
        canvas.drawColor(Color.argb(opacity*105/100,8,21,43))
        if (glass) canvas.drawColor(0x20e4ffff)
    }

    companion object {
        fun style(c: Context, id: String) = c.getSharedPreferences("lumintap_cards",0)
            .getString("face_"+id,"").orEmpty().split(",")

        internal fun saveStyle(c: Context, id: String, card: CardFace) {
            c.getSharedPreferences("lumintap_cards",0).edit().putString("face_"+id,
                listOf(card.styleId,card.iconId,card.patternId).joinToString(",")).apply()
        }

        private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        private val cache = object : android.util.LruCache<String,Bitmap>(12 * 1024 * 1024) {
            override fun sizeOf(key: String,value: Bitmap) = value.allocationByteCount
        }
        fun load(c: Context,id: String) = CardArt().apply {
            val raw = c.getSharedPreferences("lumintap_cards",0).getString("art_"+id,null)
            val parts = raw?.split(':',limit=3)
            if (parts?.size == 3) {
                opacity = parts[0].toIntOrNull()?.coerceIn(0,100) ?: 75
                glass = parts[1].toBoolean()
                image = parts[2]
            }
        }

        fun read(c: Context,uri: Uri): String {
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver,uri)) { decoder,info,_ ->
                val w = info.size.width
                val h = info.size.height
                val ratio = minOf(1f,960f/maxOf(w,h))
                decoder.setTargetSize(maxOf(1,(w*ratio).toInt()),maxOf(1,(h*ratio).toInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val out = java.io.ByteArrayOutputStream()
            check(bmp.compress(Bitmap.CompressFormat.JPEG,84,out))
            return Base64.getEncoder().encodeToString(out.toByteArray())
        }

        fun widget(c: Context,card: CardFace): Bitmap {
            val result = Bitmap.createBitmap(480,192,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            val colors = CardPalette[card.styleId]
            canvas.drawPaint(Paint().apply {
                shader = LinearGradient(0f,0f,480f,192f,colors.start,colors.end,Shader.TileMode.CLAMP)
            })
            load(c,card.id).draw(canvas, 480, 192, card, 1.6f, true)
            return result
        }
    }
}
