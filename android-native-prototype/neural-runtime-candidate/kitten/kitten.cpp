// Included only in the isolated Kitten diagnostic, after g2p.cpp.
namespace {
struct Kitten {
  Dll dll;
  const OrtApi *a=loadApi(dll.handle);
  std::unique_ptr<OrtEnv,decltype(OrtApi::ReleaseEnv)> env{nullptr,a->ReleaseEnv};
  std::unique_ptr<OrtSessionOptions,decltype(OrtApi::ReleaseSessionOptions)> options{nullptr,a->ReleaseSessionOptions};
  std::unique_ptr<OrtSession,decltype(OrtApi::ReleaseSession)> session{nullptr,a->ReleaseSession};
  std::unique_ptr<OrtMemoryInfo,decltype(OrtApi::ReleaseMemoryInfo)> memory{nullptr,a->ReleaseMemoryInfo};
  explicit Kitten(const std::string &path){
    OrtEnv *e=nullptr;checked(a,a->CreateEnv(ORT_LOGGING_LEVEL_WARNING,"kitten-pico-es",&e));env.reset(e);
    OrtSessionOptions *o=nullptr;checked(a,a->CreateSessionOptions(&o));options.reset(o);
    checked(a,a->SetIntraOpNumThreads(o,2));checked(a,a->SetInterOpNumThreads(o,1));
    OrtSession *s=nullptr;checked(a,a->CreateSession(e,path.c_str(),o,&s));session.reset(s);
    OrtMemoryInfo *m=nullptr;checked(a,a->CreateCpuMemoryInfo(OrtArenaAllocator,OrtMemTypeDefault,&m));memory.reset(m);
  }
  Value tensor(void *data,size_t bytes,const int64_t *dims,size_t rank,ONNXTensorElementDataType type){
    OrtValue *raw=nullptr;checked(a,a->CreateTensorWithDataAsOrtValue(memory.get(),data,bytes,dims,rank,type,&raw));
    return Value(raw,a->ReleaseValue);
  }
  std::vector<float> render(std::vector<int64_t> &ids,std::vector<float> &style){
    if(ids.size()<3||ids.size()>352||ids.front()!=0||ids.back()!=0||style.size()!=256)throw std::runtime_error("Invalid Kitten input shape");
    for(auto v:ids)if(v<0)throw std::runtime_error("Invalid token");
    for(auto v:style)if(!std::isfinite(v))throw std::runtime_error("Invalid style");
    float speed=1.0f;
    const int64_t idShape[]={1,static_cast<int64_t>(ids.size())},styleShape[]={1,256},speedShape[]={1};
    auto i=tensor(ids.data(),ids.size()*sizeof(int64_t),idShape,2,ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
    auto s=tensor(style.data(),style.size()*sizeof(float),styleShape,2,ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT);
    auto p=tensor(&speed,sizeof(float),speedShape,1,ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT);
    const char *names[]={"input_ids","style","speed"},*outputName="waveform";
    const OrtValue *inputs[]={i.get(),s.get(),p.get()};
    OrtValue *raw=nullptr;checked(a,a->Run(session.get(),nullptr,names,inputs,3,&outputName,1,&raw));
    Value out(raw,a->ReleaseValue);
    OrtTensorTypeAndShapeInfo *shapeRaw=nullptr;checked(a,a->GetTensorTypeAndShape(out.get(),&shapeRaw));
    Shape shape(shapeRaw,a->ReleaseTensorTypeAndShapeInfo);
    size_t frames=0,rank=0;ONNXTensorElementDataType type;
    checked(a,a->GetTensorElementType(shape.get(),&type));checked(a,a->GetTensorShapeElementCount(shape.get(),&frames));
    checked(a,a->GetDimensionsCount(shape.get(),&rank));
    if(type!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT||frames==0||frames>720000||rank==0||rank>3)throw std::runtime_error("Invalid waveform type/shape");
    std::vector<int64_t> dims(rank);checked(a,a->GetDimensions(shape.get(),dims.data(),rank));
    size_t varying=0;for(auto d:dims){if(d<=0)throw std::runtime_error("Invalid waveform dimension");if(d>1)varying++;}
    if(varying>1)throw std::runtime_error("Expected mono waveform");
    float *samples=nullptr;checked(a,a->GetTensorMutableData(out.get(),reinterpret_cast<void**>(&samples)));
    for(size_t j=0;j<frames;j++)if(!std::isfinite(samples[j]))throw std::runtime_error("Nonfinite waveform");
    return std::vector<float>(samples,samples+frames);
  }
};
}
extern "C" JNIEXPORT jlong JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralKittenNative_openNative(JNIEnv *e,jobject,jstring path){
  const char *p=e->GetStringUTFChars(path,nullptr);if(!p)return 0;
  std::string file(p);e->ReleaseStringUTFChars(path,p);
  try{return reinterpret_cast<jlong>(new Kitten(file));}
  catch(const std::exception &error){fail(e,error.what());return 0;}
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralKittenNative_renderNative(JNIEnv *e,jobject,jlong handle,jlongArray ids,jfloatArray style){
  try{
    if(!handle||!ids||!style)throw std::runtime_error("Missing Kitten input");
    jsize n=e->GetArrayLength(ids);
    if(n<3||n>352||e->GetArrayLength(style)!=256)throw std::runtime_error("Invalid Kitten input");
    std::vector<jlong> source(n);std::vector<float> embedding(256);
    e->GetLongArrayRegion(ids,0,n,source.data());e->GetFloatArrayRegion(style,0,256,embedding.data());
    if(e->ExceptionCheck())return nullptr;
    std::vector<int64_t> tokens(source.begin(),source.end());
    auto wave=reinterpret_cast<Kitten*>(handle)->render(tokens,embedding);
    auto result=e->NewFloatArray(static_cast<jsize>(wave.size()));
    if(result)e->SetFloatArrayRegion(result,0,static_cast<jsize>(wave.size()),wave.data());
    return result;
  }catch(const std::exception &error){fail(e,error.what());return nullptr;}
}
extern "C" JNIEXPORT void JNICALL Java_com_tifloacosta_nativeprototype_ReaderNeuralKittenNative_closeNative(JNIEnv*,jobject,jlong handle){delete reinterpret_cast<Kitten*>(handle);}
