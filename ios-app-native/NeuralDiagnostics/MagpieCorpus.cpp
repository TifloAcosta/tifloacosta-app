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
        tiflo_magpie::Session session(argv[1],argv[2],argv[3]);
        if(session.sampleRate()!=22050) throw std::runtime_error("unexpected native rate");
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
        std::cout<<"MAGPIE_NATIVE_13_COMPLETE"<<std::endl;
        return 0;
    } catch(const std::exception &e) {
        std::cerr<<e.what()<<std::endl;return 1;
    }
}
