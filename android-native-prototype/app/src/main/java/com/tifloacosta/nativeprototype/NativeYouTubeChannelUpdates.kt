package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun channelUpdatesCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Novedades de mis suscripciones","Subscription updates","Nouveautés de mes abonnements","Neues aus meinen Abos","Novità delle mie iscrizioni","Novidades das minhas subscrições"),
        listOf("Consultar novedades","Check updates","Consulter les nouveautés","Neuigkeiten abrufen","Controlla novità","Consultar novidades"),
        listOf("Consultar más canales","Check more channels","Consulter plus de chaînes","Weitere Kanäle abrufen","Controlla altri canali","Consultar mais canais"),
        listOf("Actualizar lista","Refresh list","Actualiser la liste","Liste aktualisieren","Aggiorna elenco","Atualizar lista"),
        listOf("Consultando canales. Puedes volver sin perder tus suscripciones.","Checking channels. You can go back without losing subscriptions.","Consultation des chaînes. Vous pouvez revenir sans perdre vos abonnements.","Kanäle werden abgerufen. Du kannst zurückgehen, ohne Abos zu verlieren.","Consultazione canali. Puoi tornare senza perdere le iscrizioni.","A consultar canais. Pode voltar sem perder subscrições."),
        listOf("Se muestran los vídeos recientes de los canales consultados, no todos los vídeos de YouTube.","Recent videos from checked channels are shown, not every YouTube video.","Vidéos récentes des chaînes consultées, pas toutes les vidéos YouTube.","Neuere Videos der abgefragten Kanäle, nicht alle YouTube-Videos.","Video recenti dei canali consultati, non tutti i video YouTube.","Vídeos recentes dos canais consultados, não todos os vídeos YouTube."),
        listOf("Canales consultados","Channels checked","Chaînes consultées","Abgefragte Kanäle","Canali consultati","Canais consultados"),
        listOf("No hay novedades en los canales consultados.","No updates from checked channels.","Aucune nouveauté des chaînes consultées.","Keine Neuigkeiten der abgefragten Kanäle.","Nessuna novità nei canali consultati.","Sem novidades dos canais consultados."),
        listOf("Cargar más suscripciones","Load more subscriptions","Charger plus d’abonnements","Weitere Abos laden","Carica altre iscrizioni","Carregar mais subscrições"),
        listOf("YouTube ha limitado temporalmente las consultas. Se conservan los resultados obtenidos.","YouTube temporarily limited requests. Existing results are kept.","YouTube limite temporairement les requêtes. Les résultats sont conservés.","YouTube begrenzt Anfragen vorübergehend. Ergebnisse bleiben erhalten.","YouTube ha limitato temporaneamente le richieste. I risultati restano disponibili.","O YouTube limitou temporariamente as consultas. Os resultados são mantidos."),
        listOf("No se pudieron consultar algunos canales. Puedes intentarlo de nuevo.","Some channels could not be checked. Try again.","Certaines chaînes n’ont pas pu être consultées. Réessayez.","Einige Kanäle konnten nicht abgerufen werden. Versuche es erneut.","Impossibile consultare alcuni canali. Riprova.","Não foi possível consultar alguns canais. Tente novamente.")
    )[key][index]
}

internal fun mergeChannelUpdates(previous:List<CatalogItem>,incoming:List<CatalogItem>):List<CatalogItem> =
    (previous+incoming).filter{it.category!="youtube-channel"}.distinctBy{it.id}
        .sortedWith(compareByDescending<CatalogItem>{
            runCatching{java.time.Instant.parse(it.newsDate)}.getOrDefault(java.time.Instant.MIN)
        }.thenBy{it.id}).take(500)

internal class NativeYouTubeUpdatesVisit {
    val checked = mutableStateOf(emptySet<String>())
    val collected = mutableStateOf(emptyList<CatalogItem>())
    val status = mutableStateOf("")
    val listState = LazyListState()
}

