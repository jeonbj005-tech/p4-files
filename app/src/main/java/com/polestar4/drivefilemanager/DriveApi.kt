package com.polestar4.drivefilemanager

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import org.json.JSONArray
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

class DriveApi(private val ctx: Context) {
    companion object {
        const val VEHICLE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val DIAGNOSTICS_FOLDER = "P4 Files Diagnostics"
        private const val SCOPE_VERSION = 3
        private const val MAX_DVR_NO_PROGRESS_RECONNECTS = 4
    }
    data class DriveFile(val id:String,val name:String,val mime:String,val size:Long,val modified:Long=0L) {
        val folder get() = mime == "application/vnd.google-apps.folder"
    }
    private val prefs=ctx.getSharedPreferences("drive_v2",0)
    val connected get() = prefs.getInt("scope_version",0)==SCOPE_VERSION && vehicleMode && !prefs.getString("refresh",null).isNullOrBlank()
    val vehicleMode get() = prefs.getString("auth_mode","")=="VEHICLE_DEVICE_CODE"
    fun acceptVehicleTokens(access:String,refresh:String,expiresIn:Long,scope:String){
        if(access.isBlank()||refresh.isBlank())throw AuthFailure("TOKEN_REFRESH_UNAVAILABLE","Google이 장기 연결 토큰을 주지 않았습니다. Drive를 다시 연결하세요.")
        prefs.edit().putString("access",access).putString("refresh",refresh).putLong("expiry",System.currentTimeMillis()+expiresIn*1000).putInt("scope_version",SCOPE_VERSION).putString("granted_scope",scope).putString("auth_mode","VEHICLE_DEVICE_CODE").commit()
    }
    private fun connection(url:String, method:String="GET")=(URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod=method;connectTimeout=20000;readTimeout=60000
    }
    private fun response(c:HttpURLConnection):JSONObject {
        val code=c.responseCode
        val body=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
        val j=try{JSONObject(body)}catch(e:Exception){JSONObject()}
        if(code !in 200..299 && !((c.url.toString().contains("oauth2.googleapis.com/token") || c.url.toString().contains("www.googleapis.com/oauth2/v4/token")) && j.has("error"))){
            val error=j.optJSONObject("error")
            val reason=error?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
                .ifBlank{error?.optString("status").orEmpty().ifBlank{j.optString("error")}}
            val detail=error?.optString("message").orEmpty().ifBlank{j.optString("error_description",j.optString("message","HTTP $code"))}.take(300)
            val retryable=code==408||code==429||code in 500..599||reason in setOf("rateLimitExceeded","userRateLimitExceeded","backendError","internalError")
            if(retryable){
                AuthDiagnostics.event("DRIVE_API_REQUEST","RETRY","HTTP_$code","reason=$reason")
                throw IOException("Google Drive 일시 오류 (HTTP $code${if(reason.isNotBlank())", $reason" else ""}). 재시도합니다.")
            }
            val failure=when{code==401->"TOKEN_ERROR";reason=="storageQuotaExceeded"->"DRIVE_STORAGE_FULL";code==403->"DRIVE_PERMISSION_DENIED";reason=="access_denied"->"OAUTH_ACCESS_DENIED";else->"HTTP_ERROR"}
            val message=when(failure){"DRIVE_STORAGE_FULL"->"Google Drive 저장공간이 부족합니다. ($detail)";"DRIVE_PERMISSION_DENIED"->"Google Drive 권한을 확인하세요. ($detail)";else->"$detail (HTTP $code)"}
            AuthDiagnostics.event("DRIVE_API_REQUEST","FAILED",failure,"http=$code reason=$reason")
            throw AuthFailure(failure,message,reason=reason)
        }
        return j
    }
    private fun check(j:JSONObject):JSONObject {
        if(j.has("error")){val error=j.optString("error");val e=j.optJSONObject("error");val message=e?.optString("message") ?: j.optString("error_description",j.optString("error"));throw AuthFailure(if(error=="invalid_client")"OAUTH_CLIENT_NOT_FOUND" else "TOKEN_ERROR",message)}
        return j
    }
    @Synchronized private fun token():String {
        if(System.currentTimeMillis()>prefs.getLong("expiry",0)-60000){
            if(vehicleMode && !prefs.getString("refresh",null).isNullOrBlank()) refreshVehicleToken()
            else throw AuthFailure("TOKEN_MISSING","Google Drive에 다시 로그인하세요.")
        }
        return prefs.getString("access",null)?:throw AuthFailure("TOKEN_MISSING","Google Drive에 로그인하세요.")
    }
    private fun clearVehicleSession(){prefs.edit().clear().commit()}
    private fun refreshVehicleToken(){
        val refresh=prefs.getString("refresh",null)?.takeIf{it.isNotBlank()}?:throw AuthFailure("TOKEN_REAUTH_REQUIRED","Google Drive를 다시 연결하세요.")
        val form=linkedMapOf("client_id" to BuildConfig.TV_OAUTH_CLIENT_ID,"client_secret" to BuildConfig.TV_OAUTH_CLIENT_SECRET,"refresh_token" to refresh,"grant_type" to "refresh_token")
        AuthDiagnostics.event("TOKEN_EXCHANGE","START","VEHICLE_REFRESH")
        val j=DeviceCodeAuth.postTokenForm(form)
        if(j.has("error")){
            val error=j.optString("error","oauth_error")
            val failure=DeviceCodeAuth.tokenFailure(error,j.optString("error_description",error))
            AuthDiagnostics.event("TOKEN_EXCHANGE","FAILED",(failure as? AuthFailure)?.code?:"OAUTH_TEMPORARY_FAILURE","oauthError=$error")
            if((failure as? AuthFailure)?.code=="TOKEN_REAUTH_REQUIRED")clearVehicleSession()
            throw failure
        }
        val access=j.optString("access_token")
        if(access.isBlank())throw AuthFailure("TOKEN_ERROR","Google 서버가 새 액세스 토큰을 반환하지 않았습니다.")
        prefs.edit().putString("access",access).putLong("expiry",System.currentTimeMillis()+j.optLong("expires_in",3600)*1000).commit()
        AuthDiagnostics.event("TOKEN_EXCHANGE","SUCCESS","VEHICLE_REFRESH")
    }
    fun logout(){prefs.edit().clear().commit()}
    fun markAccessTokenExpired(){prefs.edit().putLong("expiry",0).commit()}
    private fun request(url:String,method:String="GET")=connection(url,method).apply{setRequestProperty("Authorization","Bearer ${token()}");AuthDiagnostics.event("DRIVE_API_REQUEST","START",method)}
    private fun driveFile(x:JSONObject):DriveFile{val modified=try{Instant.parse(x.optString("modifiedTime")).toEpochMilli()}catch(_:Exception){0L};return DriveFile(x.getString("id"),x.getString("name"),x.getString("mimeType"),x.optLong("size"),modified)}
    fun listFolder(parent:String):List<DriveFile>{
        val result=mutableListOf<DriveFile>();var page=""
        do {val q="'${parent.replace("'","\\'")}' in parents and trashed=false"
            val c=request("https://www.googleapis.com/drive/v3/files?q=${Uri.encode(q)}&pageSize=100&orderBy=folder,name&fields=nextPageToken,files(id,name,mimeType,size,modifiedTime)&pageToken=${Uri.encode(page)}")
            val j=try{check(response(c))}finally{c.disconnect()};val a=j.optJSONArray("files")?:JSONArray()
            for(i in 0 until a.length())result.add(driveFile(a.getJSONObject(i)))
            page=j.optString("nextPageToken")
        }while(page.isNotEmpty());return result
    }
    private fun findDiagnosticsFolder(create:Boolean=false):String?{
        val folder=listFolder("root").firstOrNull{it.folder&&it.name==DIAGNOSTICS_FOLDER}
        return folder?.id?:if(create)createFolder(DIAGNOSTICS_FOLDER,"root")else null
    }
    fun uploadDiagnosticLog(file:File,device:String):String{
        if(!file.isFile||file.length()<=0)throw IOException("진단 로그 파일이 비어 있습니다.")
        val folder=findDiagnosticsFolder(create=true)?:throw IOException("Drive 진단 로그 폴더를 만들 수 없습니다.")
        val id = uploadResumableFrom(
            {offset->FileInputStream(file).apply{skipFully(this,offset)}},
            file.name,"text/plain",folder,file.length(),"",{}, {},
            traceId="diagnostic-${device.take(12)}-${System.currentTimeMillis()}"
        )
        val metadata = request("https://www.googleapis.com/drive/v3/files/${Uri.encode(id)}?fields=name,size,parents,trashed")
        val saved = try { check(response(metadata)) } finally { metadata.disconnect() }
        if (saved.optBoolean("trashed") || saved.optString("name") != file.name ||
            saved.optLong("size",-1) != file.length() || saved.optJSONArray("parents")?.optString(0) != folder)
            throw IOException("Drive 진단 로그 저장 위치 또는 크기를 확인할 수 없습니다.")
        return id
    }
    fun createFolder(name:String,parent:String):String {
        val c=request("https://www.googleapis.com/drive/v3/files","POST")
        try{c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(JSONObject().put("name",name).put("mimeType","application/vnd.google-apps.folder").put("parents",JSONArray().put(parent)).toString().toByteArray())};return check(response(c)).getString("id")}finally{c.disconnect()}
    }
    fun search(query:String,mimePrefix:String?=null):List<DriveFile>{
        val escaped=query.replace("'","\\'");var q="name contains '$escaped' and trashed=false";if(!mimePrefix.isNullOrBlank())q+=" and mimeType contains '${mimePrefix.replace("'","\\'")}'"
        val c=request("https://www.googleapis.com/drive/v3/files?q=${Uri.encode(q)}&pageSize=100&orderBy=modifiedTime%20desc&fields=files(id,name,mimeType,size,modifiedTime)")
        val j=try{check(response(c))}finally{c.disconnect()};val a=j.optJSONArray("files")?:JSONArray();return (0 until a.length()).map{driveFile(a.getJSONObject(it))}
    }
    fun mediaUrl(id:String)="https://www.googleapis.com/drive/v3/files/${Uri.encode(id)}?alt=media"
    fun getFile(id:String):DriveFile{val c=request("https://www.googleapis.com/drive/v3/files/${Uri.encode(id)}?fields=id,name,mimeType,size,modifiedTime");return try{driveFile(check(response(c)))}finally{c.disconnect()}}
    fun rename(id:String,name:String){patch(id,JSONObject().put("name",name))}
    fun trash(id:String){patch(id,JSONObject().put("trashed",true))}
    fun move(id:String,fromParent:String,toParent:String){patch(id,JSONObject(),"?addParents=${Uri.encode(toParent)}&removeParents=${Uri.encode(fromParent)}")}
    fun copyFile(id:String,name:String,parent:String):String{
        val c=request("https://www.googleapis.com/drive/v3/files/${Uri.encode(id)}/copy","POST")
        try{c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(JSONObject().put("name",name).put("parents",JSONArray().put(parent)).toString().toByteArray())};return check(response(c)).getString("id")}finally{c.disconnect()}
    }
    private fun patch(id:String,body:JSONObject,suffix:String=""){
        val c=request("https://www.googleapis.com/drive/v3/files/${Uri.encode(id)}$suffix","PATCH")
        try{c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray())};check(response(c))}finally{c.disconnect()}
    }
    fun uploadEmpty(uri:Uri,name:String,mime:String,parent:String):String{
        (ctx.contentResolver.openInputStream(uri)?:throw IOException("파일을 열 수 없습니다.")).use{if(it.read()!=-1)throw IOException("0바이트 파일로 확인되지 않아 업로드를 중단했습니다.")}
        val init=request("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable","POST")
        val location=try{init.doOutput=true;init.setRequestProperty("Content-Type","application/json");init.setRequestProperty("X-Upload-Content-Type",mime);init.setRequestProperty("X-Upload-Content-Length","0");init.outputStream.use{it.write(JSONObject().put("name",name).put("parents",JSONArray().put(parent)).toString().toByteArray())};if(init.responseCode !in 200..299)check(response(init));init.getHeaderField("Location")?:throw IOException("업로드 세션 생성 실패")}finally{init.disconnect()}
        val c=request(location,"PUT")
        return try{c.doOutput=true;c.setFixedLengthStreamingMode(0);c.setRequestProperty("Content-Type",mime);c.outputStream.use{};check(response(c)).getString("id")}finally{c.disconnect()}
    }
    fun uploadResumable(uri:Uri,name:String,mime:String,parent:String,length:Long,savedSession:String,onSession:(String)->Unit,progress:(Long)->Unit){
        uploadResumableFrom({offset->ctx.contentResolver.openInputStream(uri)?.apply{skipFully(this,offset)}},name,mime,parent,length,savedSession,onSession,progress)
    }
    private fun uploadFailure(stage:String,error:IOException):IOException =
        if(error is AuthFailure)error else IOException("$stage: ${error.message?:error.javaClass.simpleName}",error)
    private fun permanentDvrSourceFailure(error:IOException):Boolean{
        val message=error.message.orEmpty()
        if(isDvrModeError(message))return false
        val code=Regex("DVR HTTP (\\d{3})",RegexOption.IGNORE_CASE).find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return code in 400..499&&code !in setOf(408,429)
    }
    private fun dvrModeRecoveryFailure(error:IOException):Boolean{
        val message=error.message.orEmpty()
        return isDvrModeError(message)
    }
    private fun waitBeforeDvrReconnect(){
        try{Thread.sleep(DVR_RECONNECT_DELAY_MS)}catch(error:InterruptedException){
            Thread.currentThread().interrupt()
            throw InterruptedIOException("DVR 재연결 대기 중 전송이 중단되었습니다.").also{it.initCause(error)}
        }
    }
    fun uploadResumableFrom(openSource:(Long)->InputStream?,name:String,mime:String,parent:String,length:Long,savedSession:String,onSession:(String)->Unit,progress:(Long)->Unit,onRate:(TransferRateStage,Long)->Unit={_,_->},traceId:String="",onPhase:(String)->Unit={},sourceWindowBytes:Long=Long.MAX_VALUE,recoverSourceMode:(IOException)->Boolean={false}):String{
        require(sourceWindowBytes>0 && (length>0 || sourceWindowBytes==Long.MAX_VALUE))
        val knownLength=length>0
        var session=savedSession;var offset=0L
        fun phase(value:String){runCatching{onPhase(value)}}
        TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","START",traceId,"bytes=$length knownLength=$knownLength resumed=${session.isNotBlank()} mime=$mime")
        if(session.isNotBlank()){
            phase("Drive 이어받기 확인 중")
            val probe=request(session,"PUT")
            try{probe.doOutput=true;probe.setFixedLengthStreamingMode(0);probe.setRequestProperty("Content-Range","bytes */${if(knownLength)length else "*"}");val code=try{probe.responseCode}catch(e:IOException){throw uploadFailure("Drive 업로드 재개 확인",e)}
                if(code==308){offset=uploadedOffset(probe);TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","RESUME_ACK",traceId,"http=$code acknowledged=$offset")}
                else if(code in 200..299){val completed=check(response(probe)).optString("id");if(completed.isBlank())throw IOException("Drive 업로드 완료 응답에 파일 ID가 없습니다.");progress(if(knownLength)length else uploadedOffset(probe));TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","RESUME_ALREADY_COMPLETE",traceId,"http=$code bytes=$length");return completed}
                else if(code==404){TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","SESSION_EXPIRED",traceId,"http=$code restarting session");session="";offset=0}else try{TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","RESUME_FAILED",traceId,"http=$code");check(response(probe))}catch(e:IOException){throw uploadFailure("Google Drive 재개 응답 읽기",e)}
            }finally{probe.disconnect()}
        }
        if(session.isBlank()){
            phase("Drive 업로드 세션 준비 중")
            val init=request("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable","POST")
            session=try{try{init.doOutput=true;init.setRequestProperty("Content-Type","application/json");init.setRequestProperty("X-Upload-Content-Type",mime);if(knownLength)init.setRequestProperty("X-Upload-Content-Length",length.toString());val metadata=JSONObject().put("name",name).put("parents",JSONArray().put(parent));init.outputStream.use{it.write(metadata.toString().toByteArray())};val code=init.responseCode;if(code !in 200..299){TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","SESSION_CREATE_FAILED",traceId,"http=$code");check(response(init))};val location=init.getHeaderField("Location")?:throw IOException("업로드 세션 생성 실패");TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","SESSION_CREATED",traceId,"http=$code bytes=$length");location}catch(e:IOException){throw uploadFailure("Google Drive 업로드 세션 생성",e)}}finally{init.disconnect()}
            onSession(session)
        }
        if(knownLength&&offset>length)throw IOException("Drive 업로드 위치가 파일 크기를 초과했습니다.")
        progress(offset)
        val chunk=ByteArray(DRIVE_UPLOAD_CHUNK_SIZE)
        var source:PushbackInputStream?=null
        var sourceWindowStart=0L
        var sourceWindowEnd=Long.MAX_VALUE
        var noProgressReconnects=0
        try{
            while(true){
                if(source==null){
                    sourceWindowStart=offset
                    val candidateEnd=if(sourceWindowBytes==Long.MAX_VALUE||offset>Long.MAX_VALUE-sourceWindowBytes)Long.MAX_VALUE else offset+sourceWindowBytes
                    sourceWindowEnd=if(knownLength)minOf(length,candidateEnd)else candidateEnd
                }
                var wantedLong=if(knownLength)minOf(chunk.size.toLong(),length-offset)else chunk.size.toLong()
                if(sourceWindowBytes<Long.MAX_VALUE)wantedLong=minOf(wantedLong,(sourceWindowEnd-offset).coerceAtLeast(0))
                val wanted=wantedLong.toInt()
                if(wanted==0)throw IOException("Drive 업로드가 완료되지 않았습니다.")
                if(source==null){
                    phase(if(sourceWindowBytes<Long.MAX_VALUE)"DVR 원본 범위 연결 중" else "DVR 원본 연결 중")
                    source=try{
                        val opened=openSource(offset)?:throw IOException("DVR 원본 스트림을 열 수 없습니다.")
                        TransferDiagnostics.event(ctx,"DVR_STREAM","SOURCE_OPENED",traceId,"offset=$offset windowStart=$sourceWindowStart windowEnd=${if(sourceWindowBytes<Long.MAX_VALUE)sourceWindowEnd else "unbounded"}")
                        PushbackInputStream(opened,1)
                    }catch(error:IOException){
                        TransferDiagnostics.event(ctx,"DVR_STREAM","SOURCE_OPEN_FAILED",traceId,"offset=$offset noProgressReconnects=$noProgressReconnects type=${error.javaClass.simpleName} message=${error.message.orEmpty()}")
                        if(dvrModeRecoveryFailure(error)&&noProgressReconnects<MAX_DVR_NO_PROGRESS_RECONNECTS){
                            val recovered=try{recoverSourceMode(error)}catch(recoveryError:Exception){
                                TransferDiagnostics.event(ctx,"DVR_STREAM","MODE_REENTRY_FAILED",traceId,"offset=$offset type=${recoveryError.javaClass.simpleName} message=${recoveryError.message.orEmpty()}")
                                false
                            }
                            if(recovered){
                                noProgressReconnects++
                                TransferDiagnostics.event(ctx,"DVR_STREAM","MODE_REENTRY_SUCCESS",traceId,"offset=$offset attempt=$noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS")
                                phase("DVR 파일목록 모드 복구 · $noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS")
                                waitBeforeDvrReconnect()
                                continue
                            }
                        }
                        if(permanentDvrSourceFailure(error)||noProgressReconnects>=MAX_DVR_NO_PROGRESS_RECONNECTS)throw uploadFailure("차량 DVR 원본 연결",error)
                        noProgressReconnects++
                        phase("DVR 재연결 대기 중 · $noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS")
                        waitBeforeDvrReconnect()
                        continue
                    }
                }
                val stream=source?:continue
                phase("차량 DVR에서 읽는 중")
                val sourceChunk=readDvrChunk(stream,chunk,wanted){bytes->onRate(TransferRateStage.DVR_READ,bytes.toLong())}
                val count=sourceChunk.bytesRead;var sourceEof=sourceChunk.reachedEof;var sourceFailure=sourceChunk.failure
                if(knownLength&&sourceEof&&count<wanted&&sourceFailure==null)sourceFailure=knownLengthReadFailure(count,wanted)
                if(sourceFailure!=null)TransferDiagnostics.event(ctx,"DVR_STREAM","READ_FAILED",traceId,"offset=$offset bytesInChunk=$count type=${sourceFailure.javaClass.simpleName} message=${sourceFailure.message.orEmpty()}")
                if(count>0)TransferDiagnostics.event(ctx,"DVR_STREAM","CHUNK_READ",traceId,"offset=$offset bytes=$count eof=$sourceEof")
                if(count==0){
                    val failure=sourceFailure?:EOFException(if(knownLength)"DVR 원본이 이어받기 위치에서 끝났습니다." else "빈 파일은 업로드할 수 없습니다.")
                    runCatching{stream.close()};source=null
                    if(permanentDvrSourceFailure(failure)||noProgressReconnects>=MAX_DVR_NO_PROGRESS_RECONNECTS)throw uploadFailure("차량 DVR 원본 읽기",failure)
                    noProgressReconnects++
                    TransferDiagnostics.event(ctx,"DVR_STREAM","RECONNECT_SCHEDULED",traceId,"offset=$offset acknowledgedOffset=$offset attempt=$noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS delayMs=$DVR_RECONNECT_DELAY_MS message=${failure.message.orEmpty()}")
                    phase("DVR 재연결 대기 중 · $noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS")
                    waitBeforeDvrReconnect()
                    continue
                }
                if(!knownLength&&sourceFailure==null&&count==wanted){
                    try{val next=stream.read();if(next<0)sourceEof=true else stream.unread(next)}catch(e:IOException){sourceFailure=e}
                }
                val uploadCount=if(sourceFailure==null)count else resumableUploadPrefixLength(count,false)
                if(uploadCount==0){
                    val failure=sourceFailure?:EOFException("Drive 청크 경계보다 적은 데이터만 읽었습니다.")
                    runCatching{stream.close()};source=null
                    if(permanentDvrSourceFailure(failure)||noProgressReconnects>=MAX_DVR_NO_PROGRESS_RECONNECTS)throw uploadFailure("차량 DVR 원본 읽기",failure)
                    noProgressReconnects++
                    TransferDiagnostics.event(ctx,"DVR_STREAM","RECONNECT_SCHEDULED",traceId,"offset=$offset acknowledgedOffset=$offset bytesInChunk=$count attempt=$noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS delayMs=$DVR_RECONNECT_DELAY_MS message=${failure.message.orEmpty()}")
                    phase("DVR 재연결 대기 중 · $noProgressReconnects/$MAX_DVR_NO_PROGRESS_RECONNECTS")
                    waitBeforeDvrReconnect()
                    continue
                }
                // Release the vehicle connection before waiting on the cellular uplink.
                if (sourceWindowBytes != Long.MAX_VALUE && offset + count >= sourceWindowEnd) {
                    runCatching { stream.close() }
                    source = null
                }
                val last=if(knownLength)offset+uploadCount==length else sourceFailure==null&&sourceEof
                var accepted=0;var noProgress=0
                while(accepted<uploadCount){
                    phase("Google Drive에 전송 중")
                    val start=offset+accepted;val end=offset+uploadCount-1;val c=request(session,"PUT")
                    try{
                        c.readTimeout=180_000
                        c.doOutput=true;c.setFixedLengthStreamingMode(uploadCount-accepted);c.setRequestProperty("Content-Type",mime);c.setRequestProperty("Content-Range",driveUploadContentRange(start,end+1,length,last))
                        try{c.outputStream.use{output->var written=0;while(written<uploadCount-accepted){val count=minOf(256*1024,uploadCount-accepted-written);output.write(chunk,accepted+written,count);written+=count;onRate(TransferRateStage.DRIVE_WRITE,count.toLong())}}}catch(e:IOException){throw uploadFailure("Google Drive 청크 전송",e)}
                        phase("Google Drive 응답 대기 중")
                        val code=try{c.responseCode}catch(e:IOException){throw uploadFailure("Google Drive 응답 수신",e)}
                        if(code==308){val next=uploadedOffset(c);TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","CHUNK_ACK",traceId,"http=$code start=$start end=${offset+uploadCount-1} acknowledged=$next");when(uploadChunkProgress(next,start,offset+uploadCount)){
                            ChunkProgress.NONE->{if(++noProgress>2)throw IOException("Drive 업로드 위치가 진행되지 않았습니다.")}
                            ChunkProgress.ADVANCED->{accepted=(next-offset).toInt();noProgress=0;noProgressReconnects=0;progress(next)}
                        }}
                        else if(code in 200..299){if(!last)throw IOException("Drive가 파일 끝보다 먼저 업로드를 완료했습니다.");val uploadedId=check(response(c)).optString("id");if(uploadedId.isBlank())throw IOException("Drive 업로드 완료 응답에 파일 ID가 없습니다.");progress(if(knownLength)length else offset+uploadCount);TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","COMPLETE",traceId,"http=$code bytes=${if(knownLength)length else offset+uploadCount}");return uploadedId}
                        else try{TransferDiagnostics.event(ctx,"DRIVE_UPLOAD","CHUNK_FAILED",traceId,"http=$code start=$start bytes=${uploadCount-accepted}");check(response(c))}catch(e:IOException){throw uploadFailure("Google Drive 응답 읽기",e)}
                    }finally{c.disconnect()}
                }
                offset+=uploadCount
                sourceFailure?.let{failure->
                    TransferDiagnostics.event(ctx,"DVR_STREAM","RECONNECT_SCHEDULED",traceId,"offset=$offset acknowledgedOffset=$offset bytesInChunk=$count type=${failure.javaClass.simpleName} message=${failure.message.orEmpty()}")
                    runCatching{stream.close()};source=null;noProgressReconnects=0
                    phase("DVR 재연결 중 · ${offset*100/length.coerceAtLeast(1)}% 이어받기")
                    waitBeforeDvrReconnect()
                }
                if(sourceFailure==null&&sourceWindowBytes<Long.MAX_VALUE&&offset>=sourceWindowEnd){
                    TransferDiagnostics.event(ctx,"DVR_STREAM","RANGE_WINDOW_COMPLETE",traceId,"start=$sourceWindowStart end=$sourceWindowEnd acknowledged=$offset")
                    runCatching{source?.close()};source=null
                    phase("DVR 다음 범위 준비 중 · ${offset*100/length.coerceAtLeast(1)}%")
                }
                if(last)throw IOException("Drive가 최종 업로드 청크를 완료하지 않았습니다.")
            }
        }finally{runCatching{source?.close()}}
    }
    private fun uploadedOffset(c:HttpURLConnection)=driveAcknowledgedOffset(c.getHeaderField("Range"))
    private fun skipFully(input:InputStream,count:Long){var skipped=0L;while(skipped<count){val n=input.skip(count-skipped);if(n>0)skipped+=n else if(input.read()<0)throw EOFException("업로드 재개 위치를 찾을 수 없습니다.") else skipped++}}
    fun download(id:String,output:OutputStream,progress:(Long)->Unit){val c=request(mediaUrl(id));try{if(c.responseCode !in 200..299){check(response(c));throw IOException("다운로드 실패")};c.inputStream.use{copy(it,output,progress)}}finally{c.disconnect()}}
    fun downloadResumable(id:String,file:File,expected:Long,progress:(Long)->Unit) {
        val offset = file.length()
        val c = request(mediaUrl(id))
        try {
            c.setRequestProperty("Accept-Encoding","identity")
            if (offset > 0) c.setRequestProperty("Range","bytes=$offset-")
            val code = c.responseCode
            if (code !in listOf(200,206)) { check(response(c)); throw IOException("Drive HTTP $code") }
            val append = code == 206
            val total = if (append) validateDownloadRange(c.getHeaderField("Content-Range"),offset,expected)
                else c.getHeaderFieldLong("Content-Length",-1)
            if (expected > 0 && total >= 0 && expected != total) throw IOException("Drive 원본 크기 변경")
            var done = if (append) offset else 0L
            c.inputStream.use { input ->
                FileOutputStream(file,append).use { out ->
                    val buffer = ByteArray(256*1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (total >= 0 && done+n > total) throw IOException("Drive 원본 크기 초과")
                        out.write(buffer,0,n)
                        done += n
                        progress(done)
                    }
                }
            }
            if (total >= 0 && done != total) throw EOFException("Drive 원본 조기 종료 $done/$total")
        } finally { c.disconnect() }
    }
    private fun copy(input:InputStream,output:OutputStream,progress:(Long)->Unit){val buffer=ByteArray(256*1024);var total=0L;var last=0L;while(true){val n=input.read(buffer);if(n<0)break;output.write(buffer,0,n);total+=n;if(System.currentTimeMillis()-last>300){progress(total);last=System.currentTimeMillis()}};progress(total)}
}
