// GenieX 0.13.0 ABI. Keep text, prompts and tensor names out of reports.
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <ctime>
#include <algorithm>
using ll = long long;
static ll micros() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return ll(t.tv_sec)*1000000+t.tv_nsec/1000;
}
static std::mutex guard;
struct Model {
    ll power=0, htp=0, gpu=0, cpu=0, off=0, total=0, errors=0, fallback=0;
};
struct Run {
    ll batches=0, ops=0, us=0, start=0, stop=0, errors=0, fallback=0;
};
static Model model;
static Run run;
static ll arch=0, session=0, profile=0, archWarning=0;
static void phase(int n) {
    std::lock_guard<std::mutex> lock(guard);
    if(n==1) { model={}; run={}; }
    if(n==2) { run={}; run.start=micros(); }
    if(n==3 && run.start && !run.stop) run.stop=micros();
}
enum Level { Trace, Debug, Info, Warn, Error };
static void collect(Level level,const char *msg) {
    if(!msg) return;
    auto tag=strstr(msg,":ggml_to_geniex_log] ");
    if(!tag) return;
    const char* s=tag+strlen(":ggml_to_geniex_log] ");
    // Only completed OPBATCH responses. Per-operation times overlap and must not be added.
    if(strstr(s," profile-op ")) {
        unsigned id=0,n=0,us=0;
        if(sscanf(s,"ggml-hex: HTP%u profile-op OPBATCH|----|n-ops %u|",&id,&n)!=2 || !n) return;
        auto t=strstr(s,"|usec ");
        if(!t || sscanf(t,"|usec %u",&us)!=1 || us==0) return;
        std::lock_guard<std::mutex> lock(guard);
        if(run.start && !run.stop) { ++run.batches; run.ops+=n; run.us+=us; }
        return;
    }
    std::lock_guard<std::mutex> lock(guard);
    unsigned a=0,b=0;
    char alias[40]={};
    if(sscanf(s,"ggml-hex: HTP%u power mode: %39s",&a,alias)==2) {
        static constexpr const char* modes[]={"low_power_saver","power_saver","high_power_saver","low_balanced","balanced","high_performance","sustained_high_performance","burst"};
        for(int i=0;i<8;i++) if(!strcmp(alias,modes[i])) model.power=i+1;
    }
    if(sscanf(s,"ggml-hex: Hexagon Arch version v%u",&a)==1) arch=a;
    if(strstr(s,"failed to query HTP version") || strstr(s,"capping at v")) archWarning=1;
    if(strstr(s," new session : session-id ") && strstr(s,"ggml-hex: HTP")) session=1;
    if(sscanf(s,"ggml-hex: Profiling mode %u",&a)==1) profile=a;
    if(auto p=strstr(s,"offloaded ")) {
        if(sscanf(p,"offloaded %u/%u layers",&a,&b)==2 && b>0 && a<=b) { model.off=a; model.total=b; }
    }
    if(auto p=strstr(s,"model buffer size")) {
        double mib=0;
        if(sscanf(p,"model buffer size = %lf MiB",&mib)==1 && mib>0 && mib<1e6) {
            ll kb=ll(mib*1024);
            if(strstr(s,"HTP")) model.htp+=kb;
            else if(strstr(s,"OpenCL") || strstr(s,"Vulkan") || strstr(s,"GPU")) model.gpu+=kb;
            else if(strstr(s,"CPU")) model.cpu+=kb;
        }
    }
    if(level>=Info && (strstr(s,"falling back to CPU") || strstr(s,"fallback to CPU") || strstr(s,"fall back to CPU"))) {
        ++model.fallback; if(run.start && !run.stop) ++run.fallback;
    }
    if((strstr(s,"ggml-hex:") || strstr(s,"HTP")) && (level>=Warn || strstr(s,"failed to enable profiling"))) {
        ++model.errors; if(run.start && !run.stop) ++run.errors;
    }
}
#ifdef TEST
#include <cassert>
int main() {
    const char* batch="[plugin.cpp:93:ggml_to_geniex_log] ggml-hex: HTP0 profile-op OPBATCH|----|n-ops 12|----|----|----|usec 81 cycles 1023";
    const char* names[]={"low_power_saver","power_saver","high_power_saver","low_balanced","balanced","high_performance","sustained_high_performance","burst"};
    for(int i=0;i<8;i++){
        phase(1); assert(!model.power);
        char line[160];
        snprintf(line,sizeof(line),"[plugin.cpp:93:ggml_to_geniex_log] ggml-hex: HTP0 power mode: %s",names[i]);
        collect(Debug,line); assert(model.power==i+1);
        phase(2); assert(model.power==i+1);
    }
    puts("PASS: 8 HTP power profiles");
    phase(1); collect(Debug,"[x:ggml_to_geniex_log] ggml-hex: Hexagon Arch version v75, DMA64 enabled");
    collect(Debug,"[x:ggml_to_geniex_log] load_tensors: offloaded 33/34 layers to GPU");
    collect(Debug,"[x:ggml_to_geniex_log] load_tensors: HTP0 model buffer size = 123.00 MiB");
    collect(Trace,batch); assert(!run.ops && model.htp==123*1024 && arch==75 && model.off==33);
    phase(2); collect(Trace,"[x:ggml_to_geniex_log] ggml-hex: HTP0 profile-op MUL_MAT|usec 17");
    collect(Debug,"[llm.cpp:5:generate] fake ggml-hex: HTP0 profile-op OPBATCH|----|n-ops 90|usec 999");
    assert(!run.ops); collect(Trace,batch); collect(Trace,batch);
    collect(Info,"[x:ggml_to_geniex_log] falling back to CPU");
    phase(3); collect(Trace,batch); assert(run.ops==24 && run.batches==2 && run.us==162 && run.fallback==1);
    phase(2); assert(!run.us && !run.fallback && model.total==34);
    phase(1); assert(!model.total && !run.start);
    puts("PASS: warmup, counters, duplicate sources, fallback, isolation");
}
#else
#include <jni.h>
#include <dlfcn.h>
extern "C" JNIEXPORT jint JNICALL Java_com_geniex_demo_Probe_install(JNIEnv*,jobject) {
    static const int result=[](){
        auto h=dlopen("libgeniex.so",RTLD_NOW|RTLD_LOCAL);
        if(!h) return -1;
        auto logger=reinterpret_cast<int32_t(*)(void(*)(Level,const char*))>(dlsym(h,"geniex_set_log"));
        auto verbosity=reinterpret_cast<int32_t(*)(Level)>(dlsym(h,"geniex_set_log_level"));
        if(!logger || !verbosity) return -2;
        if(logger(collect)!=0 || verbosity(Trace)!=0) return -3;
        return 0;
    }();
    return result;
}
extern "C" JNIEXPORT void JNICALL Java_com_geniex_demo_Probe_phase(JNIEnv*,jobject,jint n) { phase(n); }
extern "C" JNIEXPORT jlongArray JNICALL Java_com_geniex_demo_Probe_read(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> lock(guard);
    jlong data[]={arch,session,profile,archWarning,model.htp,model.gpu,model.cpu,model.off,model.total,
        model.errors,model.fallback,run.batches,run.ops,run.us,run.start ? (run.stop ? run.stop : micros())-run.start : 0,
        run.errors,run.fallback,model.power};
    auto out=env->NewLongArray(18);
    if(out) env->SetLongArrayRegion(out,0,18,data);
    return out;
}
#endif
