package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun NativeYouTubeAccountCollections(account:NativeYouTubeAccount,language:String,english:Boolean,
    onAuthorize:()->Unit,onPlay:(CatalogItem)->Unit,onBack:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val generation=account.sessionGeneration
    var kind by remember(generation){mutableStateOf("")}
    var playlistID by remember(generation){mutableStateOf<String?>(null)}
    var title by remember(generation){mutableStateOf("")}
    var results by remember(generation){mutableStateOf<List<CatalogItem>>(emptyList())}
    var token by remember(generation){mutableStateOf("")}
    var busy by remember(generation){mutableStateOf(false)}
    var loaded by remember(generation){mutableStateOf(false)}
    var failed by remember(generation){mutableStateOf(false)}
    var job by remember(generation){mutableStateOf<Job?>(null)}
    fun tr(key:Int)=youtubeAccountCollectionCopy(language,key)

    fun reset(){
        job?.cancel();job=null;results=emptyList();token="";busy=false;loaded=false;failed=false
    }
    fun choose(next:String,label:String,id:String?=null){
        reset();kind=next;title=label;playlistID=id
    }
    fun back(){
        if(kind=="playlist-items")choose("playlists",tr(1))
        else if(kind.isNotBlank()){reset();kind="";playlistID=null;title=""}
        else onBack()
    }
    fun load(more:Boolean){
        if(!account.authenticated || busy || (more && token.isBlank()))return
        busy=true;failed=false
        val currentKind=kind
        val id=playlistID
        val cursor=if(more)token else ""
        job=scope.launch{
            try{
                val page=account.accountCollection(currentKind,id,cursor)
                if(generation!=account.sessionGeneration || kind!=currentKind || playlistID!=id)return@launch
                results=if(more)results+page.videos else page.videos
                token=page.nextPage
                loaded=true
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(generation==account.sessionGeneration)failed=true}
            finally{if(generation==account.sessionGeneration){busy=false;job=null}}
        }
    }

    DisposableEffect(generation){onDispose{job?.cancel()}}
    BackHandler{back()}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(onClick={back()}){Text(NativeUiText.get(language,"back"))}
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
                Button(enabled=!busy,onClick={load(false)}){Text(tr(4))}
                if(busy)CircularProgressIndicator()
                if(failed)Text(tr(7),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                if(loaded && results.isEmpty())Text(tr(6))
                LazyColumn(Modifier.heightIn(max=320.dp)){
                    items(results.size){index->
                        val item=results[index]
                        if(item.category=="youtube-playlist"){
                            TextButton(onClick={choose("playlist-items",item.title,item.id)}){Text(item.title)}
                        }else NativeYouTubeListRow(item,english,account,onAuthorize,onPlay={onPlay(item)})
                    }
                    if(token.isNotBlank())item{
                        TextButton(enabled=!busy,onClick={load(true)}){Text(tr(5))}
                    }
                }
            }
        }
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
