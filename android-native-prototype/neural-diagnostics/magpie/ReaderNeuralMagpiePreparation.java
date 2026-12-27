package com.tifloacosta.nativeprototype;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Isolated API-26+ Magpie preparation candidate. It consumes already downloaded
 * input data only; no network, executable loading, voice registration, license
 * approval or production installation. The regular reader installer is unchanged.
 * The caller must exclusively own the private root and inputs for this transaction.
 */
final class ReaderNeuralMagpiePreparation {
    enum Outcome { PREPARED, ALREADY_PREPARED, CANCELLED, REJECTED, INSUFFICIENT_SPACE, CLEANUP_REQUIRED }
    static final String VERSION = "magpie-verified-v1";
    private static final long RANGE_LIMIT = 32L * 1024 * 1024;
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;

    static final class Pin {
        final String name, sha;
        final long size;
        Pin(String name, long size, String sha) {
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}") || name.endsWith(".") ||
                size <= 0 || !sha.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid pin");
            this.name = name; this.size = size; this.sha = sha;
        }
    }
    static final class Range {
        final long start;
        final int length;
        Range(long start, int length) {
            if (start < 0 || length <= 0 || start > Long.MAX_VALUE-length) throw new IllegalArgumentException("Invalid range");
            this.start = start; this.length = length;
        }
    }
    static final class Slice {
        final Pin pin;
        final int range;
        final long offset;
        Slice(Pin pin, int range, long offset) {
            this.pin = pin; this.range = range; this.offset = offset;
        }
    }
    /** Package-private solely for local tests. No production authorization. */
    static final class Plan {
        final Pin model, codec;
        final List<Range> ranges;
        final String combinedSha;
        final List<Slice> slices;
        final long outputBytes;
        Plan(Pin model, Pin codec, List<Range> ranges, String combinedSha, List<Slice> slices) {
            this.model = model; this.codec = codec;
            this.ranges = Collections.unmodifiableList(new ArrayList<>(ranges));
            this.slices = Collections.unmodifiableList(new ArrayList<>(slices));
            this.combinedSha = combinedSha;
            if (this.ranges.isEmpty() || this.slices.isEmpty() || !combinedSha.matches("[a-f0-9]{64}"))
                throw new IllegalArgumentException("Incomplete pin plan");
            long total = 0, end = 0;
            for (Range r : this.ranges) {
                if (r.start < end || r.length > RANGE_LIMIT-total) throw new IllegalArgumentException("Range inventory");
                total += r.length; end = r.start+r.length;
            }
            Set<String> names = new HashSet<>();
            long bytes = Math.addExact(model.size, codec.size);
            for (Slice s : this.slices) {
                if (s.range < 0 || s.range >= this.ranges.size() || !names.add(s.pin.name.toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("Slice inventory");
                Range r = this.ranges.get(s.range);
                if (s.offset < r.start || s.offset-r.start > r.length || s.pin.size > r.length-(s.offset-r.start))
                    throw new IllegalArgumentException("Slice bounds");
                bytes = Math.addExact(bytes, s.pin.size);
            }
            outputBytes = bytes;
        }
    }
    static final Plan EXACT = new Plan(
        new Pin("magpie_tts_multilingual_357m.v2607.f16.gguf", 568663328L, "30d27551fc4a050e8095139f0185796024493373e83d49443c8ddba33c514e68"),
        new Pin("nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf", 78823104L, "cc86d36d821a27cdc1d4ef600a3e2b0dabe76e88fcc2a8652d9543134c07ef2d"),
        Arrays.asList(new Range(0L, 20619264), new Range(1459750400L, 10457600)),
        "169144a64f6d775178696914e5aad8282db44820e73341d5f9a4e7865fac1f26",
        Arrays.asList(
            new Slice(new Pin("05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict", 3580284L, "6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"), 0, 3072L),
            new Slice(new Pin("339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict", 7319864L, "3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"), 1, 1462876160L),
            new Slice(new Pin("41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json", 68L, "36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"), 0, 10907136L),
            new Slice(new Pin("61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722", 1606L, "b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"), 0, 10909184L),
            new Slice(new Pin("74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt", 5419L, "252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"), 0, 10912768L),
            new Slice(new Pin("7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict", 2230910L, "94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"), 0, 10919936L),
            new Slice(new Pin("c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym", 44566L, "771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"), 0, 13152768L),
            new Slice(new Pin("cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict", 4313907L, "5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"), 0, 13199360L),
            new Slice(new Pin("dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt", 3093097L, "7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"), 1, 1459781120L),
            new Slice(new Pin("model_config.yaml", 8358L, "9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4"), 1, 1470197760L)
        )
    );

    private static final class Cancelled extends IOException {}
    private static void check(BooleanSupplier stop) throws Cancelled {
        if (stop.getAsBoolean()) throw new Cancelled();
    }
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static String hex(byte[] value) {
        StringBuilder result = new StringBuilder(value.length*2);
        for (byte b : value) {
            int v = b & 255;
            result.append("0123456789abcdef".charAt(v >>> 4)).append("0123456789abcdef".charAt(v & 15));
        }
        return result.toString();
    }
    private static boolean inputValid(Path source, long size) throws IOException {
        return Files.isRegularFile(source, NOFOLLOW) && Files.size(source)==size;
    }
    private static void streamVerified(Path input, Pin pin, Path output, BooleanSupplier stop) throws IOException {
        check(stop);
        if (!input.getFileName().toString().equals(pin.name) || !inputValid(input,pin.size))
            throw new IOException("Unexpected input file");
        MessageDigest sha = digest();
        long count = 0;
        try (InputStream in = Files.newInputStream(input, NOFOLLOW);
             FileChannel out = output==null ? null : FileChannel.open(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[65536];
            for (int n; (n=in.read(buffer))!=-1;) {
                check(stop);
                if (n > pin.size-count) throw new IOException("Oversized input");
                sha.update(buffer,0,n); count += n;
                if (out!=null) {
                    ByteBuffer data=ByteBuffer.wrap(buffer,0,n);
                    while (data.hasRemaining()) out.write(data);
                }
            }
            if (count!=pin.size || !hex(sha.digest()).equals(pin.sha)) throw new IOException("Input identity");
            if (out!=null) out.force(true);
        }
    }
    private static List<byte[]> readRanges(List<Path> inputs, Plan plan, BooleanSupplier stop) throws IOException {
        if (inputs.size()!=plan.ranges.size()) throw new IOException("Missing range");
        MessageDigest combined=digest();
        List<byte[]> result=new ArrayList<>();
        for (int i=0;i<inputs.size();i++) {
            check(stop);
            Path input=inputs.get(i); int length=plan.ranges.get(i).length;
            if (!inputValid(input,length)) throw new IOException("Range length");
            byte[] data=new byte[length]; int count=0;
            try (InputStream in=Files.newInputStream(input,NOFOLLOW)) {
                while (count<length) {
                    check(stop);
                    int n=in.read(data,count,Math.min(65536,length-count));
                    if(n<=0) throw new IOException("Truncated range");
                    combined.update(data,count,n); count+=n;
                }
                if(in.read()!=-1) throw new IOException("Oversized range");
            }
            result.add(data);
        }
        if(!hex(combined.digest()).equals(plan.combinedSha)) throw new IOException("Combined archive identity");
        return result;
    }
    private static void verifySlice(List<byte[]> raw, Plan plan, Slice slice) throws IOException {
        int start=(int)(slice.offset-plan.ranges.get(slice.range).start);
        int size=(int)slice.pin.size;
        MessageDigest sha=digest();
        sha.update(raw.get(slice.range),start,size);
        if(!hex(sha.digest()).equals(slice.pin.sha)) throw new IOException("Selected slice identity");
    }
    private static void writeSlice(Path output, List<byte[]> raw, Plan plan, Slice slice, BooleanSupplier stop) throws IOException {
        verifySlice(raw,plan,slice);
        int offset=(int)(slice.offset-plan.ranges.get(slice.range).start), remaining=(int)slice.pin.size;
        try (FileChannel out=FileChannel.open(output,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
            while(remaining>0){
                check(stop);
                int n=Math.min(remaining,65536);
                ByteBuffer data=ByteBuffer.wrap(raw.get(slice.range),offset,n);
                while(data.hasRemaining()) out.write(data);
                offset+=n; remaining-=n;
            }
            out.force(true);
        }
    }
    private static boolean inventory(Path directory, Set<String> names) throws IOException {
        if(!Files.isDirectory(directory,NOFOLLOW)) return false;
        Set<String> found=new HashSet<>();
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(directory)){
            for(Path entry:entries) found.add(entry.getFileName().toString());
        }
        return found.equals(names);
    }
    private static void verifyPrepared(Path root, Plan plan, BooleanSupplier stop) throws IOException {
        Path tts=root.resolve("tts"), codec=root.resolve("codec"), tok=root.resolve("tokenizer");
        Set<String> names=new HashSet<>();
        for(Slice slice:plan.slices) names.add(slice.pin.name);
        if(!inventory(root,new HashSet<>(Arrays.asList("tts","codec","tokenizer"))) ||
           !inventory(tts,Collections.singleton(plan.model.name)) ||
           !inventory(codec,Collections.singleton(plan.codec.name)) || !inventory(tok,names))
            throw new IOException("Prepared inventory");
        streamVerified(tts.resolve(plan.model.name),plan.model,null,stop);
        streamVerified(codec.resolve(plan.codec.name),plan.codec,null,stop);
        for(Slice s:plan.slices) streamVerified(tok.resolve(s.pin.name),s.pin,null,stop);
    }
    private static boolean clean(Path stage) {
        try(Stream<Path> entries=Files.walk(stage)) {
            Iterator<Path> reverse=entries.sorted(Comparator.reverseOrder()).iterator();
            while(reverse.hasNext()) Files.deleteIfExists(reverse.next());
            return true;
        } catch(IOException | RuntimeException e) { return false; }
    }

    /** Only this fixed directory pattern can be removed, never an installed version. */
    static synchronized boolean cleanupAbandoned(Path privateRoot) {
        if(!Files.isDirectory(privateRoot,NOFOLLOW)) return false;
        boolean ok=true;
        try(DirectoryStream<Path> paths=Files.newDirectoryStream(privateRoot)){
            for(Path path:paths) if(path.getFileName().toString().matches(
                    "\\.magpie-stage-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))
                ok=clean(path)&&ok;
            return ok;
        }catch(IOException | RuntimeException e){return false;}
    }

    static synchronized Outcome prepare(Path privateRoot, Path model, Path codec, List<Path> inputs, BooleanSupplier stop) {
        return prepareFixture(EXACT,privateRoot,model,codec,inputs,stop);
    }

    /** Only the isolated diagnostic may capture a sanitized phase/error code. */
    static synchronized Outcome prepareDiagnostic(Path privateRoot, Path model, Path codec, List<Path> inputs,
                                                   BooleanSupplier stop, Consumer<String> diagnostic) {
        return prepareFixture(EXACT,privateRoot,model,codec,inputs,stop,diagnostic);
    }

    private static void report(Consumer<String> diagnostic, String message) {
        try { diagnostic.accept(message); } catch(RuntimeException ignored) {}
    }

    /** Isolated fixture and exact plan share the same transaction. No existing package is replaced. */
    static synchronized Outcome prepareFixture(Plan plan, Path privateRoot, Path model, Path codec,
                                               List<Path> inputs, BooleanSupplier stop) {
        return prepareFixture(plan,privateRoot,model,codec,inputs,stop,ignored->{});
    }

    static synchronized Outcome prepareFixture(Plan plan, Path privateRoot, Path model, Path codec,
                                               List<Path> inputs, BooleanSupplier stop, Consumer<String> diagnostic) {
        Path stage=null; Outcome result=Outcome.REJECTED;
        String phase="preflight";
        try {
            check(stop);
            if(!Files.isDirectory(privateRoot,NOFOLLOW)) {
                report(diagnostic,"preflight:invalid-private-root");
                return Outcome.REJECTED;
            }
            Path destination=privateRoot.resolve(VERSION);
            if(Files.exists(destination,NOFOLLOW)){
                phase="existing-verification";
                verifyPrepared(destination,plan,stop);
                check(stop);
                return Outcome.ALREADY_PREPARED;
            }
            // File.getUsableSpace is supported by Android's file implementation;
            // java.nio.file.getFileStore may be unavailable on API 26. An unknown
            // capacity (zero) remains a failure, never bypasses preflight.
            phase="space-preflight";
            if(privateRoot.toFile().getUsableSpace()<plan.outputBytes) {
                report(diagnostic,"space-preflight:insufficient");
                return Outcome.INSUFFICIENT_SPACE;
            }
            phase="range-verification";
            List<byte[]> raw=readRanges(inputs,plan,stop);
            phase="slice-verification";
            for(Slice slice:plan.slices){check(stop); verifySlice(raw,plan,slice);}
            check(stop);
            phase="create-stage";
            Path nextStage=privateRoot.resolve(".magpie-stage-"+UUID.randomUUID());
            Files.createDirectory(nextStage);
            stage=nextStage;
            Path tts=Files.createDirectory(stage.resolve("tts"));
            Path dec=Files.createDirectory(stage.resolve("codec"));
            Path tok=Files.createDirectory(stage.resolve("tokenizer"));
            phase="copy-model";
            streamVerified(model,plan.model,tts.resolve(plan.model.name),stop);
            phase="copy-codec";
            streamVerified(codec,plan.codec,dec.resolve(plan.codec.name),stop);
            phase="copy-tokenizer";
            for(Slice slice:plan.slices) writeSlice(tok.resolve(slice.pin.name),raw,plan,slice,stop);
            phase="verify-stage";
            verifyPrepared(stage,plan,stop);
            check(stop);
            phase="commit";
            // Exclusive private owner: never overwrite existing versions, and never
            // fall back to a partial copy if an atomic move is unavailable.
            if(Files.exists(destination,NOFOLLOW)) throw new IOException("Destination appeared");
            Files.move(stage,destination,StandardCopyOption.ATOMIC_MOVE);
            stage=null;
            result=Outcome.PREPARED;
        } catch(Cancelled e){
            report(diagnostic,phase+":cancelled");
            result=Outcome.CANCELLED;
        } catch(IOException | RuntimeException e){
            // Deliberately exclude exception messages, filenames, URLs and stack traces.
            report(diagnostic,phase+":"+e.getClass().getSimpleName());
            result=Outcome.REJECTED;
        }
        if(stage!=null && !clean(stage)){
            report(diagnostic,"cleanup:failed");
            return Outcome.CLEANUP_REQUIRED;
        }
        return result;
    }
}
