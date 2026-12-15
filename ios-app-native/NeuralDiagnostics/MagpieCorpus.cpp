// Run the same bridge that is cross-linked for iPhone, with real model assets.
#include "MagpieBridge.cpp"
#include <iostream>
#include <cmath>
#include <array>
#include <string>
#include <algorithm>
int main(int argc,char **argv) {
    try {
        if(argc!=4) throw std::runtime_error("expected model, codec and tokenizer");
        struct Case { const char *language; int speaker; const char *text; };
        const Case cases[] = {
            {"es",0,"Hoy continuamos leyendo el libro."},
            {"en",1,"Today we continue reading the book."},
            {"de",2,"Heute lesen wir das Buch weiter."},
            {"fr",3,"Aujourd'hui, nous continuons à lire le livre."},
            {"it",4,"Oggi continuiamo a leggere il libro."},
            {"ko",3,"오늘은 책을 계속 읽겠습니다."},
            {"hi",4,"आज हम किताब पढ़ना जारी रखते हैं।"},
            {"vi",1,"Hôm nay chúng ta tiếp tục đọc sách."},
            {"es",4,"Hoy continuamos leyendo el libro."},
            {"pt-BR",0,"Hoje continuamos a ler o livro."},
            {"ar-MSA",0,"اليوم أواصل قراءة الكتاب."},
            {"ar-AE",0,"اليوم أقرأ كتاباً."},
            {"ar-SA",0,"اليوم أقرأ كتاباً."}
        };
        auto verify=[](const std::vector<uint8_t>& bytes) {
            if(bytes.size()<2000 || bytes.size()%2) throw std::runtime_error("invalid PCM");
            int peak=0; double energy=0;
            for(size_t i=0;i<bytes.size();i+=2) {
                int v=int(bytes[i])+(int(bytes[i+1])<<8);
                if(v>=32768)v-=65536;
                peak=std::max(peak,std::abs(v)); energy+=double(v)*v;
            }
            double rms=std::sqrt(energy/(bytes.size()/2))/32768.0;
            if(peak<=3 || rms<=0.000001) throw std::runtime_error("silent PCM");
            std::cout<<" samples="<<bytes.size()/2<<" peak="<<peak<<" rms="<<rms<<std::endl;
        };
        {
            tiflo_magpie::Session session(argv[1],argv[2],argv[3]);
            if(session.sampleRate()!=22050) throw std::runtime_error("unexpected native rate");
            for(const auto &c:cases) {
                std::cout<<"MAGPIE_NATIVE_VOICE "<<c.speaker<<":"<<c.language<<std::flush;
                verify(session.render(c.text,c.language,c.speaker,nullptr,nullptr));
            }
            int checks=0; bool failed=false;
            try {
                session.render("La lectura continúa después de una pausa.","es",0,
                    [](void *p){return ++*static_cast<int*>(p)>=2;},&checks);
            } catch(const std::runtime_error&) {failed=true;}
            if(!failed||checks<2)throw std::runtime_error("cancellation not observed");
            std::cout<<"MAGPIE_RECOVERY"<<std::flush;
            verify(session.render("Continuamos leyendo.","es",0,nullptr,nullptr));
        } // Release native model before opening the second handle.
        // Exercise the new C boundary without removing any original corpus checks.
        if (tiflo_magpie_create(nullptr, argv[2], argv[3]) != nullptr)
            throw std::runtime_error("invalid model path accepted");
        std::unique_ptr<TifloMagpieHandle, decltype(&tiflo_magpie_destroy)>
            bridge(tiflo_magpie_create(argv[1], argv[2], argv[3]), &tiflo_magpie_destroy);
        if (!bridge) throw std::runtime_error("C bridge startup failed");
        const uint8_t *data = nullptr; size_t bytes = 0; int rate = 0;
        auto good = [&]() {
            if (!tiflo_magpie_render(bridge.get(),"Continuamos leyendo.","es",0,nullptr,nullptr,&data,&bytes,&rate)
                || !data || bytes == 0 || rate != 22050) throw std::runtime_error("C bridge PCM failure");
            verify(std::vector<uint8_t>(data, data+bytes));
        };
        good();
        auto fail = [&](int speaker, TifloMagpieCancel cancel, void *ctx) {
            if (tiflo_magpie_render(bridge.get(),"Continuamos leyendo.","es",speaker,cancel,ctx,&data,&bytes,&rate)
                || data || bytes || rate) throw std::runtime_error("C bridge published failed output");
        };
        fail(-1,nullptr,nullptr);
        int bridgeChecks = 0;
        fail(0,[](void *p){return ++*static_cast<int*>(p)>=2;},&bridgeChecks);
        if (bridgeChecks < 2) throw std::runtime_error("C bridge cancellation not observed");
        good();
        std::cout<<"MAGPIE_C_BRIDGE_RECOVERY_COMPLETE"<<std::endl;
        std::cout<<"MAGPIE_NATIVE_13_COMPLETE"<<std::endl;
        return 0;
    } catch(const std::exception &e) {
        std::cerr<<e.what()<<std::endl;return 1;
    }
}
