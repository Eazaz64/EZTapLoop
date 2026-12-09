package com.eazaz.eztaploop.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Saves scripts as JSON plus the click pictures, under the app's private files folder. */
class ScriptStore(context: Context) {

    private val root = File(context.filesDir, "scripts").apply { mkdirs() }

    private fun dir(scriptId: String) = File(root, scriptId).apply { mkdirs() }

    fun templateFile(scriptId: String, clickId: String) = File(dir(scriptId), "click_${clickId}_t.png")
    fun shotFile(scriptId: String, clickId: String) = File(dir(scriptId), "click_${clickId}_s.jpg")

    fun list(): List<Script> =
        (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory }
            .mapNotNull { load(it.name) }
            .sortedBy { it.createdAt }

    fun load(id: String): Script? {
        val f = File(File(root, id), "script.json")
        if (!f.exists()) return null
        return try {
            fromJson(JSONObject(f.readText()))
        } catch (e: Exception) {
            null
        }
    }

    fun save(script: Script) {
        val f = File(dir(script.id), "script.json")
        val tmp = File(f.parentFile, "script.json.tmp")
        tmp.writeText(toJson(script).toString())
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    fun newScript(): Script {
        val used = list().map { it.name }.toSet()
        var n = 1
        while ("Script $n" in used) n++
        val s = Script(id = newId(), name = "Script $n")
        save(s)
        return s
    }

    fun deleteClickFiles(scriptId: String, clickId: String) {
        templateFile(scriptId, clickId).delete()
        shotFile(scriptId, clickId).delete()
    }

    fun saveClickImages(scriptId: String, clickId: String, template: Bitmap, shot: Bitmap) {
        templateFile(scriptId, clickId).outputStream().use {
            template.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        shotFile(scriptId, clickId).outputStream().use {
            shot.compress(Bitmap.CompressFormat.JPEG, 70, it)
        }
    }

    fun loadTemplate(scriptId: String, clickId: String): Bitmap? {
        val f = templateFile(scriptId, clickId)
        return if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString().take(8)

        private fun toJson(s: Script) = JSONObject().apply {
            put("id", s.id)
            put("name", s.name)
            put("repeat", s.repeat)
            put("loopWaitMs", s.loopWaitMs)
            put("createdAt", s.createdAt)
            put("clicks", JSONArray().apply {
                s.clicks.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("mode", c.mode.name)
                        put("waitMs", c.waitMs)
                        put("giveUpMs", c.giveUpMs)
                        put("holdMs", c.holdMs)
                        put("tapX", c.tapX)
                        put("tapY", c.tapY)
                        put("cropLeft", c.cropLeft)
                        put("cropTop", c.cropTop)
                        put("cropWidth", c.cropWidth)
                        put("cropHeight", c.cropHeight)
                        put("screenW", c.screenW)
                        put("screenH", c.screenH)
                    })
                }
            })
        }

        private fun fromJson(o: JSONObject): Script {
            val arr = o.optJSONArray("clicks") ?: JSONArray()
            val clicks = (0 until arr.length()).map { i ->
                val c = arr.getJSONObject(i)
                Click(
                    id = c.getString("id"),
                    mode = runCatching { ClickMode.valueOf(c.getString("mode")) }
                        .getOrDefault(ClickMode.FIND_ICON),
                    waitMs = c.optLong("waitMs", 2_000),
                    giveUpMs = c.optLong("giveUpMs", 60_000),
                    holdMs = c.optLong("holdMs", 0),
                    tapX = c.getInt("tapX"),
                    tapY = c.getInt("tapY"),
                    cropLeft = c.getInt("cropLeft"),
                    cropTop = c.getInt("cropTop"),
                    cropWidth = c.getInt("cropWidth"),
                    cropHeight = c.getInt("cropHeight"),
                    screenW = c.getInt("screenW"),
                    screenH = c.getInt("screenH"),
                )
            }
            return Script(
                id = o.getString("id"),
                name = o.optString("name", "Script"),
                repeat = o.optInt("repeat", 1),
                loopWaitMs = o.optLong("loopWaitMs", 5_000),
                clicks = clicks,
                createdAt = o.optLong("createdAt", 0L),
            )
        }
    }
}
