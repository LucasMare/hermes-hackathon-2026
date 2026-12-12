package com.cliperoo.app.data
import android.content.Context
import com.cliperoo.app.core.*
import com.cliperoo.app.wellbeing.wellbeingAccount
import com.cliperoo.app.wellbeing.wellbeingPrefs
import org.json.JSONArray
import org.json.JSONObject

class LocalJsonStore(private val context: Context) : LocalStore {
    private val prefs = context.getSharedPreferences("cliperoo_local_v1", Context.MODE_PRIVATE)
    override fun load(): LocalState {
        val raw = prefs.getString("state", null) ?: return LocalState().also(::save)
        val legacy = LocalStateJson.decode(raw)
        val account = wellbeingAccount(context)
        val base = context.getSharedPreferences(APPS_FILE, Context.MODE_PRIVATE)
        if (!base.contains(APPS_KEY)) base.edit().putStringSet(APPS_KEY, legacy.selectedApps).apply()
        val scoped = if (awaitingFirstAccount(account)) base else wellbeingPrefs(context, APPS_FILE, account)
        return legacy.copy(selectedApps = scoped.getStringSet(APPS_KEY, emptySet()).orEmpty().toSet())
    }
    override fun save(state: LocalState) {
        prefs.edit().putString("state", LocalStateJson.encode(state)).apply()
    }

    override fun saveSelectedApps(state: LocalState) {
        val account = wellbeingAccount(context)
        val scoped = if (awaitingFirstAccount(account)) context.getSharedPreferences(APPS_FILE, Context.MODE_PRIVATE)
            else wellbeingPrefs(context, APPS_FILE, account)
        scoped.edit().putStringSet(APPS_KEY, state.selectedApps).apply()
        save(state)
    }

    private fun awaitingFirstAccount(account: String) = account == "signed-out" &&
        !context.getSharedPreferences("cliperoo_wellbeing_identity", Context.MODE_PRIVATE).contains("legacy-owner")

    private companion object {
        const val APPS_FILE = "cliperoo_selected_apps"
        const val APPS_KEY = "packages"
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
    private fun paperJson(p: Paper): JSONObject {
        if (PaperCapacity.packed(p)) {
            val packed = PackedPaper.pack(p)
            return JSONObject().put("style", p.style).put("baseColor", p.baseColor).put("stickers", JSONArray())
                .put("packed", JSONObject().put("assets", JSONObject(packed.assets.mapValues { it.value.encoded }))
                    .put("photoRefs", JSONArray(packed.photoRefs)).put("photoPos", packed.photoPos)
                    .put("stickerRefs", JSONArray(packed.stickerRefs)).put("stickerPos", packed.stickerPos))
        }
        return legacyPaperJson(p)
    }

    private fun legacyPaperJson(p: Paper) = JSONObject().put("style", p.style).put("baseColor", p.baseColor)
        .put("stickers", JSONArray(p.stickers.map {
            JSONObject().put("id", it.id).put("x", it.x.toDouble()).put("y", it.y.toDouble())
                .put("rotation", it.rotation.toDouble()).put("scale", it.scale.toDouble())
        }))
        .put("photos", JSONArray(p.photos.map {
            JSONObject().put("image", it.image.encoded).put("x", it.x.toDouble()).put("y", it.y.toDouble())
                .put("scale", it.scale.toDouble()).put("rotation", it.rotation.toDouble())
        }))

    private fun paper(o: JSONObject): Paper {
        val packed = o.optJSONObject("packed") ?: return legacyPaper(o)
        val map = packed.getJSONObject("assets")
        require(map.length() <= PaperCapacity.ASSET_SLOTS.length)
        val assets = map.keys().asSequence().associateWith { StickerImage.restore(map.getString(it)) }
        return PackedPaper(assets, list(packed.getJSONArray("photoRefs")) { it as String },
            packed.getString("photoPos"), list(packed.getJSONArray("stickerRefs")) { it as String },
            packed.getString("stickerPos")).unpack(o.getString("style"), o.optString("baseColor").validPaperColor())
    }

    private fun legacyPaper(o: JSONObject) = Paper(
        o.getString("style"),
        list(o.getJSONArray("stickers")) {
            val s = it as JSONObject
            Sticker(s.getString("id"), s.getDouble("x").toFloat(), s.getDouble("y").toFloat(),
                s.optDouble("rotation", 0.0).toFloat(), s.optDouble("scale", 1.0).toFloat())
        },
        list(o.optJSONArray("photos") ?: JSONArray()) {
            val s = it as JSONObject
            PhotoSticker(StickerImage.restore(s.getString("image")), s.getDouble("x").toFloat(),
                s.getDouble("y").toFloat(), s.getDouble("scale").toFloat(), s.getDouble("rotation").toFloat())
        },
        o.optString("baseColor").validPaperColor()
    )
    private fun profileJson(p: Profile) = JSONObject().put("id",p.id).put("name",p.name).put("signature",p.signature).put("paper",paperJson(p.paper))
    private fun profile(o: JSONObject) = Profile(o.getString("id"),o.getString("name"),o.getString("signature"),paper(o.getJSONObject("paper")))
    private fun snapJson(s: PaperSnapshot) = JSONObject().put("id",s.userId).put("name",s.name).put("signature",s.signature).put("paper",paperJson(s.paper)).put("finish", s.finish?.name)
        .put("gift", s.gift?.let { JSONObject().put("kind", it.kind.name).put("index", it.index) })
        .put("appearance", s.appearance?.let {
            JSONObject().put("width", it.geometry.width).put("height", it.geometry.height).put("material", it.material?.wireId)
        })
    private fun snap(o: JSONObject) = PaperSnapshot(o.getString("id"),o.getString("name"),o.getString("signature"),paper(o.getJSONObject("paper")), PaperFinish.read(o.optString("finish")), o.optJSONObject("gift")?.let {
            StickerGift.read(it.optString("kind"), it.optInt("index", -1))
        }, o.optJSONObject("appearance")?.let {
            PaperGeometry.read(it.optLong("width"), it.optLong("height"))?.let { geometry ->
                PaperAppearance(geometry, ClipperMaterial.read(it.optString("material")))
            }
        })
    private fun eventJson(e: ClipEvent) = JSONObject().put("id",e.id).put("time",e.createdAt).put("own",snapJson(e.own)).put("other",snapJson(e.other))
    private fun event(o: JSONObject) = ClipEvent(o.getString("id"),o.getLong("time"),snap(o.getJSONObject("own")),snap(o.getJSONObject("other")))
}
