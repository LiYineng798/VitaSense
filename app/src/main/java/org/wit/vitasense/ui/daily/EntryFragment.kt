package org.wit.vitasense.ui.daily

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.location.LocationManager
import android.media.*
import android.net.Uri
import android.os.*
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import androidx.fragment.app.viewModels
import androidx.lifecycle.*
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.wit.vitasense.db.Media
import org.wit.vitasense.db.Place
import org.wit.vitasense.db.entity.MoodRecordEntity
import org.wit.vitasense.mobile.granted
import org.wit.vitasense.model.MoodType
import java.io.*
import java.time.LocalDate
import java.util.UUID

class EntryDraft : ViewModel() {
    var loaded=false
    var old: MoodRecordEntity? = null
    var note=""
    var mood="Calm"
    var intensity=5
    var tags=listOf<String>()
    var place: Place?=null
    val media=mutableListOf<Media>()
    var camera: File?=null
    override fun onCleared() { camera?.delete() }
}

internal fun LinearLayout.photo(item: Media, click: () -> Unit) {
    val image=ImageView(context)
    image.scaleType=ImageView.ScaleType.CENTER_CROP
    image.round(soft,14)
    image.clipToOutline=true
    image.contentDescription="Journal photo"
    image.isFocusable=true
    image.setOnClickListener { click() }
    image.addOnAttachStateChangeListener(object: android.view.View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: android.view.View) {
            v.findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
                val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(item.bytes,0,item.bytes.size) }
                if (image.isAttachedToWindow) image.setImageBitmap(bmp)
            }
        }
        override fun onViewDetachedFromWindow(v: android.view.View) = Unit
    })
    addView(image,LinearLayout.LayoutParams(-1,context.dp(158)).apply { topMargin=context.dp(8) })
}

internal fun Context.showPhoto(item: Media) {
    val image=ImageView(this)
    image.adjustViewBounds=true
    image.setImageBitmap(BitmapFactory.decodeByteArray(item.bytes,0,item.bytes.size))
    MaterialAlertDialogBuilder(this).setView(image).setPositiveButton("Done",null).show()
}

