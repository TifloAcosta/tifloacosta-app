package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class NativeYouTubeComment(val id:String,val author:String,val text:String,val publishedAt:String,val replyCount:Int)
internal data class NativeYouTubeCommentPage(val items:List<NativeYouTubeComment>,val nextPageToken:String)
internal fun nativeCommentCopy(language:String,key:Int):String {
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Comentarios","Comments","Commentaires","Kommentare","Commenti","Comentários"),
        listOf("Consultar comentarios","Load comments","Consulter les commentaires","Kommentare laden","Carica commenti","Consultar comentários"),
        listOf("Más resultados","More results","Plus de résultats","Weitere Ergebnisse","Altri risultati","Mais resultados"),
        listOf("No hay resultados.","No results.","Aucun résultat.","Keine Ergebnisse.","Nessun risultato.","Sem resultados."),
        listOf("Respuestas","Replies","Réponses","Antworten","Risposte","Respostas"),
        listOf("Consultar respuestas","Load replies","Consulter les réponses","Antworten laden","Carica risposte","Consultar respostas"),
        listOf("Escribir respuesta pública","Write a public reply","Écrire une réponse publique","Öffentliche Antwort schreiben","Scrivi una risposta pubblica","Escrever resposta pública"),
        listOf("Publicar respuesta","Publish reply","Publier la réponse","Antwort veröffentlichen","Pubblica risposta","Publicar resposta"),
        listOf("La respuesta será pública en YouTube.","Your reply will be public on YouTube.","Votre réponse sera publique sur YouTube.","Deine Antwort wird auf YouTube öffentlich sein.","La risposta sarà pubblica su YouTube.","A resposta será pública no YouTube."),
        listOf("Respuesta publicada.","Reply published.","Réponse publiée.","Antwort veröffentlicht.","Risposta pubblicata.","Resposta publicada."),
        listOf("Comprueba las respuestas antes de volver a publicar.","Check the replies before posting again.","Vérifiez les réponses avant de republier.","Prüfe die Antworten vor erneutem Veröffentlichen.","Controlla le risposte prima di pubblicare di nuovo.","Verifica as respostas antes de publicar novamente."),
        listOf("Inicia sesión con Google para responder.","Sign in with Google to reply.","Connectez-vous avec Google pour répondre.","Melde dich bei Google an, um zu antworten.","Accedi con Google per rispondere.","Inicia sessão com Google para responder."),
        listOf("Actualizando…","Loading…","Chargement…","Wird geladen…","Caricamento…","A carregar…"),
        listOf("Cerrar","Close","Fermer","Schließen","Chiudi","Fechar"),
        listOf("Volver a comentarios","Back to comments","Retour aux commentaires","Zurück zu Kommentaren","Torna ai commenti","Voltar aos comentários"),
        listOf("Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar")
    )[key][i]
}

