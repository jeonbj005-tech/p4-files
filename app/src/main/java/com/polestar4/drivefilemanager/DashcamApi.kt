package com.polestar4.drivefilemanager

import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Polestar 4 factory DVR gallery protocol used by Polaris 3.2. */
class DashcamApi {
    data class Category(val type:String,val label:String,val path:String,val count:Int)
    data class Media(val type:String,val id:String,val name:String,val size:Long,val dateTime:Long,val duration:Int,val url:String)

    companion object {
        val shared by lazy { DashcamApi() }
        private const val BASE="http://198.18.37.20"
        private const val STATUS="/status?app=gallery"
        private const val MEDIA_DIRS="/mediaDirList?app=gallery"
        private const val MODE="/status"
        private const val ENTER_BODY="{\"app\":\"gallery\",\"recording\":\"enter-file-list\"}"
        private const val NORMAL_BODY="{\"app\":\"gallery\",\"recording\":\"normal\"}"
    }
    private val sessionManager = DvrSessionManager(
        isInFileList = { isInFileList() },
        enterFileList = { enterFileList() },
        leaveFileList = { leaveFileList() },
        log = { transition ->
            android.util.Log.i("P4DvrSession", "${transition.timestamp} ${transition.previous}->${transition.target} ${transition.reason} ${transition.result}")
        }
    )
    private class DvrHttpException(val code:Int,val detail:String):IOException("DVR HTTP $code: ${detail.take(200)}")

    private fun connection(url:String)=((URL(url).openConnection()) as HttpURLConnection).apply {
        connectTimeout=8_000
        readTimeout=25_000
        instanceFollowRedirects=true
        setRequestProperty("Accept-Encoding","identity")
    }

    private fun response(c:HttpURLConnection):String {
        val code=c.responseCode
        val body=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
        if(code !in 200..299)throw DvrHttpException(code,body)
        return body
    }

    private fun get(path:String):String { val c=connection(BASE+path);return try{response(c)}finally{c.disconnect()} }

    private fun postMode(body:String){
        val c=connection(BASE+MODE).apply {
            requestMethod="POST"
            doOutput=true
            setRequestProperty("Content-Type","application/json; charset=utf-8")
        }
        try {
            c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
            val result=JSONObject(response(c)).optString("result")
            if(result!="ok")throw IOException("DVR mode change rejected: $result")
        } finally { c.disconnect() }
    }

    private fun array(json:JSONObject):JSONArray? =
        listOf("list","files","data","items").firstNotNullOfOrNull{json.optJSONArray(it)}
            ?: json.keys().asSequence().mapNotNull{json.optJSONArray(it)}.firstOrNull()

    private fun isInFileList():Boolean=try{
        JSONObject(get(STATUS)).optString("recording")=="in-file-list"
    }catch(_:Exception){false}

    /** Read only: used by the background wake probe without changing DVR mode or listing files. */
    fun probeRecordingState():String{
        val c=connection(BASE+STATUS).apply{connectTimeout=10_000;readTimeout=10_000}
        return try{JSONObject(response(c)).optString("recording").ifBlank{"unknown"}}finally{c.disconnect()}
    }

    fun enterFileList():Boolean{
        if(isInFileList())return false
        postMode(ENTER_BODY)
        repeat(6){
            if(JSONObject(get(STATUS)).optString("recording")=="in-file-list")return true
            Thread.sleep(250)
        }
        throw IOException("DVR did not enter file-list mode")
    }

    fun leaveFileList(){try{postMode(NORMAL_BODY)}catch(_:Exception){}}

    fun <T> withFileList(reason:String="file-list", block:()->T):T=sessionManager.withFileList(reason,block)

    fun ensureFileListForUpload(reason:String="drive-upload-resume"):Boolean=sessionManager.ensureFileList(reason)

    fun acquirePlaybackSession():AutoCloseable=sessionManager.acquireFileList("video-playback")

    private fun fileListGet(path:String):String{
        try{return get(path)}catch(e:DvrHttpException){
            if(e.code==403||e.detail.contains("NO_FILE_LIST_MODE",true)||e.detail.contains("error\":3")){
                throw IOException("DVR 파일목록 모드가 해제되었습니다. 자동 재진입을 중단했습니다.")
            }
            throw e
        }
    }

    fun categories():List<Category>{
        val a=array(JSONObject(fileListGet(MEDIA_DIRS)))?:return emptyList()
        return (0 until a.length()).mapNotNull{i->a.optJSONObject(i)}.mapNotNull{j->
            val type=j.optString("mediaType",j.optString("type"))
            if(type.isBlank())return@mapNotNull null
            val path=j.optString("mediaPath",j.optString("path",j.optString("dir",type)))
            val label=j.optString("label").ifBlank { when(type){
                "normal","continuous"->"주행(일반)"
                "emergency"->"긴급"
                "parking"->"주차"
                "avm"->"서라운드"
                "avm_emergency"->"서라운드 긴급"
                "photo"->"사진"
                else->type
            } }
            Category(type,label,path,j.optInt("fileCount",j.optInt("count",-1)))
        }
    }

