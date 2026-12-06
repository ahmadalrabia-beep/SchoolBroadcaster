package com.school.broadcaster

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class RoomItem(val id: Int, val name: String, val ip: String, val online: Boolean, val mode: String, val sender: String)

object AdminNetwork {
    fun getLocalIp(): String {
        try {
            for (intf in NetworkInterface.getNetworkInterfaces()) {
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) return addr.hostAddress ?: ""
                }
            }
        } catch (_: Exception) {}
        return ""
    }

    fun autoDiscover(onFound: (String) -> Unit) {
        thread {
            val myIp = getLocalIp()
            if (!myIp.contains(".")) return@thread
            val prefix = myIp.substringBeforeLast(".") + "."
            val pool = Executors.newFixedThreadPool(15)
            val found = AtomicBoolean(false)
            for (i in 1..254) {
                val ip = prefix + i
                if (ip == myIp) continue
                pool.execute {
                    if (found.get()) return@execute
                    var conn: HttpURLConnection? = null
                    try {
                        conn = URL("http://$ip:8090/hello").openConnection() as HttpURLConnection
                        conn.connectTimeout = 700; conn.readTimeout = 700
                        val res = conn.inputStream.bufferedReader().use { it.readText() }
                        if (res.startsWith("SCHOOL_SERVER_OK|") && found.compareAndSet(false, true)) onFound(ip)
                    } catch (_: Exception) {} finally { try { conn?.disconnect() } catch (_: Exception) {} }
                }
            }
            pool.shutdown()
        }
    }

    fun login(ip: String, user: String, pass: String): Pair<String, String>? {
        var conn: HttpURLConnection? = null
        return try {
            val u = URLEncoder.encode(user, "UTF-8"); val p = URLEncoder.encode(pass, "UTF-8")
            conn = URL("http://$ip:8090/api/login?u=$u&p=$p").openConnection() as HttpURLConnection
            conn.connectTimeout = 4000; conn.readTimeout = 4000
            if (conn.responseCode != 200) return null
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            Pair(obj.getString("full_name"), obj.getString("role"))
        } catch (_: Exception) { null } finally { try { conn?.disconnect() } catch (_: Exception) {} }
    }

    fun fetchRooms(ip: String): List<RoomItem> {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("http://$ip:8090/api/rooms").openConnection() as HttpURLConnection
            conn.connectTimeout = 4000; conn.readTimeout = 4000
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            val now = System.currentTimeMillis() / 1000L
            val list = mutableListOf<RoomItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val on = (now - o.optLong("last_seen", 0L)) < 35
                list.add(RoomItem(o.getInt("id"), o.getString("name"), o.optString("device_ip", ""), on, o.optString("mode", "idle"), o.optString("sender", "")))
            }
            list
        } catch (_: Exception) { emptyList() } finally { try { conn?.disconnect() } catch (_: Exception) {} }
    }

    fun sendCommand(
        ip: String, target: String, mode: String, text: String,
        voice: Int, duration: Int, sender: String, fileStream: InputStream? = null, ext: String = ""
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val q = "target=${URLEncoder.encode(target, "UTF-8")}&mode=$mode&text=${URLEncoder.encode(text, "UTF-8")}&voice=$voice&duration=$duration&sender=${URLEncoder.encode(sender, "UTF-8")}&ext=${URLEncoder.encode(ext, "UTF-8")}"
            conn = URL("http://$ip:8090/api/command?$q").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true; conn.connectTimeout = 15000; conn.readTimeout = 60000
            conn.outputStream.use { out ->
                if (fileStream != null) fileStream.use { it.copyTo(out) }
                else out.write(byteArrayOf())
            }
            conn.responseCode == 200
        } catch (_: Exception) { false } finally { try { conn?.disconnect() } catch (_: Exception) {} }
    }
}
