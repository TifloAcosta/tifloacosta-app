package com.tifloacosta.nativeprototype;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.stream.Stream;

final class MagpieDownloadProbe {
    private static byte[] bytes(String value){return value.getBytes(StandardCharsets.US_ASCII);}
    private static String hash(String value)throws Exception{
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(bytes(value));
        StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    private static ReaderNeuralMagpiePreparation.Pin pin(String name,String data)throws Exception {
        return new ReaderNeuralMagpiePreparation.Pin(name,bytes(data).length,hash(data));
    }
    private static ReaderNeuralMagpiePreparation.Plan fixture()throws Exception{
        return new ReaderNeuralMagpiePreparation.Plan(pin("model.gguf","abc"),pin("codec.gguf","de"),
            Arrays.asList(new ReaderNeuralMagpiePreparation.Range(0,3),new ReaderNeuralMagpiePreparation.Range(7,3)),hash("xyzpqr"),
            Arrays.asList(new ReaderNeuralMagpiePreparation.Slice(pin("first.dict","xy"),0,0),
                          new ReaderNeuralMagpiePreparation.Slice(pin("second.dict","q"),1,8)));
    }
    private static void must(boolean condition,String label) { if(!condition)throw new AssertionError(label); }
    private static final String CDN="https://us.aws.cdn.hf.co/xet-bridge-us/id/blob?signature=fixture";
    private static final class Fake implements ReaderNeuralMagpieDownload.Connector {
        final String fail; int opens,bodies,closed;
        Fake(String fail){this.fail=fail;}
        public ReaderNeuralMagpieDownload.Exchange open(URI uri,long first,long last) {
            opens++;
            boolean source=uri.getHost().equals("huggingface.co");
            boolean archive=last==9 || (last==2 && !source && opens>=6);
            int index=(opens-1)/2;
            if(index>=2) archive=true;
            long total=archive?10:(index==0?3:2);
            String data=index==0?"abc":index==1?"de":first==0?"xyz":"pqr";
            int status=source?302:206;
            Map<String,String> headers=new HashMap<>();
            headers.put("Location",CDN);
            headers.put("Content-Range","bytes "+first+"-"+last+"/"+total);
            headers.put("ETag","\"archive-fixture\"");
            headers.put("Content-Length",Long.toString(last-first+1));
            if(fail.equals("redirect")&&source)headers.put("Location","https://example.invalid/xet-bridge-us/id?sig=x");
            if(fail.equals("second-redirect")&&!source)status=302;
            if(!source){
                if(fail.equals("status"))status=200;
                if(fail.equals("range"))headers.put("Content-Range","bytes 0-2/999");
                if(fail.equals("encoding"))headers.put("Content-Encoding","gzip");
                if(fail.equals("length"))headers.put("Content-Length","999");
                if(fail.equals("truncated"))data="a";
                if(fail.equals("oversize"))data+="x";
                if(fail.equals("hash"))data="bad";
                if(archive && fail.equals("weak-etag"))headers.put("ETag","W/\"weak\"");
                if(archive && first==7 && fail.equals("changed-etag"))headers.put("ETag","\"different\"");
                if(archive && first==7 && fail.equals("archive-hash"))data="pqs";
            }
            final int code=status; final byte[] payload=bytes(data);
            return new ReaderNeuralMagpieDownload.Exchange(){
                public int status(){return code;}
                public String header(String name){return headers.get(name);}
                public InputStream body(){bodies++;return new ByteArrayInputStream(payload);}
                public void close(){closed++;}
            };
        }
    }
    private static void cleanup(Path root)throws Exception{
        try(Stream<Path> entries=Files.walk(root)){Iterator<Path> it=entries.sorted(Comparator.reverseOrder()).iterator();while(it.hasNext())Files.deleteIfExists(it.next());}
    }
    private static boolean empty(Path root)throws Exception {try(DirectoryStream<Path> entries=Files.newDirectoryStream(root)){return !entries.iterator().hasNext();}}
    public static void main(String[] args)throws Exception{
        if(args.length==2 && args[0].equals("--live")){
            Path root=Paths.get(args[1]);Files.createDirectory(root);
            long[] last={0};
            ReaderNeuralMagpieDownload.Outcome result=ReaderNeuralMagpieDownload.downloadAndPrepare(root,()->false,n->{
                if(n-last[0]>=100L*1024*1024){System.out.println("MAGPIE_DOWNLOADED_BYTES "+n);last[0]=n;}
            },code->System.out.println("MAGPIE_DOWNLOAD_PHASE "+code));
            must(result==ReaderNeuralMagpieDownload.Outcome.PREPARED,"Live result: "+result);
            Path dest=root.resolve(ReaderNeuralMagpiePreparation.VERSION);
            try(Stream<Path> files=Files.walk(dest)){must(files.filter(Files::isRegularFile).count()==12,"Live inventory");}
            try(DirectoryStream<Path> files=Files.newDirectoryStream(root)){int count=0;for(Path p:files)count++;must(count==1,"download staging residue");}
            System.out.println("MAGPIE_DOWNLOAD_LIVE_OK: fresh HTTPS transfer, all twelve pinned files published only in isolated private root");
            return;
        }
        ReaderNeuralMagpiePreparation.Plan plan=fixture();
        for(String invalid:Arrays.asList("http://us.aws.cdn.hf.co/xet-bridge-us/id?sig=x","https://us.aws.cdn.hf.co.evil/xet-bridge-us/id?sig=x",
            "https://u@us.aws.cdn.hf.co/xet-bridge-us/id?sig=x","https://us.aws.cdn.hf.co:444/xet-bridge-us/id?sig=x",
            "https://us.aws.cdn.hf.co/xet-bridge-us/../id?sig=x","https://us.aws.cdn.hf.co/xet-bridge-us/%2e%2e/id?sig=x",
            "https://us.aws.cdn.hf.co/xorbs/id?sig=x", "https://us.aws.cdn.hf.co/xet-bridge-us/id?sig=x#fragment")){
            try{ReaderNeuralMagpieDownload.redirect(invalid);throw new AssertionError("unsafe redirect");}catch(IOException expected){}
        }
        must(ReaderNeuralMagpieDownload.redirect(CDN).getHost().equals("us.aws.cdn.hf.co"),"valid redirect");
        for(String fail:Arrays.asList("redirect","second-redirect","status","range","encoding","length","truncated","oversize","hash","weak-etag","changed-etag","archive-hash")){
            Path root=Files.createTempDirectory("magpie-download-test");Fake fake=new Fake(fail);
            try{
                must(ReaderNeuralMagpieDownload.run(plan,10,root,()->false,n->{},s->{},fake)==ReaderNeuralMagpieDownload.Outcome.REJECTED,fail);
                must(empty(root)&&fake.opens==fake.closed,"rollback and close "+fail);
                if(Arrays.asList("redirect","second-redirect","status","range","encoding","length").contains(fail))must(fake.bodies==0,"body rejected before transfer "+fail);
            }finally{cleanup(root);}
        }
        Path root=Files.createTempDirectory("magpie-download-success");
        try{
            AtomicBoolean cancel=new AtomicBoolean();Fake first=new Fake("");
            must(ReaderNeuralMagpieDownload.run(plan,10,root,cancel::get,n->cancel.set(true),s->{},first)==ReaderNeuralMagpieDownload.Outcome.CANCELLED,"cancel mid transfer");
            must(empty(root)&&first.opens==first.closed,"cancel cleanup");
            cancel.set(false);Fake fake=new Fake("");AtomicLong progress=new AtomicLong();
            must(ReaderNeuralMagpieDownload.run(plan,10,root,cancel::get,n->{must(n>progress.get(),"monotonic progress");progress.set(n);},s->{},fake)==ReaderNeuralMagpieDownload.Outcome.PREPARED,"prepare");
            must(progress.get()==11&&fake.opens==8&&fake.closed==8&&fake.bodies==4,"only four bounded requests");
            Path installed=root.resolve(ReaderNeuralMagpiePreparation.VERSION);
            must(Arrays.equals(Files.readAllBytes(installed.resolve("tokenizer/second.dict")),bytes("q")),"prepared slice");
            Fake reused=new Fake("");
            must(ReaderNeuralMagpieDownload.run(plan,10,root,()->false,n->{},s->{},reused)==ReaderNeuralMagpieDownload.Outcome.ALREADY_PREPARED&&reused.opens==0,"reuse without network");
            Path abandoned=Files.createDirectory(root.resolve(".magpie-download-12345678-1234-1234-1234-123456789abc"));
            Path unrelated=Files.createDirectory(root.resolve(".magpie-download-keep"));
            must(ReaderNeuralMagpieDownload.cleanupAbandoned(root)&&!Files.exists(abandoned)&&Files.exists(unrelated)&&Files.exists(installed),"selective abandoned cleanup");
            Files.write(installed.resolve("tts/model.gguf"),bytes("bad"));
            must(ReaderNeuralMagpieDownload.run(plan,10,root,()->false,n->{},s->{},reused)==ReaderNeuralMagpieDownload.Outcome.REJECTED&&reused.opens==0,"reject corrupt existing without replacement");
        }finally{cleanup(root);}
        System.out.println("MAGPIE_DOWNLOAD_SYNTHETIC_OK: bounded redirect, status, range, encoding, length, hashes, ETag, cancellation, rollback, progress, reuse");
    }
}
