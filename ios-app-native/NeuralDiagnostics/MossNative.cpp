// Native MOSS diagnostic: pinned ONNX graphs, no remote synthesis.
// Derived from the upstream mobile example's tensor sequence; native text
// tokenization and iOS integration remain separate gates.
#if __has_include(<onnxruntime/onnxruntime_cxx_api.h>)
#include <onnxruntime/onnxruntime_cxx_api.h>
#else
#include <onnxruntime_cxx_api.h>
#endif
#include <functional>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <random>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
void require(bool ok, const char *why) { if (!ok) throw std::runtime_error(why); }
struct Engine {
    Ort::Env env{ORT_LOGGING_LEVEL_WARNING, "moss-native"};
    Ort::SessionOptions options;
    Ort::MemoryInfo mem = Ort::MemoryInfo::CreateCpu(OrtArenaAllocator, OrtMemTypeDefault);
    Ort::Session prefill{nullptr}, decode{nullptr}, frame{nullptr}, codec{nullptr};
    std::vector<std::string> present, past;
    Engine(const std::filesystem::path &root)
        : Engine(root / "MOSS-TTS-Nano-100M-ONNX", root / "MOSS-Audio-Tokenizer-Nano-ONNX") {}
    Engine(const std::filesystem::path &tts, const std::filesystem::path &audio) {
        options.SetIntraOpNumThreads(2);
        options.SetInterOpNumThreads(1);
        prefill = Ort::Session(env, (tts/"moss_tts_prefill.onnx").c_str(), options);
        decode = Ort::Session(env, (tts/"moss_tts_decode_step.onnx").c_str(), options);
        frame = Ort::Session(env, (tts/"moss_tts_local_fixed_sampled_frame.onnx").c_str(), options);
        codec = Ort::Session(env, (audio/"moss_audio_tokenizer_decode_full.onnx").c_str(), options);
        present.push_back("global_hidden");
        past = {"input_ids", "past_valid_lengths"};
        for (int i=0;i<12;++i) {
            for (const char *kind : {"key_", "value_"}) {
                present.push_back("present_"+std::string(kind)+std::to_string(i));
                past.push_back("past_"+std::string(kind)+std::to_string(i));
            }
        }
        require(prefill.GetOutputCount()==25 && decode.GetInputCount()==26 && decode.GetOutputCount()==25,
                "unexpected KV interface");
    }
    template<typename T>
    Ort::Value tensor(T *data, size_t count, std::initializer_list<int64_t> shape) {
        return Ort::Value::CreateTensor<T>(mem, data, count, shape.begin(), shape.size());
    }
    std::vector<Ort::Value> run(Ort::Session &session, const std::vector<std::string> &in,
                               const std::vector<Ort::Value> &values, const std::vector<std::string> &out) {
        std::vector<const char *> inputNames,outputNames;
        for (const auto &s:in) inputNames.push_back(s.c_str());
        for (const auto &s:out) outputNames.push_back(s.c_str());
        require(in.size()==values.size(), "invalid inputs");
        return session.Run(Ort::RunOptions{nullptr}, inputNames.data(), values.data(), values.size(),
                           outputNames.data(), outputNames.size());
    }
    std::array<float,768> lastHidden(const Ort::Value &v) {
        const auto info=v.GetTensorTypeAndShapeInfo();
        const auto shape=info.GetShape();
        const auto count=info.GetElementCount();
        require(info.GetElementType()==ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT &&
                (shape.size()==2 || shape.size()==3) && shape.front()==1 &&
                shape.back()==768 && count>=768, "hidden shape");
        std::array<float,768> out{};
        std::copy_n(v.GetTensorData<float>()+count-768,768,out.begin());
        require(std::all_of(out.begin(),out.end(),[](float f){return std::isfinite(f);}),"nonfinite hidden");
        return out;
    }
    std::vector<float> synth(std::vector<int32_t> &rows,int32_t slot,int maxFrames,uint32_t seed, const std::function<bool()> &cancelled = {}) {
        require(!rows.empty() && rows.size()%17==0 && rows.size()/17<=2048 &&
                maxFrames>0 && maxFrames<=375, "request bounds");
        int32_t n=static_cast<int32_t>(rows.size()/17);
        std::vector<int32_t> attention(n,1);
        std::vector<Ort::Value> inputs;
        inputs.emplace_back(tensor(rows.data(),rows.size(),{1,n,17}));
        inputs.emplace_back(tensor(attention.data(),attention.size(),{1,n}));
        require(!cancelled || !cancelled(), "cancelled");
        auto kv=run(prefill,{"input_ids","attention_mask"},inputs,present);
        auto hidden=lastHidden(kv[0]);
        std::vector<int32_t> seen(16*1024,0), codes;
        std::mt19937 rng(seed);
        std::uniform_real_distribution<float> uniform(0.000001f,0.999999f);
        bool finished=false;
        for(int i=0;i<maxFrames;++i) {
            require(!cancelled || !cancelled(), "cancelled");
            float assistant=uniform(rng);
            std::array<float,16> audioRandom{};
            for(auto &x:audioRandom)x=uniform(rng);
            std::vector<Ort::Value> f;
            f.emplace_back(tensor(hidden.data(),hidden.size(),{1,768}));
            f.emplace_back(tensor(seen.data(),seen.size(),{1,16,1024}));
            f.emplace_back(tensor(&assistant,1,{1}));
            f.emplace_back(tensor(audioRandom.data(),audioRandom.size(),{1,16}));
            auto result=run(frame,{"global_hidden","repetition_seen_mask","assistant_random_u","audio_random_u"},f,{"should_continue","frame_token_ids"});
            require(result[0].GetTensorTypeAndShapeInfo().GetElementCount()==1,"continue shape");
            const auto go=result[0].GetTensorData<int32_t>()[0];
            require(go==0 || go==1,"invalid continue flag");
            if(go==0){finished=true;break;}
            require(result[1].GetTensorTypeAndShapeInfo().GetElementCount()==16,"frame shape");
            std::array<int32_t,17> row{}; row[0]=slot;
            const auto *ids=result[1].GetTensorData<int32_t>();
            for(int q=0;q<16;++q){
                require(ids[q]>=0 && ids[q]<1024,"audio code out of range");
                row[q+1]=ids[q];seen[q*1024+ids[q]]=1;codes.push_back(ids[q]);
            }
            std::vector<Ort::Value> d;
            d.emplace_back(tensor(row.data(),row.size(),{1,1,17}));
            d.emplace_back(tensor(&n,1,{1}));
            for(size_t j=1;j<kv.size();++j)d.emplace_back(std::move(kv[j]));
            kv=run(decode,past,d,present);
            hidden=lastHidden(kv[0]);
            ++n;
        }
        require(finished && !codes.empty(),"empty or truncated synthesis");
        int32_t count=static_cast<int32_t>(codes.size()/16);
        std::vector<Ort::Value> c;
        c.emplace_back(tensor(codes.data(),codes.size(),{1,count,16}));
        c.emplace_back(tensor(&count,1,{1}));
        require(!cancelled || !cancelled(), "cancelled");
        auto pcm=run(codec,{"audio_codes","audio_code_lengths"},c,{"audio","audio_lengths"});
        auto shape=pcm[0].GetTensorTypeAndShapeInfo().GetShape();
        require(shape.size()==3 && shape[0]==1 && (shape[1]==1 || shape[1]==2) &&
                shape[2]>0 && shape[2]<=2880000,"codec shape");
        require(pcm[1].GetTensorTypeAndShapeInfo().GetElementCount()==1,"length shape");
        const int32_t length=pcm[1].GetTensorData<int32_t>()[0];
        require(length>0 && length<=shape[2],"codec length");
        const float *samples=pcm[0].GetTensorData<float>();
        std::vector<float> mono(length,0);
        bool sound=false;
        for(int32_t i=0;i<length;++i){
            for(int64_t ch=0;ch<shape[1];++ch){
                float s=samples[ch*shape[2]+i];
                require(std::isfinite(s),"nonfinite audio");
                mono[i]+=s/static_cast<float>(shape[1]);
            }
            sound=sound || std::abs(mono[i])>0.0001f;
        }
        require(sound,"silent audio");
        // Reduce over-range peaks without clipping or raising quiet audio.
        float peak=0;
        for (auto v:mono) peak=std::max(peak,std::abs(v));
        if(peak>0.95f) for(auto &v:mono) v*=0.95f/peak;
        require(!cancelled || !cancelled(), "cancelled");
        return mono;
    }
};
}
#ifndef TIFLO_MOSS_LIBRARY
int main(int argc,char **argv){
    try{
        require(argc==4,"usage: model-root rows.txt output.f32");
        std::ifstream in(argv[2]);
        int32_t slot=0;int count=0,maxFrames=0;
        require(bool(in>>slot>>count>>maxFrames) && count>0 && count<=2048,"invalid prompt");
        std::vector<int32_t> rows(static_cast<size_t>(count)*17);
        for(auto &v:rows)require(bool(in>>v),"missing prompt token");
        Engine engine(argv[1]);
        auto pcm=engine.synth(rows,slot,maxFrames,42);
        std::ofstream out(argv[3],std::ios::binary);
        out.write(reinterpret_cast<const char*>(pcm.data()),pcm.size()*sizeof(float));
        require(bool(out),"write failed");
        std::cout<<"MOSS_NATIVE_SAMPLES "<<pcm.size()<<"\n";
        return 0;
    } catch(const std::exception &e){std::cerr<<e.what()<<"\n";return 1;}
}

#endif
