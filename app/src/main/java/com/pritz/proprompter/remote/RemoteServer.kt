package com.pritz.proprompter.remote

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.pritz.proprompter.prompter.Cmd
import com.pritz.proprompter.prompter.CommandBus
import com.pritz.proprompter.prompter.PrompterState
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Tiny HTTP server: any phone/laptop on the same Wi-Fi opens the URL and gets a
 * remote control for the prompter (great when the phone sits inside a beam-splitter rig).
 */
class RemoteServer(
    private val port: Int = PORT,
    private val onCmd: (String) -> Unit,
    private val status: () -> String,
) {
    @Volatile private var server: ServerSocket? = null
    private val main = Handler(Looper.getMainLooper())

    fun start() {
        if (server != null) return
        thread(isDaemon = true, name = "pp-remote") {
            try {
                val ss = ServerSocket(port)
                server = ss
                while (!ss.isClosed) {
                    val s = ss.accept()
                    thread(isDaemon = true) { handle(s) }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
    }

    private fun handle(sock: Socket) {
        try {
            sock.use { s ->
                s.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val first = reader.readLine() ?: return
                val path = first.split(" ").getOrNull(1) ?: "/"
                while (true) { val l = reader.readLine() ?: break; if (l.isEmpty()) break }

                val (type, body) = when {
                    path.startsWith("/cmd/") -> {
                        val c = path.removePrefix("/cmd/").substringBefore("?")
                        main.post { onCmd(c) }
                        "application/json" to status()
                    }
                    path.startsWith("/status") -> "application/json" to status()
                    else -> "text/html; charset=utf-8" to REMOTE_HTML
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                val out = s.getOutputStream()
                out.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                        "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray(),
                )
                out.write(bytes)
                out.flush()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PORT = 8765

        fun localUrl(): String? {
            return try {
                val addrs = NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                val best = addrs.firstOrNull { it.isSiteLocalAddress } ?: addrs.firstOrNull()
                best?.let { "http://${it.hostAddress}:$PORT" }
            } catch (_: Exception) { null }
        }
    }
}

@Composable
fun RemoteServerEffect(enabled: Boolean, ps: PrompterState, recording: () -> Boolean) {
    val rec by rememberUpdatedState(recording)
    DisposableEffect(enabled) {
        val srv = if (enabled) RemoteServer(
            onCmd = { s -> Cmd.parse(s)?.let { CommandBus.send(it) } },
            status = { ps.statusJson(rec()) },
        ).also { it.start() } else null
        onDispose { srv?.stop() }
    }
}

private val REMOTE_HTML = """
<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<title>ProPrompter Remote</title>
<style>
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;font-family:-apple-system,Roboto,Inter,sans-serif}
body{margin:0;background:#07070a;color:#f4f4f6;min-height:100vh;display:flex;flex-direction:column;padding:22px;gap:16px}
h1{font-size:15px;letter-spacing:.18em;text-transform:uppercase;margin:0;background:linear-gradient(90deg,#ff5a3c,#ff2d87,#7c5cff);-webkit-background-clip:text;color:transparent}
.card{background:#111116;border:1px solid rgba(255,255,255,.09);border-radius:22px;padding:18px}
.row{display:flex;gap:12px}
button{flex:1;border:1px solid rgba(255,255,255,.1);background:#1a1a21;color:#f4f4f6;border-radius:18px;font-size:18px;font-weight:600;padding:20px 0}
button:active{transform:scale(.97);background:#24242d}
#play{font-size:26px;padding:34px 0;background:linear-gradient(135deg,#ff5a3c,#ff2d87);border:none}
#rec{color:#ff3b30}
.meta{display:flex;justify-content:space-between;color:#9a9aa6;font-size:14px;margin-bottom:10px}
.bar{height:6px;background:#1f1f27;border-radius:6px;overflow:hidden}
.fill{height:100%;width:0;background:linear-gradient(90deg,#ff5a3c,#7c5cff)}
.big{font-size:34px;font-weight:700;color:#f4f4f6}
.dot{display:inline-block;width:9px;height:9px;border-radius:9px;background:#5e5e69;margin-right:6px}
.on{background:#ff3b30;box-shadow:0 0 12px #ff3b30}
</style></head><body>
<h1>ProPrompter Remote</h1>
<div class="card">
 <div class="meta"><span><span id="dot" class="dot"></span><span id="state">Connecting</span></span><span id="left">--:--</span></div>
 <div class="bar"><div id="fill" class="fill"></div></div>
 <div class="meta" style="margin:14px 0 0"><span>Speed</span><span id="speed" class="big">-</span></div>
</div>
<button id="play" onclick="c('toggle')">Play / Pause</button>
<div class="row"><button onclick="c('slower')">Slower</button><button onclick="c('faster')">Faster</button></div>
<div class="row"><button onclick="c('back')">Back</button><button onclick="c('forward')">Forward</button></div>
<div class="row"><button onclick="c('restart')">Restart</button><button id="rec" onclick="c('record')">Record</button></div>
<script>
function fmt(s){s=Math.max(0,s|0);var m=Math.floor(s/60),x=s%60;return m+':'+(x<10?'0':'')+x}
function show(j){
 document.getElementById('state').textContent=j.recording?'Recording':(j.playing?'Scrolling':'Paused');
 document.getElementById('dot').className='dot'+(j.recording?' on':'');
 document.getElementById('speed').textContent=j.speed.toFixed(1);
 document.getElementById('left').textContent=fmt(j.remaining)+' left';
 document.getElementById('fill').style.width=(j.progress*100)+'%';
}
function c(x){fetch('/cmd/'+x).then(function(r){return r.json()}).then(show).catch(function(){})}
function poll(){fetch('/status').then(function(r){return r.json()}).then(show).catch(function(){
 document.getElementById('state').textContent='Disconnected'})}
setInterval(poll,700);poll();
</script></body></html>
""".trimIndent()
