#import "MossIOSBridge.h"
#define TIFLO_MOSS_LIBRARY 1
#include "../MossNative.cpp"
#include <sentencepiece_processor.h>
#include <memory>

namespace {
NSDictionary *readObject(NSURL *url) {
    NSData *data=[NSData dataWithContentsOfURL:url];
    require(data!=nil && data.length<=1024*1024,"missing or oversized metadata");
    id obj=[NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
    require([obj isKindOfClass:NSDictionary.class],"invalid metadata");
    return obj;
}
int32_t integer(id obj,int32_t min,int32_t max) {
    require([obj isKindOfClass:NSNumber.class],"invalid integer");
    double value=[obj doubleValue];
    require(std::isfinite(value) && value>=min && value<=max && std::floor(value)==value,"integer range");
    return static_cast<int32_t>(value);
}
std::vector<int32_t> arrayOfIDs(id obj,int32_t max,size_t limit) {
    require([obj isKindOfClass:NSArray.class],"invalid token array");
    NSArray *a=obj;
    require(a.count<=limit,"token limit");
    std::vector<int32_t> ids;
    for(id item in a) ids.push_back(integer(item,0,max));
    return ids;
}
struct MossSession {
    sentencepiece::SentencePieceProcessor sp;
    std::unique_ptr<Engine> engine;
    std::vector<int32_t> prefix,afterReference,assistantPrefix,prompt;
    int32_t pad,start,end,user,assistant,frames,rate;
    MossSession(NSURL *tts, NSURL *codec) {
        NSDictionary *manifest=readObject([tts URLByAppendingPathComponent:@"browser_poc_manifest.json"]);
        NSDictionary *cfg=manifest[@"tts_config"],*templates=manifest[@"prompt_templates"];
        require([cfg isKindOfClass:NSDictionary.class] && [templates isKindOfClass:NSDictionary.class],"invalid prompt");
        require(integer(cfg[@"n_vq"],16,16)==16,"quantizer count");
        auto sizes=arrayOfIDs(cfg[@"audio_codebook_sizes"],1024,16);
        require(sizes.size()==16 && std::all_of(sizes.begin(),sizes.end(),[](int32_t x){return x==1024;}),"codebook");
        pad=integer(cfg[@"audio_pad_token_id"],0,16383);start=integer(cfg[@"audio_start_token_id"],0,16383);
        end=integer(cfg[@"audio_end_token_id"],0,16383);user=integer(cfg[@"audio_user_slot_token_id"] ?: @8,0,16383);
        assistant=integer(cfg[@"audio_assistant_slot_token_id"],0,16383);
        frames=integer(manifest[@"generation_defaults"][@"max_new_frames"],1,375);
        prefix=arrayOfIDs(templates[@"user_prompt_prefix_token_ids"],16383,2048);
        afterReference=arrayOfIDs(templates[@"user_prompt_after_reference_token_ids"],16383,2048);
        assistantPrefix=arrayOfIDs(templates[@"assistant_prompt_prefix_token_ids"],16383,2048);
        NSArray *voices=manifest[@"builtin_voices"];
        require([voices isKindOfClass:NSArray.class],"missing voices");
        for(NSDictionary *v in voices) if([v[@"voice"] isEqualToString:@"Junhao"]) {
            NSArray *rows=v[@"prompt_audio_codes"];
            require([rows isKindOfClass:NSArray.class] && rows.count<=2048,"invalid prompt audio");
            for(id row in rows) {
                auto ids=arrayOfIDs(row,1023,16);
                require(ids.size()==16,"reference row");
                prompt.push_back(user);prompt.insert(prompt.end(),ids.begin(),ids.end());
            }
            break;
        }
        require(!prompt.empty(),"Junhao not present");
        rate=integer(readObject([codec URLByAppendingPathComponent:@"codec_browser_onnx_meta.json"])[@"codec_config"][@"sample_rate"],8000,96000);
        auto status=sp.Load([tts URLByAppendingPathComponent:@"tokenizer.model"].path.fileSystemRepresentation);
        require(status.ok(),"tokenizer load failed");
        engine=std::make_unique<Engine>(tts.path.fileSystemRepresentation, codec.path.fileSystemRepresentation);
    }
    std::vector<float> render(NSString *text, BOOL (^cancelled)(void)) {
        require(text.length>0 && text.length<=120 && !cancelled(),"invalid or cancelled text");
        NSData *bytes=[text dataUsingEncoding:NSUTF8StringEncoding];
        require(bytes!=nil && bytes.length<=1024,"invalid UTF8");
        std::string utf8(static_cast<const char*>(bytes.bytes),bytes.length);
        std::vector<int> tokens;
        require(sp.Encode(utf8,&tokens).ok() && !tokens.empty(),"tokenization failed");
        std::vector<int32_t> rows;
        auto add=[&](int32_t token) {
            require(token>=0 && token<16384,"text token range");
            rows.push_back(token);rows.insert(rows.end(),16,pad);
        };
        for(auto t:prefix)add(t);
        add(start);rows.insert(rows.end(),prompt.begin(),prompt.end());add(end);
        for(auto t:afterReference)add(t);
        for(auto t:tokens)add(t);
        for(auto t:assistantPrefix)add(t);
        add(start);
        return engine->synth(rows,assistant,frames,42,[&](){return bool(cancelled());});
    }
};
}
@implementation MossIOSBridge {
    std::unique_ptr<MossSession> _session;
}
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error {
    return [self initWithTTSRoot:[root URLByAppendingPathComponent:@"MOSS-TTS-Nano-100M-ONNX" isDirectory:YES]
                     codecRoot:[root URLByAppendingPathComponent:@"MOSS-Audio-Tokenizer-Nano-ONNX" isDirectory:YES] error:error];
}
- (nullable instancetype)initWithTTSRoot:(NSURL *)ttsRoot codecRoot:(NSURL *)codecRoot error:(NSError **)error {
    self=[super init];if(!self)return nil;
    try {
        require(ttsRoot.isFileURL && codecRoot.isFileURL && ![ttsRoot.path isEqualToString:codecRoot.path],"two distinct local model directories required");
        _session=std::make_unique<MossSession>(ttsRoot,codecRoot);
        return self;
    } catch(const std::exception &) {
        if(error)*error=[NSError errorWithDomain:@"MossIOSBridge" code:1 userInfo:nil];
        return nil;
    }
}
- (NSInteger)sampleRate {return _session?_session->rate:0;}
- (nullable NSData *)renderText:(NSString *)text cancelled:(BOOL (^)(void))cancelled error:(NSError **)error {
    try {
        require(bool(_session),"closed session");
        auto pcm=_session->render(text,cancelled);
        require(pcm.size()<=size_t(_session->rate)*30,"audio too long");
        return [NSData dataWithBytes:pcm.data() length:pcm.size()*sizeof(float)];
    } catch(const std::exception &) {
        if(error)*error=[NSError errorWithDomain:@"MossIOSBridge" code:2 userInfo:nil];
        return nil;
    }
}
@end
