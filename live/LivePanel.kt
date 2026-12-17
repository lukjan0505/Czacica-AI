package com.geniex.demo

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.View
import android.widget.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class LivePanel(private val host: FragmentActivity) : DefaultLifecycleObserver {
    private val power = host.getSystemService(Activity.POWER_SERVICE) as PowerManager
    private val am = host.getSystemService(Activity.ACTIVITY_SERVICE) as ActivityManager
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private fun dp(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private val box = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13), dp(7), dp(13), dp(7))
        background = GradientDrawable().apply {
            setColor(0xff102338.toInt())
            cornerRadius = dp(15).toFloat()
        }
    }
    private fun row(size: Float, color: Int) = TextView(host).apply {
        textSize = size
        setTextColor(color)
        setPadding(0,dp(2),0,dp(2))
        box.addView(this)
    }
    private val title = row(13f,0xff81e7d4.toInt())
    private val stats = row(15f,Color.WHITE)
    private val heat = row(13f,Color.WHITE)
    private val graph = object: View(host) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(2).toFloat() }
        override fun onDraw(c: Canvas) {
            val top = maxOf(1f, history.maxOrNull() ?: 1f)
            ink.color = 0xff335167.toInt()
            c.drawLine(0f,height-2f,width.toFloat(),height-2f,ink)
            ink.color = 0xff70decb.toInt()
            history.forEachIndexed { i,v ->
                val x = width*(i+0.5f)/60f
                c.drawLine(x,height-2f,x,height-2f-(height-4)*v/top,ink)
            }
        }
    }
    private val details = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val info = TextView(host).apply { textSize=12f; setTextColor(0xffc7dcec.toInt()) }
    private val scroll = ScrollView(host).apply {
        addView(info)
        isVerticalScrollBarEnabled = true
    }
    private val history = mutableListOf<Float>()
    private var expanded = true
    private var visible = false
    private var start = 0L
    private var first = 0L
    private var previous = 0
    private var chunks = 0
    private var lastTick = 0L
    private var state = "Wybierz model"
    private var mode = "—"
    private var peak = 0
    private var lastHead = -20000L
    private var head = "—"
    private var battery = "—"
    private var ram = "—"
    private var temps = "Odczyt czujników…"
    private var oldCpu = android.os.Process.getElapsedCpuTime()
    private var oldTime = SystemClock.elapsedRealtime()
    private var busy = false
    private var since = ""
    private var session = false
    private var buffers = false
    private var layers = "—"
    private var failure = false
    private var pending = 0
    private var zones: List<Pair<String, File>>? = null
    init {
        val chat = host.findViewById<View>(R.id.rv_chat)
        val parent = chat.parent as LinearLayout
        parent.addView(box,parent.indexOfChild(chat),LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(dp(8),dp(4),dp(8),dp(4))
        })
        box.addView(details)
        details.addView(graph,LinearLayout.LayoutParams(-1,dp(26)))
        details.addView(scroll,LinearLayout.LayoutParams(-1,dp(84)))
        title.setTypeface(Typeface.DEFAULT_BOLD)
        title.setOnClickListener {
            expanded = !expanded
            details.visibility = if(expanded) View.VISIBLE else View.GONE
            heading()
        }
        stats.text = "Czas i szybkość pojawią się po wysłaniu"
        heading()
    }
    private fun heading() {
        title.text = "CZACICA   /   $state   ·   wybór $mode     " + if(expanded) "▴ Zwiń" else "▾ Rozwiń"
    }
    fun loading(device: String) {
        since = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS",Locale.US).format(java.util.Date())
        mode = device
        session=false; buffers=false; failure=false; layers="—"
        state="Ładowanie"; pending=0; start=0L
        history.clear(); graph.invalidate()
        stats.text="Oczekiwanie na model"
        heading()
    }
    fun status(label: String) {
        state=label
        pending=2
        if(label=="Bez modelu") {
            mode="—"; since=""; start=0L; session=false; buffers=false; failure=false; layers="—"
            stats.text="Model odłączony"; history.clear(); graph.invalidate()
        }
        heading()
    }
    fun begin() {
        start=SystemClock.elapsedRealtime(); first=0L; chunks=0; previous=0; lastTick=start
        peak=power.currentThermalStatus
        history.clear(); graph.invalidate()
        state="Generowanie"; stats.text="Czekam na pierwszy fragment…"; heading()
    }
    fun token() {
        if(start==0L) return
        if(chunks++==0) first=SystemClock.elapsedRealtime()
    }
    fun finish(summary: String? = null) {
        if(start==0L && summary==null) return
        stats.text=summary ?: "Przerwano · $chunks fragm."
        start=0L
        status(if(summary==null) "Przerwano" else "Wynik SDK")
    }
    private fun fmt(n: Double) = String.format(Locale.getDefault(),"%.1f",n)
    private fun thermal(n: Int) = listOf("bez ograniczeń","lekkie","umiarkowane","silne","krytyczne","awaryjne","wyłączenie").getOrNull(n) ?: "—"
    private fun sensors(): String {
        val files = zones ?: (File("/sys/class/thermal").listFiles().orEmpty().filter {
            it.name.startsWith("thermal_zone")
        }.mapNotNull { dir ->
            val name=runCatching { File(dir,"type").readText().trim() }.getOrNull() ?: return@mapNotNull null
            if(!Regex("cpu|gpu|skin|soc|npu|cdsp|hexagon|htp",RegexOption.IGNORE_CASE).containsMatchIn(name)) return@mapNotNull null
            name to File(dir,"temp")
        }).also { zones=it }
        val values=files.mapNotNull { (name,file) ->
            val t=runCatching { file.readText().trim().toDouble()/1000 }.getOrNull() ?: return@mapNotNull null
            if(t in 1.0..140.0) "$name "+fmt(t)+"°C" else null
        }
        return if(values.isEmpty()) "Brak dostępnych nazwanych stref SoC/NPU" else values.joinToString("  ·  ")
    }
    private fun logs(from: String) {
        val p=ProcessBuilder("logcat","-d","--pid="+android.os.Process.myPid(),"-T",from,"-v","tag").redirectErrorStream(true).start()
        val pattern=Regex("""offloaded (\d+/\d+) layers""")
        var opened=false; var allocated=false; var error=false; var count=""
        try {
            p.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line=raw.lowercase(Locale.ROOT)
                    if("mainactivity" in line || "token:" in line || "chat template:" in line) return@forEach
                    if(!line.contains("ggml") && !line.contains("load_tensors") && !line.contains("llama_model_loader")) return@forEach
                    if(line.contains("htp0")) {
                        if("new session" in line) opened=true
                        if("model buffer size" in line) allocated=true
                    }
                    if(("hexagon" in line || "htp" in line) && ("failed" in line || "fallback" in line)) error=true
                    pattern.find(line)?.let { count=it.groupValues[1] }
                }
            }
        } finally { p.destroy() }
        main.post {
            if(from==since) {
                session=session||opened; buffers=buffers||allocated; failure=failure||error
                if(count.isNotEmpty()) layers=count
            }
        }
    }
    private val tick = object: Runnable {
        override fun run() {
            if(!visible) return
            val now=SystemClock.elapsedRealtime()
            val cpu=android.os.Process.getElapsedCpuTime()
            val use=(cpu-oldCpu)*100/(now-oldTime).coerceAtLeast(1L)
            oldTime=now; oldCpu=cpu
            val level=power.currentThermalStatus
            if(start!=0L) {
                peak=maxOf(peak,level)
                val rate=(chunks-previous)*1000f/(now-lastTick).coerceAtLeast(1L)
                lastTick=now; previous=chunks
                history.add(rate)
                if(history.size>60) history.removeAt(0)
                graph.invalidate()
                val tt=if(first==0L) "…" else (first-start).toString()+" ms"
                stats.text=fmt((now-start)/1000.0)+" s   ·   "+fmt(rate.toDouble())+" fragm./s   ·   1. fragment $tt"
            }
            if(now-lastHead>=10500) {
                lastHead=now
                head=runCatching { power.getThermalHeadroom(10).takeIf { it.isFinite() }?.let { String.format(Locale.getDefault(),"%.2f",it) } }.getOrNull() ?: "—"
            }
            val mem=ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            ram=fmt(mem.availMem/1073741824.0)
            val temp=host.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-999)
            battery=if(temp==null || temp == -999) "—" else fmt(temp/10.0)+"°C"
            heat.setTextColor(if(level>=3) 0xffffac79.toInt() else 0xffc7dcec.toInt())
            heat.text="Ograniczenia: "+thermal(level)+"  ·  bateria $battery  ·  RAM wolny $ram GiB"
            val evidence=when {
                failure -> "błąd lub fallback w logu HTP"
                buffers -> "bufor modelu HTP0"
                session -> "wpis sesji HTP0"
                else -> "brak potwierdzenia HTP"
            }
            info.text="Wykres: fragm./s  ·  CPU procesu $use% (100% = 1 rdzeń)\n"+
                "Log: $evidence  ·  warstwy poza CPU: $layers\n"+
                "Szczyt sesji: "+thermal(peak)+"  ·  prognoza 10 s: $head (próg 1,00)\n"+temps
            if(!busy && (expanded || pending>0)) {
                busy=true
                val from=if(pending>0) since else ""
                if(pending>0) pending--
                worker.execute {
                    val result=runCatching { sensors() }.getOrDefault("Strefy niedostępne")
                    if(from.isNotEmpty()) runCatching { logs(from) }
                    main.post { temps=result; busy=false }
                }
            }
            main.postDelayed(this,1000L)
        }
    }
    init { host.lifecycle.addObserver(this) }
    override fun onStart(owner: LifecycleOwner) {
        visible=true; main.post(tick)
    }
    override fun onStop(owner: LifecycleOwner) {
        visible=false; main.removeCallbacks(tick)
    }
    override fun onDestroy(owner: LifecycleOwner) {
        worker.shutdownNow()
    }
}