private fun imageBytes(ctx: Context,uri: Uri): ByteArray {
    val src=ImageDecoder.createSource(ctx.contentResolver,uri)
    val bitmap=ImageDecoder.decodeBitmap(src) { decoder,info,_ ->
        val size=maxOf(info.size.width,info.size.height)
        if (size>1280) decoder.setTargetSampleSize((size+1279)/1280)
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().use { stream ->
        bitmap.compress(Bitmap.CompressFormat.JPEG,82,stream)
        require(stream.size() in 1..950000)
        stream.toByteArray()
    }
}

class EntryFragment : DailyScreen("Journal entry") {
    private val draft: EntryDraft by viewModels()
    private val date get() = arguments?.getString("date") ?: LocalDate.now().toString()
    private var snapshot: (() -> Unit)? = null
    private var attachments: LinearLayout? = null
    private var mic: TextView? = null
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var audioFile: File? = null
    private var locating: android.os.CancellationSignal? = null
    private var loading=0

    private val pick = registerForActivityResult(OpenMultipleDocuments()) { uris ->
        uris.take((6-draft.media.size).coerceAtLeast(0)).forEach { addPhoto(it) }
    }
    private val camera = registerForActivityResult(TakePicture()) { ok ->
        val file = draft.camera ?: return@registerForActivityResult
        draft.camera=null
        if (ok) addPhoto(Uri.fromFile(file),file) else file.delete()
    }
    private val audio = registerForActivityResult(RequestPermission()) {
        if (it) record() else message("Microphone access denied")
    }
    private val location = registerForActivityResult(RequestMultiplePermissions()) {
        if (ctx.granted(ACCESS_COARSE_LOCATION)) locate() else message("Location access denied")
    }

    private fun addPhoto(uri: Uri, file: File?=null) {
        val context=ctx.applicationContext
        loading++
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val bytes=withContext(Dispatchers.IO) { imageBytes(context,uri) }
                if (draft.media.size < 6) draft.media += Media("",UUID.randomUUID().toString(),"photo",bytes)
                showMedia()
            } catch(e: CancellationException) { throw e }
            catch (_:Exception) { message("Can't read this image") }
            finally { loading--; file?.delete() }
        }
    }

    private fun takePhoto() {
        val dir=File(ctx.cacheDir,"camera").apply { mkdirs() }
        val file=File.createTempFile("entry",".jpg",dir)
        draft.camera=file
        runCatching { camera.launch(FileProvider.getUriForFile(ctx,ctx.packageName+".reports",file)) }
            .onFailure { file.delete(); draft.camera=null; message("Camera unavailable") }
    }

    @Suppress("DEPRECATION")
    private fun record() {
        if (draft.media.size+loading>=6) return message("Six attachments per entry")
        val temp=File.createTempFile("voice",".m4a",ctx.cacheDir)
        audioFile=temp
        stopPlayer()
        try {
            val r=if (Build.VERSION.SDK_INT>=31) MediaRecorder(ctx) else MediaRecorder()
            recorder=r
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setOutputFile(temp.path)
            r.setMaxDuration(90000)
            r.setOnInfoListener { _,what,_ -> if (what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) finishVoice() }
            r.prepare()
            r.start()
            mic?.text="Stop recording"
        } catch (_: Exception) {
            recorder?.release()
            recorder=null
            temp.delete()
            message("Microphone unavailable")
        }
    }

    private fun finishVoice() {
        val r=recorder ?: return
        recorder=null
        val file=audioFile
        try {
            runCatching { r.stop() }
            if (file!=null && file.length() in 512L..950000L && draft.media.size<6) {
                draft.media += Media("",UUID.randomUUID().toString(),"audio",file.readBytes())
            } else message("Recording too short")
        } finally {
            r.release()
            file?.delete()
            mic?.text="Record voice"
            showMedia()
        }
    }

    private fun stopPlayer() { player?.release(); player=null }

    private fun play(item: Media) {
        if (recorder!=null) return
        if (player!=null) { stopPlayer(); showMedia(); return }
        val f=File.createTempFile("play",".m4a",ctx.cacheDir)
        try {
            f.writeBytes(item.bytes)
            val p=MediaPlayer()
            player=p
            p.setDataSource(f.path)
            p.setOnCompletionListener { stopPlayer(); showMedia() }
            p.prepare()
            p.start()
            showMedia()
        } catch (_:Exception) { stopPlayer(); message("Playback unavailable") }
        finally { f.delete() }
    }

    @SuppressLint("MissingPermission")
    private fun locate() {
        val mgr=ctx.getSystemService(LocationManager::class.java)
        val provider=listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)
            .firstOrNull { mgr.isProviderEnabled(it) && (it!=LocationManager.GPS_PROVIDER || ctx.granted(ACCESS_FINE_LOCATION)) }
            ?: return message("Turn on location")
        locating?.cancel()
        val cancel=android.os.CancellationSignal()
        locating=cancel
        showMedia()
        LocationManagerCompat.getCurrentLocation(mgr,provider,cancel,ctx.mainExecutor) { loc ->
            if (cancel.isCanceled || view==null) return@getCurrentLocation
            locating=null
            if (loc==null) message("No location fix") else draft.place=Place("",loc.latitude,loc.longitude)
            showMedia()
        }
    }

    private fun showMedia() {
        val list=attachments ?: return
        list.removeAllViews()
        val point=draft.place
        list.row(when {
            point!=null -> "%.4f°, %.4f°".format(point.lat,point.lon)
            locating!=null -> "Finding location"
            else -> "Location"
        },when { point!=null -> "Remove"; locating!=null -> "Cancel"; else -> "Add" }) {
            if (point!=null || locating!=null) {
                locating?.cancel(); locating=null; draft.place=null; showMedia()
            } else if (ctx.granted(ACCESS_COARSE_LOCATION)) locate()
            else location.launch(arrayOf(ACCESS_COARSE_LOCATION,ACCESS_FINE_LOCATION))
        }
        for ((i,item) in draft.media.withIndex()) {
            if (item.kind=="photo") list.photo(item) { ctx.showPhoto(item) }
            else list.row("Voice memo",if (player!=null) "Stop" else "Play") { play(item) }
            list.row(if (item.kind=="photo") "Photo ${i+1}" else "Recording ${i+1}","Remove") {
                stopPlayer()
                draft.media.remove(item)
                showMedia()
            }
        }
    }

    override suspend fun render(root: LinearLayout) {
        if (!draft.loaded) {
            val id=arguments?.getString("entry")
            if (id!=null) {
                val old=repo.moods().find { it.cloudId==id } ?: error("Missing entry")
                val detail=repo.local.journal().find { it.cloudId==id }
                draft.old=old
                draft.note=old.note.orEmpty()
                draft.mood=MoodType.entries.find { it.name==old.moodType }?.displayName ?: "Calm"
                draft.tags=detail?.tags?.split(", ").orEmpty()
                draft.intensity=detail?.intensity ?: 5
                draft.place=repo.local.places().find { it.cloudId==id }
                draft.media.addAll(repo.local.media(id))
            }
            draft.loaded=true
        }
        root.box().apply {
            label(date,14,muted)
            val note=input("Note",draft.note,3)
            val mood=options(MoodType.entries.map { it.displayName },listOf(draft.mood))
            val intensity=scale("Intensity",draft.intensity)
            val tags=options(listOf("Work","Study","Family","Friends","Sleep","Exercise","Weather","Health"),draft.tags,false)
            snapshot={
                draft.note=note.text.toString()
                draft.intensity=intensity.progress
                draft.mood=mood().firstOrNull() ?: "Calm"
                draft.tags=tags()
            }
        }
        root.box().apply {
            line().apply {
                fun option(title: String, block: () -> Unit) = label(title,15,accent,true).apply {
                    minHeight=ctx.dp(48)
                    gravity=Gravity.CENTER
                    isFocusable=true
                    setOnClickListener {
                        if (draft.media.size+loading>=6 && recorder==null) message("Six attachments per entry")
                        else block()
                    }
                }
                option("Photos") { if (recorder==null) pick.launch(arrayOf("image/*")) }
                option("Camera") { if (recorder==null) takePhoto() }
            }
            mic = label("Record voice",16,accent,true).apply {
                minHeight=ctx.dp(48)
                gravity=Gravity.CENTER_VERTICAL
                isFocusable=true
                setOnClickListener {
                    if (recorder!=null) finishVoice()
                    else if (ctx.granted(RECORD_AUDIO)) record()
                    else audio.launch(RECORD_AUDIO)
                }
            }
            attachments=LinearLayout(ctx).apply { orientation=LinearLayout.VERTICAL }
            addView(attachments,-1,-2)
            showMedia()
        }
        root.button("Save entry") {
            if (loading>0 || locating!=null) return@button message("Waiting for attachments")
            finishVoice()
            snapshot?.invoke()
            val type=MoodType.entries.first { it.displayName==draft.mood }
            save {
                repo.journal(draft.old,date,type,draft.note,draft.intensity,draft.tags.joinToString(", "),draft.media.toList(),draft.place)
                findNavController().navigateUp()
            }
        }
    }
    override fun onStop() {
        snapshot?.invoke()
        stopPlayer()
        finishVoice()
        super.onStop()
    }
    override fun onDestroyView() {
        locating?.cancel()
        locating=null
        attachments=null
        mic=null
        snapshot=null
        super.onDestroyView()
    }
}
