// CPU thread experiment, not a change to the production default.
#include "MagpieBridge.cpp"
#include <chrono>
#include <iostream>
#include <thread>
#include <algorithm>
int main(int argc,char **argv) {
    if(argc!=4)return 1;
    const char *text="La mañana era clara. La gente caminaba por la plaza. Ella abrió su cuaderno y continuó leyendo.";
    using Clock=std::chrono::steady_clock;
    auto elapsed=[](Clock::time_point t){return std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now()-t).count();};
    try {
        std::cout<<"MAGPIE_THREADS_LOGICAL_CPU "<<std::thread::hardware_concurrency()<<std::endl;
        for(int threads: {2,4,6}) {
            if(threads>int(std::thread::hardware_concurrency()) && std::thread::hardware_concurrency()!=0)continue;
            const int codecThreads=std::min(threads,4);
            auto started=Clock::now();
            tiflo_magpie::Session session(argv[1],argv[2],argv[3],threads,codecThreads);
            std::cout<<"MAGPIE_THREADS_OPEN threads="<<threads<<" codec="<<codecThreads<<" ms="<<elapsed(started)<<std::endl;
            if(session.sampleRate()!=22050)return 1;
            for(int speaker: {0,4}) {
                started=Clock::now();
                const auto pcm=session.render(text,"es",speaker,nullptr,nullptr);
                const auto ms=elapsed(started);
                const double seconds=double(pcm.size()/2)/session.sampleRate();
                if(pcm.empty() || pcm.size()%2 || seconds<=0)return 1;
                int peak=0;for(size_t i=0;i<pcm.size();i+=2) {
                    int v=int(pcm[i])+(int(pcm[i+1])<<8);if(v>=32768)v-=65536;peak=std::max(peak,std::abs(v));
                }
                if(peak<=64)return 1;
                std::cout<<"MAGPIE_THREADS_RESULT threads="<<threads<<" codec="<<codecThreads
                         <<" speaker="<<speaker<<" synthesis_ms="<<ms<<" audio_seconds="<<seconds
                         <<" real_time_factor="<<(ms/1000.0/seconds)<<std::endl;
            }
        }
        std::cout<<"MAGPIE_THREADS_COMPLETE"<<std::endl;return 0;
    } catch(const std::exception&e){std::cerr<<e.what()<<std::endl;return 1;}
}
