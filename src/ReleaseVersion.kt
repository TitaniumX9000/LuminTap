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
        return 0
    }

    private fun parts(tag: String?): Array<String> {
        val v = tag.orEmpty().trim().replaceFirst(Regex("^[vV]"), "")
        if (!v.matches(Regex("\\d+(\\.\\d+){1,3}"))) throw IllegalArgumentException()
        return v.split(Regex("\\.")).toTypedArray()
    }
}