@Composable
internal fun NativeYouTubeChannelUpdates(language:String,english:Boolean,account:NativeYouTubeAccount,
    onAuthorize:()->Unit,onBack:()->Unit,onPlay:(CatalogItem)->Unit,localOnly:Boolean=false,visit:NativeYouTubeUpdatesVisit){
    val scope=rememberCoroutineScope()
    val context=androidx.compose.ui.platform.LocalContext.current
    val localChannels=remember(context){NativeYouTubeLocalChannels.get(context)}
    val channels=if(localOnly)localChannels.entries else account.subscribedChannels
    fun available()=localOnly||account.authenticated

    var checked by visit.checked
    var collected by visit.collected
    var busy by remember{mutableStateOf(false)}
    var status by visit.status
    var request by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    fun tr(key:Int)=channelUpdatesCopy(language,key)
    LaunchedEffect(localOnly,account.authenticated,account.sessionGeneration){
        if(!available()){request?.cancel();request=null;checked=emptySet();collected=emptyList();status="";busy=false}
    }
    fun consult(refresh:Boolean=false){
        if(busy||(!localOnly&&account.subscriptionsBusy)||!available())return
        val session=account.sessionGeneration
        fun current()=available()&&(localOnly||account.sessionGeneration==session)
        busy=true
        status=tr(4)
        request=scope.launch{
            try{
                if(!localOnly&&(refresh||account.subscribedChannels.isEmpty())){
                    account.loadSubscriptions()
                    if(!current())return@launch
                    if(account.subscriptionMessage.isNotBlank()){
                        status=account.subscriptionMessage
                        return@launch
                    }
                    if(refresh){checked=emptySet() /* keep useful results if the next request fails */ }
                }
                if(localOnly&&refresh)checked=emptySet()
                val currentChannels=(if(localOnly)localChannels.entries else account.subscribedChannels).distinctBy{it.first}
                val batch=currentChannels.filter{it.first !in checked}.take(5)
                if(batch.isEmpty()){status=if(collected.isEmpty())tr(7) else "";return@launch}
                var failed=false
                for((id,_) in batch){
                    if(!current())return@launch
                    try{
                        val page=NativeYouTubeSearchRepository.search("",channelId=id)
                        if(!current())return@launch
                        collected=mergeChannelUpdates(collected,page.videos)
                        checked=checked+id
                    }catch(e:CancellationException){throw e}
                    catch(e:NativeYouTubeSearchRepository.RateLimited){status=tr(9);return@launch}
                    catch(_:Exception){failed=true}
                    delay(350)
                }
                status=if(failed)tr(10) else if(collected.isEmpty())tr(7) else ""
            }catch(e:CancellationException){if(status==tr(4))status="";throw e}finally{busy=false;request=null}
        }
    }
    BackHandler{onBack()}
    Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(onClick=onBack){Text(localVideoCopy(language,9))}
        Text(if(localOnly)localChannelCopy(language,3) else tr(0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
        Text(tr(5))
        if(!available()){
            Button(onClick=onAuthorize){Text(NativeYouTubeSearchStrings.get(language,"signIn"))}
        }else{
            Button(enabled=!busy&&(localOnly||!account.subscriptionsBusy) && ((!localOnly&&channels.isEmpty()) || channels.any{it.first !in checked}),onClick={consult()}){Text(tr(if(checked.isEmpty())1 else 2))}
            TextButton(enabled=!busy&&(localOnly||!account.subscriptionsBusy)&&(channels.isNotEmpty()||!localOnly),onClick={consult(true)}){Text(tr(3))}
            if(!localOnly&&account.subscriptionsNextPageToken.isNotBlank()){
                TextButton(enabled=!busy&&!account.subscriptionsBusy,onClick={
                    scope.launch{account.loadSubscriptions(more=true)}
                }){Text(tr(8))}
            }
            Text(tr(6)+": "+checked.size+" / "+channels.size)
            if(localOnly&&channels.isEmpty())Text(localChannelCopy(language,5))
            if(status.isNotBlank())Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
            if(!localOnly&&account.subscriptionMessage.isNotBlank()&&account.subscriptionMessage!=status)Text(account.subscriptionMessage)
            LazyColumn(Modifier.weight(1f), state=visit.listState){
                items(collected,key={it.id}){item->
                    NativeYouTubeListRow(item,english,account,onAuthorize,onPlay={onPlay(item)})
                }
            }
        }
    }
}
