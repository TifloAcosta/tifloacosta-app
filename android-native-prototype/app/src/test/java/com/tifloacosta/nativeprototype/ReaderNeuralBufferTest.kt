package com.tifloacosta.nativeprototype

class ReaderNeuralBufferTest {
    @org.junit.Test fun contract() {
    val q=ReaderNeuralBuffer(100,10)
    check(q.reserve(11,20)==null)
    val a=checkNotNull(q.reserve(10,20));val b=checkNotNull(q.reserve(20,30))
    check(!q.canReserve&&q.reserve(30,40)==null)
    check(q.generated(b)&&q.beginPlayback()==null&&q.position==10)
    check(q.generated(a)&&!q.generated(a))
    check(q.beginPlayback()==a&&q.beginPlayback()==null)
    check(!q.completed(b)&&q.position==10)
    check(q.completed(a)&&q.position==20&&q.canReserve)
    val c=checkNotNull(q.reserve(30,40))
    check(q.beginPlayback()==b&&q.failed(c))
    check(q.position==20&&!q.completed(b)&&!q.generated(c))
    val retry=checkNotNull(q.reserve(20,30))
    check(retry!=b&&q.generated(retry)&&q.beginPlayback()==retry)
    q.cancel();check(q.position==20&&!q.completed(retry))
    q.seek(90);check(q.reserve(90,101)==null)
    val last=checkNotNull(q.reserve(90,100))
    check(q.generated(last)&&q.beginPlayback()==last&&q.completed(last))
    check(q.position==100&&!q.canReserve&&!q.failed(last))
    println("Neural buffer smoke passed")
}

}
