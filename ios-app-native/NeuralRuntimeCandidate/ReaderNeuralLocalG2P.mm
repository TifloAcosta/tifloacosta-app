#import "ReaderNeuralLocalG2P.h"
#import <Foundation/Foundation.h>
@import onnxruntime;
#include <cmath>
#include <cstdint>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
namespace {
const OrtApi *api() { const auto *base=OrtGetApiBase(); if(std::string(base->GetVersionString())!="1.28.2")throw std::runtime_error("Unexpected ORT version"); return base->GetApi(ORT_API_VERSION); }
void checked(OrtStatus *s) {
  if (!s) return;
  std::string message(api()->GetErrorMessage(s));
  api()->ReleaseStatus(s);
  throw std::runtime_error(message);
}
template<class T, void (*Release)(T*)> using G2pOrtOwned=std::unique_ptr<T,decltype(Release)>;
void dropEnv(OrtEnv *p){api()->ReleaseEnv(p);}
void dropOptions(OrtSessionOptions *p){api()->ReleaseSessionOptions(p);}
void dropSession(OrtSession *p){api()->ReleaseSession(p);}
void dropValue(OrtValue *p){api()->ReleaseValue(p);}
void dropMemory(OrtMemoryInfo *p){api()->ReleaseMemoryInfo(p);}
void dropShape(OrtTensorTypeAndShapeInfo *p){api()->ReleaseTensorTypeAndShapeInfo(p);}
using Value=G2pOrtOwned<OrtValue,dropValue>;
Value tensor(OrtMemoryInfo *memory,void *data,size_t bytes,int64_t count,ONNXTensorElementDataType type){
  int64_t shape[]={1,count}; OrtValue *raw=nullptr;
  checked(api()->CreateTensorWithDataAsOrtValue(memory,data,bytes,shape,2,type,&raw));
  return Value(raw,dropValue);
}
Value run(OrtSession *session,const char *const *names,const OrtValue *const *inputs,size_t count){
  OrtAllocator *allocator=nullptr; checked(api()->GetAllocatorWithDefaultOptions(&allocator));
  char *rawName=nullptr; checked(api()->SessionGetOutputName(session,0,allocator,&rawName));
  std::string outputName(rawName); checked(api()->AllocatorFree(allocator,rawName));
  const char *name=outputName.c_str(); OrtValue *output=nullptr;
  checked(api()->Run(session,nullptr,names,inputs,count,&name,1,&output));
  return Value(output,dropValue);
}
NSString *phonemes(NSString *word,NSString *lang,NSDictionary *src,NSDictionary *dst,
                   OrtSession *encoder,OrtSession *decoder,OrtMemoryInfo *memory){
  NSMutableString *tag=[NSMutableString stringWithFormat:@"<%@>",lang];
  NSNumber *language=src[tag]; if(!language)throw std::runtime_error("Missing language token");
  std::vector<int64_t> ids{language.longLongValue};
  NSString *normalized=[[word lowercaseString] precomposedStringWithCanonicalMapping];
  NSData *scalars=[normalized dataUsingEncoding:NSUTF32LittleEndianStringEncoding];
  const uint8_t *raw=(const uint8_t*)scalars.bytes;
  if(scalars.length%4)throw std::runtime_error("Invalid scalars");
  for(NSUInteger i=0;i<scalars.length;i+=4){
    NSString *ch=[[NSString alloc] initWithBytes:raw+i length:4 encoding:NSUTF32LittleEndianStringEncoding];
    NSNumber *token=src[ch];
    if(token){ids.push_back(token.longLongValue);continue;}
    NSData *utf8=[ch dataUsingEncoding:NSUTF8StringEncoding];
    const uint8_t *bytes=(const uint8_t*)utf8.bytes;
    for(NSUInteger j=0;j<utf8.length;j++){
      NSNumber *fallback=src[[NSString stringWithFormat:@"<byte_%02x>",bytes[j]]];
      if(!fallback)throw std::runtime_error("Missing byte token");
      ids.push_back(fallback.longLongValue);
    }
  }
  ids.push_back(2);
  std::vector<float> mask(ids.size(),1.0f);
  auto input=tensor(memory,ids.data(),ids.size()*sizeof(int64_t),ids.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
  auto m=tensor(memory,mask.data(),mask.size()*sizeof(float),mask.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT);
  const char *encNames[]={"src_ids","src_mask"};
  const OrtValue *encInputs[]={input.get(),m.get()};
  auto encoded=run(encoder,encNames,encInputs,2);
  std::vector<int64_t> output{1};
  for(int step=0;step<48;step++){
    auto prefix=tensor(memory,output.data(),output.size()*sizeof(int64_t),output.size(),ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
    const char *names[]={"tgt_ids","memory","src_mask"};
    const OrtValue *inputs[]={prefix.get(),encoded.get(),m.get()};
    auto logits=run(decoder,names,inputs,3);
    OrtTensorTypeAndShapeInfo *rawShape=nullptr;
    checked(api()->GetTensorTypeAndShape(logits.get(),&rawShape));
    G2pOrtOwned<OrtTensorTypeAndShapeInfo,dropShape> shape(rawShape,dropShape);
    size_t rank=0; checked(api()->GetDimensionsCount(shape.get(),&rank));
    if(rank!=3)throw std::runtime_error("Unexpected decoder rank");
    int64_t dims[3];checked(api()->GetDimensions(shape.get(),dims,3));
    ONNXTensorElementDataType type;checked(api()->GetTensorElementType(shape.get(),&type));
    if(type!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT||dims[0]!=1||dims[1]!=(int64_t)output.size()||dims[2]<=0||dims[2]>100000)throw std::runtime_error("Unexpected logits shape/type");
    float *values=nullptr;checked(api()->GetTensorMutableData(logits.get(),reinterpret_cast<void**>(&values)));
    size_t start=(output.size()-1)*dims[2];int64_t best=0;
    for(int64_t i=0;i<dims[2];i++){
      if(!std::isfinite(values[start+i]))throw std::runtime_error("Nonfinite logits");
      if(values[start+i]>values[start+best])best=i;
    }
    if(best==2){
      NSMutableString *answer=[NSMutableString string];
      for(size_t i=1;i<output.size();i++){
        NSString *part=dst[@(output[i])];
        if(!part)throw std::runtime_error("Unknown phoneme token");
        [answer appendString:part];
      }
      if(!answer.length)throw std::runtime_error("Empty phonemes");
      return answer;
    }
    if(best==0||best==1)throw std::runtime_error("Unexpected special token");
    output.push_back(best);
  }
  throw std::runtime_error("No end token");
}
}

namespace {
struct PersistentFrontend {
    G2pOrtOwned<OrtEnv,dropEnv> env{nullptr,dropEnv};
    G2pOrtOwned<OrtSessionOptions,dropOptions> options{nullptr,dropOptions};
    G2pOrtOwned<OrtSession,dropSession> encoder{nullptr,dropSession};
    G2pOrtOwned<OrtSession,dropSession> decoder{nullptr,dropSession};
    G2pOrtOwned<OrtMemoryInfo,dropMemory> memory{nullptr,dropMemory};
};
}
@implementation ReaderNeuralLocalG2P {
    std::unique_ptr<PersistentFrontend> _state;
    NSDictionary *_src;
    NSDictionary *_dst;
}
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error {
    self=[super init];if(!self)return nil;
    try {
        NSData *data=[NSData dataWithContentsOfURL:[root URLByAppendingPathComponent:@"g2p_tokenizer.json"]];
        if(!data)throw std::runtime_error("Missing tokenizer");
        NSDictionary *tok=[NSJSONSerialization JSONObjectWithData:data options:0 error:error];
        if(!tok)return nil;
        _src=tok[@"src_vocab"];
        NSDictionary *target=tok[@"tgt_vocab"];
        NSMutableDictionary *dst=[NSMutableDictionary dictionary];
        for(NSString *key in target)dst[target[key]]=key;
        _dst=[dst copy];
        _state=std::make_unique<PersistentFrontend>();
        OrtEnv *e=nullptr;checked(api()->CreateEnv(ORT_LOGGING_LEVEL_WARNING,"local-g2p",&e));_state->env.reset(e);
        OrtSessionOptions *o=nullptr;checked(api()->CreateSessionOptions(&o));_state->options.reset(o);
        checked(api()->SetIntraOpNumThreads(o,2));checked(api()->SetInterOpNumThreads(o,1));
        OrtSession *enc=nullptr;checked(api()->CreateSession(e,[root URLByAppendingPathComponent:@"g2p_encoder_int8.onnx"].path.UTF8String,o,&enc));_state->encoder.reset(enc);
        OrtSession *dec=nullptr;checked(api()->CreateSession(e,[root URLByAppendingPathComponent:@"g2p_decoder_int8.onnx"].path.UTF8String,o,&dec));_state->decoder.reset(dec);
        OrtMemoryInfo *m=nullptr;checked(api()->CreateCpuMemoryInfo(OrtArenaAllocator,OrtMemTypeDefault,&m));_state->memory.reset(m);
        return self;
    } catch(const std::exception &failure){
        if(error)*error=[NSError errorWithDomain:@"ReaderNeuralLocalG2P" code:1 userInfo:@{NSLocalizedDescriptionKey:@(failure.what())}];
        return nil;
    }
}
- (nullable NSString *)phonemesForWord:(NSString *)word error:(NSError **)error {
    return [self phonemesForWord:word language:@"es" error:error];
}
- (nullable NSString *)phonemesForWord:(NSString *)word language:(NSString *)language error:(NSError **)error {
    try {
        if(![@[@"es",@"en",@"fr"] containsObject:language])throw std::runtime_error("Unsupported diagnostic language");
        if(!_state||!_state->encoder||!_state->decoder||!_state->memory)throw std::runtime_error("Closed frontend");
        return phonemes(word,language,_src,_dst,_state->encoder.get(),_state->decoder.get(),_state->memory.get());
    } catch(const std::exception &failure){
        if(error)*error=[NSError errorWithDomain:@"ReaderNeuralLocalG2P" code:2 userInfo:@{NSLocalizedDescriptionKey:@(failure.what())}];
        return nil;
    }
}
@end

namespace {
struct KittenSession {
    G2pOrtOwned<OrtEnv,dropEnv> env{nullptr,dropEnv};
    G2pOrtOwned<OrtSession,dropSession> session{nullptr,dropSession};
    G2pOrtOwned<OrtMemoryInfo,dropMemory> memory{nullptr,dropMemory};
};
}

@implementation ReaderNeuralKittenONNX {
    std::unique_ptr<KittenSession> _kitten;
}
- (nullable instancetype)initWithModel:(NSURL *)model error:(NSError **)error {
    self = [super init];
    if (!self) return nil;
    try {
        if (!model.isFileURL) throw std::runtime_error("Expected a local Kitten model");
        _kitten = std::make_unique<KittenSession>();
        OrtEnv *env = nullptr;
        checked(api()->CreateEnv(ORT_LOGGING_LEVEL_WARNING, "kitten", &env));
        _kitten->env.reset(env);
        OrtSessionOptions *rawOptions = nullptr;
        checked(api()->CreateSessionOptions(&rawOptions));
        G2pOrtOwned<OrtSessionOptions,dropOptions> options(rawOptions,dropOptions);
        checked(api()->SetIntraOpNumThreads(options.get(), 2));
        checked(api()->SetInterOpNumThreads(options.get(), 1));
        OrtSession *session = nullptr;
        checked(api()->CreateSession(env, model.path.fileSystemRepresentation, options.get(), &session));
        _kitten->session.reset(session);
        OrtMemoryInfo *memory = nullptr;
        checked(api()->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &memory));
        _kitten->memory.reset(memory);
        return self;
    } catch (const std::exception &) {
        if (error) *error = [NSError errorWithDomain:@"ReaderNeuralKittenONNX" code:1 userInfo:nil];
        return nil;
    }
}
- (nullable NSData *)waveformWithIDs:(NSData *)ids style:(NSData *)style error:(NSError **)error {
    try {
        if (!_kitten || ids.length % sizeof(int64_t) || ids.length < 3 * sizeof(int64_t)
            || ids.length > 352 * sizeof(int64_t) || style.length != 256 * sizeof(float))
            throw std::runtime_error("Invalid Kitten input shape");
        std::vector<int64_t> tokens(ids.length / sizeof(int64_t));
        std::vector<float> embedding(256);
        [ids getBytes:tokens.data() length:ids.length];
        [style getBytes:embedding.data() length:style.length];
        auto memory = _kitten->memory.get();
        auto input = tensor(memory, tokens.data(), ids.length, tokens.size(), ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64);
        auto voice = tensor(memory, embedding.data(), style.length, embedding.size(), ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT);
        float speed = 1.0f;
        int64_t speedShape = 1;
        OrtValue *rawSpeed = nullptr;
        checked(api()->CreateTensorWithDataAsOrtValue(memory, &speed, sizeof(speed), &speedShape, 1,
                   ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &rawSpeed));
        Value speedValue(rawSpeed,dropValue);
        const char *names[] = {"input_ids", "style", "speed"};
        const OrtValue *inputs[] = {input.get(), voice.get(), speedValue.get()};
        const char *outputName = "waveform";
        OrtValue *rawOutput = nullptr;
        checked(api()->Run(_kitten->session.get(), nullptr, names, inputs, 3, &outputName, 1, &rawOutput));
        Value output(rawOutput,dropValue);
        OrtTensorTypeAndShapeInfo *rawShape = nullptr;
        checked(api()->GetTensorTypeAndShape(output.get(), &rawShape));
        G2pOrtOwned<OrtTensorTypeAndShapeInfo,dropShape> shape(rawShape,dropShape);
        size_t count = 0;
        ONNXTensorElementDataType type;
        checked(api()->GetTensorShapeElementCount(shape.get(), &count));
        checked(api()->GetTensorElementType(shape.get(), &type));
        if (type != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT || !count || count > 24000 * 180)
            throw std::runtime_error("Invalid Kitten waveform");
        float *samples = nullptr;
        checked(api()->GetTensorMutableData(output.get(), reinterpret_cast<void **>(&samples)));
        return [NSData dataWithBytes:samples length:count * sizeof(float)];
    } catch (const std::exception &) {
        if (error) *error = [NSError errorWithDomain:@"ReaderNeuralKittenONNX" code:2 userInfo:nil];
        return nil;
    }
}
@end
