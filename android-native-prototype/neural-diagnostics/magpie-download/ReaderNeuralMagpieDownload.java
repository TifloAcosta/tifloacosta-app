package com.tifloacosta.nativeprototype;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;
import javax.net.ssl.HttpsURLConnection;

/**
 * Diagnostic-only API 26+ Magpie download and preparation candidate.
 * No general-purpose URLs, production registry changes, or license approval.
 * The caller must exclusively own the private root for the whole transaction.
 */
final class ReaderNeuralMagpieDownload {
    enum Outcome { PREPARED, ALREADY_PREPARED, CANCELLED, REJECTED, INSUFFICIENT_SPACE, CLEANUP_REQUIRED }
    private static final String TTS_ROOT =
        "https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/";
    private static final URI MODEL = URI.create(TTS_ROOT+"magpie_tts_multilingual_357m.v2607.f16.gguf");
    private static final URI CODEC = URI.create("https://huggingface.co/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf");
    private static final URI ARCHIVE = URI.create(TTS_ROOT+"magpie_tts_multilingual_357m.nemo");
    private static final long ARCHIVE_TOTAL = 1470208000L;
    private static final String STAGE = ".magpie-download-";
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;

    private static final class Cancelled extends IOException {}
    private static void check(BooleanSupplier stop) throws Cancelled {
        if (stop.getAsBoolean()) throw new Cancelled();
    }
    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Magpie transport rejected");
    }
    private static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static String hex(byte[] data) {
        StringBuilder out=new StringBuilder(data.length*2);
        for(byte b:data) { int n=b&255; out.append("0123456789abcdef".charAt(n>>>4)).append("0123456789abcdef".charAt(n&15)); }
        return out.toString();
    }

    /** Package-private fixture seam; no arbitrary URLs accepted by the exact entry point. */
    interface Exchange extends AutoCloseable {
        int status() throws IOException;
        String header(String name) throws IOException;
        InputStream body() throws IOException;
        void close();
    }
    interface Connector { Exchange open(URI uri, long first, long last) throws IOException; }

    private static Exchange open(URI uri, long first, long last) throws IOException {
        HttpsURLConnection conn=(HttpsURLConnection)uri.toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Range","bytes="+first+"-"+last);
        conn.setRequestProperty("Accept-Encoding","identity");
        return new Exchange() {
            public int status() throws IOException { return conn.getResponseCode(); }
            public String header(String name) throws IOException {
                String result=null;
                for(Map.Entry<String,List<String>> h:conn.getHeaderFields().entrySet()) {
                    if(h.getKey()!=null && name.equalsIgnoreCase(h.getKey())) {
                        require(result==null && h.getValue()!=null && h.getValue().size()==1);
                        result=h.getValue().get(0);
                        require(result!=null);
                    }
                }
                return result;
            }
            public InputStream body() throws IOException { return conn.getInputStream(); }
            public void close() { conn.disconnect(); }
        };
    }

    /** Only the actual verified route is accepted, not arbitrary Hugging Face repositories. */
    static URI redirect(String location) throws IOException {
        require(location!=null && location.length()<=8192);
        final URI uri;
        try { uri=new URI(location); } catch(URISyntaxException e) { throw new IOException("Invalid redirect"); }
        String path=uri.getRawPath();
        require("https".equals(uri.getScheme()) && "us.aws.cdn.hf.co".equals(uri.getHost())
                && (uri.getPort()==-1 || uri.getPort()==443) && uri.getRawUserInfo()==null
                && uri.getRawFragment()==null && path!=null
                && path.matches("/xet-bridge-us/[A-Za-z0-9_/-]+") && !path.contains("//")
                && uri.getRawQuery()!=null && !uri.getRawQuery().isEmpty());
        return uri;
    }
    private static boolean strongETag(String value) {
        return value!=null && value.length()<=512 && value.matches("\"[!#-~]+\"");
    }

    private static String fetch(Connector connector, URI origin, long first, long size, long total,
                                Path output, MessageDigest digest, boolean archive, String sameETag,
                                BooleanSupplier stop, LongConsumer progress, long[] received) throws IOException {
        require(origin.equals(MODEL)||origin.equals(CODEC)||origin.equals(ARCHIVE));
        require(first>=0 && size>0 && total>=size && first<=total-size);
        long last=first+size-1;
        URI current=origin;
        for(int hop=0;hop<=1;hop++) {
            check(stop);
            try(Exchange response=connector.open(current,first,last)) {
                int status=response.status();
                check(stop);
                if(status==302||status==301||status==303||status==307||status==308) {
                    require(hop==0);
                    current=redirect(response.header("Location"));
                    continue;
                }
                require(status==206);
                require(("bytes "+first+"-"+last+"/"+total).equals(response.header("Content-Range")));
                String encoding=response.header("Content-Encoding");
                require(encoding==null || encoding.equalsIgnoreCase("identity"));
                String length=response.header("Content-Length");
                require(length==null || Long.toString(size).equals(length));
                String etag=response.header("ETag");
                if(archive) require(strongETag(etag) && (sameETag==null || sameETag.equals(etag)));
                try(InputStream in=response.body();
                    FileChannel file=FileChannel.open(output,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
                    byte[] buf=new byte[65536];
                    long remaining=size;
                    while(remaining>0){
                        check(stop);
                        int n=in.read(buf,0,(int)Math.min(remaining,buf.length));
                        check(stop);
                        require(n>0 && n<=remaining);
                        digest.update(buf,0,n);
                        ByteBuffer bytes=ByteBuffer.wrap(buf,0,n);
                        while(bytes.hasRemaining()) file.write(bytes);
                        remaining-=n;
                        received[0]+=n;
                        progress.accept(received[0]);
                    }
                    check(stop);
                    require(in.read()==-1);
                    file.force(true);
                    check(stop);
                }
                return etag;
            }
        }
        throw new IOException("Redirect limit");
    }
    private static boolean clean(Path stage) {
        try(Stream<Path> entries=Files.walk(stage)) {
            Iterator<Path> reverse=entries.sorted(Comparator.reverseOrder()).iterator();
            while(reverse.hasNext()) Files.deleteIfExists(reverse.next());
            return true;
        }catch(IOException|RuntimeException e){return false;}
    }
    static synchronized boolean cleanupAbandoned(Path privateRoot) {
        if(!Files.isDirectory(privateRoot,NOFOLLOW)) return false;
        boolean ok=true;
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(privateRoot)){
            for(Path entry:entries)
                if(entry.getFileName().toString().matches("\\.magpie-download-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))
                    ok=clean(entry)&&ok;
            return ok;
        }catch(IOException|RuntimeException e){return false;}
    }
    private static void report(Consumer<String> diagnostic,String code) {
        try { diagnostic.accept(code); }catch(RuntimeException ignored){}
    }

    static synchronized Outcome downloadAndPrepare(Path privateRoot, BooleanSupplier stop,
                                                   LongConsumer progress, Consumer<String> diagnostic) {
        return run(ReaderNeuralMagpiePreparation.EXACT,ARCHIVE_TOTAL,privateRoot,stop,progress,diagnostic,
                   ReaderNeuralMagpieDownload::open);
    }

    /** Fixtures use the same streaming and staging transaction, with tiny pins and a fake connection. */
    static synchronized Outcome run(ReaderNeuralMagpiePreparation.Plan plan,long archiveTotal,Path privateRoot,
                                    BooleanSupplier stop,LongConsumer progress,Consumer<String> diagnostic,
                                    Connector connector) {
        Path stage=null; String phase="preflight"; Outcome result=Outcome.REJECTED;
        try {
            check(stop);
            require(Files.isDirectory(privateRoot,NOFOLLOW));
            if(Files.exists(privateRoot.resolve(ReaderNeuralMagpiePreparation.VERSION),NOFOLLOW)){
                // Preparation verifies the existing complete version before using its input arguments.
                return Outcome.valueOf(ReaderNeuralMagpiePreparation.prepareFixture(
                    plan,privateRoot,null,null,Collections.emptyList(),stop,diagnostic).name());
            }
            long inputs=Math.addExact(plan.model.size,plan.codec.size);
            for(ReaderNeuralMagpiePreparation.Range range:plan.ranges) {
                require(range.start<=archiveTotal-range.length);
                inputs=Math.addExact(inputs,range.length);
            }
            if(privateRoot.toFile().getUsableSpace()<Math.addExact(inputs,plan.outputBytes))
                return Outcome.INSUFFICIENT_SPACE;
            phase="stage";
            Path next=privateRoot.resolve(STAGE+UUID.randomUUID());
            Files.createDirectory(next); stage=next;
            long[] received={0};
            phase="model";
            MessageDigest modelDigest=sha();
            Path model=stage.resolve(plan.model.name);
            fetch(connector,MODEL,0,plan.model.size,plan.model.size,model,modelDigest,false,null,stop,progress,received);
            require(hex(modelDigest.digest()).equals(plan.model.sha));
            phase="codec";
            MessageDigest codecDigest=sha();
            Path codec=stage.resolve(plan.codec.name);
            fetch(connector,CODEC,0,plan.codec.size,plan.codec.size,codec,codecDigest,false,null,stop,progress,received);
            require(hex(codecDigest.digest()).equals(plan.codec.sha));
            phase="archive";
            MessageDigest combined=sha();
            List<Path> ranges=new ArrayList<>();
            String etag=null;
            for(ReaderNeuralMagpiePreparation.Range range:plan.ranges) {
                Path output=stage.resolve("range-"+ranges.size()+".tar");
                etag=fetch(connector,ARCHIVE,range.start,range.length,archiveTotal,output,combined,true,etag,stop,progress,received);
                ranges.add(output);
            }
            require(hex(combined.digest()).equals(plan.combinedSha));
            check(stop);
            phase="prepare";
            result=Outcome.valueOf(ReaderNeuralMagpiePreparation.prepareFixture(
                plan,privateRoot,model,codec,ranges,stop,diagnostic).name());
        }catch(Cancelled e){ report(diagnostic,phase+":cancelled"); result=Outcome.CANCELLED; }
         catch(IOException|RuntimeException e){ report(diagnostic,phase+":"+e.getClass().getSimpleName()); result=Outcome.REJECTED; }
        if(stage!=null && !clean(stage)){
            report(diagnostic,"download-cleanup:failed");
            return Outcome.CLEANUP_REQUIRED;
        }
        return result;
    }
}
