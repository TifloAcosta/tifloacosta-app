package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

private data class PlaylistEdit(val operation:String,val playlistID:String?=null,val itemID:String?=null,val name:String="")

/** In-memory visit only. The owner recreates it when the account/session or route changes. */
internal class NativeYouTubeAccountCollectionVisit {
    val kind=mutableStateOf("")
    val playlistID=mutableStateOf<String?>(null)
    val title=mutableStateOf("")
    val results=mutableStateOf<List<CatalogItem>>(emptyList())
    val token=mutableStateOf("")
    val loaded=mutableStateOf(false)
    val failed=mutableStateOf(false)
    val parentResults=mutableStateOf<List<CatalogItem>>(emptyList())
    val parentToken=mutableStateOf("")
    val parentLoaded=mutableStateOf(false)
    val mutationNotice=mutableStateOf("")
    val refreshRequired=mutableStateOf(false)
    val outerScroll=ScrollState(0)
    val listState=mutableStateOf(LazyListState())
    val parentListState=mutableStateOf(LazyListState())
}


@Composable
internal fun NativeYouTubeAccountCollections(account:NativeYouTubeAccount,language:String,english:Boolean,
    onAuthorize:()->Unit,onPlay:(CatalogItem)->Unit,
    onPlayQueue:((List<CatalogItem>,Int,Boolean)->Unit)?=null,
    visit:NativeYouTubeAccountCollectionVisit,onBack:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val generation=account.sessionGeneration
    var kind by visit.kind
    var playlistID by visit.playlistID
    var title by visit.title
    var results by visit.results
    var token by visit.token
    var busy by remember(generation){mutableStateOf(false)}
    var loaded by visit.loaded
    var failed by visit.failed
    var job by remember(generation){mutableStateOf<Job?>(null)}
    var requestID by remember(generation){mutableLongStateOf(0L)}
    var parentResults by visit.parentResults
    var parentToken by visit.parentToken
    var parentLoaded by visit.parentLoaded
    var edit by remember(generation){mutableStateOf<PlaylistEdit?>(null)}
    var draft by remember(generation){mutableStateOf("")}
    var mutationNotice by visit.mutationNotice
    var refreshRequired by visit.refreshRequired
    var listState by visit.listState
    var parentListState by visit.parentListState
    var mutationInFlight by remember(generation){mutableStateOf(false)}
    fun tr(key:Int)=youtubeAccountCollectionCopy(language,key)
    fun mt(key:Int)=youtubePlaylistEditCopy(language,key)
    fun propose(value:PlaylistEdit){if(!busy && !refreshRequired && account.authenticated){draft=if(value.operation=="rename")value.name else "";edit=value}}
    fun editLabel(operation:String)=mt(when(operation){"create"->0;"rename"->1;"delete"->2;"add"->3;else->4})

    fun reset(){
        requestID++;job?.cancel();job=null;results=emptyList();token="";busy=false;loaded=false;failed=false;edit=null;mutationNotice="";refreshRequired=false
    }
    fun choose(next:String,label:String,id:String?=null){
        if(next=="playlist-items" && kind=="playlists"){
            parentResults=results;parentToken=token;parentLoaded=loaded;parentListState=listState
        }
        reset();kind=next;title=label;playlistID=id;listState=LazyListState()
    }
    fun back(){
        if(kind=="playlist-items"){
            choose("playlists",tr(1))
            results=parentResults;token=parentToken;loaded=parentLoaded;listState=parentListState
            parentResults=emptyList();parentToken="";parentLoaded=false;parentListState=LazyListState()
        }
        else if(kind.isNotBlank()){reset();kind="";playlistID=null;title="";parentResults=emptyList();parentToken="";parentLoaded=false;listState=LazyListState();parentListState=LazyListState()}
        else onBack()
    }
    fun load(more:Boolean){
        if(!account.authenticated || busy || (more && token.isBlank()))return
        busy=true;failed=false
        val currentKind=kind
        val id=playlistID
        val cursor=if(more)token else ""
        val currentRequest=++requestID
        fun isCurrent()=generation==account.sessionGeneration && requestID==currentRequest && kind==currentKind && playlistID==id
        job=scope.launch{
            try{
                val page=account.accountCollection(currentKind,id,cursor)
                if(!isCurrent())return@launch
                results=if(more)results+page.videos else page.videos
                token=page.nextPage.takeUnless{it==cursor}.orEmpty()
                loaded=true;refreshRequired=false
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(isCurrent())failed=true}
            finally{if(isCurrent()){busy=false;job=null}}
        }
    }

    fun mutate(value:PlaylistEdit){
        if(!account.authenticated || busy || refreshRequired)return
        val video=if(value.operation=="add")MediaLogic.youTubeVideoId(draft.trim()).orEmpty() else ""
        if(value.operation=="add" && video.isEmpty())return
        if(value.operation in setOf("create","rename") && draft.trim().isEmpty())return
        val name=draft.trim()
        edit=null;busy=true;mutationNotice="";mutationInFlight=true
        val current=++requestID
        fun isCurrent()=generation==account.sessionGeneration && current==requestID
        job=scope.launch{
            try{
                account.mutatePlaylist(value.operation,value.playlistID,
                    if(value.operation in setOf("create","rename"))name else null,
                    video.takeIf{it.isNotBlank()},value.itemID)
                if(isCurrent())mutationNotice=mt(7)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(isCurrent())mutationNotice=mt(8)}
            finally{if(isCurrent()){
                // A failed response may still mean that YouTube committed the write.
                results=emptyList();token="";loaded=false;failed=false;busy=false;job=null;refreshRequired=true;mutationInFlight=false
            }}
        }
    }

    DisposableEffect(visit,generation){onDispose{
        if(mutationInFlight){
            // A cancelled response can still have committed on the server.
            results=emptyList();token="";loaded=false;failed=false;refreshRequired=true
            mutationNotice=mt(8)
        }
        requestID++;job?.cancel()
    }}
    BackHandler{if(!busy)back()}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(enabled=!busy,onClick={back()}){Text(NativeUiText.get(language,"back"))}
        Text(if(kind.isBlank())tr(0) else title,style=MaterialTheme.typography.titleMedium,
            modifier=Modifier.semantics{heading()})
        if(!account.authenticated){
            Text(tr(9))
            Button(onClick=onAuthorize){Text(NativeYouTubeSearchStrings.get(language,"signIn"))}
        }
        if(kind.isBlank()){
            for((index,value) in listOf("playlists","liked","uploads").withIndex()){
                Button(onClick={choose(value,tr(index+1))},modifier=Modifier.fillMaxWidth()){Text(tr(index+1))}
            }
        }else{
            val external=when(kind){
                "liked"->"https://www.youtube.com/playlist?list=LL"
                "uploads"->"https://www.youtube.com/feed/you"
                "playlist-items"->"https://www.youtube.com/playlist?list="+playlistID.orEmpty()
                else->"https://www.youtube.com/feed/playlists"
            }
            TextButton(onClick={nativeExternal(context,external)}){Text(tr(8))}
            if(account.authenticated){
                if(kind=="playlists")TextButton(enabled=!busy && !refreshRequired,onClick={propose(PlaylistEdit("create"))}){Text(mt(0))}
                if(kind=="playlist-items" && playlistID?.startsWith("PL")==true)TextButton(enabled=!busy && !refreshRequired,onClick={propose(PlaylistEdit("add",playlistID))}){Text(mt(3))}
                if(mutationNotice.isNotBlank())Text(mutationNotice,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                Button(enabled=!busy,onClick={load(false)}){Text(tr(4))}
                if(busy)CircularProgressIndicator()
                if(failed)Text(tr(7),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                if(loaded && results.isEmpty())Text(tr(6))
                LazyColumn(Modifier.heightIn(max=320.dp), state=listState){
                    items(results.size){index->
                        val item=results[index]
                        if(item.category=="youtube-playlist"){
                            TextButton(enabled=!busy,onClick={choose("playlist-items",item.title,item.id)}){Text(item.title)}
                            if(item.id.startsWith("PL")){
                                TextButton(enabled=!busy && !refreshRequired,onClick={propose(PlaylistEdit("rename",item.id,name=item.title))}){Text(mt(1)+": "+item.title)}
                                TextButton(enabled=!busy && !refreshRequired,onClick={propose(PlaylistEdit("delete",item.id,name=item.title))}){Text(mt(2)+": "+item.title)}
                            }
                        }else{
                            NativeYouTubeListRow(item,english,account,onAuthorize,onPlay={
                                if(!busy){if(onPlayQueue!=null)onPlayQueue(results.toList(),index,true) else onPlay(item)}
                            })
                            if(kind=="playlist-items" && playlistID?.startsWith("PL")==true && item.playlistItemId!=null)
                                TextButton(enabled=!busy && !refreshRequired,onClick={propose(PlaylistEdit("remove",playlistID,item.playlistItemId,item.title))}){Text(mt(4)+": "+item.title)}
                        }
                    }
                    if(token.isNotBlank())item{
                        TextButton(enabled=!busy,onClick={load(true)}){Text(tr(5))}
                    }
                }
            }
        }
    }
    edit?.let{value->
        val input=value.operation in setOf("create","rename","add")
        val valid=when(value.operation){
            "create","rename"->draft.trim().isNotEmpty()
            "add"->MediaLogic.youTubeVideoId(draft.trim())!=null
            else->true
        }
        AlertDialog(onDismissRequest={edit=null},title={Text(editLabel(value.operation))},
            text={Column{
                if(value.name.isNotBlank())Text(value.name)
                Text(mt(9))
                if(input)OutlinedTextField(value=draft,onValueChange={draft=it.take(if(value.operation=="add")2048 else 150)},singleLine=true,
                    label={Text(if(value.operation=="add")mt(6) else mt(5))})
            }},
            confirmButton={TextButton(enabled=valid,onClick={mutate(value)}){Text(mt(10))}},
            dismissButton={TextButton(onClick={edit=null}){Text(mt(11))}})
    }
}

internal fun youtubeAccountCollectionCopy(language:String,key:Int):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Listas de mi cuenta de YouTube","My YouTube account lists","Listes de mon compte YouTube","Listen meines YouTube-Kontos","Playlist del mio account YouTube","Listas da minha conta YouTube"),
        listOf("Mis listas de reproducción","My playlists","Mes playlists","Meine Wiedergabelisten","Le mie playlist","As minhas listas de reprodução"),
        listOf("Vídeos que me gustan","Liked videos","Vidéos que j’aime","Videos, die mir gefallen","Video che mi piacciono","Vídeos de que gosto"),
        listOf("Mis vídeos publicados","My uploaded videos","Mes vidéos publiées","Meine hochgeladenen Videos","I miei video caricati","Os meus vídeos publicados"),
        listOf("Consultar","Load","Consulter","Abrufen","Consulta","Consultar"),
        listOf("Más resultados","More results","Plus de résultats","Weitere Ergebnisse","Altri risultati","Mais resultados"),
        listOf("No hay resultados.","No results.","Aucun résultat.","Keine Ergebnisse.","Nessun risultato.","Sem resultados."),
        listOf("No se pudo consultar la lista. Revisa la conexión y los permisos o ábrela en YouTube.","Could not load the list. Check the connection and permissions or open it in YouTube.","Impossible de consulter la liste. Vérifiez la connexion et les autorisations ou ouvrez-la sur YouTube.","Liste konnte nicht geladen werden. Prüfe Verbindung und Berechtigungen oder öffne sie in YouTube.","Impossibile caricare la lista. Controlla connessione e autorizzazioni o aprila su YouTube.","Não foi possível consultar a lista. Verifique a ligação e as permissões ou abra-a no YouTube."),
        listOf("Abrir en YouTube","Open in YouTube","Ouvrir sur YouTube","In YouTube öffnen","Apri su YouTube","Abrir no YouTube"),
        listOf("Identifícate con Google para consultar tus listas privadas.","Sign in with Google to view your private lists.","Connectez-vous avec Google pour consulter vos listes privées.","Melde dich bei Google an, um private Listen abzurufen.","Accedi con Google per consultare le playlist private.","Inicie sessão com Google para consultar listas privadas.")
    )[key][i]
}

