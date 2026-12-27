package com.tifloacosta.nativeprototype;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.stream.Stream;
import static com.tifloacosta.nativeprototype.ReaderNeuralMagpiePreparation.*;
import static com.tifloacosta.nativeprototype.ReaderNeuralMagpiePreparation.Outcome.*;

final class MagpiePreparationProbe {
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String sha(byte[] b)throws Exception{
        StringBuilder s=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
    }
    private static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static void outcome(Outcome expected,Outcome actual,String label){require(expected==actual,label+": "+actual);}
    private static boolean stageExists(Path root) {
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(root,".magpie-stage-*")){
            return entries.iterator().hasNext();
        }catch(IOException e){throw new AssertionError(e);}
    }
    private static Path fresh(Path parent,String name)throws IOException{return Files.createDirectory(parent.resolve(name));}
    private static void noPartial(Path root){require(!Files.exists(root.resolve(VERSION),LinkOption.NOFOLLOW_LINKS)&&!stageExists(root),"Partial installation visible or stage remains");}
    private static void cleanup(Path root)throws IOException{
        try(Stream<Path> files=Files.walk(root)){Iterator<Path> i=files.sorted(Comparator.reverseOrder()).iterator();while(i.hasNext())Files.deleteIfExists(i.next());}
    }
    private static void synthetic()throws Exception{
        Path base=Files.createTempDirectory("magpie-preparation-test-");
        try{
            byte[] m=bytes("model-data"),c=bytes("codec-data"),a=bytes("obsolete|"),b=bytes("final-data");
            byte[] together=new byte[a.length+b.length];
            System.arraycopy(a,0,together,0,a.length);System.arraycopy(b,0,together,a.length,b.length);
            Pin mp=new Pin("model.gguf",m.length,sha(m)),cp=new Pin("codec.gguf",c.length,sha(c)),tp=new Pin("model_config.yaml",b.length,sha(b));
            List<Range> ranges=Arrays.asList(new Range(0,a.length),new Range(4096,b.length));
            Plan plan=new Plan(mp,cp,ranges,sha(together),Collections.singletonList(new Slice(tp,1,4096)));
            Path model=Files.write(base.resolve(mp.name),m),codec=Files.write(base.resolve(cp.name),c);
            Path first=Files.write(base.resolve("first.tar"),a),second=Files.write(base.resolve("second.tar"),b);
            List<Path> inputs=Arrays.asList(first,second);

            Path ok=fresh(base,"ok");
            outcome(PREPARED,prepareFixture(plan,ok,model,codec,inputs,()->false),"Exact selection");
            Path installed=ok.resolve(VERSION);
            require(Arrays.equals(b,Files.readAllBytes(installed.resolve("tokenizer").resolve(tp.name))),"Selected bytes");
            require(!stageExists(ok),"Stage published atomically");
            outcome(ALREADY_PREPARED,prepareFixture(plan,ok,model,codec,inputs,()->false),"Idempotent reuse");
            Files.write(installed.resolve("tokenizer").resolve(tp.name),bytes("malicious!"));
            outcome(REJECTED,prepareFixture(plan,ok,model,codec,inputs,()->false),"Corrupted existing destination");
            require(Arrays.equals(bytes("malicious!"),Files.readAllBytes(installed.resolve("tokenizer").resolve(tp.name))),"Existing data untouched");

            Path tampered=fresh(base,"tampered");
            Files.write(first,bytes("modified|"));
            List<String> diagnostics=new ArrayList<>();
            outcome(REJECTED,prepareFixture(plan,tampered,model,codec,inputs,()->false,diagnostics::add),"Combined range digest"); noPartial(tampered);
            require(diagnostics.equals(Collections.singletonList("range-verification:IOException")),"Sanitized diagnostic phase");
            Files.write(first,a);
            Path truncated=fresh(base,"truncated");
            Files.write(second,bytes("short"));
            outcome(REJECTED,prepareFixture(plan,truncated,model,codec,inputs,()->false),"Truncated range"); noPartial(truncated);
            Files.write(second,b);
            Path swapped=fresh(base,"swapped");
            outcome(REJECTED,prepareFixture(plan,swapped,model,codec,Arrays.asList(second,first),()->false),"Wrong range order"); noPartial(swapped);
            Path invalidSlice=fresh(base,"invalid-slice");
            Pin badPin=new Pin(tp.name,b.length,sha(bytes("false-data")));
            Plan badPlan=new Plan(mp,cp,ranges,sha(together),Collections.singletonList(new Slice(badPin,1,4096)));
            outcome(REJECTED,prepareFixture(badPlan,invalidSlice,model,codec,inputs,()->false),"Selected member digest"); noPartial(invalidSlice);

            Path failed=fresh(base,"failed");
            Files.write(codec,bytes("other-data"));
            outcome(REJECTED,prepareFixture(plan,failed,model,codec,inputs,()->false),"Copy failure rollback"); noPartial(failed);
            Files.write(codec,c);
            Path cancel=fresh(base,"cancel");
            outcome(CANCELLED,prepareFixture(plan,cancel,model,codec,inputs,()->true),"Preflight cancellation"); noPartial(cancel);
            Path cancelMid=fresh(base,"cancel-mid");
            outcome(CANCELLED,prepareFixture(plan,cancelMid,model,codec,inputs,()->stageExists(cancelMid)),"In-stage cancellation");noPartial(cancelMid);
            Path symbolic=fresh(base,"symbolic");
            Path linked=Files.createSymbolicLink(base.resolve("linked.tar"),first);
            outcome(REJECTED,prepareFixture(plan,symbolic,model,codec,Arrays.asList(linked,second),()->false),"Symlink input");noPartial(symbolic);
            Path symbolicDest=fresh(base,"symbolic-destination");
            Files.createSymbolicLink(symbolicDest.resolve(VERSION),installed);
            outcome(REJECTED,prepareFixture(plan,symbolicDest,model,codec,inputs,()->false),"Symlink destination");
            require(Files.isSymbolicLink(symbolicDest.resolve(VERSION)),"Destination not replaced");

            Path recovery=fresh(base,"recovery");
            Path abandoned=fresh(recovery,".magpie-stage-00000000-0000-0000-0000-000000000001");
            Files.write(abandoned.resolve("partial"),a);
            Files.createSymbolicLink(abandoned.resolve("outside"),installed);
            Files.write(recovery.resolve("unrelated"),b);
            require(cleanupAbandoned(recovery),"Abandoned-stage cleanup");
            require(!Files.exists(abandoned)&&Files.exists(recovery.resolve("unrelated"))&&Files.exists(installed),"Cleanup isolation");
            try{new Plan(mp,cp,ranges,sha(together),Collections.singletonList(new Slice(tp,1,4097)));throw new AssertionError("Out-of-range slice accepted");}
            catch(IllegalArgumentException expected){}
            System.out.println("MAGPIE_PREPARATION_SYNTHETIC_OK: exact selection, reuse, corruption, range order/length/hash, slice identity, rollback, cancellation, symlink, cleanup and bounds");
        }finally{cleanup(base);}
    }
    public static void main(String[] args)throws Exception{
        if(args.length==0){synthetic();return;}
        if(args.length!=4)throw new IllegalArgumentException("Expected private root, official assets, and two pinned range files");
        Path root=Paths.get(args[0]),official=Paths.get(args[1]);
        List<Path> inputs=Arrays.asList(Paths.get(args[2]),Paths.get(args[3]));
        outcome(PREPARED,prepare(root,official.resolve(EXACT.model.name),official.resolve(EXACT.codec.name),inputs,()->false),"Real pinned preparation");
        require(!stageExists(root),"Stage remains after commit");
        outcome(ALREADY_PREPARED,prepare(root,official.resolve(EXACT.model.name),official.resolve(EXACT.codec.name),inputs,()->false),"Real pinned reuse");
        require(EXACT.slices.size()==10,"Expected 10 selected tokenizer members");
        System.out.println("MAGPIE_PREPARATION_REAL_OK: 12 exact files, atomic publication, verified reuse, diagnostic only");
    }
}
