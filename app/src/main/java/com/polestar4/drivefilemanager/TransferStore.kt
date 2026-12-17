package com.polestar4.drivefilemanager

import android.content.Context
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class TransferTask(
    val id:String,
    val workId:String,
    val kind:String,
    val name:String,
    val source:String,
    val mime:String,
    val parent:String,
    val remoteId:String,
    val size:Long,
    val progress:Long,
    val status:String,
    val error:String,
    val created:Long,
    val session:String="",
    val retryCount:Int=0,
    val dvrReadBytesPerSecond:Long=0,
    val driveWriteBytesPerSecond:Long=0,
    val rateUpdatedAt:Long=0,
    val phase:String="",
    val transferBytesPerSecond:Long=0,
    val updated:Long=created,
    val lastRetryProgress:Long=-1,
    val stalledRetryCount:Int=0
)

object TransferStore {
    private const val PREFS="p4_transfer_queue"
    private const val KEY="tasks"
    private fun prefs(ctx:Context)=ctx.getSharedPreferences(PREFS,0)
    @Synchronized fun list(ctx:Context):List<TransferTask>{
        val array=try{JSONArray(prefs(ctx).getString(KEY,"[]"))}catch(_:Exception){JSONArray()}
        return (0 until array.length()).mapNotNull{i->try{
            val j=array.getJSONObject(i)
            val legacyPhoneTask=j.optString("kind")=="DVR_PROXY"||j.optString("requestFileId").isNotBlank()
            TransferTask(j.getString("id"),j.optString("workId"),if(legacyPhoneTask)"LEGACY_PHONE_TASK" else j.getString("kind"),j.getString("name"),j.optString("source"),j.optString("mime","application/octet-stream"),j.optString("parent","root"),j.optString("remoteId"),j.optLong("size"),j.optLong("progress"),j.optString("status","QUEUED"),j.optString("error"),j.optLong("created"),j.optString("session"),j.optInt("retryCount"),j.optLong("dvrReadBytesPerSecond"),j.optLong("driveWriteBytesPerSecond"),j.optLong("rateUpdatedAt"),j.optString("phase"),j.optLong("transferBytesPerSecond"),j.optLong("updated",j.optLong("created")),j.optLong("lastRetryProgress",-1),j.optInt("stalledRetryCount"))
        }catch(_:Exception){null}}.sortedByDescending{it.created}
    }
    @Synchronized private fun save(ctx:Context,tasks:List<TransferTask>){
        val array=JSONArray();tasks.take(100).forEach{t->array.put(JSONObject().put("id",t.id).put("workId",t.workId).put("kind",t.kind).put("name",t.name).put("source",t.source).put("mime",t.mime).put("parent",t.parent).put("remoteId",t.remoteId).put("size",t.size).put("progress",t.progress).put("status",t.status).put("error",t.error).put("created",t.created).put("session",t.session).put("retryCount",t.retryCount).put("dvrReadBytesPerSecond",t.dvrReadBytesPerSecond).put("driveWriteBytesPerSecond",t.driveWriteBytesPerSecond).put("rateUpdatedAt",t.rateUpdatedAt).put("phase",t.phase).put("transferBytesPerSecond",t.transferBytesPerSecond).put("updated",t.updated).put("lastRetryProgress",t.lastRetryProgress).put("stalledRetryCount",t.stalledRetryCount))}
        prefs(ctx).edit().putString(KEY,array.toString()).commit()
    }
    fun get(ctx:Context,id:String)=list(ctx).firstOrNull{it.id==id}
    @Synchronized fun put(ctx:Context,task:TransferTask){save(ctx,list(ctx).filterNot{it.id==task.id}+task)}
    @Synchronized fun update(ctx:Context,id:String,change:(TransferTask)->TransferTask){val all=list(ctx);save(ctx,all.map{if(it.id==id)change(it).copy(updated=System.currentTimeMillis()) else it})}
    @Synchronized fun delete(ctx:Context,id:String){java.io.File(ctx.cacheDir,"dvr-$id.part").delete();save(ctx,list(ctx).filterNot{it.id==id})}
    @Synchronized fun clearFinished(ctx:Context){
        val (keep, removed) = list(ctx).partition { it.status in setOf("QUEUED","RUNNING","RETRYING","PAUSED") }
        removed.forEach { java.io.File(ctx.cacheDir,"dvr-${it.id}.part").delete() }
        save(ctx,keep)
    }
}