internal fun youtubePlaylistEditCopy(language:String,key:Int):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Crear lista privada","Create private playlist","Créer une playlist privée","Private Playlist erstellen","Crea playlist privata","Criar lista privada"),
        listOf("Cambiar nombre","Rename","Renommer","Umbenennen","Rinomina","Mudar nome"),
        listOf("Eliminar lista","Delete playlist","Supprimer la playlist","Playlist löschen","Elimina playlist","Eliminar lista"),
        listOf("Añadir vídeo por enlace","Add video by link","Ajouter une vidéo par lien","Video per Link hinzufügen","Aggiungi video tramite link","Adicionar vídeo por ligação"),
        listOf("Quitar de la lista","Remove from playlist","Retirer de la playlist","Aus Playlist entfernen","Rimuovi dalla playlist","Remover da lista"),
        listOf("Nombre de la lista","Playlist name","Nom de la playlist","Name der Playlist","Nome playlist","Nome da lista"),
        listOf("Enlace del vídeo de YouTube","YouTube video link","Lien de la vidéo YouTube","YouTube-Videolink","Link video YouTube","Ligação do vídeo do YouTube"),
        listOf("Cambio confirmado. Consulta de nuevo la lista.","Change confirmed. Load the list again.","Modification confirmée. Rechargez la liste.","Änderung bestätigt. Liste erneut abrufen.","Modifica confermata. Ricarica la playlist.","Alteração confirmada. Consulte novamente a lista."),
        listOf("No se pudo confirmar el cambio. Consulta la lista antes de repetirlo.","Change could not be confirmed. Reload before retrying.","Modification non confirmée. Rechargez avant de réessayer.","Änderung nicht bestätigt. Vor erneutem Versuch Liste abrufen.","Modifica non confermata. Ricarica prima di riprovare.","Alteração não confirmada. Consulte a lista antes de repetir."),
        listOf("Esta acción modifica tu cuenta de YouTube.","This changes your YouTube account.","Cette action modifie votre compte YouTube.","Dies ändert dein YouTube-Konto.","Questa azione modifica il tuo account YouTube.","Esta ação altera a sua conta YouTube."),
        listOf("Confirmar","Confirm","Confirmer","Bestätigen","Conferma","Confirmar"),
        listOf("Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar")
    )[key][i]
}
