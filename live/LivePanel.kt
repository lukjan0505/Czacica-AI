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
    private val reader = Readings()
    private val samples = java.util.ArrayDeque<String>()

    private var lastReport=""
    private var modelName="—"
    private val actions=LinearLayout(host).apply { orientation=LinearLayout.HORIZONTAL }
    private val powerButton = TextView(host)
    private val reportButton = TextView(host)
    private var request=""
    private fun refreshPower() {
        val next=PowerModes.selected(host)
        powerButton.text="Moc NPU  ▾  "+PowerModes.label(next)+if(request.isNotEmpty() && next!=request) " (po Load)" else ""
    }
    private fun selectPower() {
        val names=PowerModes.labels.mapIndexed { i,name -> name+"  ·  "+PowerModes.keys[i] }.toTypedArray()
        android.app.AlertDialog.Builder(host)
            .setTitle("Moc NPU przy następnym Load")
            .setSingleChoiceItems(names,PowerModes.keys.indexOf(PowerModes.selected(host))) { dialog, i ->
                PowerModes.save(host,i)
                refreshPower()
                dialog.dismiss()
                Toast.makeText(host,if(request.isEmpty()) "Zapisano profil NPU" else "Zastosuj po zakończeniu odpowiedzi przez Unload → Load → NPU",Toast.LENGTH_LONG).show()
            }.setNegativeButton("Anuluj",null).show()
    }
    private var lastSample=0L
    private var generation=0L
    private var lastCpu="—"
    private var memText="—"
    private fun capture(d:LongArray) {
        if(samples.size>=120) samples.removeFirst()
        samples.addLast("t="+d[14]+"us cpu="+lastCpu+"% thermal="+power.currentThermalStatus+
            " batt="+battery+" RAM="+memText+" HTP_batches="+d[11]+" HTP_us="+d[13]+" "+temps.replace('\n',' '))
    }
    private fun report(d:LongArray):String = listOf(
        "Czacica Power 2.1 • GenieX 0.13.0 • "+Build.MODEL+" / "+Build.SOC_MODEL+" / Android "+Build.VERSION.RELEASE,
        "Model: $modelName  ·  wybór $mode","Moc NPU przy Load: "+request.ifEmpty { "nie dotyczy" },""+stats.text,Probe.summary(d),
        "Wartości — oznaczają brak odczytu. Bufory i sesja nie dowodzą wykonania.",
        "CPU procesu: $lastCpu% (100% = 1 rdzeń)  ·  RAM $memText",
        "Maksymalne ograniczenia: "+thermal(peak),
        "Prognoza 10 s: $head  ·  bateria $battery",temps,
        "Próbki do 120 ostatnich odczytów, czasy skumulowane", samples.joinToString("\n")
    ).joinToString("\n")
    private fun openReport() {
        val content=if(start==0L && lastReport.isNotBlank()) lastReport else report(Probe.data())
        android.app.AlertDialog.Builder(host).setTitle("Raport lokalny").setMessage(content)
            .setPositiveButton("Kopiuj") { _,_ ->
                val clip=host.getSystemService(Activity.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("Czacica",content))
            }.setNegativeButton("Zamknij",null).show()
    }
    init {
        val chat = host.findViewById<View>(R.id.rv_chat)
        val parent = chat.parent as LinearLayout
        parent.addView(box,parent.indexOfChild(chat),LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(dp(8),dp(4),dp(8),dp(4))
        })
        box.addView(actions)
        listOf(powerButton,reportButton).forEach { button ->
            button.setTextColor(0xff81e7d4.toInt())
            button.textSize=13f
            button.gravity=android.view.Gravity.CENTER
            button.minHeight=dp(44)
            button.background=GradientDrawable().apply { setColor(0xff1b3951.toInt()); cornerRadius=dp(10).toFloat() }
            actions.addView(button,LinearLayout.LayoutParams(0,-2,if(button===powerButton) 2f else 1f).apply { setMargins(dp(2),dp(2),dp(2),dp(2)) })
        }
        powerButton.setOnClickListener { selectPower() }
        refreshPower()
        box.addView(details)
        reportButton.text="Raport i próbki"
        reportButton.setOnClickListener { openReport() }
        details.addView(graph,LinearLayout.LayoutParams(-1,dp(26)))
        details.addView(scroll,LinearLayout.LayoutParams(-1,dp(102)))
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
    fun loading(device: String, model: String, powerKey:String) {
        request=powerKey
        refreshPower()
        mode = device
        modelName=model
        samples.clear(); lastReport=""; peak=0
        state="Ładowanie"; start=0L
        history.clear(); graph.invalidate()
        stats.text="Oczekiwanie na model"
        heading()
    }
    fun status(label: String) {
        state=label

        if(label=="Bez modelu") {
            request=""; refreshPower()
            mode="—"; start=0L
            stats.text="Model odłączony"; history.clear(); graph.invalidate()
        }
        heading()
    }
    fun begin() {
        generation++
        samples.clear(); lastReport=""
        Probe.reset(2)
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
        if(start==0L) return
        Probe.reset(3)
        peak=maxOf(peak,power.currentThermalStatus)
        stats.text=summary ?: "Przerwano · $chunks fragm."
        val snapshot=Probe.data()
        capture(snapshot)
        lastReport=report(snapshot)
        start=0L
        status(if(summary==null) "Przerwano" else "Wynik SDK")
    }
    private fun fmt(n: Double) = String.format(Locale.getDefault(),"%.1f",n)
    private fun thermal(n: Int) = listOf("bez ograniczeń","lekkie","umiarkowane","silne","krytyczne","awaryjne","wyłączenie").getOrNull(n) ?: "—"
    private val tick = object: Runnable {
        override fun run() {
            if(!visible) return
            val now=SystemClock.elapsedRealtime()
            val cpu=android.os.Process.getElapsedCpuTime()
            val use=(cpu-oldCpu)*100/(now-oldTime).coerceAtLeast(1L)
            oldTime=now; oldCpu=cpu
            val level=power.currentThermalStatus
            lastCpu=use.toString()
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
            memText=fmt((mem.totalMem-mem.availMem)/1073741824.0)+" / "+fmt(mem.totalMem/1073741824.0)+" GiB zajęte"
            val d=Probe.data()
            info.text=Probe.summary(d).substringBefore("\n")+"\nMoc przy Load: "+request.ifEmpty { "—" }+"  ·  HTP: "+PowerModes.reported(d)+"\n"+temps.substringBefore("\n")+"\n"+
                "CPU procesu $use%  ·  RAM $memText\n"+
                "Wykres: fragm./s  ·  szczyt: "+thermal(peak)+"  ·  prognoza 10 s: $head\n"+
                Probe.summary(d).substringAfter("\n")+"\n"+temps.substringAfter("\n")
            if(!busy && (start!=0L || now-lastSample>=4000)) {
                lastSample=now
                busy=true
                val id=generation
                worker.execute {
                    val result=runCatching { reader.sample() }.getOrDefault("Strefy niedostępne")
                    main.post {
                        temps=result
                        if(id==generation && start!=0L) capture(Probe.data())
                        busy=false
                    }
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
