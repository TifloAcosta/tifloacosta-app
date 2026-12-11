package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

internal fun nativeCinemaPersonalText(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Mi colección personal","My personal collection","Ma collection personnelle","Meine persönliche Sammlung","La mia collezione personale","A minha coleção pessoal"),
        listOf("Disponibles sin conexión","Available offline","Disponibles hors ligne","Offline verfügbar","Disponibili offline","Disponíveis offline"),
        listOf("Importar archivos propios","Import your own files","Importer vos fichiers","Eigene Dateien importieren","Importa i tuoi file","Importar ficheiros próprios"),
        listOf("Importar carpeta propia","Import your own folder","Importer votre dossier","Eigenen Ordner importieren","Importa la tua cartella","Importar pasta própria"),
        listOf("Crear carpeta virtual","Create virtual folder","Créer un dossier virtuel","Virtuellen Ordner erstellen","Crea cartella virtuale","Criar pasta virtual"),
        listOf("Renombrar carpeta","Rename folder","Renommer le dossier","Ordner umbenennen","Rinomina cartella","Mudar nome da pasta"),
        listOf("Eliminar carpeta virtual","Remove virtual folder","Supprimer le dossier virtuel","Virtuellen Ordner entfernen","Rimuovi cartella virtuale","Remover pasta virtual"),
        listOf("Las obras se conservan en la colección.","Titles remain in the collection.","Les œuvres restent dans la collection.","Titel bleiben in der Sammlung.","Le opere restano nella collezione.","As obras ficam na coleção."),
        listOf("Mover a carpeta","Move to folder","Déplacer vers un dossier","In Ordner verschieben","Sposta nella cartella","Mover para pasta"),
        listOf("Sin carpeta","No folder","Sans dossier","Ohne Ordner","Senza cartella","Sem pasta"),
        listOf("Eliminar copia local","Delete local copy","Supprimer la copie locale","Lokale Kopie löschen","Elimina copia locale","Eliminar cópia local"),
        listOf("Eliminar todas las copias visibles","Delete all visible copies","Supprimer toutes les copies visibles","Alle sichtbaren Kopien löschen","Elimina tutte le copie visibili","Eliminar todas as cópias visíveis"),
        listOf("Se borrarán solo las copias de TifloAcosta. Los originales no se modifican. La obra activa se conserva.","Only TifloAcosta copies are deleted. Originals are unchanged. The active title is kept.","Seules les copies TifloAcosta seront supprimées. Les originaux et l’œuvre active sont conservés.","Nur TifloAcosta-Kopien werden gelöscht. Originale und aktiver Titel bleiben erhalten.","Saranno eliminate solo le copie TifloAcosta. Originali e opera attiva restano.","Só as cópias TifloAcosta serão eliminadas. Originais e obra ativa mantêm-se."),
        listOf("Archivos incorporados","Imported files","Fichiers importés","Importierte Dateien","File importati","Ficheiros importados"),
        listOf("Duplicados omitidos","Duplicates skipped","Doublons ignorés","Duplikate übersprungen","Duplicati ignorati","Duplicados ignorados"),
        listOf("Errores","Errors","Erreurs","Fehler","Errori","Erros"),
        listOf("Nombre de carpeta","Folder name","Nom du dossier","Ordnername","Nome cartella","Nome da pasta"),
        listOf("Todas las obras","All titles","Toutes les œuvres","Alle Titel","Tutte le opere","Todas as obras"),
        listOf("Copias eliminadas","Copies deleted","Copies supprimées","Gelöschte Kopien","Copie eliminate","Cópias eliminadas"),
        listOf("Bytes de archivos eliminados","Deleted file bytes","Octets supprimés","Gelöschte Dateibytes","Byte dei file eliminati","Bytes dos ficheiros eliminados"),
        listOf("Selecciona únicamente archivos que tengas derecho a conservar. Esta colección no descarga catálogos externos.","Select only files you are entitled to keep. This collection does not download external catalogues.","Sélectionnez uniquement les fichiers que vous pouvez conserver. Aucun catalogue externe n’est téléchargé.","Wähle nur Dateien, die du behalten darfst. Externe Kataloge werden nicht heruntergeladen.","Seleziona solo file che puoi conservare. Non vengono scaricati cataloghi esterni.","Seleciona apenas ficheiros que podes conservar. Não são descarregados catálogos externos."),
        listOf("Descargar para escuchar sin conexión","Download for offline listening","Télécharger pour écouter hors ligne","Zum Offline-Hören herunterladen","Scarica per ascoltare offline","Descarregar para ouvir offline"),
        listOf("Copia privada de Audiocinemateca. No redistribuir. Una descarga individual a la vez.","Private Audiocinemateca copy. Do not redistribute. One individual download at a time.","Copie privée Audiocinemateca. Ne pas redistribuer. Un téléchargement à la fois.","Private Audiocinemateca-Kopie. Nicht weitergeben. Ein Download zur Zeit.","Copia privata Audiocinemateca. Non ridistribuire. Un download alla volta.","Cópia privada Audiocinemateca. Não redistribuir. Uma descarga de cada vez."),
        listOf("Descargar solo por Wi-Fi","Download over Wi-Fi only","Télécharger uniquement en Wi-Fi","Nur über WLAN herunterladen","Scarica solo via Wi-Fi","Descarregar apenas por Wi-Fi"),
        listOf("Autorizar datos móviles esta vez","Allow mobile data this time","Autoriser les données mobiles cette fois","Mobile Daten diesmal erlauben","Consenti dati mobili questa volta","Autorizar dados móveis desta vez"),
        listOf("Descarga completada","Download complete","Téléchargement terminé","Download abgeschlossen","Download completato","Descarga concluída"),
        listOf("Ya disponible sin conexión","Already available offline","Déjà disponible hors ligne","Bereits offline verfügbar","Già disponibile offline","Já disponível offline"),
        listOf("Reproducir archivo sin importar","Play file without importing","Lire sans importer","Datei ohne Import abspielen","Riproduci senza importare","Reproduzir sem importar"),
        listOf("El proveedor de archivos decide si necesita descargarlo antes. Puedes importar una copia si no admite reproducción directa.","The file provider decides whether it needs to download first. Import a copy if direct playback is unavailable.","Le fournisseur décide si le téléchargement préalable est nécessaire. Importez une copie si la lecture directe est indisponible.","Der Dateianbieter entscheidet, ob ein Download nötig ist. Importiere bei Bedarf eine Kopie.","Il fornitore decide se occorre scaricare prima. Importa una copia se la riproduzione diretta non è disponibile.","O fornecedor decide se precisa de descarregar primeiro. Importe uma cópia se a reprodução direta não estiver disponível."),
        listOf("Descargas oficiales de Tape Territory","Official Tape Territory downloads","Téléchargements officiels de Tape Territory","Offizielle Downloads von Tape Territory","Download ufficiali di Tape Territory","Descargas oficiais de Tape Territory"),
        listOf("Descargar audio audiodescrito","Download described audio","Télécharger l’audio décrit","Audiodeskription herunterladen","Scarica audio descritto","Descarregar áudio audiodescrito"),
        listOf("Se guardará la banda sonora audiodescrita oficial, sin vídeo, para escuchar sin conexión.","The official described soundtrack, without video, will be saved for offline listening.","La bande sonore audiodécrite officielle sera enregistrée sans vidéo.","Die offizielle audiodeskribierte Tonspur ohne Video wird gespeichert.","Verrà salvata la traccia audiodescritta ufficiale, senza video.","Será guardada a banda sonora audiodescrita oficial, sem vídeo."),
        listOf("Descarga directa no disponible. Utiliza las descargas oficiales del proveedor.","Direct download unavailable. Use the publisher’s official downloads.","Téléchargement direct indisponible. Utilisez les téléchargements officiels.","Direkter Download nicht verfügbar. Verwende die offiziellen Downloads.","Download diretto non disponibile. Usa i download ufficiali.","Descarga direta indisponível. Utilize as descargas oficiais.")
    )[key][index]
}

