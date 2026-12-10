#include <jni.h>
#include <dlfcn.h>
#include <onnxruntime_c_api.h>
#include <cmath>
#include <cstdint>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
namespace {
struct Dll {
  void *handle=dlopen("libonnxruntime.so",RTLD_NOW|RTLD_LOCAL);
  Dll(){if(!handle)throw std::runtime_error("Cannot load packaged ONNX Runtime");}
  ~Dll(){dlclose(handle);}
};
const OrtApi *loadApi(void *handle){
  auto get=reinterpret_cast<decltype(&OrtGetApiBase)>(dlsym(handle,"OrtGetApiBase"));
  if(!get)throw std::runtime_error("Missing OrtGetApiBase");
  const auto *base=get();
  if(std::string(base->GetVersionString())!="1.28.2")throw std::runtime_error("Unexpected ORT runtime version");
  const auto *api=base->GetApi(ORT_API_VERSION);
  if(!api)throw std::runtime_error("ORT API not available");
  return api;
}
void checked(const OrtApi *a,OrtStatus *s){
  if(!s)return;
  std::string message(a->GetErrorMessage(s));a->ReleaseStatus(s);
  throw std::runtime_error(message);
}
template<class T> struct Deleter {
  void (*release)(T*) noexcept;
  void operator()(T *p)const noexcept {if(p)release(p);}
};
// ORT release functions use C calling conventions and may omit noexcept
// depending on the exact shipped header. Use decltype of actual members.
using Value=std::unique_ptr<OrtValue,decltype(OrtApi::ReleaseValue)>;
using Shape=std::unique_ptr<OrtTensorTypeAndShapeInfo,decltype(OrtApi::ReleaseTensorTypeAndShapeInfo)>;
struct Frontend {
  Dll dll;
  const OrtApi *a=loadApi(dll.handle);
  std::unique_ptr<OrtEnv,decltype(OrtApi::ReleaseEnv)> env{nullptr,a->ReleaseEnv};
  std::unique_ptr<OrtSessionOptions,decltype(OrtApi::ReleaseSessionOptions)> options{nullptr,a->ReleaseSessionOptions};
  std::unique_ptr<OrtSession,decltype(OrtApi::ReleaseSession)> encoder{nullptr,a->ReleaseSession};
  std::unique_ptr<OrtSession,decltype(OrtApi::ReleaseSession)> decoder{nullptr,a->ReleaseSession};
  std::unique_ptr<OrtMemoryInfo,decltype(OrtApi::ReleaseMemoryInfo)> memory{nullptr,a->ReleaseMemoryInfo};
  Frontend(const std::string &root){
    OrtEnv *e=nullptr;checked(a,a->CreateEnv(ORT_LOGGING_LEVEL_WARNING,"local-g2p",&e));env.reset(e);
    OrtSessionOptions *o=nullptr;checked(a,a->CreateSessionOptions(&o));options.reset(o);
    checked(a,a->SetIntraOpNumThreads(o,2));checked(a,a->SetInterOpNumThreads(o,1));
    OrtSession *enc=nullptr;checked(a,a->CreateSession(e,(root+"/g2p_encoder_int8.onnx").c_str(),o,&enc));encoder.reset(enc);
    OrtSession *dec=nullptr;checked(a,a->CreateSession(e,(root+"/g2p_decoder_int8.onnx").c_str(),o,&dec));decoder.reset(dec);
    OrtMemoryInfo *m=nullptr;checked(a,a->CreateCpuMemoryInfo(OrtArenaAllocator,OrtMemTypeDefault,&m));memory.reset(m);
  }
  Value tensor(void *data,size_t bytes,int64_t count,ONNXTensorElementDataType type){
    int64_t dims[]={1,count};OrtValue *raw=nullptr;
    checked(a,a->CreateTensorWithDataAsOrtValue(memory.get(),data,bytes,dims,2,type,&raw));
    return Value(raw,a->ReleaseValue);
  }
  Value run(OrtSession *s,const char *const *names,const OrtValue *const *inputs,size_t count){
    OrtAllocator *allocator=nullptr;checked(a,a->GetAllocatorWithDefaultOptions(&allocator));
    char *name=nullptr;checked(a,a->SessionGetOutputName(s,0,allocator,&name));
    std::string outputName(name);checked(a,a->AllocatorFree(allocator,name));
    const char *output=outputName.c_str();OrtValue *raw=nullptr;
    checked(a,a->Run(s,nullptr,names,inputs,count,&output,1,&raw));
    return Value(raw,a->ReleaseValue);
  }
  std::vector<int64_t> infer(std::vector<int64_t> ids){
    if(ids.size()<2||ids.size()>256||ids.back()!=2)throw std::runtime_error("Invalid token sequence");
    std::vector<float> mask(ids.size(),1.0f);
    auto input=tensor(ids.data(),ids.size()*sizeof(int64_t),ids.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
    auto m=tensor(mask.data(),mask.size()*sizeof(float),mask.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT);
    const char *encNames[]={"src_ids","src_mask"};const OrtValue *encInputs[]={input.get(),m.get()};
    auto encoded=run(encoder.get(),encNames,encInputs,2);
    std::vector<int64_t> output{1};
    for(int step=0;step<48;step++){
      auto prefix=tensor(output.data(),output.size()*sizeof(int64_t),output.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
      const char *names[]={"tgt_ids","memory","src_mask"};const OrtValue *inputs[]={prefix.get(),encoded.get(),m.get()};
      auto logits=run(decoder.get(),names,inputs,3);
      OrtTensorTypeAndShapeInfo *raw=nullptr;checked(a,a->GetTensorTypeAndShape(logits.get(),&raw));
      Shape shape(raw,a->ReleaseTensorTypeAndShapeInfo);
      size_t rank=0;checked(a,a->GetDimensionsCount(shape.get(),&rank));
      if(rank!=3)throw std::runtime_error("Unexpected logits rank");
      int64_t dims[3];checked(a,a->GetDimensions(shape.get(),dims,3));
      ONNXTensorElementDataType type;checked(a,a->GetTensorElementType(shape.get(),&type));
      if(type!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT||dims[0]!=1||dims[1]!=(int64_t)output.size()||dims[2]<=0||dims[2]>100000)throw std::runtime_error("Unexpected logits shape/type");
      float *values=nullptr;checked(a,a->GetTensorMutableData(logits.get(),reinterpret_cast<void**>(&values)));
      size_t start=(output.size()-1)*dims[2];int64_t best=0;
      for(int64_t i=0;i<dims[2];i++){
        if(!std::isfinite(values[start+i]))throw std::runtime_error("Nonfinite logits");
        if(values[start+i]>values[start+best])best=i;
      }
      if(best==2){output.erase(output.begin());return output;}
      if(best==0||best==1)throw std::runtime_error("Unexpected special token");
      output.push_back(best);
    }
    throw std::runtime_error("No end token");
  }
};
void fail(JNIEnv *e,const char *message){
  if(!e->ExceptionCheck())e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),message);
}
}
extern "C" JNIEXPORT jlong JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralNativeG2P_openNative(JNIEnv *e,jobject,jstring path){
  const char *p=e->GetStringUTFChars(path,nullptr);if(!p)return 0;
  std::string root(p);e->ReleaseStringUTFChars(path,p);
  try{return reinterpret_cast<jlong>(new Frontend(root));}
  catch(const std::exception &error){fail(e,error.what());return 0;}
}
extern "C" JNIEXPORT jlongArray JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralNativeG2P_inferNative(JNIEnv *e,jobject,jlong handle,jlongArray input){
  try{
    if(!handle||!input)throw std::runtime_error("Invalid frontend");
    jsize size=e->GetArrayLength(input);if(size<2||size>256)throw std::runtime_error("Invalid input size");
    std::vector<jlong> source(size);e->GetLongArrayRegion(input,0,size,source.data());if(e->ExceptionCheck())return nullptr;
    std::vector<int64_t> ids(source.begin(),source.end());
    auto tokens=reinterpret_cast<Frontend*>(handle)->infer(std::move(ids));
    std::vector<jlong> output(tokens.begin(),tokens.end());
    auto result=e->NewLongArray(output.size());if(!result)return nullptr;
    e->SetLongArrayRegion(result,0,output.size(),output.data());return result;
  }catch(const std::exception &error){fail(e,error.what());return nullptr;}
}
extern "C" JNIEXPORT void JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralNativeG2P_closeNative(JNIEnv*,jobject,jlong handle){delete reinterpret_cast<Frontend*>(handle);}
