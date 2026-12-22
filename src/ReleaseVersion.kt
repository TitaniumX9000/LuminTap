package net.stellafield.lumintap

object ReleaseVersion {
    @JvmStatic
    fun compareVersions(a: String?, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until Math.max(x.size, y.size)) {
            val cmp =
                Integer.compare(
                    (if (i < x.size) Integer.parseInt(x[i]) else 0),
                    (if (i < y.size) Integer.parseInt(y[i]) else 0),
                )
            if (cmp != 0) return cmp
        }
        return preview(a).compareTo(preview(b))
    }

    private fun preview(tag: String?): Int {
        val suffix = tag.orEmpty().trim().substringAfter("-preview.", "")
        return if (suffix.isEmpty()) Int.MAX_VALUE else suffix.toInt()
    }

    private fun parts(tag: String?): Array<String> {
        val v = tag.orEmpty().trim().replaceFirst(Regex("^[vV]"), "")
        val core = v.substringBefore("-preview.")
        if (core != v) require(v.substringAfter("-preview.").matches(Regex("[1-9][0-9]{0,7}")))
        if (!core.matches(Regex("\\d+(\\.\\d+){1,3}"))) throw IllegalArgumentException()
        return core.split(Regex("\\.")).toTypedArray()
    }
}