@Composable
internal fun NativeCinemaPersonalScreen(language:String,offlineOnly:Boolean=false,onBack:()->Unit){
    val c=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val stream by NativeStreamPlaybackService.state.collectAsState()
    fun t(key:Int)=nativeCinemaPersonalText(language,key)
    fun m(key:String)=NativeMusicText.get(language,key)
    fun cinema(key:String)=NativeCinemaText.get(language,key)
    var data by remember{mutableStateOf(NativeCinemaPersonal.snapshot(c))}
    var folder by rememberSaveable{mutableStateOf<String?>(null)}
    var showFavorites by rememberSaveable{mutableStateOf(false)}
    var query by rememberSaveable{mutableStateOf("")}
    var job by remember{mutableStateOf<Job?>(null)}
    var status by remember{mutableStateOf("")}
    var editing by remember{mutableStateOf(false)}
    var renaming by remember{mutableStateOf<NativeCinemaPersonalFolder?>(null)}
    var deleting by remember{mutableStateOf<NativeCinemaPersonalFolder?>(null)}
    var moving by remember{mutableStateOf<NativeCinemaPersonalItem?>(null)}
    var removing by remember{mutableStateOf<Set<String>?>(null)}
    fun runWork(action:suspend()->Unit){
        if(job!=null)return
        job=scope.launch{
            try{action()}catch(e:CancellationException){status=m("cancel");throw e}catch(_:Exception){status=m("error")}
            finally{withContext(NonCancellable){data=withContext(Dispatchers.IO){NativeCinemaPersonal.snapshot(c)};job=null}}
        }
    }
    fun report(a:Int,b:Int,d:Int){status=t(13)+": "+a+". "+t(14)+": "+b+". "+t(15)+": "+d}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        val target=folder
        if(uris.isNotEmpty())runWork{
            var a=0;var b=0;var d=0
            for(uri in uris.distinct()){
                currentCoroutineContext().ensureActive()
                try{if(NativeCinemaPersonal.importFile(c,uri,target))a++ else b++}
                catch(e:CancellationException){throw e}catch(_:Exception){d++}
                report(a,b,d)
            }
        }
    }
    val documentPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null && job==null)runWork{
            val title=withContext(Dispatchers.IO){c.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null} ?: uri.lastPathSegment.orEmpty()}
            NativeStreamPlaybackService.startPersonalDocumentCinema(c,title,uri)
        }
    }
    val treePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
        if(uri!=null)runWork{NativeCinemaPersonal.importTree(c,uri){a,b,d->withContext(Dispatchers.Main){report(a,b,d)}}}
    }
    fun back(){if(job!=null)job?.cancel() else if(folder!=null)folder=null else onBack()}
    BackHandler{back()}
    val visible=data.items.filter{(offlineOnly||it.providerKey==null)&&NativeCinemaPersonal.file(c,it)!=null&&(folder==null||it.folder==folder)&&(!showFavorites||it.favorite)&&it.title.contains(query,ignoreCase=true)}
        .sortedBy{it.title.lowercase(java.util.Locale.ROOT)}
    Scaffold{padding->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{
                TextButton(onClick={back()}){Text(NativeUiText.get(language,"back"))}
                Text(t(if(offlineOnly)1 else 0),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics{heading()})
                if(stream.cinema){NativeCinemaVideoSurface(stream);NativeStreamTransport()}
                if(!offlineOnly) Text(t(20))
                if(!offlineOnly){
                    Button(onClick={picker.launch(arrayOf("audio/*","video/*"))},enabled=job==null){Text(t(2))}
                    OutlinedButton(onClick={documentPicker.launch(arrayOf("audio/*","video/*"))},enabled=job==null){Text(t(27))}
                    Text(t(28))
                    OutlinedButton(onClick={treePicker.launch(null)},enabled=job==null){Text(t(3))}
                    OutlinedButton(onClick={renaming=null;editing=true},enabled=job==null){Text(t(4))}
                }
                if(job!=null){Text(m("loading"));TextButton(onClick={job?.cancel()}){Text(m("cancel"))}}
                if(status.isNotBlank())Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                OutlinedTextField(query,{query=it},label={Text(cinema("titleQuery"))},singleLine=true)
                OutlinedButton(onClick={showFavorites=!showFavorites},modifier=Modifier.semantics{selected=showFavorites}){Text(cinema("favorites"))}
                if(folder!=null)OutlinedButton(onClick={folder=null}){Text(t(17))}
            }
            if(!offlineOnly&&folder==null)items(data.folders,key={it.id}){row->
                Column{
                    Button(onClick={folder=row.id}){Text(row.name+" ("+data.items.count{it.folder==row.id}+")")}
                    TextButton(onClick={renaming=row;editing=true},enabled=job==null){Text(t(5)+": "+row.name)}
                    TextButton(onClick={deleting=row},enabled=job==null){Text(t(6)+": "+row.name)}
                }
            }
            items(visible,key={it.id}){row->
                Column{
                    Text(row.title,modifier=Modifier.semantics{heading()})
                    if(row.providerKey!=null)Text(if(row.providerKey.startsWith("tape-territory:"))"Tape Territory" else "Audiocinemateca")
                    Text(android.text.format.Formatter.formatFileSize(c,row.size))
                    Button(onClick={try{NativeStreamPlaybackService.startPersonalCinema(c,row.id)}catch(_:Exception){status=m("error")}},enabled=job==null){Text(cinema("resume")+": "+row.title)}
                    TextButton(onClick={runWork{withContext(Dispatchers.IO){NativeCinemaPersonal.favorite(c,row.id)}}},enabled=job==null){Text(cinema(if(row.favorite)"removeFavorite" else "addFavorite")+": "+row.title)}
                    if(!offlineOnly)TextButton(onClick={moving=row},enabled=job==null){Text(t(8)+": "+row.title)}
                    TextButton(onClick={removing=setOf(row.id)},enabled=job==null&&stream.url!="personal-cinema:"+row.id){Text(t(10)+": "+row.title)}
                }
            }
            if(visible.isNotEmpty())item{Button(onClick={removing=visible.map{it.id}.toSet()},enabled=job==null){Text(t(11))}}
        }
    }
    if(editing){
        var name by remember(renaming){mutableStateOf(renaming?.name.orEmpty())}
        AlertDialog(onDismissRequest={editing=false},title={Text(t(if(renaming==null)4 else 5))},
            text={OutlinedTextField(name,{name=it.take(150)},label={Text(t(16))})},
            confirmButton={TextButton(enabled=name.isNotBlank(),onClick={val id=renaming?.id;editing=false;runWork{withContext(Dispatchers.IO){if(id==null)NativeCinemaPersonal.createFolder(c,name)else NativeCinemaPersonal.renameFolder(c,id,name)}}}){Text(m("save"))}},
            dismissButton={TextButton(onClick={editing=false}){Text(m("cancel"))}})
    }
    deleting?.let{row->AlertDialog(onDismissRequest={deleting=null},title={Text(t(6)+": "+row.name)},text={Text(t(7))},
        confirmButton={TextButton(onClick={deleting=null;runWork{withContext(Dispatchers.IO){NativeCinemaPersonal.removeFolder(c,row.id)}}}){Text(t(6))}},
        dismissButton={TextButton(onClick={deleting=null}){Text(m("cancel"))}})}
    moving?.let{row->AlertDialog(onDismissRequest={moving=null},title={Text(t(8)+": "+row.title)},
        text={Column{
            TextButton(onClick={moving=null;runWork{withContext(Dispatchers.IO){NativeCinemaPersonal.move(c,row.id,null)}}}){Text(t(9))}
            LazyColumn(Modifier.heightIn(max=300.dp)){items(data.folders,key={it.id}){f->TextButton(onClick={moving=null;runWork{withContext(Dispatchers.IO){NativeCinemaPersonal.move(c,row.id,f.id)}}}){Text(f.name)}}}
        }},confirmButton={TextButton(onClick={moving=null}){Text(m("cancel"))}})}
    removing?.let{ids->AlertDialog(onDismissRequest={removing=null},title={Text(t(10)+": "+ids.size)},text={Text(t(12))},
        confirmButton={TextButton(onClick={removing=null;runWork{val (n,bytes,failed)=withContext(Dispatchers.IO){NativeCinemaPersonal.remove(c,ids)};status=t(18)+": "+n+". "+t(19)+": "+bytes+". "+t(15)+": "+failed}}){Text(t(10))}},
        dismissButton={TextButton(onClick={removing=null}){Text(m("cancel"))}})}
}
