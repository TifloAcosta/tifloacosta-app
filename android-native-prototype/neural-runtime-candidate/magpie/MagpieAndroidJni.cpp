// Isolated Android JNI boundary to the exact previously verified Magpie C ABI.
// No application registration, model download, or distribution is performed here.
#include <jni.h>
#include <atomic>
#include <cstdint>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

extern "C" {
struct TifloMagpieHandle;
using TifloMagpieCancel=bool (*)(void *);
TifloMagpieHandle *tiflo_magpie_create(const char *,const char *,const char *);
int tiflo_magpie_render(TifloMagpieHandle *,const char *,const char *,int,TifloMagpieCancel,void *,
                        const uint8_t **,size_t *,int *);
void tiflo_magpie_destroy(TifloMagpieHandle *);
}

namespace {
struct Deleter {
    void operator()(TifloMagpieHandle *p) const noexcept {
        if(p) tiflo_magpie_destroy(p);
    }
};
using Owner=std::unique_ptr<TifloMagpieHandle,Deleter>;
struct Entry {
    explicit Entry(Owner value):handle(std::move(value)) {}
    Owner handle;
    std::mutex session;
    bool closed=false;
};
std::mutex entries_lock;
std::unordered_map<jlong,std::shared_ptr<Entry>> entries;
jlong next_id=1;

std::shared_ptr<Entry> find(jlong id) {
    std::lock_guard<std::mutex> lock(entries_lock);
    auto it=entries.find(id);
    return it==entries.end()?nullptr:it->second;
}

// Use actual UTF-8 bytes from Kotlin, not JNI modified UTF-8 (which cannot
// represent all valid Unicode strings as the engine expects).
bool string_bytes(JNIEnv *env,jbyteArray input,size_t max,std::string &out) {
    if(!input)return false;
    jsize n=env->GetArrayLength(input);
    if(n<=0 || static_cast<size_t>(n)>max)return false;
    std::vector<jbyte> bytes(static_cast<size_t>(n));
    env->GetByteArrayRegion(input,0,n,bytes.data());
    if(env->ExceptionCheck())return false;
    out.assign(reinterpret_cast<const char *>(bytes.data()),bytes.size());
    return out.find('\0')==std::string::npos;
}

struct Cancellation {
    JNIEnv *origin;
    JavaVM *vm=nullptr;
    jobject callback=nullptr;
    jmethodID method=nullptr;
    std::atomic<bool> failed{false};
    explicit Cancellation(JNIEnv *env,jobject object):origin(env) {
        if(!object || env->GetJavaVM(&vm)!=JNI_OK)return;
        jclass cls=env->GetObjectClass(object);
        if(!cls)return;
        method=env->GetMethodID(cls,"isCancelled","()Z");
        env->DeleteLocalRef(cls);
        if(method)callback=env->NewGlobalRef(object);
    }
    ~Cancellation(){if(callback)origin->DeleteGlobalRef(callback);}
    bool valid() const {return vm && callback && method;}
    static bool check(void *raw) noexcept {
        auto &c=*static_cast<Cancellation *>(raw);
        if(c.failed.load())return true;
        JNIEnv *env=nullptr;
        bool attached=false;
        auto status=c.vm->GetEnv(reinterpret_cast<void **>(&env),JNI_VERSION_1_6);
        if(status==JNI_EDETACHED) {
#if defined(__ANDROID__)
            if(c.vm->AttachCurrentThread(&env,nullptr)!=JNI_OK){c.failed.store(true);return true;}
#else
            if(c.vm->AttachCurrentThread(reinterpret_cast<void **>(&env),nullptr)!=JNI_OK){c.failed.store(true);return true;}
#endif
            attached=true;
        } else if(status!=JNI_OK) {
            c.failed.store(true);return true;
        }
        // No callback exception may escape a native worker thread or publish PCM.
        jboolean stop=JNI_TRUE;
        if(!env->ExceptionCheck())stop=env->CallBooleanMethod(c.callback,c.method);
        if(env->ExceptionCheck()){
            env->ExceptionClear();
            c.failed.store(true);
            stop=JNI_TRUE;
        }
        if(attached)c.vm->DetachCurrentThread();
        return stop==JNI_TRUE || c.failed.load();
    }
};
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tifloacosta_nativeprototype_ReaderNeuralMagpieNative_createNative(
    JNIEnv *env,jobject,jbyteArray model,jbyteArray codec,jbyteArray tokenizer) {
    try {
        std::string m,c,t;
        if(!string_bytes(env,model,4096,m)||!string_bytes(env,codec,4096,c)||
           !string_bytes(env,tokenizer,4096,t))return 0;
        Owner raw(tiflo_magpie_create(m.c_str(),c.c_str(),t.c_str()));
        if(!raw)return 0;
        auto entry=std::make_shared<Entry>(std::move(raw));
        std::lock_guard<std::mutex> lock(entries_lock);
        if(next_id==std::numeric_limits<jlong>::max())return 0;
        jlong id=next_id++;
        entries.emplace(id,std::move(entry));
        return id;
    } catch(...) {return 0;}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_tifloacosta_nativeprototype_ReaderNeuralMagpieNative_renderNative(
    JNIEnv *env,jobject,jlong id,jbyteArray text,jbyteArray language,jint speaker,jobject callback) {
    try {
        std::string t,l;
        if(!string_bytes(env,text,1024,t)||!string_bytes(env,language,32,l)||speaker<0||speaker>4)return nullptr;
        auto entry=find(id);
        if(!entry)return nullptr;
        std::unique_lock<std::mutex> lock(entry->session,std::try_to_lock);
        if(!lock.owns_lock()||entry->closed||!entry->handle)return nullptr;
        Cancellation cancel(env,callback);
        if(!cancel.valid()||env->ExceptionCheck()||Cancellation::check(&cancel))return nullptr;
        const uint8_t *pcm=nullptr;
        size_t bytes=0;
        int rate=0;
        if(!tiflo_magpie_render(entry->handle.get(),t.c_str(),l.c_str(),speaker,Cancellation::check,&cancel,&pcm,&bytes,&rate)
           || cancel.failed.load() || Cancellation::check(&cancel) || !pcm ||
           rate!=22050 || bytes==0 || bytes%2 || bytes>static_cast<size_t>(22050)*30*2)return nullptr;
        // The returned native memory is borrowed only while this session is locked.
        // Transfer one bounded packet: rate in LE uint32, then the original PCM16LE.
        jbyte header[4];
        for(unsigned i=0;i<4;i++)header[i]=static_cast<jbyte>((static_cast<uint32_t>(rate)>>(8*i))&255U);
        jbyteArray result=env->NewByteArray(static_cast<jsize>(bytes+4));
        if(!result)return nullptr;
        env->SetByteArrayRegion(result,0,4,header);
        if(env->ExceptionCheck())return nullptr;
        env->SetByteArrayRegion(result,4,static_cast<jsize>(bytes),reinterpret_cast<const jbyte *>(pcm));
        if(env->ExceptionCheck()||Cancellation::check(&cancel))return nullptr;
        return result;
    } catch(...) {return nullptr;}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tifloacosta_nativeprototype_ReaderNeuralMagpieNative_closeNative(
    JNIEnv *,jobject,jlong id) {
    try {
        auto entry=find(id);
        if(!entry)return JNI_FALSE;
        std::unique_lock<std::mutex> lock(entry->session,std::try_to_lock);
        if(!lock.owns_lock()||entry->closed)return JNI_FALSE;
        {
            std::lock_guard<std::mutex> guard(entries_lock);
            auto it=entries.find(id);
            if(it==entries.end()||it->second!=entry)return JNI_FALSE;
            entry->closed=true;
            entries.erase(it);
        }
        entry->handle.reset();
        return JNI_TRUE;
    } catch(...) {return JNI_FALSE;}
}
