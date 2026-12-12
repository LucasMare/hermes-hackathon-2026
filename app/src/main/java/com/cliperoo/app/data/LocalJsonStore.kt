package com.cliperoo.app.data
import android.content.Context
import com.cliperoo.app.core.*
import org.json.JSONArray
import org.json.JSONObject

class LocalJsonStore(context: Context) : LocalStore {
    private val prefs = context.getSharedPreferences("cliperoo_local_v1", Context.MODE_PRIVATE)
    override fun load(): LocalState {
        val raw = prefs.getString("state", null) ?: return LocalState()
        return LocalStateJson.decode(raw)
    }
    override fun save(state: LocalState) {
        prefs.edit().putString("state", LocalStateJson.encode(state)).apply()
    }
}

internal object LocalStateJson {
    fun decode(raw: String): LocalState {
        return try {
            val o = JSONObject(raw)
            LocalState(profile(o.getJSONObject("profile")), list(o.getJSONArray("apps")) { it as String }.toSet(), WellbeingState(o.optInt("strain").coerceIn(0,100), o.optBoolean("available",true)), list(o.getJSONArray("archive")) { event(it as JSONObject) })
        } catch (_: Exception) { LocalState() }
    }
    fun encode(state: LocalState): String {
        val o = JSONObject().put("profile", profileJson(state.profile)).put("apps", JSONArray(state.selectedApps.toList())).put("strain",state.wellbeing.strain).put("available",state.wellbeing.available).put("archive", JSONArray(state.archive.map { eventJson(it) }))
        return o.toString()
    }
    private fun <T> list(a: JSONArray, f: (Any) -> T): List<T> = (0 until a.length()).map { f(a.get(it)) }
    private fun paperJson(p: Paper) = JSONObject().put("style",p.style).put("stickers",JSONArray(p.stickers.map { JSONObject().put("id",it.id).put("x",it.x.toDouble()).put("y",it.y.toDouble()).put("rotation",it.rotation.toDouble()) }))
    private fun paper(o: JSONObject) = Paper(o.getString("style"),list(o.getJSONArray("stickers")) { val s=it as JSONObject; Sticker(s.getString("id"),s.getDouble("x").toFloat(),s.getDouble("y").toFloat(),s.optDouble("rotation",0.0).toFloat()) })
    private fun profileJson(p: Profile) = JSONObject().put("id",p.id).put("name",p.name).put("signature",p.signature).put("paper",paperJson(p.paper))
    private fun profile(o: JSONObject) = Profile(o.getString("id"),o.getString("name"),o.getString("signature"),paper(o.getJSONObject("paper")))
    private fun snapJson(s: PaperSnapshot) = JSONObject().put("id",s.userId).put("name",s.name).put("signature",s.signature).put("paper",paperJson(s.paper))
    private fun snap(o: JSONObject) = PaperSnapshot(o.getString("id"),o.getString("name"),o.getString("signature"),paper(o.getJSONObject("paper")))
    private fun eventJson(e: ClipEvent) = JSONObject().put("id",e.id).put("time",e.createdAt).put("own",snapJson(e.own)).put("other",snapJson(e.other))
    private fun event(o: JSONObject) = ClipEvent(o.getString("id"),o.getLong("time"),snap(o.getJSONObject("own")),snap(o.getJSONObject("other")))
}
