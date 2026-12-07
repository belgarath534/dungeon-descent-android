package com.dungeon.descent

/** Guilds kept in memory, the way the database keeps them, for tests. Answers right away. */
class MemoryGuilds : GuildBackend {
    val guilds = linkedMapOf<String, MutableMap<String, Any?>>()
    val names = mutableMapOf<String, String>()
    val chats = mutableMapOf<String, MutableList<Pair<String, Map<String, Any?>>>>()
    val hitsByWeek = mutableMapOf<String, MutableMap<String, Pair<String, Int>>>()
    private val listeners = mutableMapOf<String, MutableList<(List<Pair<String, Map<String, Any?>>>) -> Unit>>()
    var offline = false
    private var next = 0

    @Suppress("UNCHECKED_CAST")
    private fun members(gid: String) = guilds[gid]?.get("members") as? MutableMap<String, String>

    override fun all(done: (Map<String, Map<String, Any?>>?) -> Unit) = done(if (offline) null else guilds.mapValues { it.value.toMap() })

    override fun mine(uid: String, done: (Boolean, Pair<String, Map<String, Any?>>?) -> Unit) {
        if (offline) return done(false, null)
        done(true, guilds.entries.firstOrNull { (id, _) -> members(id)?.containsKey(uid) == true }?.let { it.key to it.value.toMap() })
    }

    override fun nameTaken(key: String, done: (Boolean?) -> Unit) = done(if (offline) null else key in names)

    override fun create(key: String, uid: String, fields: Map<String, Any?>, done: (String?) -> Unit) {
        if (offline || key in names) return done(null)
        val id = "g${next++}"
        names[key] = id
        guilds[id] = fields.toMutableMap().also { it["members"] = (fields["members"] as Map<*, *>).entries.associate { e -> e.key as String to e.value as String }.toMutableMap() }
        done(id)
    }

    override fun setMember(gid: String, uid: String, name: String?, done: (Boolean) -> Unit) {
        val m = members(gid) ?: return done(false)
        if (offline) return done(false)
        if (name == null) m.remove(uid) else m[uid] = name
        done(true)
    }

    override fun update(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
        val g = guilds[gid] ?: return done(false)
        if (offline) return done(false)
        g.putAll(fields); done(true)
    }

    override fun disband(gid: String, key: String, done: (Boolean) -> Unit) {
        if (offline) return done(false)
        names.remove(key); guilds.remove(gid); done(true)
    }

    private fun tell(gid: String) { val l = chats[gid].orEmpty().takeLast(60); listeners[gid]?.toList()?.forEach { it(l) } }

    override fun chat(gid: String, onList: (List<Pair<String, Map<String, Any?>>>) -> Unit): () -> Unit {
        listeners.getOrPut(gid) { mutableListOf() } += onList
        onList(chats[gid].orEmpty().takeLast(60))
        return { listeners[gid]?.remove(onList) }
    }

    override fun send(gid: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
        if (offline) return done(false)
        chats.getOrPut(gid) { mutableListOf() } += "m${next++}" to fields
        tell(gid); done(true)
    }

    override fun deleteMessage(gid: String, id: String) { chats[gid]?.removeAll { it.first == id }; tell(gid) }

    override fun hits(gid: String, week: String, done: (Map<String, Pair<String, Int>>?) -> Unit) =
        done(if (offline) null else hitsByWeek["$gid/$week"].orEmpty().toMap())

    override fun addHit(gid: String, week: String, uid: String, name: String, damage: Int, done: () -> Unit) {
        val h = hitsByWeek.getOrPut("$gid/$week") { mutableMapOf() }
        h[uid] = name to ((h[uid]?.second ?: 0) + damage)
        guilds[gid]?.let { g ->
            if (g["week"] == week) g["weekDamage"] = ((g["weekDamage"] as? Number)?.toInt() ?: 0) + damage
            else { g["week"] = week; g["weekDamage"] = damage }
        }
        done()
    }
}
