package antoine.core.format

/** Whether an app version is a beta, such as "0.1.0-beta.2". */
fun isBeta(version: String): Boolean = '-' in version

/** X.Y.Z, then a beta: 0.1.0-beta.2 < 0.1.0 < 0.1.1. */
fun compareVersions(a: String, b: String): Int {
    fun numbers(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    fun beta(v: String) = if (isBeta(v)) v.substringAfterLast('.').toIntOrNull() ?: 0 else Int.MAX_VALUE
    val (x, y) = numbers(a) to numbers(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return beta(a).compareTo(beta(b))
}
