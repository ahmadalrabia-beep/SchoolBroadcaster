package com.school.broadcaster

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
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

    @SuppressLint("HardwareIds")
    fun getDeviceMac(ctx: Context): String {
        try {
            for (intf in NetworkInterface.getNetworkInterfaces()) {
                if (intf.name.equals("wlan0", true) || intf.name.equals("eth0", true)) {
                    val macBytes = intf.hardwareAddress ?: continue
                    val sb = StringBuilder()
                    for (b in macBytes) sb.append(String.format("%02X:", b))
                    if (sb.isNotEmpty()) sb.deleteCharAt(sb.length - 1)
                    val macStr = sb.toString()
                    if (macStr != "02:00:00:00:00:00" && macStr.isNotEmpty()) return macStr
                }
            }
        } catch (_: Exception) {}
        val aid = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "000000000000"
        return aid.uppercase().padEnd(12, '0').take(12).chunked(2).joinToString(":")
    }

    fun getDeviceModel(): String {
        val brand = Build.MANUFACTURER ?: ""
        val model = Build.MODEL ?: "Android"
        return if (model.startsWith(brand, true)) model else "$brand $model".trim()
    }

    fun autoDiscover(onFound: (String) -> Unit) {
        thread {
            val found = AtomicBoolean(false)
            thread {
                try {
                    val sock = DatagramSocket().apply { broadcast = true; soTimeout = 1500 }
                    val msg = "FIND_SCHOOL_SERVER".toByteArray()
                    val targets = mutableListOf(InetAddress.getByName("255.255.255.255"))
                    val myIp = getLocalIp()
                    if (myIp.contains(".")) targets.add(InetAddress.getByName(myIp.substringBeforeLast(".") + ".255"))
                    for (t in targets) sock.send(DatagramPacket(msg, msg.size, t, 8895))
                    val buf = ByteArray(128)
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val reply = String(pkt.data, 0, pkt.length)
                    if (reply.startsWith("SCHOOL_SERVER_HERE|") && found.compareAndSet(false, true)) {
                        onFound(reply.substringAfter("|").trim())
                    }
                    sock.close()
                } catch (_: Exception) {}
            }

            val myIp = getLocalIp()
            if (!myIp.contains(".")) return@thread
            val prefix = myIp.substringBeforeLast(".") + "."
            val pool = Executors.newFixedThreadPool(30)
            for (i in 1..254) {
                val ip = prefix + i
                if (ip == myIp) continue
                pool.execute {
                    if (found.get()) return@execute
                    var conn: HttpURLConnection? = null
                    try {
                        conn = URL("http://$ip:8090/hello").openConnection() as HttpURLConnection
                        conn.connectTimeout = 400; conn.readTimeout = 400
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

    fun fetchRooms(ctx: Context, ip: String, userTitle: String = ""): List<RoomItem>? {
        var conn: HttpURLConnection? = null
        return try {
            val q = if (userTitle.isNotEmpty()) {
                val who = URLEncoder.encode(userTitle, "UTF-8")
                val mac = URLEncoder.encode(getDeviceMac(ctx), "UTF-8")
                val dev = URLEncoder.encode(getDeviceModel(), "UTF-8")
                val type = URLEncoder.encode("📱 تطبيق جوال", "UTF-8")
                "?who=$who&mac=$mac&dev=$dev&type=$type"
            } else ""
            conn = URL("http://$ip:8090/api/rooms$q").openConnection() as HttpURLConnection
            conn.connectTimeout = 3000; conn.readTimeout = 3000
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            val now = System.currentTimeMillis() / 1000L
            val list = mutableListOf<RoomItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val on = (now - o.optLong("last_seen", 0L)) < 35
                list.add(RoomItem(o.getInt("id"), o.getString("name"), o.optString("device_ip", ""), on, o.optString("mode", "idle"), o.optString("sender", "")))
            }
            list
        } catch (_: Exception) { null } finally { try { conn?.disconnect() } catch (_: Exception) {} }
    }

    fun sendCommand(
        ip: String, target: String, mode: String, text: String,
        voice: Int, duration: Int, sender: String, fileStream: InputStream? = null, ext: String = ""
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val q = "target=${URLEncoder.encode(target, "UTF-8")}&mode=$mode&text=${URLEncoder.encode(text, "UTF-8")}&voice=$voice&duration=$duration&sender=${URLEncoder.encode(sender, "UTF-8")}&ext=${URLEncoder.encode(ext, "UTF-8")}"
            conn = URL("http://$ip:8090/api/command?$q").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true; conn.connectTimeout = 15000; conn.readTimeout = 90000
            conn.outputStream.use { out ->
                if (fileStream != null) fileStream.use { it.copyTo(out) }
                else out.write(byteArrayOf())
            }
            conn.responseCode == 200
        } catch (_: Exception) { false } finally { try { conn?.disconnect() } catch (_: Exception) {} }
    }
}
