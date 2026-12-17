package com.geniex.demo

import android.os.Build
import android.os.Debug
import android.system.Os
import java.io.File
import java.util.Locale

object PowerModes {
    val keys = arrayOf("low_power_saver","power_saver","high_power_saver","low_balanced","balanced","high_performance","sustained_high_performance","burst")
    val labels = arrayOf("Minimalny pobór", "Oszczędny", "Oszczędny plus", "Lekko zrównoważony", "Zrównoważony", "Wysoka wydajność", "Stała wysoka wydajność", "Maksymalny")
    private fun prefs(c:android.content.Context) = c.getSharedPreferences("power",0)
    fun selected(c:android.content.Context):String = prefs(c).getString("npu","balanced")?.takeIf { it in keys } ?: "balanced"
    fun save(c:android.content.Context, i:Int) = prefs(c).edit().putString("npu",keys[i]).apply()
    fun label(key:String) = labels.getOrNull(keys.indexOf(key)) ?: "—"
    fun reported(d:LongArray) = keys.getOrNull(d[17].toInt()-1) ?: "brak odczytu"
}

object Probe {
    private external fun install(): Int
    private external fun phase(n: Int)
    private external fun read(): LongArray
    private var code = -9
    private var requested = false
    fun prepare() {
        requested = runCatching { Os.setenv("GGML_HEXAGON_PROFILE","1",true); true }.getOrDefault(false)
    }
    fun attach() {
        code = runCatching { System.loadLibrary("czprobe"); install() }.getOrDefault(-4)
    }
    fun reset(n:Int) { if(code==0) runCatching { phase(n) } }
    fun data():LongArray = runCatching { if(code==0) read() else LongArray(18) }.getOrDefault(LongArray(18))
    private fun decimal(x:Double) = String.format(Locale.US,"%.1f",x)
    fun summary(d:LongArray):String {
        val arch=if(d[0]>0 && d[3]==0L) "v"+d[0] else "nieustalona"
        val layers=if(d[8]>0) ""+d[7]+"/"+d[8] else "—"
        val ratio=if(d[14]>0 && d[13]>0) decimal(100.0*d[13]/d[14])+"%" else "—"
        val result=when {
            code!=0 -> "Brak kanału SDK ($code)"
            d[11]>0 && d[16]>0 -> "HTP i komunikat o przejściu na CPU"
            d[11]>0 -> "HTP wykonał operacje"
            d[16]>0 -> "Komunikat o przejściu na CPU"
            d[15]>0 -> "Problem HTP bez potwierdzenia wykonania"
            else -> "Wykonanie HTP niepotwierdzone"
        }
        fun mb(i:Int)=if(d[i]>0) decimal(d[i]/1024.0) else "—"
        return "$result  ·  Hexagon $arch\n"+
          "Profil sesji HTP w logu: "+PowerModes.reported(d)+"\n"+
          "HTP: "+d[11]+" partii / "+d[12]+" operacji  ·  "+decimal(d[13]/1000.0)+" ms\n"+
          "Σ czasu partii / czas odpowiedzi: $ratio (może przekroczyć 100%)\n"+
          "Sesja HTP w procesie: "+(if(d[1]>0)"tak" else "—")+"  ·  warstwy poza CPU: $layers\n"+
          "Bufory modelu MiB  ·  HTP "+mb(4)+"  GPU "+mb(5)+"  CPU "+mb(6)+"\n"+
          "Profilowanie włączone w konfiguracji: $requested  ·  tryb w logu: "+d[2]+"  ·  kanał SDK: $code\n"+
          "Ostrzeżenia HTP / fallback CPU od ładowania: "+d[9]+" / "+d[10]+
          "  ·  w odpowiedzi: "+d[15]+" / "+d[16]
    }
}

class Readings {
    private fun File.value()=runCatching { readText().trim().take(80) }.getOrNull()
    private val zones by lazy {
        File("/sys/class/thermal").listFiles().orEmpty().filter { it.name.startsWith("thermal_zone") }.mapNotNull { dir ->
            val label=File(dir,"type").value()?.replace(Regex("[^a-zA-Z0-9._-]"),"_") ?: return@mapNotNull null
            label to File(dir,"temp")
        }.sortedBy { if(Regex("npu|htp|cdsp|hexagon",RegexOption.IGNORE_CASE).containsMatchIn(it.first)) 0 else 1 }
    }
    private val npu=Regex("(^|[._-])(npu|htp|hexagon)[0-9]*([._-]|$)",RegexOption.IGNORE_CASE)
    private val units by lazy {
        File("/sys/class/devfreq").listFiles().orEmpty().filter { npu.containsMatchIn(it.name) }
    }
    private fun percent(file:File):String? {
        val raw=file.value() ?: return null
        val match=Regex("""^(\d{1,3})\s*%$""").matchEntire(raw) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 0..100 }?.let { "$it%" }
    }
    fun sample():String {
        val gpu=percent(File("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")) ?: "—"
        val load=units.mapNotNull { d -> percent(File(d,"load"))?.let { d.name+" "+it } }.joinToString().ifEmpty { "—" }
        val readings=zones.mapNotNull { (name,file) ->
            val mc=file.value()?.toIntOrNull()?.takeIf { it in 1000..140000 } ?: return@mapNotNull null
            name to String.format(Locale.US,"%.1f°C",mc/1000.0)
        }
        val direct=readings.filter { npu.containsMatchIn(it.first) }.joinToString { it.first+" "+it.second }.ifEmpty { "—" }
        val others=readings.filterNot { npu.containsMatchIn(it.first) }.joinToString("  ") { it.first+" "+it.second }.ifEmpty { "strefy niedostępne" }
        val rss=File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmRSS:") }?.substringAfter(":")?.trim() } ?: "—"
        return "NPU odczyt systemowy: $load  ·  temperatura: $direct  ·  GPU: $gpu\n"+
            "RAM procesu RSS: $rss  ·  sterta natywna: "+Debug.getNativeHeapAllocatedSize()/1048576+" MiB\n"+others
    }
}
