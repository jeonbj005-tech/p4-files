package com.polestar4.drivefilemanager

import android.app.*
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import java.io.File
import java.io.InterruptedIOException
import java.util.UUID
import android.util.Log

class P4TransferWorker(ctx:Context,params:WorkerParameters):Worker(ctx,params){
    companion object { private const val CHANNEL="p4_transfers" }
    private var lastCheckpointAt=0L
    private var lastCheckpointBytes=0L
    override fun onStopped() {
        super.onStopped()
        val id = inputData.getString("taskId") ?: return
        TransferDiagnostics.event(applicationContext,"TRANSFER","WORK_STOPPED",id,
            "sdk=${Build.VERSION.SDK_INT} reason=${if(Build.VERSION.SDK_INT>=31) stopReason else "unknown"}")
    }
    override fun doWork():Result{
        val id=inputData.getString("taskId")?:return Result.failure();val task=TransferStore.get(applicationContext,id)?:return Result.failure()
        if(task.status=="CANCELED"||task.status=="PAUSED"){TransferDiagnostics.event(applicationContext,"TRANSFER","SKIP",id,"status=${task.status}");return Result.success()}
        if(task.kind=="LEGACY_PHONE_TASK"){
            TransferDiagnostics.event(applicationContext,"TRANSFER","LEGACY_PHONE_TASK_CANCELED",id,"kind=${task.kind}")
            TransferStore.update(applicationContext,id){it.copy(status="CANCELED",error="이전 폰 요청 작업이 취소됨")}
            return Result.success()
        }
        val isDvrTransfer=task.kind=="DVR_UPLOAD"
        val networkMonitor=if(isDvrTransfer)TransferNetworkMonitor(applicationContext,id)else null
        TransferDiagnostics.event(applicationContext,"TRANSFER","START",id,"kind=${task.kind} bytes=${task.size} offset=${task.progress} attempt=${runAttemptCount}")
        lastCheckpointAt=System.currentTimeMillis();lastCheckpointBytes=task.progress
        TransferStore.update(applicationContext,id){it.copy(status="RUNNING",error="",phase="")}
        try {
            setForegroundAsync(foreground(task,task.progress)).get()
        } catch (failure: Exception) {
            networkMonitor?.close()
            val reason = (failure.cause ?: failure).javaClass.simpleName
            TransferDiagnostics.event(applicationContext,"TRANSFER","FOREGROUND_BLOCKED",id,"sdk=${Build.VERSION.SDK_INT} reason=$reason")
            TransferStore.update(applicationContext,id) {
                if (it.status=="RUNNING") it.copy(status="PAUSED",phase="",error="백그라운드 전송 시작 실패 ($reason). 앱에서 재개하세요.") else it
            }
            return Result.failure()
        }
        val rateMonitor=if(isDvrTransfer)TransferRateMonitor{dvrRate,driveRate,sampledAt->
            val latest=TransferStore.get(applicationContext,id)?:return@TransferRateMonitor
            if(latest.status!="RUNNING")return@TransferRateMonitor
            TransferStore.update(applicationContext,id){it.copy(dvrReadBytesPerSecond=dvrRate,driveWriteBytesPerSecond=driveRate,rateUpdatedAt=sampledAt)}
            val updated=TransferStore.get(applicationContext,id)?:latest
            Log.i("P4TransferRate","task=${id.take(8)} dvrRead=${dvrRate}Bps driveWrite=${driveRate}Bps ack=${updated.progress}B/${updated.size}B")
            TransferDiagnostics.event(applicationContext,"TRANSFER_RATE","SAMPLE",id,"phase=${updated.phase.ifBlank{task.kind}} dvrRead=${dvrRate}Bps driveWrite=${driveRate}Bps acknowledged=${updated.progress}/${updated.size}")
            setForegroundAsync(foreground(updated,updated.progress))
        }else null
        return try{
            val api=DriveApi(applicationContext)
            if(task.kind=="UPLOAD"){
                if(task.size==0L)api.uploadEmpty(Uri.parse(task.source),task.name,task.mime,task.parent)
                else api.uploadResumable(Uri.parse(task.source),task.name,task.mime,task.parent,task.size,task.session,{session->TransferStore.update(applicationContext,id){it.copy(session=session)}},{n->checkpoint(id,task,n)})
            }
            else if(task.kind=="DVR_UPLOAD"){
                var uploadedId=task.remoteId
                if(uploadedId.isBlank()){
                    val dashcam=DashcamApi.shared
                    if (!api.connected) throw AuthFailure("TOKEN_MISSING","Google Drive에 다시 로그인하세요.")
                    val staged = stageRecording(task, dashcam, rateMonitor)
                    fun upload(): String =
                        api.uploadResumableFrom(
                            {offset->if (staged != null) staged.inputStream().apply { channel.position(offset) }
                            else dashcam.openStream(task.source,offset,dvrWindow(task.size,offset)){stage,detail->TransferDiagnostics.event(applicationContext,"DVR_STREAM",stage,id,detail)}},
                            task.name,task.mime,task.parent,task.size,task.session,
                            {session->TransferStore.update(applicationContext,id){it.copy(session=session)}},
                            {n->checkpoint(id,task,n)},
                            {stage,bytes->if(staged==null || stage==TransferRateStage.DRIVE_WRITE)rateMonitor?.record(stage,bytes)},
                            traceId=id,
                            onPhase={phase->
                                TransferStore.update(applicationContext,id){if(it.status=="RUNNING")it.copy(phase=if(staged!=null && phase.startsWith("차량 DVR")) "원본 읽는 중" else phase) else it}
                                val latest=TransferStore.get(applicationContext,id)
                                if(latest?.status=="RUNNING")setForegroundAsync(foreground(latest,latest.progress))
                            },
                            sourceWindowBytes=if(staged!=null) Long.MAX_VALUE else dvrWindow(task.size,0),
                            recoverSourceMode={error->
                                if(!error.message.orEmpty().contains("DVR HTTP 403",true))false else{
                                    TransferDiagnostics.event(applicationContext,"DVR_STREAM","MODE_REENTRY_START",id,"message=${error.message.orEmpty()}")
                                    dashcam.ensureFileListForUpload("drive-upload-stream-reconnect")
                                }
                            }
                        )
                    uploadedId = if (staged != null) upload() else dashcam.withFileList("drive-upload") { upload() }
                    TransferStore.update(applicationContext,id){it.copy(remoteId=uploadedId)}
                    staged?.delete()
                }
            }else if(task.kind=="DOWNLOAD_URI"){
                val target=Uri.parse(task.source)
                val temp=File(applicationContext.cacheDir,"transfer-$id.part")
                TransferDiagnostics.event(applicationContext,"DOWNLOAD","RESUMABLE_START",id,"existingBytes=${temp.length()} expectedBytes=${task.size}")
                if(task.size>0&&temp.length()>task.size)temp.delete()
                if(task.size<=0||temp.length()!=task.size)api.downloadResumable(task.remoteId,temp,task.size){done->checkpoint(id,task,done)}
                if(task.size>0&&temp.length()!=task.size)throw java.io.IOException("원본 다운로드 크기가 예상과 다릅니다. ${temp.length()}/${task.size} bytes")
                TransferStore.update(applicationContext,id){it.copy(progress=temp.length(),phase="선택한 저장 위치에 기록 중")}
                val output=applicationContext.contentResolver.openOutputStream(target,"wt")?:throw java.io.IOException("선택한 위치에 쓸 수 없습니다.")
                val copied=temp.inputStream().buffered().use{input->output.buffered().use{sink->input.copyTo(sink,256*1024)}}
                if(copied!=temp.length())throw java.io.IOException("선택한 저장 위치에 쓴 크기가 맞지 않습니다. $copied/${temp.length()} bytes")
                temp.delete()
                TransferDiagnostics.event(applicationContext,"DOWNLOAD","SAVED_TO_URI",id,"bytes=$copied")
            }else{
                val dir=File(applicationContext.getExternalFilesDir(null),"Downloads").apply{mkdirs()};val safe=task.name.replace(Regex("[\\\\/:*?\"<>|]"),"_").take(150).ifBlank{"file"};var out=File(dir,safe);var n=1;while(out.exists())out=File(dir,"${n++}_$safe")
                val temp=File(applicationContext.cacheDir,"transfer-$id.part")
                if(task.size>0&&temp.length()>task.size)temp.delete()
                if(task.size<=0||temp.length()!=task.size)api.downloadResumable(task.remoteId,temp,task.size){done->checkpoint(id,task,done)}
                if(task.size>0&&temp.length()!=task.size)throw java.io.IOException("Drive 다운로드 크기가 맞지 않습니다. ${temp.length()}/${task.size} bytes")
                if(!temp.renameTo(out)){temp.inputStream().use{input->out.outputStream().use{input.copyTo(it)}};temp.delete()}
                TransferStore.update(applicationContext,id){it.copy(source=Uri.fromFile(out).toString(),progress=out.length())}
            }
            TransferStore.update(applicationContext,id){it.copy(status="SUCCESS",progress=if(it.size>0)it.size else it.progress,phase="",stalledRetryCount=0)}
            TransferDiagnostics.event(applicationContext,"TRANSFER","SUCCESS",id,"kind=${task.kind} bytes=${TransferStore.get(applicationContext,id)?.progress?:task.progress}")
            Result.success()
        }catch(e:InterruptedIOException){
            val current=TransferStore.get(applicationContext,id)
            TransferDiagnostics.event(applicationContext,"TRANSFER","INTERRUPTED",id,"stopped=$isStopped status=${current?.status} message=${e.message.orEmpty()}")
            if(isStopped||current?.status in setOf("PAUSED","CANCELED")){
                if(current?.status=="RUNNING")TransferStore.update(applicationContext,id){it.copy(status="PAUSED")}
                Result.success()
            }else retryOrFail(id,e)
        }catch(e:AuthFailure){TransferDiagnostics.event(applicationContext,"TRANSFER","AUTH_FAILED",id,"code=${e.code} message=${e.message.orEmpty()}");TransferStore.update(applicationContext,id){it.copy(status="FAILED",error="${e.code}: ${e.message}")};Result.failure()
        }catch(e:Exception){TransferDiagnostics.event(applicationContext,"TRANSFER","ERROR",id,"type=${e.javaClass.simpleName} message=${e.message.orEmpty()} attempt=$runAttemptCount");retryOrFail(id,e)}finally{rateMonitor?.close();networkMonitor?.close()}
    }
    private fun stageRecording(task: TransferTask, dashcam: DashcamApi, rate: TransferRateMonitor?): File? {
        if (task.size <= 0) return null
        val file = File(applicationContext.cacheDir, "dvr-${task.id}.part")
        if (file.length() > task.size && !file.delete()) throw java.io.IOException("임시 파일 초기화 실패")
        val start = file.length()
        if (start == task.size) return file
        if (file.parentFile!!.usableSpace - 128L * 1024 * 1024 < task.size - start) {
            TransferDiagnostics.event(applicationContext,"DVR_CACHE","STREAM_FALLBACK",task.id,"bytes=${task.size}")
            file.delete()
            return null
        }
        fun active() {
            if (isStopped || TransferStore.get(applicationContext,task.id)?.status != "RUNNING")
                throw InterruptedIOException("transfer paused")
        }
        active()
        TransferDiagnostics.event(applicationContext,"DVR_CACHE","START",task.id,"offset=$start bytes=${task.size}")
        var last = 0L
        dashcam.withFileList("stage-recording") {
            java.io.FileOutputStream(file,true).use { out ->
                var previous = start
                copyDvrRecording(task.size,out,{ done ->
                    rate?.record(TransferRateStage.DVR_READ,done-previous)
                    previous = done
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now-last >= 500 || done == task.size) {
                        active()
                        last = now
                        TransferStore.update(applicationContext,task.id){it.copy(phase="원본 준비 ${done*100/task.size}%")}
                    }
                },{
                    active()
                    val state = runCatching { dashcam.probeRecordingState() }.getOrDefault("unknown")
                    TransferDiagnostics.event(applicationContext,"DVR_CACHE","CHECK_MODE",task.id,"state=$state offset=${file.length()}")
                    dashcam.ensureFileListForUpload("stage-reconnect")
                },start) { offset, size ->
                    active()
                    dashcam.openStream(task.source,offset,size,expectedTotal=task.size) { stage,detail ->
                        TransferDiagnostics.event(applicationContext,"DVR_STREAM",stage,task.id,detail)
                    }
                }
            }
        }
        active()
        if (file.length() != task.size) throw java.io.IOException("DVR 원본 크기 불일치")
        TransferDiagnostics.event(applicationContext,"DVR_CACHE","READY",task.id,"bytes=${task.size}")
        return file
    }

    private fun retryOrFail(id:String,error:Exception):Result{
        val current=TransferStore.get(applicationContext,id)
        if(isStopped||current?.status in setOf("PAUSED","CANCELED"))return Result.success()
        val attempt=maxOf(current?.retryCount?:0,runAttemptCount)
        val hasAdvanced=current!=null&&current.progress>current.lastRetryProgress
        val stalledRetryCount=if(hasAdvanced)0 else (current?.stalledRetryCount?:0)+1
        val stalledOut=stalledRetryCount>=MAX_STALLED_TRANSFER_RETRIES
        val retry=current!=null&&shouldRetryTransfer(error,attempt)&&!stalledOut
        TransferDiagnostics.event(applicationContext,"TRANSFER","RETRY_DECISION",id,"retry=$retry strategy=one-second-chained-retry delayMs=${TransferManager.RETRY_DELAY_SECONDS*1000} attempt=$attempt max=$MAX_TRANSFER_RETRIES progress=${current?.progress?:0} previousRetryProgress=${current?.lastRetryProgress?:-1} stalled=$stalledRetryCount/$MAX_STALLED_TRANSFER_RETRIES type=${error.javaClass.simpleName} message=${error.message.orEmpty()}")
        if(retry){
            val message=error.message?:error.javaClass.simpleName
            TransferStore.update(applicationContext,id){it.copy(status="RETRYING",error=message,retryCount=attempt+1,lastRetryProgress=it.progress,stalledRetryCount=stalledRetryCount)}
            return try{
                val nextWorkId=TransferManager.scheduleRetry(applicationContext,id)
                TransferDiagnostics.event(applicationContext,"TRANSFER","RETRY_SCHEDULED",id,"attempt=${attempt+1} delayMs=${TransferManager.RETRY_DELAY_SECONDS*1000} work=${nextWorkId.take(8)} sessionPreserved=${current?.session?.isNotBlank()==true} progress=${current?.progress?:0}")
                Result.success()
            }catch(scheduleError:Exception){
                TransferDiagnostics.event(applicationContext,"TRANSFER","RETRY_SCHEDULE_FAILED",id,"type=${scheduleError.javaClass.simpleName} message=${scheduleError.message.orEmpty()}")
                TransferStore.update(applicationContext,id){it.copy(status="FAILED",error="재시도 예약 실패: ${scheduleError.message?:scheduleError.javaClass.simpleName}")}
                Result.failure()
            }
        }
        val latest=TransferStore.get(applicationContext,id)
        if(isStopped||latest?.status in setOf("PAUSED","CANCELED"))return Result.success()
        val finalError=when{
            stalledOut->"전송 위치가 ${MAX_STALLED_TRANSFER_RETRIES}회 연속 진행되지 않아 중단했습니다. 마지막 오류: ${error.message?:error.javaClass.simpleName}"
            else->error.message?:error.javaClass.simpleName
        }
        TransferStore.update(applicationContext,id){it.copy(status="FAILED",error=finalError,retryCount=attempt,lastRetryProgress=it.progress,stalledRetryCount=stalledRetryCount)}
        return Result.failure()
    }
    private fun checkpoint(id:String,task:TransferTask,done:Long){
        if(isStopped)throw InterruptedIOException("transfer paused")
        val now=System.currentTimeMillis();val elapsed=now-lastCheckpointAt
        val rate=if(lastCheckpointAt>0&&elapsed>=750&&done>=lastCheckpointBytes)(done-lastCheckpointBytes)*1_000L/elapsed else null
        if(rate!=null){lastCheckpointAt=now;lastCheckpointBytes=done}
        TransferStore.update(applicationContext,id){it.copy(progress=done,status="RUNNING",error="",transferBytesPerSecond=rate?:it.transferBytesPerSecond,rateUpdatedAt=if(rate!=null)now else it.rateUpdatedAt)}
        val current=TransferStore.get(applicationContext,id)?:task
        setProgressAsync(workDataOf("bytes" to done,"total" to current.size));setForegroundAsync(foreground(current,done))
    }
    private fun foreground(task:TransferTask,done:Long):ForegroundInfo{
        if(Build.VERSION.SDK_INT>=26)(applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(CHANNEL,"P4 파일 전송",NotificationManager.IMPORTANCE_LOW))
        val percent=if(task.size>0)((done*100/task.size).coerceIn(0,100)).toInt() else 0
        val cancelIntent=try{WorkManager.getInstance(applicationContext).createCancelPendingIntent(UUID.fromString(task.workId))}catch(_:Exception){null}
        val rateText=if(task.kind=="DVR_UPLOAD")"Drive 업로드 · ${task.phase.ifBlank{"전송 중"}} · ${transferRateLabel(maxOf(task.dvrReadBytesPerSecond,task.driveWriteBytesPerSecond))}" else if(task.kind.startsWith("DOWNLOAD")&&task.transferBytesPerSecond>0)"${task.phase.ifBlank{task.name}} · ${transferRateLabel(task.transferBytesPerSecond)}" else task.name
        val builder=NotificationCompat.Builder(applicationContext,CHANNEL).setSmallIcon(R.drawable.p4_files_icon).setContentTitle(if(task.kind.startsWith("DOWNLOAD"))"Drive 다운로드" else "Drive 업로드").setContentText(rateText).setSubText(task.name).setOnlyAlertOnce(true).setOngoing(true).setProgress(100,percent,task.size<=0)
        if(cancelIntent!=null)builder.addAction(0,"취소",cancelIntent)
        val notification=builder.build()
        return if(Build.VERSION.SDK_INT>=29)ForegroundInfo(task.id.hashCode(),notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(task.id.hashCode(),notification)
    }
}
