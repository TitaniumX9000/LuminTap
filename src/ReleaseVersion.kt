package net.stellafield.lumintap

object ReleaseVersion {
    private val TAG_PATTERN =
        Regex("^[vV]?(\\d+(?:\\.\\d+){1,3})(?:-(alpha|beta|preview|rc)\\.([1-9][0-9]{0,7}))?$")

    @JvmStatic
    fun compareVersions(a: String?, b: String): Int {
        val x = parse(a)
        val y = parse(b)
        for (i in 0 until Math.max(x.nums.size, y.nums.size)) {
            val cmp =
                Integer.compare(
                    if (i < x.nums.size) x.nums[i] else 0,
                    if (i < y.nums.size) y.nums[i] else 0,
                )
            if (cmp != 0) return cmp
        }
        val stageCmp = Integer.compare(x.stage, y.stage)
        return if (stageCmp != 0) stageCmp else Integer.compare(x.preNum, y.preNum)
    }

    private class Parsed(val nums: IntArray, val stage: Int, val preNum: Int)

    private fun parse(tag: String?): Parsed {
        val match =
            TAG_PATTERN.matchEntire(tag.orEmpty().trim()) ?: throw IllegalArgumentException()
        val nums = match.groupValues[1].split(".").map { it.toInt() }.toIntArray()
        val label = match.groupValues[2]
        if (label.isEmpty()) return Parsed(nums, 4, 0)
        val stage =
            when (label) {
                "alpha" -> 0
                "beta" -> 1
                "preview" -> 2
                "rc" -> 3
                else -> throw IllegalArgumentException()
            }
        return Parsed(nums, stage, match.groupValues[3].toInt())
    }
}