    fun list(category:Category,start:Int=0,count:Int=200):List<Media>{
        val query="/filelist?app=gallery&type=${enc(category.type)}&startIndex=$start&count=$count&sort=newest-first&infoLevel=2"
        val a=array(JSONObject(fileListGet(query)))?:return emptyList()
        return (0 until a.length()).mapNotNull{i->a.optJSONObject(i)}.mapNotNull{j->
            val name=j.optString("name")
            if(name.isBlank()||name=="."||name==".."||name.contains('/')||name.contains('\\'))return@mapNotNull null
            val type=j.optString("mediaType",category.type)
            val id=j.optString("id",name)
            val relative=category.path.trim('/').split('/').filter{it.isNotBlank()}.joinToString("/"){enc(it)}
            val mediaUrl="$BASE/${if(relative.isBlank())"" else "$relative/"}${enc(name)}"
            Media(type,id,name,j.optLong("size").coerceAtLeast(0),j.optLong("dateTime"),j.optInt("duration"),mediaUrl)
        }
    }

    /** The factory gallery only returns at most 200 records per request. */
    fun listAll(category:Category,progress:(Int)->Unit={}):List<Media>{
        val result=ArrayList<Media>()
        val seen=HashSet<String>()
        var start=0
        repeat(100){
            val page=list(category,start,200)
            val unique=page.filter{seen.add("${it.type}/${it.name}")}
            result.addAll(unique)
            progress(result.size)
            if(page.size<200||unique.isEmpty())return result
            start+=200
            Thread.sleep(60)
        }
        return result
    }

    fun download(media:Media,out:OutputStream,progress:(Long)->Unit={}){
        copyDvrRecording(media.size, out, progress, { ensureFileListForUpload("download-resume") }) { offset, size ->
            openStream(media.url, offset, size, media.size)
        }
    }