@Composable
internal fun NativeYouTubeCommentsDialog(videoId:String,account:NativeYouTubeAccount,language:String,onClose:()->Unit) {
    var parent by remember(videoId){mutableStateOf<NativeYouTubeComment?>(null)}
    // Keep the loaded top-level page when returning from replies.
    var threads by remember(videoId){mutableStateOf(emptyList<NativeYouTubeComment>())}
    var threadsToken by remember(videoId){mutableStateOf("")}
    var threadsConsumed by remember(videoId){mutableStateOf(emptySet<String>())}
    var threadsLoaded by remember(videoId){mutableStateOf(false)}
    var replies by remember(videoId,parent?.id){mutableStateOf(emptyList<NativeYouTubeComment>())}
    var repliesToken by remember(videoId,parent?.id){mutableStateOf("")}
    var repliesConsumed by remember(videoId,parent?.id){mutableStateOf(emptySet<String>())}
    var repliesLoaded by remember(videoId,parent?.id){mutableStateOf(false)}
    var loading by remember(videoId){mutableStateOf(false)}
    var sending by remember(videoId){mutableStateOf(false)}
    var refreshRequired by remember(videoId,parent?.id){mutableStateOf(false)}
    var status by remember(videoId,parent?.id){mutableStateOf("")}
    var draft by remember(videoId,parent?.id,account.sessionGeneration){mutableStateOf("")}
    var confirm by remember(videoId,parent?.id,account.sessionGeneration){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    fun label(key:Int)=nativeCommentCopy(language,key)
    val items=if(parent==null)threads else replies
    val token=if(parent==null)threadsToken else repliesToken
    val loaded=if(parent==null)threadsLoaded else repliesLoaded
    fun load(more:Boolean=false) {
        if(loading||sending||more&&token.isBlank())return
        val target=parent?.id
        val requested=if(more)token else ""
        val consumed=if(target==null)threadsConsumed else repliesConsumed
        if(more&&requested in consumed)return
        loading=true;status=""
        scope.launch {
            try {
                val page=account.commentPage(videoId,target,requested)
                if(parent?.id!=target)return@launch
                val seen=(if(more)consumed else emptySet())+requested
                val next=page.nextPageToken.takeUnless{it in seen}.orEmpty()
                if(target==null){
                    threads=((if(more)threads else emptyList())+page.items).distinctBy{it.id}
                    threadsToken=next;threadsConsumed=seen;threadsLoaded=true
                }else{
                    replies=((if(more)replies else emptyList())+page.items).distinctBy{it.id}
                    repliesToken=next;repliesConsumed=seen;repliesLoaded=true
                    if(!more)refreshRequired=false
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){status=e.message.orEmpty()}
            finally{loading=false}
        }
    }
    fun send() {
        val target=parent?.id?:return
        val text=draft.trim()
        if(sending||loading||refreshRequired||account.busy||!account.authenticated||text.isBlank()||text.length>10000)return
        val generation=account.sessionGeneration
        sending=true;refreshRequired=true;confirm=false
        scope.launch {
            try {
                val ok=account.publishReply(videoId,target,text)
                if(generation==account.sessionGeneration&&parent?.id==target){
                    if(ok)draft=""
                    status=(if(ok)label(9) else account.message)+" "+label(10)
                }
            }finally{sending=false}
        }
    }
    AlertDialog(
        onDismissRequest={if(!sending&&!loading)onClose()},
        title={Text(label(if(parent==null)0 else 4))},
        text={
            Column(Modifier.heightIn(max=430.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                parent?.let { row ->
                    Text(row.author,style=MaterialTheme.typography.titleMedium)
                    Text(row.text)
                    TextButton(enabled=!loading&&!sending,onClick={parent=null}){Text(label(14))}
                }
                TextButton(enabled=!loading&&!sending,onClick={load()}){Text(label(if(parent==null)1 else 5))}
                if(loading||sending)Text(label(12),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                if(loaded&&items.isEmpty())Text(label(3))
                items.forEach { row ->
                    Text(row.author,style=MaterialTheme.typography.titleMedium)
                    Text(row.text)
                    if(row.publishedAt.isNotBlank())Text(row.publishedAt)
                    if(parent==null)TextButton(enabled=!loading&&!sending,onClick={parent=row}){Text(label(4)+": "+row.replyCount)}
                    HorizontalDivider()
                }
                if(token.isNotBlank())TextButton(enabled=!loading&&!sending,onClick={load(true)}){Text(label(2))}
                if(parent!=null){
                    if(account.authenticated){
                        OutlinedTextField(draft,{draft=it.take(10000)},label={Text(label(6))},enabled=!sending,modifier=Modifier.fillMaxWidth())
                        TextButton(enabled=draft.isNotBlank()&&!sending&&!loading&&!account.busy&&!refreshRequired,onClick={confirm=true}){Text(label(7))}
                    }else Text(label(11))
                }
                if(status.isNotBlank())Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
            }
        },
        confirmButton={TextButton(enabled=!sending&&!loading,onClick=onClose){Text(label(13))}}
    )
    if(confirm)AlertDialog(
        onDismissRequest={confirm=false},
        title={Text(label(8))},
        confirmButton={TextButton(onClick={send()}){Text(label(7))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(label(15))}}
    )
}