object TransferManager {
    const val TAG="P4_TRANSFER"
    const val RETRY_DELAY_SECONDS=1L
    private fun uniqueName(id:String)="p4-transfer-$id"
    private fun request(taskId:String,delaySeconds:Long=0L):OneTimeWorkRequest{
        val builder=OneTimeWorkRequestBuilder<P4TransferWorker>()
            .setInputData(workDataOf("taskId" to taskId)).addTag(TAG)
        if(delaySeconds>0)builder.setInitialDelay(delaySeconds,TimeUnit.SECONDS)
        return builder.build()
    }
    /** Schedule a real one-second retry; WorkManager's Result.retry() backoff floor is 10 seconds. */
    fun scheduleRetry(ctx:Context,id:String):String{
        val req=request(id,RETRY_DELAY_SECONDS)
        val operation=WorkManager.getInstance(ctx).enqueueUniqueWork(uniqueName(id),ExistingWorkPolicy.APPEND_OR_REPLACE,req)
        operation.result.get(10,TimeUnit.SECONDS)
        TransferStore.update(ctx,id){it.copy(workId=req.id.toString())}
        return req.id.toString()
    }
    fun cancelLegacyPhoneTasks(ctx:Context){
        val workManager=WorkManager.getInstance(ctx)
        workManager.cancelUniqueWork("p4-dvr-request-poll")
        TransferStore.list(ctx).filter{it.kind=="LEGACY_PHONE_TASK"}.forEach{task->
            if(task.status in setOf("QUEUED","RUNNING","RETRYING","PAUSED")){
                if(task.workId.isNotBlank())runCatching{workManager.cancelWorkById(UUID.fromString(task.workId))}
                workManager.cancelUniqueWork(uniqueName(task.id))
                TransferStore.update(ctx,task.id){it.copy(status="CANCELED",error="이전 폰 요청 작업이 취소됨")}
            }
        }
    }
    fun refreshRetryingTransfers(ctx:Context){
        val workManager=WorkManager.getInstance(ctx)
        TransferStore.list(ctx).filter{it.status=="RETRYING"}.forEach{task->
            try{
                val req=request(task.id,RETRY_DELAY_SECONDS)
                TransferStore.put(ctx,task.copy(workId=req.id.toString(),status="RETRYING"))
                // REPLACE collapses any immediate-retry chain left by older app versions.
                workManager.enqueueUniqueWork(uniqueName(task.id),ExistingWorkPolicy.REPLACE,req)
            }catch(_:Exception){}
        }
    }
    private fun enqueue(ctx:Context,kind:String,source:String,name:String,mime:String,parent:String,size:Long):String{
        val id=UUID.randomUUID().toString();val req=request(id)
        TransferStore.put(ctx,TransferTask(id,req.id.toString(),kind,name,source,mime,parent,"",size,0,"QUEUED","",System.currentTimeMillis()))
        WorkManager.getInstance(ctx).enqueueUniqueWork(uniqueName(id),ExistingWorkPolicy.KEEP,req);return id
    }
    fun enqueueUpload(ctx:Context,source:String,name:String,mime:String,parent:String,size:Long)=enqueue(ctx,"UPLOAD",source,name,mime,parent,size)
    fun enqueueDashcamUpload(ctx:Context,source:String,name:String,mime:String,parent:String,size:Long)=enqueue(ctx,"DVR_UPLOAD",source,name,mime,parent,size)
    fun enqueueDownload(ctx:Context,remoteId:String,name:String,mime:String,size:Long):String{
        val id=UUID.randomUUID().toString();val req=request(id)
        TransferStore.put(ctx,TransferTask(id,req.id.toString(),"DOWNLOAD",name,"",mime,"root",remoteId,size,0,"QUEUED","",System.currentTimeMillis()))
        WorkManager.getInstance(ctx).enqueueUniqueWork(uniqueName(id),ExistingWorkPolicy.KEEP,req);return id
    }
    fun enqueueDownloadToUri(ctx:Context,remoteId:String,targetUri:String,name:String,mime:String,size:Long):String{
        val id=UUID.randomUUID().toString();val req=request(id)
        TransferStore.put(ctx,TransferTask(id,req.id.toString(),"DOWNLOAD_URI",name,targetUri,mime,"root",remoteId,size,0,"QUEUED","",System.currentTimeMillis()))
        WorkManager.getInstance(ctx).enqueueUniqueWork(uniqueName(id),ExistingWorkPolicy.KEEP,req);return id
    }
    fun pause(ctx:Context,id:String){TransferStore.get(ctx,id)?.let{if(it.workId.isNotBlank())WorkManager.getInstance(ctx).cancelWorkById(UUID.fromString(it.workId))};TransferStore.update(ctx,id){it.copy(status="PAUSED")}}
    fun cancel(ctx:Context,id:String){TransferStore.get(ctx,id)?.let{if(it.workId.isNotBlank())WorkManager.getInstance(ctx).cancelWorkById(UUID.fromString(it.workId))};TransferStore.update(ctx,id){it.copy(status="CANCELED")};java.io.File(ctx.cacheDir,"dvr-$id.part").delete()}
    fun delete(ctx:Context,id:String){
        TransferStore.get(ctx,id)?.let{task->
            if(task.workId.isNotBlank())runCatching{WorkManager.getInstance(ctx).cancelWorkById(UUID.fromString(task.workId))}
            WorkManager.getInstance(ctx).cancelUniqueWork(uniqueName(id))
        }
        TransferStore.delete(ctx,id)
    }
    fun resume(ctx:Context,id:String){val task=TransferStore.get(ctx,id)?:return;if(task.status !in setOf("PAUSED","FAILED","CANCELED"))return;val req=request(id);val reset=task.status in setOf("FAILED","CANCELED");TransferStore.put(ctx,task.copy(workId=req.id.toString(),status="QUEUED",error="",retryCount=if(reset)0 else task.retryCount,lastRetryProgress=if(reset)-1 else task.lastRetryProgress,stalledRetryCount=if(reset)0 else task.stalledRetryCount));WorkManager.getInstance(ctx).enqueueUniqueWork(uniqueName(id),ExistingWorkPolicy.REPLACE,req)}
}