    fun openStream(url:String,offset:Long=0,maxBytes:Long=Long.MAX_VALUE,expectedTotal:Long=0,trace:(String,String)->Unit={_,_->}):InputStream{
        require(offset>=0)
        require(maxBytes>0)
        val bounded=maxBytes<Long.MAX_VALUE
        require(!bounded||offset<=Long.MAX_VALUE-maxBytes+1) { "DVR 범위 위치가 너무 큽니다." }
        trace("OPEN_START","offset=$offset maxBytes=${if(bounded)maxBytes else "all"}")
        // A dead vehicle stream should enter the acknowledged-offset reconnect
        // path promptly instead of leaving a transfer apparently frozen for 2 minutes.
        val c=connection(url).apply{readTimeout=30_000}
        if(offset>0||bounded){
            val end=if(bounded)offset+maxBytes-1 else null
            c.setRequestProperty("Range",if(end!=null)"bytes=$offset-$end" else "bytes=$offset-")
        }
        try{
            val code=c.responseCode
            trace("OPEN_RESPONSE","http=$code contentLength=${c.getHeaderFieldLong("Content-Length",-1L)} contentRange=${c.getHeaderField("Content-Range").orEmpty()}")
            if(code==403){
                val body=runCatching{c.errorStream?.bufferedReader()?.use{it.readText().take(240)}.orEmpty()}.getOrDefault("")
                trace("HTTP_FORBIDDEN","body=$body")
                throw IOException("DVR HTTP 403: ${body.ifBlank{"Forbidden"}.take(240)}")
            }
            if(code !in 200..299)throw IOException("DVR HTTP $code")
            if (code == 200 && expectedTotal > 0 && c.getHeaderFieldLong("Content-Length",expectedTotal) != expectedTotal)
                throw IOException("DVR 원본 크기가 변경되었습니다. 목록을 새로고침하세요.")
            val input=c.inputStream
            var skipped=0L
            val parsedRange=if(code==206)c.getHeaderField("Content-Range")?.let{value->
                Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)",RegexOption.IGNORE_CASE).matchEntire(value.trim())?.let{match->
                    Triple(match.groupValues[1].toLongOrNull(),match.groupValues[2].toLongOrNull(),match.groupValues[3].toLongOrNull())
                }
            }else null
            if(code==206){
                val rangeStart=parsedRange?.first
                val rangeEnd=parsedRange?.second
                if(rangeStart!=offset||rangeEnd==null||rangeEnd<offset)throw IOException("DVR 범위 응답이 업로드 위치와 다릅니다.")
            }
            if(offset>0&&code!=206){skipFully(input,offset);skipped=offset}
            if (code == 206) {
                val total = parsedRange?.third
                if (expectedTotal > 0 && total != null && total != expectedTotal)
                    throw IOException("DVR 원본 크기가 변경되었습니다. 목록을 새로고침하세요.")
                val end = parsedRange?.second ?: throw IOException("DVR 범위 응답 누락")
                if (total != null && end >= total) throw IOException("DVR 범위가 파일 크기를 초과했습니다.")
                if (!bounded && (total == null || end != total - 1)) throw IOException("DVR 원본 끝 위치를 확인할 수 없습니다.")
            }
            if(bounded&&code==206){
                val end=parsedRange?.second?:throw IOException("DVR 범위 응답의 끝 위치를 확인할 수 없습니다.")
                val requestedEnd=offset+maxBytes-1
                val total=parsedRange.third
                if(end<requestedEnd&&total!=null&&end+1<total)throw IOException("DVR 범위 응답이 요청한 길이보다 일찍 끝났습니다.")
            }
            val declaredLength=c.getHeaderFieldLong("Content-Length",-1L)
            val rangeLength=parsedRange?.let{range->range.first?.let{start->range.second?.let{end->end-start+1}}}
            if (rangeLength != null && declaredLength >= 0 && rangeLength != declaredLength)
                throw IOException("DVR Content-Range와 Content-Length 불일치")
            val responseLength=when{
                declaredLength>=0->(declaredLength-skipped).coerceAtLeast(0)
                rangeLength!=null->rangeLength
                else->-1L
            }
            val expectedLength=if(bounded&&responseLength>=0)minOf(responseLength,maxBytes) else if(bounded)maxBytes else responseLength
            return object:FilterInputStream(input){
                private var received=0L
                private fun verifyEnd(){if(expectedLength>=0&&received<expectedLength){trace("UNEXPECTED_END","received=$received expected=$expectedLength");throw EOFException("DVR 응답이 Content-Length보다 짧습니다: $received/$expectedLength")}}
                override fun read():Int{
                    if(expectedLength>=0&&received>=expectedLength)return -1
                    return try{val value=super.read();if(value<0)verifyEnd()else received++;value}catch(error:IOException){trace("READ_FAILED","received=$received expected=$expectedLength type=${error.javaClass.simpleName} message=${error.message.orEmpty()}");throw error}
                }
                override fun read(buffer:ByteArray,offset:Int,length:Int):Int{
                    if(length==0)return 0
                    if(expectedLength>=0&&received>=expectedLength)return -1
                    val boundedLength=if(expectedLength>=0)minOf(length.toLong(),expectedLength-received).toInt()else length
                    return try{val count=super.read(buffer,offset,boundedLength);if(count<0)verifyEnd()else received+=count;count}catch(error:IOException){trace("READ_FAILED","received=$received expected=$expectedLength type=${error.javaClass.simpleName} message=${error.message.orEmpty()}");throw error}
                }
                override fun close(){try{super.close()}finally{c.disconnect()}}
            }
        }catch(e:Exception){trace("OPEN_FAILED","type=${e.javaClass.simpleName} message=${e.message.orEmpty()}");c.disconnect();throw e}
    }

    private fun skipFully(input:InputStream,count:Long){var skipped=0L;while(skipped<count){val n=input.skip(count-skipped);if(n>0)skipped+=n else if(input.read()<0)throw EOFException("DVR 업로드 재개 위치를 찾을 수 없습니다.") else skipped++}}

    private fun thumbnailRequest(media:Media):ByteArray?{
        val url="$BASE/thumbnail?app=gallery&mediaType=${enc(media.type)}&id=${enc(media.id)}&time=${media.dateTime}"
        val c=connection(url).apply{connectTimeout=4_000;readTimeout=6_000}
        try{if(c.responseCode==200){val bytes=c.inputStream.use{it.readBytes()};if(bytes.isNotEmpty())return bytes}}
        catch(_:Exception){}
        finally{c.disconnect()}
        return null
    }

    /** Fetch a screen's thumbnails in one file-list session instead of toggling DVR mode per item. */
    fun thumbnails(media:List<Media>):List<Pair<Media,ByteArray>> {
        if(media.isEmpty())return emptyList()
        return sessionManager.withFileList("explicit-thumbnail-request") {
            media.mapNotNull{m->thumbnailRequest(m)?.let{m to it}}
        }
    }

    private fun enc(value:String)=URLEncoder.encode(value,"UTF-8").replace("+","%20")
    fun mime(media:Media):String=when(media.name.substringAfterLast('.').lowercase()){
        "jpg","jpeg"->"image/jpeg"
        "png"->"image/png"
        "mp4"->"video/mp4"
        "ts"->"video/mp2t"
        else->if(media.type.contains("photo",true))"image/jpeg" else "video/*"
    }
}
