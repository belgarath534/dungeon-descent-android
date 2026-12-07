package com.dungeon.descent

/** The Realtime Database in memory: every write tells every watcher, in order, right away. */
class MemoryTree : LiveTree {
    private val root = mutableMapOf<String, Any?>()
    private class Watch(val path: String, val onValue: (Any?) -> Unit) { var on = true }
    private val watches = mutableListOf<Watch>()
    private var telling = false
    private var again = false
    var reachable = true

    private fun parts(path: String) = path.split("/").filter { it.isNotEmpty() }

    /** Maps and lists copied all the way down, as the database would. */
    private fun copy(v: Any?): Any? = when (v) {
        is Map<*, *> -> v.entries.filter { it.value != null }.associate { it.key.toString() to copy(it.value) }.toMutableMap().takeIf { it.isNotEmpty() }
        is List<*> -> v.map { copy(it) }.takeIf { it.isNotEmpty() }
        is Int -> v.toLong()
        else -> v
    }

    fun get(path: String): Any? {
        var node: Any? = root
        for (p in parts(path)) node = (node as? Map<*, *>)?.get(p) ?: (node as? List<*>)?.getOrNull(p.toIntOrNull() ?: -1) ?: return null
        return copy(node)
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(path: String, value: Any?) {
        val ps = parts(path)
        var node = root
        for (p in ps.dropLast(1)) {
            val next = node[p] as? MutableMap<String, Any?> ?: mutableMapOf<String, Any?>().also { node[p] = it }
            node = next
        }
        val v = copy(value)
        if (v == null) node.remove(ps.last()) else node[ps.last()] = v
        prune(root)
    }

    @Suppress("UNCHECKED_CAST")
    private fun prune(m: MutableMap<String, Any?>) {
        for (k in m.keys.toList()) (m[k] as? MutableMap<String, Any?>)?.let { prune(it); if (it.isEmpty()) m.remove(k) }
    }

    private fun tell() {
        if (telling) { again = true; return }
        telling = true
        do {
            again = false
            for (w in watches.toList()) if (w.on) w.onValue(get(w.path))
        } while (again)
        telling = false
    }

    override fun read(path: String, done: (Boolean, Any?) -> Unit) = if (reachable) done(true, get(path)) else done(false, null)
    override fun set(path: String, value: Any?, done: (Boolean) -> Unit) {
        if (!reachable) return done(false)
        put(path, value); done(true); tell()
    }
    override fun update(path: String, values: Map<String, Any?>, done: (Boolean) -> Unit) {
        if (!reachable) return done(false)
        for ((k, v) in values) put("$path/$k", v)
        done(true)
        tell()
    }
    private var pushed = 0
    override fun push(path: String, value: Any?) {
        if (!reachable) return
        put("$path/-k${"%08d".format(++pushed)}", value)
        tell()
    }
    override fun query(path: String, child: String, value: String, done: (Map<String, Any?>?) -> Unit) {
        if (!reachable) return done(null)
        done((get(path) as? Map<*, *>).orEmpty().filter { (it.value as? Map<*, *>)?.get(child) == value }.mapKeys { it.key.toString() })
    }
    override fun increment(path: String) {
        if (!reachable) return
        put(path, ((get(path) as? Number)?.toLong() ?: 0L) + 1)
        tell()
    }
    override fun transact(path: String, change: (Any?) -> Any?) {
        if (!reachable) return
        val out = change(get(path)) ?: return
        put(path, out)
        tell()
    }
    override fun observe(path: String, onValue: (Any?) -> Unit): () -> Unit {
        val w = Watch(path, onValue)
        watches += w
        onValue(get(path))
        return { w.on = false; watches.remove(w) }
    }
}
