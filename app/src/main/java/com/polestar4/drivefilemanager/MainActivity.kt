package com.polestar4.drivefilemanager

import android.app.*
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.security.MessageDigest
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

class MainActivity:Activity(){
    private enum class SortMode(val label:String){NAME_ASC("이름 A–Z"),NAME_DESC("이름 Z–A"),NEWEST("최신순"),OLDEST("오래된순"),SIZE_DESC("용량 큰순"),SIZE_ASC("용량 작은순")}
    private data class DashcamCalendarCell(val view:View,val dateLabel:TextView,val hasRecords:Boolean,val description:String)
    private companion object { const val DASHCAM_PAGE_SIZE=12 }
    private val api by lazy { DriveApi(this) }
    private val dashcamApi by lazy { DashcamApi.shared }
    private val dashcamThumbnailCache by lazy { ThumbnailDiskCache(File(filesDir,"dvr_thumbs")) }
    private val appUpdater by lazy { AppUpdater(this) }
    private val worker=Executors.newSingleThreadExecutor()
    private val updateWorker=Executors.newSingleThreadExecutor()
    private val updateRunning=AtomicBoolean(false)
    private val thumbWorker=Executors.newFixedThreadPool(3)
    private val dashcamThumbs=android.util.LruCache<String,Bitmap>(40)
    private val dashcamThumbViews=ConcurrentHashMap<String,ImageView>()
    private val dashcamThumbnailStates=ThumbnailStateMachine()
    private val cancelled=AtomicBoolean(false)
    private var vehicleAuthCancel:AtomicBoolean?=null
    private var vehicleAuthDialog:AlertDialog?=null
    private lateinit var body:LinearLayout
    private lateinit var bodyScroll:ScrollView
    private lateinit var rootView:LinearLayout
    private lateinit var mainNavigation:LinearLayout
    private lateinit var title:TextView
    private lateinit var subtitle:TextView
    private lateinit var state:TextView
    private lateinit var actions:LinearLayout
    private lateinit var progress:ProgressBar
    private var busy=false
    private var mode="dashcam"
        set(value){if(field=="dashcam"&&value!="dashcam")dashcamRefreshGeneration++;field=value;if(::mainNavigation.isInitialized)renderMainNavigation()}
    private var driveSort=SortMode.NAME_ASC
    private var localSort=SortMode.NAME_ASC
    private var driveItems=listOf<DriveApi.DriveFile>()
    private var localItems=listOf<DocumentFile>()
    private var searchText=""
    private var typeFilter="전체"
    private var selectionMode=false
    private val selectedDrive=linkedSetOf<String>()
    private val selectedLocal=linkedSetOf<String>()
    private var localClipboard:Pair<DocumentFile,Boolean>?=null
    private val handler=Handler(Looper.getMainLooper())
    private val queueRefresh=object:Runnable{override fun run(){if(mode=="queue"){renderQueue();handler.postDelayed(this,1000)}}}
    private val remotePath=mutableListOf("root" to "Google Drive")
    private val localPath=mutableListOf<DocumentFile>()
    private var pendingDownload:DriveApi.DriveFile?=null
    private var pendingDashcam:DashcamApi.Media?=null
    private var dashcamPlaybackLease:AutoCloseable?=null
    private var dashcamPlaybackDialog:Dialog?=null
    private var pendingUpdateSource:Uri?=null
    private var pendingUpdateName:String?=null
    private var pendingInstallUri:Uri?=null
    private var dashcamItems=listOf<Pair<DashcamApi.Category,DashcamApi.Media>>()
    private var dashcamItemsByDay:Map<String,List<Pair<DashcamApi.Category,DashcamApi.Media>>> = emptyMap()
    private val dashcamCalendarCells=linkedMapOf<String,DashcamCalendarCell>()
    private var dashcamRecordsPane:LinearLayout?=null
    private var dashcamRecordsIndependentScroll=false
    private var dashcamCategories=listOf<DashcamApi.Category>()
    private val dashcamScannedMonths=linkedSetOf<String>()
    private var dashcamDay:String?=null
    private var dashcamKind="상시"
    private var dashcamVisibleLimit=DASHCAM_PAGE_SIZE
    private var dashcamLoading=false
    private var dashcamCacheLoaded=false
    @Volatile private var dashcamRefreshGeneration=0L
    private var dashcamStartupMonthAttempted=false
    private var dashcamStartupThumbnailsAttempted=false
    private var firstDashcamIntro=true
    private var dashcamEntranceAnimated=false
    private val dashcamMonth=java.util.Calendar.getInstance().apply{set(java.util.Calendar.DAY_OF_MONTH,1)}
    private var updateLatest:UpdateInfo?=null
    private var updatePageMessage="GitHub 공개 버전을 확인할 수 있습니다."
    private var updatePageChecking=false
    private val bg=P4Brand.background
    private val surface=P4Brand.surface
    private val surfaceRaised=P4Brand.surfaceRaised
    private val muted=P4Brand.silverMuted
    private val accent=P4Brand.gold
    private fun dp(x:Int)=(x*resources.displayMetrics.density).toInt()
    private fun text(s:String,size:Float=16f,color:Int=P4Brand.silver)=TextView(this).apply{text=s;textSize=size*(if(carLayout())1.25f else 1f);setTextColor(color);fontFeatureSettings="kern"}
    private fun vehicleTextScale():Float{
        if(!carLayout())return 1f
        val width=if(Build.VERSION.SDK_INT>=30)windowManager.currentWindowMetrics.bounds.width() else resources.displayMetrics.widthPixels
        return DisplayLayout.vehicleTextScale(width)
    }
    private fun panel(color:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(18).toFloat();setStroke(dp(1),Color.argb(92,73,74,76))}
    private fun accentPanel(radius:Int=18)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(P4Brand.gold,P4Brand.goldDeep)).apply{cornerRadius=dp(radius).toFloat()}
    private fun metalButtonSurface(primary:Boolean,radiusDp:Int)=GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if(primary)intArrayOf(P4Brand.metalSilverBright,P4Brand.metalSilverMid,P4Brand.metalSilverShadow)
        else intArrayOf(P4Brand.gunmetalBright,P4Brand.gunmetalMid,P4Brand.gunmetalDark)
    ).apply{cornerRadius=dp(radiusDp).toFloat();setStroke(dp(1),if(primary)P4Brand.gold else P4Brand.metalEdge)}
    private fun caption(value:String){subtitle.text=value;subtitle.visibility=if(value.isBlank())View.GONE else View.VISIBLE}
    private fun windowWidthDp()=DisplayLayout.widthDp(if(Build.VERSION.SDK_INT>=30)windowManager.currentWindowMetrics.bounds.width() else -1,resources.displayMetrics.density,resources.configuration.screenWidthDp)
    private fun carLayout()=DisplayLayout.isVehicleLayout(packageManager.hasSystemFeature("android.hardware.type.automotive"),resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE,windowWidthDp())
    private fun wideLayout()=DisplayLayout.isWideLayout(resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE,windowWidthDp())
    private fun button(s:String,primary:Boolean=false,compact:Boolean=false,click:()->Unit)=Button(this).apply{
        val radius=if(compact)5 else 6
        val height=if(compact)38 else if(carLayout())44 else 42
        text=s;isAllCaps=false;textSize=(if(compact){if(carLayout())18f else 13f}else if(carLayout())20f else 14f)*(if(carLayout())vehicleTextScale() else 1f);setTypeface(null,Typeface.BOLD);letterSpacing=.015f
        setTextColor(if(primary)P4Brand.background else P4Brand.silver);setPadding(dp(if(compact)9 else 12),0,dp(if(compact)9 else 12),0)
        minHeight=dp(height);minimumHeight=dp(height);minimumWidth=0;minWidth=0
        background=metalButtonSurface(primary,radius);elevation=dp(1).toFloat()
        if(Build.VERSION.SDK_INT>=21){val mask=GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(radius).toFloat()};foreground=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(48,255,255,255)),null,mask)}
        setOnClickListener{if(!busy)click()}
    }
    override fun onCreate(b:Bundle?){super.onCreate(b);WindowCompat.setDecorFitsSystemWindows(window,false);window.statusBarColor=bg;window.navigationBarColor=bg;layout();restoreSavedStorage();if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),90);showDashcam(false);TransferManager.cancelLegacyPhoneTasks(applicationContext);worker.execute{TransferManager.refreshRetryingTransfers(applicationContext)};handler.postDelayed({checkAutomaticAppUpdate()},5_000)}
    private fun layout(){
        val baseLeft=dp(if(carLayout())24 else 18);val baseTop=dp(if(carLayout())18 else 10);val baseRight=baseLeft;val baseBottom=dp(if(carLayout())12 else 10)
        rootView=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(baseLeft,baseTop,baseRight,baseBottom);background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(P4Brand.background,surface,P4Brand.background))}
        val header=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        header.addView(button("‹"){back()},LinearLayout.LayoutParams(dp(if(carLayout())48 else 44),dp(if(carLayout())48 else 42)).apply{rightMargin=dp(8)})
        val brandIcon=ImageView(this).apply{setImageResource(R.drawable.p4_polestar_icon);scaleType=ImageView.ScaleType.CENTER_CROP;background=panel(surfaceRaised);clipToOutline=true;contentDescription="Polestar 4"}
        header.addView(brandIcon,LinearLayout.LayoutParams(dp(if(carLayout())48 else 42),dp(if(carLayout())48 else 42)).apply{rightMargin=dp(10)})
        title=text("P4 FILES",if(carLayout())28f else 21f).apply{setTypeface(null,Typeface.BOLD);letterSpacing=.08f;gravity=Gravity.CENTER_VERTICAL};header.addView(title,LinearLayout.LayoutParams(0,dp(if(carLayout())56 else 44),1f))
        rootView.addView(header)
        subtitle=text("",if(carLayout())18f else 12f,muted);subtitle.setPadding(dp(2),dp(3),0,dp(if(carLayout())10 else 8));rootView.addView(subtitle)
        mainNavigation=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(2),0,dp(2))}
        actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;dividerDrawable=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT);showDividers=LinearLayout.SHOW_DIVIDER_MIDDLE;dividerPadding=dp(3)}
        renderMainNavigation()
        val navigationScroll=HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false
            clipToPadding=false
            addView(mainNavigation,android.widget.FrameLayout.LayoutParams(-2,dp(if(carLayout())48 else 42)))
        }
        rootView.addView(navigationScroll,LinearLayout.LayoutParams(-1,dp(if(carLayout())48 else 42)).apply{bottomMargin=dp(4)})
        body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        bodyScroll=ScrollView(this).apply{addView(body);isFillViewport=true;clipToPadding=false};rootView.addView(bodyScroll,LinearLayout.LayoutParams(-1,0,1f))
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{isIndeterminate=true;visibility=View.GONE};rootView.addView(progress,LinearLayout.LayoutParams(-1,dp(4)))
        state=text("준비됨",if(carLayout())18f else 11f,muted).apply{setPadding(dp(if(carLayout())14 else 12),dp(if(carLayout())8 else 7),dp(if(carLayout())14 else 12),dp(if(carLayout())8 else 7));background=panel(surface)};rootView.addView(state,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(if(carLayout())6 else 6)})
        setContentView(rootView)
        ViewCompat.setOnApplyWindowInsetsListener(rootView){view,insets->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(baseLeft+bars.left,baseTop+bars.top,baseRight+bars.right,baseBottom+bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(rootView)
        rootView.post { recordDisplayMetrics() }
    }
    private fun renderMainNavigation(){
        if(!::mainNavigation.isInitialized)return
        if(::actions.isInitialized)(actions.parent as? ViewGroup)?.removeView(actions)
        mainNavigation.removeAllViews()
        val tabs=listOf(
            Triple("대시캠",mode=="dashcam",{showDashcam()}),
            Triple("전송",mode=="queue",{showQueue()}),
            Triple("업데이트",mode=="update",{showUpdateCenter()})
        )
        val row=mainNavigation
        tabs.forEachIndexed{index,(label,selected,action)->
                val tab=button(label,primary=selected,compact=true){action()}.apply{
                    setOnClickListener{action()}
                    textSize=(if(carLayout())17f else 13f)*(if(carLayout())vehicleTextScale() else 1f)
                    maxLines=1;ellipsize=TextUtils.TruncateAt.END
                    minHeight=dp(if(carLayout())42 else 36);minimumHeight=minHeight
                    minWidth=dp(if(carLayout())104 else 76);minimumWidth=minWidth
                    setPadding(dp(if(carLayout())12 else 8),0,dp(if(carLayout())12 else 8),0)
                }
                row.addView(tab,LinearLayout.LayoutParams(-2,dp(if(carLayout())44 else 40)).apply{
                    if(index<tabs.lastIndex)rightMargin=dp(8)
                })
        }
        val actionScroll=HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false
            clipToPadding=false
            addView(actions,android.widget.FrameLayout.LayoutParams(-2,dp(if(carLayout())44 else 40)))
        }
        row.addView(actionScroll,LinearLayout.LayoutParams(-2,dp(if(carLayout())44 else 40)).apply{leftMargin=dp(if(carLayout())10 else 6)})
    }
    private fun recordDisplayMetrics(){
        val bounds=if(Build.VERSION.SDK_INT>=30)windowManager.currentWindowMetrics.bounds else Rect().apply{window.decorView.getWindowVisibleDisplayFrame(this)}
        val insets=if(Build.VERSION.SDK_INT>=30){val value=windowManager.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.systemBars());intArrayOf(value.left,value.top,value.right,value.bottom)}else window.decorView.rootWindowInsets?.let{intArrayOf(it.systemWindowInsetLeft,it.systemWindowInsetTop,it.systemWindowInsetRight,it.systemWindowInsetBottom)}?:intArrayOf(0,0,0,0)
        val visible=Rect();val hasVisibleBounds=rootView.getGlobalVisibleRect(visible)
        val contentBounds=Rect(visible.left+rootView.paddingLeft,visible.top+rootView.paddingTop,visible.right-rootView.paddingRight,visible.bottom-rootView.paddingBottom)
        val compatibilityWidthLimit=applicationInfo.compatibleWidthLimitDp
        val report=JSONObject()
            .put("package",packageName).put("activity","MainActivity").put("apiLevel",Build.VERSION.SDK_INT)
            .put("windowBoundsPx",JSONObject().put("left",bounds.left).put("top",bounds.top).put("right",bounds.right).put("bottom",bounds.bottom))
            .put("systemBarsInsetsPx",JSONObject().put("left",insets[0]).put("top",insets[1]).put("right",insets[2]).put("bottom",insets[3]))
            .put("contentVisible",hasVisibleBounds).put("contentBoundsPx",JSONObject().put("left",contentBounds.left).put("top",contentBounds.top).put("right",contentBounds.right).put("bottom",contentBounds.bottom))
            .put("contentWidthPx",(rootView.width-rootView.paddingLeft-rootView.paddingRight).coerceAtLeast(0)).put("contentHeightPx",(rootView.height-rootView.paddingTop-rootView.paddingBottom).coerceAtLeast(0))
            .put("bodyScrollRangePx",bodyScroll.getChildAt(0)?.height?:0).put("bodyScrollExtentPx",bodyScroll.height).put("bodyScrollYpx",bodyScroll.scrollY)
            .put("densityDpi",resources.displayMetrics.densityDpi).put("density",resources.displayMetrics.density)
            .put("configWidthDp",resources.configuration.screenWidthDp).put("windowWidthDp",windowWidthDp())
            .put("smallestWidthDp",resources.configuration.smallestScreenWidthDp).put("orientation",resources.configuration.orientation)
            .put("automotiveFeature",packageManager.hasSystemFeature("android.hardware.type.automotive"))
            .put("vehicleLayout",carLayout()).put("wideLayout",wideLayout()).put("multiWindow",isInMultiWindowMode)
            .put("supportsLargeScreens",(applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SUPPORTS_LARGE_SCREENS)!=0)
            .put("resizeableForScreens",(applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_RESIZEABLE_FOR_SCREENS)!=0)
            .put("compatibleWidthLimitDp",compatibilityWidthLimit).put("largestWidthLimitDp",applicationInfo.largestWidthLimitDp)
            .put("compatibilityWidthLimitExceeded",compatibilityWidthLimit>0&&windowWidthDp()>compatibilityWidthLimit)
            .put("targetSdk",applicationInfo.targetSdkVersion).put("displayId",window.decorView.display?.displayId ?: -1)
        Log.i("P4DisplayMetrics",report.toString())
    }
    override fun onConfigurationChanged(newConfig:Configuration){
        super.onConfigurationChanged(newConfig)
        if(!::body.isInitialized)return
        when(mode){
            "dashcam"->renderDashcam(dashcamItems)
            "queue"->renderQueue()
            "update"->renderUpdateCenter()
            "dual"->if(wideLayout())showDualPane()else showDashcam()
            "drive"->showDrive()
            "local"->showLocal()
            else->showDashcam()
        }
        rootView.post{recordDisplayMetrics()}
    }
    private fun card(icon:String,name:String,detail:String,click:()->Unit){
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(20),dp(18),dp(20),dp(18));background=panel(surface);setOnClickListener{if(!busy)click()}}
        row.addView(text(icon,24f,P4Brand.background).apply{gravity=Gravity.CENTER;background=accentPanel(16)},LinearLayout.LayoutParams(dp(52),dp(52)).apply{rightMargin=dp(16)})
        val labels=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;addView(text(name,if(carLayout())20f else 18f).apply{setTypeface(null,Typeface.BOLD)});addView(text(detail,if(carLayout())15f else 13f,muted).apply{setPadding(0,dp(6),0,0)})}
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f));row.addView(text("›",26f,muted))
        body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
    }
    private fun entryRow(name:String,badge:String,meta:String,folder:Boolean,secondary:(()->Unit)?=null,click:()->Unit){
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(9),dp(14),dp(9));background=panel(surface);setOnClickListener{if(!busy)click()}}
        val badgeView=text(if(folder)"DIR" else badge.take(5),if(carLayout())12f else 10f,if(folder)P4Brand.background else P4Brand.silver).apply{gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);letterSpacing=.08f;background=panel(if(folder)P4Brand.gold else surfaceRaised)}
        row.addView(badgeView,LinearLayout.LayoutParams(dp(if(carLayout())66 else 58),dp(if(carLayout())44 else 38)).apply{rightMargin=dp(14)})
        val labels=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        labels.addView(text((if(folder)"▰  " else "")+name,if(carLayout())18f else 16f).apply{setTypeface(null,Typeface.BOLD);maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        labels.addView(text((if(folder)"폴더  ·  " else "파일  ·  ")+meta,if(carLayout())14f else 12f,muted).apply{setPadding(0,dp(3),0,0);maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f));val more=text(if(secondary==null)"›" else "⋮",24f,P4Brand.silverMuted).apply{gravity=Gravity.CENTER;setOnClickListener{if(!busy)(secondary?:click).invoke()}};row.addView(more,LinearLayout.LayoutParams(dp(38),dp(44)))
        if(secondary!=null)row.setOnLongClickListener{if(!busy)secondary();true}
        body.addView(row,LinearLayout.LayoutParams(-1,dp(if(carLayout())76 else 66)).apply{bottomMargin=dp(7)})
    }
    private fun section(s:String){body.addView(text(s.uppercase(),if(carLayout())14f else 11f,muted).apply{letterSpacing=.12f;setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(16),0,dp(10))})}
    private fun showDashcam(loadFromVehicle:Boolean=false){
        mode="dashcam";title.text="차량 기록";caption("");actions.removeAllViews();body.removeAllViews()
        if(loadFromVehicle){dashcamRefreshGeneration++;dashcamThumbViews.clear()}
        dashcamLoading=false
        if(dashcamDay==null)dashcamDay=SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(Date())
        renderDashcam(dashcamItems)
        if(dashcamCacheLoaded){
            if(loadFromVehicle)loadDashcamMonth(force=true,afterLoad={requestDashcamThumbnails(false)}) else startDashcamStartupLoad()
        }else{
            state.text="캐시 읽는 중…"
            worker.execute{
                loadDashcamCache()
                runOnUiThread{
                    if(isFinishing||isDestroyed)return@runOnUiThread
                    dashcamCacheLoaded=true
                    renderDashcam(dashcamItems)
                    if(loadFromVehicle)loadDashcamMonth(force=true,afterLoad={requestDashcamThumbnails(false)}) else startDashcamStartupLoad()
                }
            }
        }
    }
    private fun startDashcamStartupLoad(){
        if(dashcamStartupMonthAttempted){state.text="저장된 기록 ${dashcamItems.size}개 · 최신 기록은 새로고침";return}
        dashcamStartupMonthAttempted=true
        selectCachedDashcamDay()
        renderDashcam(dashcamItems)
        loadDashcamMonth(force=true,afterLoad={
            if(!dashcamStartupThumbnailsAttempted){
                dashcamStartupThumbnailsAttempted=true
                requestDashcamThumbnails(false)
            }
        })
    }
    private fun loadDashcamMonth(force:Boolean=false,showLoading:Boolean=true,afterLoad:(()->Unit)?=null){
        if(isFinishing||isDestroyed)return
        val monthKey=SimpleDateFormat("yyyy-MM",Locale.KOREA).format(dashcamMonth.time)
        if(!force&&monthKey in dashcamScannedMonths){dashcamLoading=false;state.text="저장된 ${monthKey.substring(5)}월 기록 표시 · 새로고침하면 최신화";afterLoad?.invoke();return}
        dashcamLoading=showLoading
        if(showLoading)renderDashcam(dashcamItems)
        val targetStart=java.util.Calendar.getInstance().apply{timeInMillis=dashcamMonth.timeInMillis;set(java.util.Calendar.DAY_OF_MONTH,1);set(java.util.Calendar.HOUR_OF_DAY,0);set(java.util.Calendar.MINUTE,0);set(java.util.Calendar.SECOND,0);set(java.util.Calendar.MILLISECOND,0)}.timeInMillis
        val targetEnd=java.util.Calendar.getInstance().apply{timeInMillis=targetStart;add(java.util.Calendar.MONTH,1)}.timeInMillis
        val generation=dashcamRefreshGeneration
        task("${dashcamMonth.get(java.util.Calendar.MONTH)+1}월 최신 기록 확인 중"){
            try{
                val snapshots=dashcamApi.withFileList("month-update") {
                if(dashcamCategories.isEmpty())dashcamCategories=dashcamApi.categories()
                dashcamCategories.map{category->
                    val scan=DvrMonthScanner.scan(targetStart,targetEnd,{dashcamTime(it.dateTime,it.name)},{offset,count->dashcamApi.list(category,offset,count)}){scanned->
                        update("${category.label} ${scanned}개 확인 · ${dashcamMonth.get(java.util.Calendar.MONTH)+1}월 조회 중…")
                    }
                    DvrSnapshotReconciler.CategorySnapshot(DashcamIdentity.categoryKey(category),scan.items.map{category to it},scan.complete)
                }
                }
                if(generation!=dashcamRefreshGeneration)return@task
                val items=DvrSnapshotReconciler.reconcileMonth(dashcamItems,snapshots,targetStart,targetEnd){dashcamTime(it.dateTime,it.name)}
                    .sortedByDescending{dashcamTime(it.second.dateTime,it.second.name)}
                val monthComplete=snapshots.isNotEmpty()&&snapshots.all{it.complete}
                dashcamItems=items;dashcamCacheLoaded=true
                if(monthComplete)dashcamScannedMonths.add(monthKey)
                saveDashcamCache()
                runOnUiThread{
                    if(generation!=dashcamRefreshGeneration)return@runOnUiThread
                    dashcamLoading=false
                    selectDashcamDayAfterLoad(items,targetStart,targetEnd)
                    firstDashcamIntro=false
                    renderDashcam(items)
                    val monthCount=items.count{dashcamTime(it.second.dateTime,it.second.name) in targetStart until targetEnd}
                    state.text="${dashcamMonth.get(java.util.Calendar.MONTH)+1}월 ${monthCount}개 · 누적 ${items.size}개 · 캐시 저장됨"
                    afterLoad?.invoke()
                }
            }catch(e:Exception){
                if(generation!=dashcamRefreshGeneration)return@task
                runOnUiThread{if(generation==dashcamRefreshGeneration){dashcamLoading=false;renderDashcam(dashcamItems)}}
                throw e
            }
        }
    }
    private fun renderDashcam(items:List<Pair<DashcamApi.Category,DashcamApi.Media>>){
        dashcamItems=items;dashcamItemsByDay=items.groupBy{dashcamDayKey(it.second)};dashcamCalendarCells.clear();dashcamRecordsPane=null;mode="dashcam";dashcamThumbViews.clear();body.removeAllViews()
        if(dashcamDay==null&&items.isNotEmpty()){
            dashcamDay=dashcamDayKey(items.first().second)
            try{dashcamMonth.time=SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).parse(dashcamDay!!)?:Date()}catch(_:Exception){}
            dashcamMonth.set(java.util.Calendar.DAY_OF_MONTH,1)
        }
        caption("")
        actions.removeAllViews()
        actions.addView(button("최신 기록 불러오기",primary=true,compact=true){showDashcam(true)},LinearLayout.LayoutParams(-2,dp(if(carLayout())42 else 40)).apply{rightMargin=dp(8)})
        actions.addView(button("관리 ▾",compact=true){showDashcamTools()},LinearLayout.LayoutParams(-2,dp(if(carLayout())42 else 40)))
        val landscape=wideLayout()
        if(firstDashcamIntro&&!landscape)body.addView(dashcamIntro(),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        val holder=LinearLayout(this).apply{orientation=if(landscape)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
        val calendarPane=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(if(carLayout())14 else 12),dp(if(carLayout())10 else 12),dp(if(carLayout())14 else 18),dp(if(carLayout())8 else 12));background=panel(surface)}
        val recordsPane=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(if(carLayout())16 else 22),dp(if(carLayout())10 else 12),dp(if(carLayout())16 else 12),dp(if(carLayout())8 else 12));background=panel(surface)}
        dashcamRecordsPane=recordsPane;dashcamRecordsIndependentScroll=landscape
        renderDashcamMonth(calendarPane)
        renderDashcamRecords(recordsPane,landscape)
        if(holder.orientation==LinearLayout.HORIZONTAL){holder.addView(calendarPane,LinearLayout.LayoutParams(0,-1,1.1f));holder.addView(recordsPane,LinearLayout.LayoutParams(0,-1,.9f))}
        else{holder.addView(calendarPane);holder.addView(recordsPane)}
        holder.setPadding(0,dp(if(carLayout())8 else 8),0,dp(if(carLayout())4 else 6))
        body.addView(holder,LinearLayout.LayoutParams(-1,if(landscape&&bodyScroll.height>0)bodyScroll.height else -2))
        if(landscape){
            bodyScroll.isVerticalScrollBarEnabled=false
            bodyScroll.overScrollMode=View.OVER_SCROLL_NEVER
            bodyScroll.post{holder.layoutParams=holder.layoutParams.apply{height=bodyScroll.height};bodyScroll.scrollTo(0,0);bodyScroll.requestDisallowInterceptTouchEvent(false)}
        }
        animateDashcamEntrance(holder)
    }
    private fun animateDashcamEntrance(holder:View){
        if(dashcamEntranceAnimated)return
        dashcamEntranceAnimated=true
        holder.alpha=0f;holder.translationY=dp(14).toFloat()
        AnimatorSet().apply{
            playTogether(ObjectAnimator.ofFloat(holder,View.ALPHA,0f,1f),ObjectAnimator.ofFloat(holder,View.TRANSLATION_Y,dp(14).toFloat(),0f))
            duration=520;interpolator=android.view.animation.DecelerateInterpolator();start()
        }
    }
    private fun showDashcamTools(){
        AlertDialog.Builder(this)
            .setTitle("대시캠 관리")
            .setItems(arrayOf("썸네일 다시 받기","기록·썸네일 캐시 초기화")){_,index->
                when(index){0->requestDashcamThumbnails(true);1->confirmDashcamCacheReset()}
            }
            .setNegativeButton("닫기",null)
            .show()
    }
    private fun dashcamIntro():View{
        val glow=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(P4Brand.gold,P4Brand.goldDeep)).apply{cornerRadius=dp(22).toFloat()}
        return LinearLayout(this).apply{
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(if(carLayout())26 else 18),dp(if(carLayout())20 else 16),dp(if(carLayout())26 else 18),dp(if(carLayout())20 else 16));background=glow
            addView(text("◉",if(carLayout())42f else 32f,P4Brand.background).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(dp(if(carLayout())64 else 52),dp(if(carLayout())64 else 52)).apply{rightMargin=dp(16)})
            val copy=LinearLayout(this@MainActivity).apply{orientation=LinearLayout.VERTICAL}
            copy.addView(text("P4 DASHCAM",if(carLayout())24f else 19f,P4Brand.background).apply{setTypeface(null,Typeface.BOLD);letterSpacing=.08f})
            copy.addView(text(if(dashcamLoading)"차량의 오늘 기록과 미리보기를 준비하고 있습니다" else "날짜를 선택하면 해당 기록을 바로 확인할 수 있습니다",if(carLayout())15f else 12f,Color.rgb(34,30,18)).apply{setPadding(0,dp(5),0,0);maxLines=2})
            addView(copy,LinearLayout.LayoutParams(0,-2,1f))
            addView(ProgressBar(this@MainActivity).apply{isIndeterminate=true},LinearLayout.LayoutParams(dp(28),dp(28)))
        }
    }
    private fun selectDashcamDayAfterLoad(items:List<Pair<DashcamApi.Category,DashcamApi.Media>>,start:Long,end:Long){
        val today=SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(Date())
        val monthItems=items.filter{dashcamTime(it.second.dateTime,it.second.name) in start until end}
        val todayHasItems=monthItems.any{dashcamDayKey(it.second)==today}
        val selected=when{
            todayHasItems->today
            monthItems.isNotEmpty()->dashcamDayKey(monthItems.maxByOrNull{dashcamTime(it.second.dateTime,it.second.name)}!!.second)
            items.isNotEmpty()->dashcamDayKey(items.first().second)
            else->today
        }
        if(selected.isNotBlank())dashcamDay=selected
        val dayKinds=items.filter{dashcamDayKey(it.second)==dashcamDay}.map{dashcamGroup(it.first)}.toSet()
        if(dashcamKind !in dayKinds)dashcamKind=listOf("상시","긴급","서라운드","사진").firstOrNull{it in dayKinds}?:dashcamKind
    }
    private fun renderDashcamMonth(host:LinearLayout){
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        header.addView(button("◀",compact=true){dashcamMonth.add(java.util.Calendar.MONTH,-1);dashcamVisibleLimit=DASHCAM_PAGE_SIZE;selectCachedDashcamDay();renderDashcam(dashcamItems);state.text="저장된 ${dashcamMonth.get(java.util.Calendar.MONTH)+1}월 기록 표시 · 최신화 중";loadDashcamMonth(showLoading=false,afterLoad={requestDashcamThumbnails(false)})},LinearLayout.LayoutParams(dp(if(carLayout())42 else 40),dp(if(carLayout())44 else 38)))
        header.addView(text(String.format(Locale.KOREA,"%d년 %d월",dashcamMonth.get(java.util.Calendar.YEAR),dashcamMonth.get(java.util.Calendar.MONTH)+1),dvrText(if(carLayout())30f else 20f)).apply{gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD);letterSpacing=.015f},LinearLayout.LayoutParams(0,dp(if(carLayout())60 else 42),1f))
        header.addView(button("▶",compact=true){dashcamMonth.add(java.util.Calendar.MONTH,1);dashcamVisibleLimit=DASHCAM_PAGE_SIZE;selectCachedDashcamDay();renderDashcam(dashcamItems);state.text="저장된 ${dashcamMonth.get(java.util.Calendar.MONTH)+1}월 기록 표시 · 최신화 중";loadDashcamMonth(showLoading=false,afterLoad={requestDashcamThumbnails(false)})},LinearLayout.LayoutParams(dp(if(carLayout())42 else 40),dp(if(carLayout())44 else 38)))
        host.addView(header)
        val weekdays=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        arrayOf("일","월","화","수","목","금","토").forEachIndexed{i,label->weekdays.addView(text(label,dvrText(if(carLayout())17f else 11f),when(i){0->P4Brand.silverMuted;6->accent;else->muted}).apply{gravity=Gravity.CENTER;setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(0,dp(if(carLayout())36 else 28),1f))}
        host.addView(weekdays)
        val year=dashcamMonth.get(java.util.Calendar.YEAR);val month=dashcamMonth.get(java.util.Calendar.MONTH)
        val first=java.util.Calendar.getInstance().apply{set(year,month,1,0,0,0)}
        val leading=first.get(java.util.Calendar.DAY_OF_WEEK)-1;val days=first.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        val weekCount=(leading+days+6)/7
        val monthGrid=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        var cell=0
        while(cell<weekCount*7){
            val week=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            repeat(7){
                val day=cell-leading+1
                if(day in 1..days){
                    val key=String.format(Locale.KOREA,"%04d-%02d-%02d",year,month+1,day)
                    val records=dashcamItemsByDay[key].orEmpty()
                    week.addView(dashcamDayCell(day,key,records),LinearLayout.LayoutParams(0,-1,1f).apply{setMargins(dp(1),dp(1),dp(1),dp(1))})
                }else week.addView(View(this),LinearLayout.LayoutParams(0,-1,1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
                cell++
            }
            monthGrid.addView(week,LinearLayout.LayoutParams(-1,0,1f))
        }
        host.addView(monthGrid,LinearLayout.LayoutParams(-1,0,1f))
    }
    private fun selectCachedDashcamDay(){
        val year=dashcamMonth.get(java.util.Calendar.YEAR);val month=dashcamMonth.get(java.util.Calendar.MONTH)
        val start=java.util.Calendar.getInstance().apply{set(year,month,1,0,0,0);set(java.util.Calendar.MILLISECOND,0)}.timeInMillis
        val end=java.util.Calendar.getInstance().apply{timeInMillis=start;add(java.util.Calendar.MONTH,1)}.timeInMillis
        val monthItems=dashcamItemsByDay.filterKeys{it.startsWith(String.format(Locale.KOREA,"%04d-%02d-",year,month+1))}.values.flatten()
        val selected=monthItems.maxByOrNull{dashcamTime(it.second.dateTime,it.second.name)}?.second?.let{dashcamDayKey(it)}
        dashcamDay=selected?:String.format(Locale.KOREA,"%04d-%02d-01",year,month+1)
        val dayKinds=dashcamItemsByDay[dashcamDay].orEmpty().mapTo(hashSetOf()){dashcamGroup(it.first)}
        if(dashcamKind !in dayKinds)dashcamKind=listOf("상시","긴급","서라운드","사진").firstOrNull{it in dayKinds}?:dashcamKind
    }
    private fun dashcamDayCell(day:Int,key:String,records:List<Pair<DashcamApi.Category,DashcamApi.Media>>):View{
        val selected=key==dashcamDay
        val counts=records.groupingBy{dashcamGroup(it.first)}.eachCount()
        val videoCount=records.count{dashcamGroup(it.first)!="사진"}
        val dayText=text(day.toString(),30f,if(selected)P4Brand.gold else P4Brand.silver).apply{gravity=Gravity.START or Gravity.TOP;maxLines=1;includeFontPadding=false;ellipsize=TextUtils.TruncateAt.END;setTypeface(null,Typeface.BOLD)}
        val dayRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.TOP or Gravity.START;addView(dayText,LinearLayout.LayoutParams(-1,-1))}
        val detailKinds=listOf("영상","상시","긴급","서라운드")
        val detailCounts=listOf(videoCount,counts.getOrDefault("상시",0),counts.getOrDefault("긴급",0),counts.getOrDefault("서라운드",0))
        val detailTexts=detailKinds.mapIndexed{index,label->
            val color=when(label){"상시","긴급"->P4Brand.gold;"서라운드"->P4Brand.silverMuted;else->P4Brand.silver}
            text("$label ${detailCounts[index]}",12f,color).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;maxLines=1;includeFontPadding=false;ellipsize=TextUtils.TruncateAt.END;setTypeface(null,Typeface.BOLD);setPadding(dp(1),0,dp(1),0);visibility=if(detailCounts[index]>0)View.VISIBLE else View.INVISIBLE}
        }
        val categorySummary=detailKinds.zip(detailCounts).joinToString(", "){(label,count)->"$label $count"}
        val dayGap=View(this)
        val detailRows=detailTexts.map{detail->
            LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.START or Gravity.CENTER_VERTICAL;addView(detail,LinearLayout.LayoutParams(-1,-1))}
        }
        val detailGaps=List(detailRows.size-1){View(this)}
        val cellView=object:LinearLayout(this){
            private fun fitText(view:TextView,desiredSp:Float,maxWidthPx:Int){
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP,desiredSp)
                val contentWidth=(maxWidthPx-view.paddingLeft-view.paddingRight).coerceAtLeast(1)
                val measured=view.paint.measureText(view.text.toString())
                if(measured>contentWidth&&measured>0f)view.setTextSize(TypedValue.COMPLEX_UNIT_SP,desiredSp*(contentWidth/measured).coerceAtMost(1f))
            }
            override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
                super.onSizeChanged(w,h,oldw,oldh)
                if(w<=0||h<=0)return
                val typography=CalendarCellLayout.typography(w,h,resources.displayMetrics.scaledDensity)
                val side=(w*0.05f).toInt()
                setPadding(side,typography.topInsetPx,side,typography.bottomInsetPx)
                val textWidth=(w-paddingLeft-paddingRight).coerceAtLeast(1)
                fitText(dayText,typography.daySp,textWidth)
                detailTexts.forEach{fitText(it,typography.summarySp,textWidth)}
                dayRow.layoutParams=LinearLayout.LayoutParams(-1,typography.dayRowHeightPx)
                dayGap.layoutParams=LinearLayout.LayoutParams(-1,typography.afterDayGapPx)
                detailRows.forEach{it.layoutParams=LinearLayout.LayoutParams(-1,typography.summaryRowHeightPx)}
                detailGaps.forEach{it.layoutParams=LinearLayout.LayoutParams(-1,typography.summaryGapPx)}
            }
        }.apply{
            orientation=LinearLayout.VERTICAL;gravity=Gravity.TOP or Gravity.START;setPadding(dp(3),dp(1),dp(3),0);background=calendarDaySurface(selected,records.isNotEmpty())
            addView(dayRow,LinearLayout.LayoutParams(-1,0))
            addView(dayGap,LinearLayout.LayoutParams(-1,0))
            detailRows.forEachIndexed{index,row->addView(row,LinearLayout.LayoutParams(-1,0));if(index<detailRows.lastIndex)addView(detailGaps[index],LinearLayout.LayoutParams(-1,0))}
            contentDescription="$key, $categorySummary"
            isClickable=true;isSelected=selected;setOnClickListener{selectDashcamDate(key)}
        }
        dashcamCalendarCells[key]=DashcamCalendarCell(cellView,dayText,records.isNotEmpty(),"$key, $categorySummary")
        return cellView
    }
    private fun selectDashcamDate(key:String){
        if(key==dashcamDay)return
        dashcamDay=key
        dashcamVisibleLimit=DASHCAM_PAGE_SIZE
        val availableKinds=dashcamItemsByDay[key].orEmpty().mapTo(hashSetOf()){dashcamGroup(it.first)}
        if(dashcamKind !in availableKinds){
            dashcamKind=listOf("상시","긴급","서라운드","사진").firstOrNull{it in availableKinds}?:dashcamKind
        }
        dashcamCalendarCells.forEach{(cellKey,cell)->
            val selected=cellKey==key
            cell.view.background=calendarDaySurface(selected,cell.hasRecords)
            cell.view.isSelected=selected
            cell.view.contentDescription=if(selected)"선택됨, ${cell.description}" else cell.description
            cell.dateLabel.setTextColor(if(selected)P4Brand.gold else P4Brand.silver)
        }
        refreshDashcamRecords()
    }
    private fun refreshDashcamRecords(){
        val host=dashcamRecordsPane?:return
        host.removeAllViews()
        dashcamThumbViews.clear()
        renderDashcamRecords(host,dashcamRecordsIndependentScroll)
    }
    private fun renderDashcamRecords(host:LinearLayout,independentScroll:Boolean){
        val day=dashcamDay
        if(day==null){host.addView(text("달력에서 날짜를 선택하세요.",dvrText(18f),muted));return}
        val dayItems=dashcamItemsByDay[day].orEmpty()
        if(dashcamLoading)host.addView(text("목록 갱신 중 · 저장된 ${dayItems.size}개 표시",dvrText(if(carLayout())15f else 11f),muted).apply{setPadding(dp(3),0,0,dp(4))})
        host.addView(text("$day",dvrText(if(carLayout())30f else 21f)).apply{setTypeface(null,Typeface.BOLD);setPadding(dp(2),0,0,dp(1))})
        host.addView(text("${dayItems.size}개 녹화",dvrText(if(carLayout())17f else 11f),muted).apply{setPadding(dp(3),0,0,dp(8))})
        val counts=dayItems.groupingBy{dashcamGroup(it.first)}.eachCount()
        val tabs=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        listOf("상시","긴급","서라운드","사진").forEach{kind->tabs.addView(button("$kind (${counts.getOrDefault(kind,0)})",primary=kind==dashcamKind,compact=true){if(kind!=dashcamKind){dashcamKind=kind;dashcamVisibleLimit=DASHCAM_PAGE_SIZE;refreshDashcamRecords()}},LinearLayout.LayoutParams(0,dp(if(carLayout())44 else 38),1f).apply{rightMargin=dp(4)})}
        host.addView(tabs,LinearLayout.LayoutParams(-1,dp(if(carLayout())46 else 40)).apply{bottomMargin=dp(6)})
        val allVisible=dayItems.filter{dashcamGroup(it.first)==dashcamKind}
        val visible=allVisible.take(dashcamVisibleLimit)
        val rows=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        visible.forEach{(category,media)->dashcamRecordRow(rows,category,media)}
        if(visible.isEmpty())rows.addView(text(if(dashcamLoading)"기록 확인 중…" else "$dashcamKind 기록이 없습니다.",dvrText(if(carLayout())19f else 14f),muted).apply{setPadding(dp(4),dp(14),0,0)})
        if(visible.size<allVisible.size)rows.addView(button("더 보기 · ${visible.size}/${allVisible.size}"){dashcamVisibleLimit+=DASHCAM_PAGE_SIZE;refreshDashcamRecords()},LinearLayout.LayoutParams(-1,dp(if(carLayout())58 else 46)).apply{topMargin=dp(4);bottomMargin=dp(10)})
        if(independentScroll){
            val listScroll=ScrollView(this).apply{
                addView(rows);isFillViewport=false;isNestedScrollingEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER
                setOnTouchListener{view,event->
                    when(event.actionMasked){MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE->view.parent?.requestDisallowInterceptTouchEvent(true);MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->view.parent?.requestDisallowInterceptTouchEvent(false)}
                    false
                }
            }
            host.addView(listScroll,LinearLayout.LayoutParams(-1,0,1f))
        }else host.addView(rows)
    }
    private fun dashcamRecordRow(host:LinearLayout,category:DashcamApi.Category,media:DashcamApi.Media){
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(9),dp(10),dp(9));background=panel(surfaceRaised);setOnClickListener{if(!busy)dashcamPreview(media)}}
        val image=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=panel(surfaceRaised);setImageResource(android.R.drawable.ic_menu_gallery);clipToOutline=true;contentDescription="영상 미리보기"}
        row.addView(image,LinearLayout.LayoutParams(dp(if(carLayout())144 else 112),dp(if(carLayout())84 else 72)).apply{rightMargin=dp(12)})
        loadDashcamThumbnail(image,media)
        val labels=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;addView(text(media.name,dvrText(if(carLayout())20f else 13f)).apply{setTypeface(null,Typeface.BOLD);maxLines=2;ellipsize=TextUtils.TruncateAt.END});addView(text("${date(dashcamTime(media.dateTime,media.name))}  ·  ${bytes(media.size)}",dvrText(if(carLayout())15f else 10f),muted).apply{setPadding(0,dp(5),0,0);maxLines=1;ellipsize=TextUtils.TruncateAt.END})}
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        row.addView(button("Drive ↑",compact=true){uploadDashcam(media)},LinearLayout.LayoutParams(dp(88),dp(40)).apply{rightMargin=dp(5)})
        row.addView(text("⋮",22f,muted).apply{gravity=Gravity.CENTER;setOnClickListener{dashcamActions(category,media)}},LinearLayout.LayoutParams(dp(38),dp(42)))
        host.addView(row,LinearLayout.LayoutParams(-1,dp(if(carLayout())104 else 92)).apply{bottomMargin=dp(8)})
    }
    private fun loadDashcamThumbnail(view:ImageView,media:DashcamApi.Media){
        val key=dashcamKey(media)
        view.tag=key
        dashcamThumbViews[key]=view
        getCachedDashcamThumbnail(key)?.let{dashcamThumbnailStates.ready(key);view.setImageBitmap(it);return}
        thumbWorker.execute{
            if(dashcamThumbViews[key]!==view)return@execute
            val legacyDisk=File(File(filesDir,"dvr_thumbs"),"${"${media.type}:${media.id}:${media.dateTime}".hashCode().toUInt().toString(16)}.jpg")
            val cached=try{dashcamThumbnailCache.read(key)}catch(e:Exception){Log.w("P4ThumbCache","read failed key=${key.hashCode().toUInt().toString(16)}",e);null}
            val cachedBitmap=cached?.let{BitmapFactory.decodeByteArray(it,0,it.size)}
            if(cached!=null&&cachedBitmap==null){dashcamThumbnailCache.delete(key);Log.w("P4ThumbCache","discarded corrupt entry key=${key.hashCode().toUInt().toString(16)}")}
            val legacy=if(cachedBitmap==null)try{legacyDisk.takeIf{it.isFile}?.readBytes()}catch(e:Exception){Log.w("P4ThumbCache","legacy read failed",e);null}else null
            val bitmap=cachedBitmap?:legacy?.let{BitmapFactory.decodeByteArray(it,0,it.size)}
            if(bitmap!=null&&cachedBitmap==null&&legacy!=null)try{dashcamThumbnailCache.write(key,legacy)}catch(e:Exception){Log.w("P4ThumbCache","migration write failed key=${key.hashCode().toUInt().toString(16)}",e)}
            if(bitmap!=null){cacheDashcamThumbnail(key,bitmap);dashcamThumbnailStates.ready(key)}else dashcamThumbnailStates.markMissing(key)
            runOnUiThread{
                if(!isFinishing&&dashcamThumbViews[key]===view&&view.tag==key){if(bitmap!=null)view.setImageBitmap(bitmap)}
            }
        }
    }
    private fun getCachedDashcamThumbnail(key:String):Bitmap?=synchronized(dashcamThumbs){dashcamThumbs.get(key)}
    private fun cacheDashcamThumbnail(key:String,bitmap:Bitmap){synchronized(dashcamThumbs){dashcamThumbs.put(key,bitmap)}}
    private fun requestDashcamThumbnails(retryFailed:Boolean){
        val day=dashcamDay?:return
        val media=dashcamItemsByDay[day].orEmpty()
            .filter{dashcamGroup(it.first)==dashcamKind}
            .take(dashcamVisibleLimit)
            .map{it.second}
        loadDashcamThumbnails(media,retryFailed)
    }
    private fun loadDashcamThumbnails(media:List<DashcamApi.Media>,retryFailed:Boolean){
        val missingKeys=dashcamThumbnailStates.begin(media.map(::dashcamKey),retryFailed)
        val missing=media.filter{dashcamKey(it) in missingKeys}
        thumbWorker.execute{
            try{
                (if(missing.isEmpty())emptyList() else dashcamApi.thumbnails(missing)).forEach{(media,bytes)->
                    val key=dashcamKey(media)
                    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:return@forEach
                    try{dashcamThumbnailCache.write(key,bytes)}catch(e:Exception){Log.w("P4ThumbCache","write failed key=${key.hashCode().toUInt().toString(16)}",e)}
                    cacheDashcamThumbnail(key,bitmap)
                    dashcamThumbnailStates.ready(key)
                    runOnUiThread{if(!isFinishing)dashcamThumbViews[key]?.setImageBitmap(bitmap)}
                }
            }catch(error:Exception){
                Log.w("P4ThumbCache","DVR thumbnail refresh failed",error)
                runOnUiThread{if(!isFinishing)state.text="차량 썸네일 새로고침 실패"}
            }finally{
                missing.forEach{m->dashcamThumbnailStates.failedIfLoading(dashcamKey(m))}
            }
        }
    }    private fun dashcamCacheFile()=File(filesDir,"dvr_cache.json")
    private fun loadDashcamCache(){
        dashcamScannedMonths.clear()
        val file=dashcamCacheFile();if(!file.exists())return
        try{
            val root=JSONObject(file.readText());val categoryMap=linkedMapOf<String,DashcamApi.Category>()
            val scannedMonths=root.optJSONArray("scannedMonths")?:JSONArray();for(i in 0 until scannedMonths.length())scannedMonths.optString(i).takeIf{it.matches(Regex("\\d{4}-\\d{2}"))}?.let{dashcamScannedMonths.add(it)}
            val categories=root.optJSONArray("categories")?:JSONArray()
            for(i in 0 until categories.length()){val j=categories.optJSONObject(i)?:continue;val c=DashcamApi.Category(j.optString("type"),j.optString("label"),j.optString("path"),j.optInt("count",-1));if(c.type.isNotBlank())categoryMap[DashcamIdentity.categoryKey(c)]=c}
            val loaded=mutableListOf<Pair<DashcamApi.Category,DashcamApi.Media>>();val items=root.optJSONArray("items")?:JSONArray()
            for(i in 0 until items.length()){val j=items.optJSONObject(i)?:continue;val type=j.optString("type");val path=j.optString("path");val lookup=DashcamIdentity.categoryKey(DashcamApi.Category(type,type,path,-1));val c=categoryMap[lookup]?:DashcamApi.Category(type,type,path,-1).also{categoryMap[lookup]=it};val m=DashcamApi.Media(type,j.optString("id"),j.optString("name"),j.optLong("size"),j.optLong("dateTime"),j.optInt("duration"),j.optString("url"));if(m.name.isNotBlank())loaded.add(c to m)}
            dashcamCategories=categoryMap.values.toList();dashcamItems=loaded.distinctBy{dashcamKey(it.second)}.sortedByDescending{dashcamTime(it.second.dateTime,it.second.name)}
        }catch(_:Exception){dashcamItems=emptyList();dashcamCategories=emptyList();dashcamScannedMonths.clear()}
    }
    private fun saveDashcamCache(){
        try{
            val root=JSONObject().put("timestamp",System.currentTimeMillis());val categories=JSONArray();dashcamCategories.forEach{categories.put(JSONObject().put("type",it.type).put("label",it.label).put("path",it.path).put("count",it.count))};root.put("categories",categories);root.put("scannedMonths",JSONArray().also{months->dashcamScannedMonths.forEach(months::put)})
            val items=JSONArray();dashcamItems.forEach{(c,m)->items.put(JSONObject().put("type",c.type).put("path",c.path).put("id",m.id).put("name",m.name).put("size",m.size).put("dateTime",m.dateTime).put("duration",m.duration).put("url",m.url))};root.put("items",items)
            val file=dashcamCacheFile();val temp=File(file.parentFile,"${file.name}.tmp");temp.writeText(root.toString());if(!temp.renameTo(file)){file.writeText(root.toString());temp.delete()}
        }catch(_:Exception){}
    }
    private fun confirmDashcamCacheReset(){AlertDialog.Builder(this).setTitle("대시캠 캐시 초기화").setMessage("저장된 목록과 썸네일을 지우고 현재 선택된 달의 기록을 다시 읽습니다.").setNegativeButton("취소",null).setPositiveButton("이 달 다시 읽기"){_,_->dashcamCacheFile().delete();File(filesDir,"dvr_thumbs").listFiles()?.forEach{it.delete()};dashcamThumbs.evictAll();dashcamThumbnailStates.clear();dashcamItems=emptyList();dashcamCategories=emptyList();dashcamScannedMonths.clear();showDashcam(true)}.show()}
    private fun dvrText(size:Float)=size*(if(carLayout())vehicleTextScale() else 1f)
    /** The vehicle can return a new id for the same physical clip after refresh. */
    private fun dashcamKey(media:DashcamApi.Media)=DashcamIdentity.key(media)
    private fun dashcamGroup(category:DashcamApi.Category)=when(category.type.lowercase(Locale.ROOT)){"emergency"->"긴급";"avm","avm_emergency"->"서라운드";"photo"->"사진";else->"상시"}
    private fun dashcamActions(category:DashcamApi.Category,media:DashcamApi.Media){
        val options=arrayOf("Google Drive 업로드","재생 / 보기","저장 위치 선택","정보")
        AlertDialog.Builder(this).setTitle(media.name).setItems(options){_,index->when(index){
            0->uploadDashcam(media)
            1->dashcamPreview(media)
            2->{pendingDashcam=media;launch(Intent(Intent.ACTION_CREATE_DOCUMENT).setType(dashcamApi.mime(media)).putExtra(Intent.EXTRA_TITLE,media.name),75)}
            else->showInfo(media.name,"${dashcamApi.mime(media)} · ${category.label}",media.size,dashcamTime(media.dateTime,media.name))
        }}.show()
    }
    private fun dashcamPreview(media:DashcamApi.Media){
        if(!dashcamApi.mime(media).startsWith("video/")){dashcamDownload(media,true);return}
        task("대시캠 영상 연결 중"){
            val lease=dashcamApi.acquirePlaybackSession()
            runOnUiThread{
                if(isFinishing){lease.close();return@runOnUiThread}
                try{
                    dashcamPlaybackLease=lease
                    openLocalVideo(Uri.parse(media.url),lease)
                }catch(error:Exception){
                    lease.close();dashcamPlaybackLease=null
                    AlertDialog.Builder(this).setTitle("영상을 열 수 없음").setMessage(error.message?:error.javaClass.simpleName).setPositiveButton("확인",null).show()
                }
            }
        }
    }
    private fun dashcamDownload(media:DashcamApi.Media,open:Boolean){
        task(if(open)"대시캠 재생 준비 중" else "대시캠 저장 중"){
            val dir=File(getExternalFilesDir(null),"Downloads").apply{mkdirs()}
            val safe=media.name.replace(Regex("[^A-Za-z0-9가-힣._-]"),"_")
            val file=File(dir,safe)
            dashcamApi.withFileList("download") {file.outputStream().use{out->dashcamApi.download(media,out){n->update("${bytes(n)} 받는 중 · ${media.name}")}}}
            runOnUiThread{if(open)openDashcamFile(file,media)else state.text="대시캠 저장 완료: ${media.name}"}
        }
    }
    private fun uploadDashcam(media:DashcamApi.Media){
        if(!api.connected){AlertDialog.Builder(this).setTitle("Google Drive 연결 필요").setMessage("영상을 Drive로 보내려면 차량에서 Drive를 다시 연결하세요.").setNegativeButton("취소",null).setPositiveButton("Drive 연결"){_,_->login()}.show();return}
        AlertDialog.Builder(this).setTitle("Google Drive 업로드").setMessage("${media.name}\n${bytes(media.size)}\n\n차량 저장소에 복사하지 않고 DVR에서 Drive로 바로 전송합니다.\n전송 중에는 DVR 파일 모드를 유지합니다.").setNegativeButton("취소",null).setPositiveButton("대기열 추가"){_,_->
            TransferManager.enqueueDashcamUpload(this,media.url,media.name,dashcamApi.mime(media),remotePath.last().first,media.size)
            showQueue()
        }.show()
    }
    private fun openDashcamFile(file:File,media:DashcamApi.Media){
        val mime=dashcamApi.mime(media)
        if(mime.startsWith("image/")){
            val bitmap=BitmapFactory.decodeFile(file.absolutePath)?:run{state.text="사진을 열 수 없습니다";return}
            val frame=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
            frame.addView(ImageView(this).apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER},FrameLayout.LayoutParams(-1,-1))
            val dialog=Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            frame.addView(playerCloseButton{dialog.dismiss()},FrameLayout.LayoutParams(dp(124),dp(54),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(18),dp(18),0)})
            dialog.setContentView(frame);dialog.show();return
        }
        val player=androidx.media3.exoplayer.ExoPlayer.Builder(this).build()
        val playerView=androidx.media3.ui.PlayerView(this).apply{this.player=player;setBackgroundColor(Color.BLACK);useController=true}
        val frame=FrameLayout(this).apply{setBackgroundColor(Color.BLACK);addView(playerView,FrameLayout.LayoutParams(-1,-1))}
        val dialog=Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        frame.addView(playerCloseButton{dialog.dismiss()},FrameLayout.LayoutParams(dp(124),dp(54),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(18),dp(18),0)})
        dialog.setOnDismissListener{player.release()}
        dialog.setContentView(frame);dialog.show()
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(file)))
        player.prepare();player.playWhenReady=true
    }
    private fun openLocalVideo(uri:Uri,playbackLease:AutoCloseable?=null){
        val player=androidx.media3.exoplayer.ExoPlayer.Builder(this).build()
        val playerView=androidx.media3.ui.PlayerView(this).apply{this.player=player;setBackgroundColor(Color.BLACK);useController=true}
        val frame=FrameLayout(this).apply{setBackgroundColor(Color.BLACK);addView(playerView,FrameLayout.LayoutParams(-1,-1))}
        val dialog=Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        frame.addView(playerCloseButton{dialog.dismiss()},FrameLayout.LayoutParams(dp(124),dp(54),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(18),dp(18),0)})
        if(playbackLease!=null)dashcamPlaybackDialog=dialog
        dialog.setOnDismissListener{player.release();playbackLease?.close();if(dashcamPlaybackLease===playbackLease)dashcamPlaybackLease=null;if(dashcamPlaybackDialog===dialog)dashcamPlaybackDialog=null}
        player.addListener(object:androidx.media3.common.Player.Listener{
            override fun onPlayerError(error:androidx.media3.common.PlaybackException){
                if(playbackLease==null)return
                state.text="차량 영상 재생 실패"
                dialog.dismiss()
                AlertDialog.Builder(this@MainActivity).setTitle("차량 영상 재생 실패").setMessage("영상 스트림을 열지 못했습니다. 차량 연결과 영상 형식을 확인하세요.").setPositiveButton("확인",null).show()
            }
        })
        dialog.setContentView(frame);dialog.show()
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(uri))
        player.prepare();player.playWhenReady=true
    }
    private fun calendarDaySurface(selected:Boolean,hasRecords:Boolean)=GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        when{
            selected->intArrayOf(Color.rgb(72,61,28),Color.rgb(45,41,32),Color.rgb(28,30,31))
            hasRecords->intArrayOf(P4Brand.gunmetalBright,P4Brand.gunmetalMid,P4Brand.gunmetalDark)
            else->intArrayOf(Color.rgb(35,39,42),Color.rgb(25,29,32),P4Brand.surface)
        }
    ).apply{cornerRadius=dp(5).toFloat();setStroke(dp(if(selected)2 else 1),if(selected)P4Brand.gold else if(hasRecords)P4Brand.metalEdge else P4Brand.border)}
    private fun playerCloseButton(close:()->Unit)=Button(this).apply{text="✕ 닫기";isAllCaps=false;textSize=14f;setTextColor(P4Brand.silver);background=metalButtonSurface(false,5);setPadding(dp(12),0,dp(12),0);minHeight=dp(40);minimumHeight=dp(40);elevation=dp(1).toFloat();setOnClickListener{close()}}
    private fun dashcamTime(value:Long,name:String):Long{
        val digits=name.filter{it.isDigit()}
        val stamp=Regex("20\\d{12}").find(digits)?.value
        if(stamp!=null)return try{SimpleDateFormat("yyyyMMddHHmmss",Locale.KOREA).apply{isLenient=false}.parse(stamp)?.time?:value}catch(_:Exception){value}
        if(value in 1..9_999_999_999L)return value*1000
        if(value>=10_000_000_000_000L)return try{SimpleDateFormat("yyyyMMddHHmmss",Locale.KOREA).apply{isLenient=false}.parse(value.toString().take(14))?.time?:value}catch(_:Exception){value}
        return value
    }
    private fun dashcamDayKey(media:DashcamApi.Media):String{
        val digits=media.name.filter{it.isDigit()}
        Regex("20\\d{6}").find(digits)?.value?.let{return "${it.substring(0,4)}-${it.substring(4,6)}-${it.substring(6,8)}"}
        val time=dashcamTime(media.dateTime,media.name)
        return if(time<=0)"" else SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(Date(time))
    }
    private fun task(label:String,job:()->Unit){if(busy||isFinishing||isDestroyed)return;busy=true;state.text=label;progress.visibility=View.VISIBLE;try{worker.execute{try{job()}catch(e:Exception){runOnUiThread{if(isFinishing||isDestroyed)return@runOnUiThread;state.text="$label 실패";val msg=when(e){is AuthFailure->"${e.code}: ${e.message}";is java.net.UnknownHostException->"DNS_UNAVAILABLE: 차량 앱에서 Google 서버 주소를 찾지 못했습니다.\\n\\n${e.message}"else->e.message?:e.javaClass.simpleName};val dialog=AlertDialog.Builder(this).setTitle("작업 실패").setMessage(msg);if(e is AuthFailure&&e.code=="TOKEN_REAUTH_REQUIRED")dialog.setPositiveButton("Drive 다시 연결"){_,_->login()}else dialog.setPositiveButton("확인",null);dialog.show()}}finally{runOnUiThread{if(!isFinishing&&!isDestroyed){busy=false;progress.visibility=View.GONE}}}}}catch(error:java.util.concurrent.RejectedExecutionException){busy=false;progress.visibility=View.GONE;Log.w("P4Task","task skipped while activity is stopping: $label",error)}}
    private fun showDiagnostics(){val report=AuthDiagnostics.report(this);Log.i(AuthDiagnostics.TAG,"DIAGNOSTIC_REPORT\n$report");AlertDialog.Builder(this).setTitle("인증 진단").setMessage(report+"\\nP4DriveAuth 단계 로그를 확인하세요.").setPositiveButton("확인",null).setNegativeButton("클립보드 복사"){_,_->(getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("P4DriveAuth",report))}.show()}
    private fun bytes(n:Long)=if(n<1024)"$n B" else if(n<1048576)"${n/1024} KB" else String.format("%.1f MB",n/1048576.0)
    private fun fileBadge(name:String):String{val ext=name.substringAfterLast('.',"").uppercase(Locale.getDefault());return if(ext.isBlank()||ext==name.uppercase(Locale.getDefault()))"파일" else ext.take(4)}
    private fun date(time:Long)=if(time<=0)"날짜 정보 없음" else SimpleDateFormat("yyyy.MM.dd  HH:mm",Locale.KOREA).format(Date(time))
    private fun sortedDrive(list:List<DriveApi.DriveFile>):List<DriveApi.DriveFile>{
        val comparator=when(driveSort){
            SortMode.NAME_ASC->compareBy<DriveApi.DriveFile>{it.name.lowercase(Locale.getDefault())}
            SortMode.NAME_DESC->compareByDescending<DriveApi.DriveFile>{it.name.lowercase(Locale.getDefault())}
            SortMode.NEWEST->compareByDescending<DriveApi.DriveFile>{it.modified}
            SortMode.OLDEST->compareBy<DriveApi.DriveFile>{it.modified}
            SortMode.SIZE_DESC->compareByDescending<DriveApi.DriveFile>{it.size}
            SortMode.SIZE_ASC->compareBy<DriveApi.DriveFile>{it.size}
        }
        return list.filter{it.folder}.sortedWith(comparator)+list.filter{!it.folder}.sortedWith(comparator)
    }
    private fun sortedLocal(list:List<DocumentFile>):List<DocumentFile>{
        val comparator=when(localSort){
            SortMode.NAME_ASC->compareBy<DocumentFile>{it.name.orEmpty().lowercase(Locale.getDefault())}
            SortMode.NAME_DESC->compareByDescending<DocumentFile>{it.name.orEmpty().lowercase(Locale.getDefault())}
            SortMode.NEWEST->compareByDescending<DocumentFile>{it.lastModified()}
            SortMode.OLDEST->compareBy<DocumentFile>{it.lastModified()}
            SortMode.SIZE_DESC->compareByDescending<DocumentFile>{it.length()}
            SortMode.SIZE_ASC->compareBy<DocumentFile>{it.length()}
        }
        return list.filter{it.isDirectory}.sortedWith(comparator)+list.filter{!it.isDirectory}.sortedWith(comparator)
    }
    private fun chooseSort(drive:Boolean){
        val modes=SortMode.entries.toTypedArray();val current=if(drive)driveSort else localSort
        AlertDialog.Builder(this).setTitle("정렬 기준").setSingleChoiceItems(modes.map{it.label}.toTypedArray(),modes.indexOf(current)){dialog,index->
            if(drive)driveSort=modes[index] else localSort=modes[index];dialog.dismiss();if(drive)showDrive() else showLocal()
        }.setNegativeButton("취소",null).show()
    }
    private fun matches(name:String,mime:String):Boolean{
        if(searchText.isNotBlank()&&!name.contains(searchText,true))return false
        return when(typeFilter){"동영상"->mime.startsWith("video/");"이미지"->mime.startsWith("image/");"APK"->name.endsWith(".apk",true);"PDF"->name.endsWith(".pdf",true);else->true}
    }
    private fun searchDialog(drive:Boolean){
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(22),0,dp(22),0)}
        val query=EditText(this).apply{hint="파일명 검색";setText(searchText);setTextColor(Color.WHITE);setSingleLine()}
        val filters=arrayOf("전체","동영상","이미지","APK","PDF");val spinner=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,filters);setSelection(filters.indexOf(typeFilter).coerceAtLeast(0))}
        box.addView(query);box.addView(spinner)
        AlertDialog.Builder(this).setTitle("검색 및 필터").setView(box).setNeutralButton("초기화"){_,_->searchText="";typeFilter="전체";if(drive)renderDrive(driveItems)else renderLocal(localItems)}.setNegativeButton("취소",null).setPositiveButton("적용"){_,_->searchText=query.text.toString().trim();typeFilter=spinner.selectedItem.toString();if(drive)renderDrive(driveItems)else renderLocal(localItems)}.show()
    }
    private fun favPrefs()=getSharedPreferences("p4_favorites",0)
    private fun favoriteKey(drive:Boolean,id:String)=(if(drive)"D:" else "L:")+id
    private fun isFavorite(drive:Boolean,id:String)=favPrefs().getStringSet("keys",emptySet())?.contains(favoriteKey(drive,id))==true
    private fun toggleFavorite(drive:Boolean,id:String,name:String){val key=favoriteKey(drive,id);val set=favPrefs().getStringSet("keys",emptySet())?.toMutableSet()?:mutableSetOf();if(!set.add(key))set.remove(key);favPrefs().edit().putStringSet("keys",set).putString("name_$key",name).apply();state.text=if(set.contains(key))"즐겨찾기에 추가했습니다" else "즐겨찾기에서 제거했습니다"}
    private fun showFavorites(){mode="favorites";title.text="즐겨찾기";subtitle.text="자주 사용하는 Drive·로컬 항목";actions.removeAllViews();body.removeAllViews();val keys=favPrefs().getStringSet("keys",emptySet()).orEmpty().sorted();body.addView(text("FAVORITES · ${keys.size}개",11f,muted).apply{setPadding(dp(4),dp(12),0,dp(9))});keys.forEach{key->val name=favPrefs().getString("name_$key","항목")?:"항목";entryRow(name,if(key.startsWith("D:"))"DRIVE" else "LOCAL","길게 눌러 즐겨찾기에서 제거",false,{toggleFavorite(key.startsWith("D:"),key.substring(2),name);showFavorites()}){if(key.startsWith("D:"))task("즐겨찾기 여는 중"){val f=api.getFile(key.substring(2));runOnUiThread{if(f.folder){remotePath.add(f.id to f.name);showDrive()}else driveActions(f)}} else DocumentFile.fromSingleUri(this,Uri.parse(key.substring(2)))?.let{f->if(f.isDirectory){localPath.add(f);showLocal()}else localActions(f.uri,f.name?:name,f.type?:"application/octet-stream")}}};if(keys.isEmpty())body.addView(text("항목 메뉴에서 즐겨찾기를 추가하세요.",15f,muted).apply{setPadding(dp(4),dp(20),0,0)})}
    private fun touchRecent(drive:Boolean,id:String,name:String){val old=try{JSONArray(favPrefs().getString("recent","[]"))}catch(_:Exception){JSONArray()};val out=JSONArray().put(JSONObject().put("drive",drive).put("id",id).put("name",name));for(i in 0 until old.length()){val j=old.optJSONObject(i)?:continue;if(j.optBoolean("drive")==drive&&j.optString("id")==id)continue;if(out.length()<20)out.put(j)};favPrefs().edit().putString("recent",out.toString()).apply()}
    private fun showRecent(){mode="recent";title.text="최근 항목";subtitle.text="최근 열어본 파일과 폴더";actions.removeAllViews();body.removeAllViews();val array=try{JSONArray(favPrefs().getString("recent","[]"))}catch(_:Exception){JSONArray()};body.addView(text("RECENT · ${array.length()}개",11f,muted).apply{setPadding(dp(4),dp(12),0,dp(9))});for(i in 0 until array.length()){val j=array.getJSONObject(i);val drive=j.optBoolean("drive");val id=j.optString("id");val name=j.optString("name","항목");entryRow(name,if(drive)"DRIVE" else "LOCAL","최근 열어본 항목",false){if(drive)task("최근 항목 여는 중"){val f=api.getFile(id);runOnUiThread{if(f.folder){remotePath.add(f.id to f.name);showDrive()}else driveActions(f)}}else DocumentFile.fromSingleUri(this,Uri.parse(id))?.let{f->if(f.isDirectory){localPath.add(f);showLocal()}else localActions(f)}}}}
    private fun showQueue(){mode="queue";title.text="전송 대기열";subtitle.text="백그라운드 업로드·다운로드";renderQueue();handler.removeCallbacks(queueRefresh);handler.postDelayed(queueRefresh,1000)}
    private fun renderQueue(){if(mode!="queue")return;actions.removeAllViews();body.removeAllViews();if(!api.connected)actions.addView(button("Google Drive 연결",primary=true){login()},LinearLayout.LayoutParams(-2,dp(48)).apply{rightMargin=dp(8)});actions.addView(button("진단 로그 Drive 업로드"){uploadDiagnosticsToDrive()},LinearLayout.LayoutParams(-2,dp(48)).apply{rightMargin=dp(8)});actions.addView(button("완료 항목 정리"){TransferStore.clearFinished(this);renderQueue()});val tasks=TransferStore.list(this);val active=tasks.count{it.status in setOf("QUEUED","RUNNING","RETRYING","PAUSED")};body.addView(text("TRANSFERS · ${tasks.size}개 · 진행 $active",11f,muted).apply{setPadding(dp(4),dp(12),0,dp(9))});tasks.forEach{t->val isUpload=t.kind !in setOf("DOWNLOAD","DOWNLOAD_URI");val pct=if(t.size>0)(t.progress*100/t.size).coerceIn(0,100) else 0;val status=when{t.status=="RETRYING"->"${TransferManager.RETRY_DELAY_SECONDS}초 후 재개 ${t.retryCount}/$MAX_TRANSFER_RETRIES";t.status=="QUEUED"&&t.retryCount>0->"재시도 예약 ${t.retryCount}/$MAX_TRANSFER_RETRIES";t.status=="QUEUED"->"대기";else->t.status};val detail=if(t.status in setOf("FAILED","RETRYING","PAUSED")&&t.error.isNotBlank())" · ${t.error}" else "";val speed=transferSpeedText(t);val meta="${if(isUpload)"업로드" else "다운로드"} · $status · $pct%$speed$detail";entryRow(t.name,if(isUpload)"UP" else "DOWN",meta,false,{transferActions(t)}){transferActions(t)}};if(tasks.isEmpty())body.addView(text("대기 중인 전송이 없습니다.",15f,muted).apply{setPadding(dp(4),dp(20),0,0)})}
    private fun transferSpeedText(task:TransferTask):String{
        if(task.kind!="DVR_UPLOAD"||task.status!="RUNNING")return ""
        val phase=task.phase.ifBlank{"전송 중"}
        val speed=transferRateLabel(maxOf(task.dvrReadBytesPerSecond,task.driveWriteBytesPerSecond))
        return " · Drive 업로드 · $phase · $speed"
    }
    private fun transferActions(t:TransferTask){val options=when(t.status){"RUNNING","QUEUED","RETRYING"->arrayOf("일시정지","취소","대기열에서 삭제");"PAUSED"->arrayOf("계속","취소","대기열에서 삭제");"FAILED","CANCELED"->arrayOf("재시도","대기열에서 삭제");else->arrayOf("대기열에서 삭제")};AlertDialog.Builder(this).setTitle(t.name).setItems(options){_,i->when(options[i]){"일시정지"->TransferManager.pause(this,t.id);"취소"->TransferManager.cancel(this,t.id);"계속","재시도"->TransferManager.resume(this,t.id);"대기열에서 삭제"->AlertDialog.Builder(this).setTitle("전송 항목 삭제").setMessage("이 항목을 대기열에서 지우고 진행 중이면 전송을 취소할까요? Drive에 이미 올라간 파일은 삭제하지 않습니다.").setNegativeButton("유지",null).setPositiveButton("삭제"){_,_->TransferManager.delete(this,t.id);renderQueue()}.show()};renderQueue()}.show()}
    private fun uploadDiagnosticsToDrive(){
        if(!api.connected){login();return}
        task("전송 진단 로그를 Drive에 올리는 중"){
            val logName=uploadTransferDiagnostics(applicationContext,"vehicle")
            runOnUiThread{if(!isFinishing&&!isDestroyed){state.text="진단 로그 Drive 업로드 완료";AlertDialog.Builder(this).setTitle("진단 로그 업로드 완료").setMessage("전송 진단 로그를 Google Drive의 ‘${DriveApi.DIAGNOSTICS_FOLDER}’ 폴더에 저장했습니다.\n$logName").setPositiveButton("확인",null).show()}}
        }
    }
    private fun showDualPane(){mode="dual";title.text="P4 FILES";subtitle.text="차량 저장소 ↔ Google Drive";body.removeAllViews();task("2분할 불러오는 중"){val local=localPath.lastOrNull()?.listFiles()?.toList().orEmpty();val drive=if(api.connected)api.listFolder(remotePath.last().first)else emptyList();runOnUiThread{renderDual(local,drive);state.text="차량 ${local.size}개 · Drive ${drive.size}개"}}}
    private fun renderDual(local:List<DocumentFile>,drive:List<DriveApi.DriveFile>){
        mode="dual";body.removeAllViews()
        val panes=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        val left=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,0,dp(7),0)}
        val right=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(7),0,0,0)}
        left.addView(text("차량 저장소",18f).apply{setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(12),0,dp(10))})
        right.addView(text("Google Drive",18f).apply{setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(12),0,dp(10))})
        val localToolbar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        localToolbar.addView(button("정렬 · ${localSort.label}"){chooseSort(false)},LinearLayout.LayoutParams(0,dp(42),1f).apply{rightMargin=dp(4)})
        localToolbar.addView(button("새로고침"){showDualPane()},LinearLayout.LayoutParams(0,dp(42),1f))
        left.addView(localToolbar,LinearLayout.LayoutParams(-1,dp(46)).apply{bottomMargin=dp(6)})
        if(localPath.isEmpty()) emptyPane(left,"▣","저장소가 선택되지 않았습니다","폴스타 시스템 선택기는 최초 한 번만 사용합니다.","저장소 선택"){chooseFolder()}
        else if(local.isEmpty()) emptyPane(left,"□","이 폴더가 비어 있습니다","다른 폴더를 선택하거나 파일을 추가하세요.","저장소 변경"){chooseFolder()}
        else sortedLocal(local).take(30).forEach{f->miniRow(left,f.name?:"파일",if(f.isDirectory)"폴더" else bytes(f.length())){if(f.isDirectory){localPath.add(f);showDualPane()}else localActions(f.uri,f.name?:"파일",f.type?:"application/octet-stream")}}
        if(!api.connected) emptyPane(right,"△","Google Drive 연결 필요","차량은 Device Code 방식으로 연결합니다.","Google 계정 연결"){login()}
        else if(drive.isEmpty()) emptyPane(right,"□","표시할 Drive 파일이 없습니다","Drive 웹 업로드 파일은 차량에 안 보일 수 있습니다. P4 Files로 업로드하세요.","P4 Files로 업로드"){pickFilesForDrive()}
        else sortedDrive(drive).take(30).forEach{f->miniRow(right,f.name,if(f.folder)"폴더" else bytes(f.size)){if(f.folder){remotePath.add(f.id to f.name);showDualPane()}else driveActions(f)}}
        panes.addView(left,LinearLayout.LayoutParams(0,-2,1f));panes.addView(right,LinearLayout.LayoutParams(0,-2,1f));body.addView(panes)
    }
    private fun miniRow(host:LinearLayout,name:String,meta:String,click:()->Unit){val row=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(9),dp(12),dp(9));background=panel(surface);setOnClickListener{if(!busy)click()}};row.addView(text(name,15f).apply{setTypeface(null,Typeface.BOLD);maxLines=1;ellipsize=TextUtils.TruncateAt.END});row.addView(text(meta,11f,muted));host.addView(row,LinearLayout.LayoutParams(-1,dp(58)).apply{bottomMargin=dp(5)})}
    private fun emptyPane(host:LinearLayout,icon:String,titleText:String,detail:String,actionText:String,action:()->Unit){
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(18),dp(28),dp(18),dp(28));background=panel(surface)}
        box.addView(text(icon,30f,accent).apply{gravity=Gravity.CENTER})
        box.addView(text(titleText,16f).apply{setTypeface(null,Typeface.BOLD);gravity=Gravity.CENTER;setPadding(0,dp(9),0,dp(5))})
        box.addView(text(detail,12f,muted).apply{gravity=Gravity.CENTER;textAlignment=View.TEXT_ALIGNMENT_CENTER;setPadding(0,0,0,dp(14))})
        box.addView(button(actionText,click=action),LinearLayout.LayoutParams(-1,dp(44)))
        host.addView(box,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
    }
    private fun update(s:String){runOnUiThread{state.text=s}}
    private fun login(){
        if(busy)return
        AuthDiagnostics.event("AUTH_START","START","VEHICLE_DEVICE_CODE")
        vehicleLogin()
    }
    private fun vehicleAuthPrompt(challenge:DeviceCodeAuth.Challenge):View{
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(18),dp(4),dp(18),dp(4))}
        root.addView(text("휴대폰 카메라로 QR을 스캔하세요",18f).apply{gravity=Gravity.CENTER;textAlignment=View.TEXT_ALIGNMENT_CENTER;setTypeface(null,Typeface.BOLD);setPadding(0,0,0,dp(10))})
        val qrBitmap=try{
            val hints=java.util.EnumMap<EncodeHintType,Any>(EncodeHintType::class.java).apply{
                put(EncodeHintType.ERROR_CORRECTION,ErrorCorrectionLevel.M)
                put(EncodeHintType.MARGIN,1)
            }
            val matrix=QRCodeWriter().encode(challenge.verificationUrl,BarcodeFormat.QR_CODE,512,512,hints)
            Bitmap.createBitmap(matrix.width,matrix.height,Bitmap.Config.ARGB_8888).apply{
                for(y in 0 until matrix.height)for(x in 0 until matrix.width)setPixel(x,y,if(matrix[x,y])Color.BLACK else Color.WHITE)
            }
        }catch(_:Exception){null}
        if(qrBitmap!=null){
            root.addView(ImageView(this).apply{
                contentDescription="Google 인증 페이지 QR 코드"
                scaleType=ImageView.ScaleType.FIT_CENTER
                setImageBitmap(qrBitmap)
                setPadding(dp(8),dp(8),dp(8),dp(8))
                background=panel(Color.WHITE)
            },LinearLayout.LayoutParams(dp(224),dp(224)).apply{bottomMargin=dp(10)})
        }else root.addView(text("QR을 만들지 못했습니다. 아래 주소를 휴대폰에서 여세요.",14f,muted).apply{gravity=Gravity.CENTER})
        root.addView(text("인증 코드",14f,muted).apply{gravity=Gravity.CENTER})
        root.addView(text(challenge.userCode,42f).apply{
            gravity=Gravity.CENTER
            setTypeface(Typeface.MONOSPACE,Typeface.BOLD)
            setTextIsSelectable(true)
            setAutoSizeTextTypeUniformWithConfiguration(24,42,1,TypedValue.COMPLEX_UNIT_SP)
            setPadding(0,dp(2),0,dp(6))
        },LinearLayout.LayoutParams(-1,-2))
        root.addView(text("QR로 열린 Google 페이지에 위 코드를 입력하세요. 이 화면은 승인될 때까지 유지됩니다.",14f,muted).apply{
            gravity=Gravity.CENTER;textAlignment=View.TEXT_ALIGNMENT_CENTER;setPadding(0,0,0,dp(8))
        })
        root.addView(text(challenge.verificationUrl,13f,accent).apply{
            gravity=Gravity.CENTER;textAlignment=View.TEXT_ALIGNMENT_CENTER;setTextIsSelectable(true);maxLines=2
        })
        return ScrollView(this).apply{isFillViewport=false;addView(root)}
    }
    private fun vehicleLogin(){
        val auth=DeviceCodeAuth()
        if(!auth.configured()){authFailed("CONFIG_MISSING","차량용 TVs and Limited Input devices OAuth Client가 설정되지 않았습니다.");return}
        busy=true;progress.visibility=View.VISIBLE;state.text="차량 호환 인증 준비 중"
        val cancel=AtomicBoolean(false);vehicleAuthCancel=cancel
        AuthDiagnostics.event("CONFIG_CHECK","SUCCESS","VEHICLE_DEVICE_CODE","scope=${DriveApi.VEHICLE_SCOPE}")
        worker.execute{
            try{
                val challenge=auth.begin()
                AuthDiagnostics.event("AUTH_CALLBACK","SUCCESS","DEVICE_CODE_READY")
                runOnUiThread{
                    state.text="휴대폰으로 QR을 스캔하고 화면의 인증 코드를 입력하세요"
                    vehicleAuthDialog=AlertDialog.Builder(this)
                        .setTitle("차량 Google Drive 연결")
                        .setView(vehicleAuthPrompt(challenge))
                        .setPositiveButton("코드 복사",null)
                        .setNeutralButton("주소 복사",null)
                        .setNegativeButton("취소"){_,_->cancel.set(true)}
                        .setOnCancelListener{cancel.set(true)}
                        .create().also{dialog->
                            dialog.show()
                            dialog.window?.setLayout((resources.displayMetrics.widthPixels*.88f).toInt(),WindowManager.LayoutParams.WRAP_CONTENT)
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Google 인증 코드",challenge.userCode))
                                Toast.makeText(this,"인증 코드를 복사했습니다",Toast.LENGTH_SHORT).show()
                            }
                            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Google 인증 주소",challenge.verificationUrl))
                                Toast.makeText(this,"인증 주소를 복사했습니다",Toast.LENGTH_SHORT).show()
                            }
                        }
                }
                val tokens=auth.poll(challenge){cancel.get()||cancelled.get()}
                AuthDiagnostics.event("TOKEN_EXCHANGE","SUCCESS","VEHICLE_DEVICE_CODE")
                api.acceptVehicleTokens(tokens.access,tokens.refresh,tokens.expiresIn,tokens.scope)
                val list=api.listFolder("root")
                AuthDiagnostics.event("AUTH_COMPLETE","SUCCESS","VEHICLE_DRIVE_FILE_SCOPE")
                runOnUiThread{
                    vehicleAuthDialog?.dismiss();vehicleAuthDialog=null
                    remotePath.clear();remotePath.add("root" to "Google Drive")
                    busy=false;progress.visibility=View.GONE
                    renderDrive(list);state.text="차량 호환 연결 완료 · 앱에서 관리 가능한 ${list.size}개 항목"
                }
            }catch(e:Exception){runOnUiThread{authFailed((e as? AuthFailure)?.code ?: if(e is java.net.UnknownHostException)"DNS_UNAVAILABLE" else "AUTHORIZATION_FAILED",e.message?:e.javaClass.simpleName)}}
            finally{vehicleAuthCancel=null}
        }
    }
    private fun authFailed(code:String,detail:String){vehicleAuthDialog?.dismiss();vehicleAuthDialog=null;busy=false;progress.visibility=View.GONE;state.text="$code: Google 로그인 실패";AuthDiagnostics.event("AUTH_COMPLETE","FAILED",code,detail);AlertDialog.Builder(this).setTitle("Google Drive 연결 실패").setMessage("$code: $detail").setPositiveButton("확인",null).show()}
    private fun showDrive(){if(!api.connected){login();return};task("폴더 불러오는 중"){val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list);state.text="차량 호환 모드 · ${list.size}개 항목"}}}
    private fun renderDrive(list:List<DriveApi.DriveFile>){driveItems=list;mode="drive";title.text=remotePath.last().second;subtitle.text="차량 호환 모드 · 앱이 만든/허용된 파일  ·  "+remotePath.joinToString("  ›  "){it.second};body.removeAllViews();actions.removeAllViews()
        if(selectionMode){actions.addView(button("선택 종료"){selectionMode=false;selectedDrive.clear();renderDrive(driveItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("모두"){selectedDrive.addAll(driveItems.map{it.id});renderDrive(driveItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("다운로드"){bulkDrive("download")},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("휴지통"){bulkDrive("trash")})}
        else{actions.addView(button("↑ 업로드"){pickFiles()},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("검색"){searchDialog(true)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("정렬 · ${driveSort.label}"){chooseSort(true)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("선택"){selectionMode=true;renderDrive(driveItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("＋"){newFolder()},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("대기열"){showQueue()})}
        val visible=sortedDrive(list).filter{matches(it.name,it.mime)}
        body.addView(text("GOOGLE DRIVE  ·  ${visible.size}개  ·  ${driveSort.label}${if(searchText.isNotBlank()||typeFilter!="전체")" · 필터 적용" else ""}",11f,muted).apply{letterSpacing=.06f;setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(12),0,dp(9))})
        if(visible.isEmpty())card("□","표시할 항목이 없습니다","검색 조건을 바꾸거나 파일을 업로드하세요."){}
        visible.forEach{f->val checked=selectedDrive.contains(f.id);entryRow((if(checked)"✓ " else if(isFavorite(true,f.id))"★ " else "")+f.name,if(f.folder)"폴더" else fileBadge(f.name),if(f.folder)"수정 ${date(f.modified)}" else "${bytes(f.size)}  ·  수정 ${date(f.modified)}",f.folder,if(selectionMode)null else ({driveActions(f)})){if(selectionMode){if(!selectedDrive.add(f.id))selectedDrive.remove(f.id);renderDrive(driveItems)}else if(f.folder){remotePath.add(f.id to f.name);showDrive()}else driveActions(f)}}
    }
    private fun bulkDrive(action:String){val files=driveItems.filter{it.id in selectedDrive};if(files.isEmpty()){state.text="선택한 항목이 없습니다";return};if(action=="download"){files.filter{!it.folder}.forEach{download(it)};selectionMode=false;selectedDrive.clear();showQueue()}else AlertDialog.Builder(this).setTitle("${files.size}개 항목을 휴지통으로 이동").setMessage("Google Drive 휴지통에서 복구할 수 있습니다.").setNegativeButton("취소",null).setPositiveButton("이동"){_,_->task("휴지통 이동 중"){files.forEach{api.trash(it.id)};val list=api.listFolder(remotePath.last().first);runOnUiThread{selectionMode=false;selectedDrive.clear();renderDrive(list)}}}.show()}
    private fun driveActions(f:DriveApi.DriveFile){touchRecent(true,f.id,f.name);val options=mutableListOf<String>();if(f.folder)options.add("열기") else options.addAll(listOf("다운로드 대기열에 추가","저장 위치 선택","미리보기 / 정보"));options.add(if(isFavorite(true,f.id))"즐겨찾기 해제" else "즐겨찾기 추가");options.add("이름 변경");if(!f.folder)options.add("현재 폴더에 복사");if(remotePath.size>1)options.add("상위 폴더로 이동");options.add("휴지통으로 이동");options.add("정보");AlertDialog.Builder(this).setTitle(f.name).setItems(options.toTypedArray()){_,i->when(options[i]){"열기"->{remotePath.add(f.id to f.name);showDrive()};"다운로드 대기열에 추가"->{download(f);showQueue()};"저장 위치 선택"->{pendingDownload=f;launch(Intent(Intent.ACTION_CREATE_DOCUMENT).setType(f.mime).putExtra(Intent.EXTRA_TITLE,f.name),73)};"미리보기 / 정보"->previewDrive(f);"즐겨찾기 추가","즐겨찾기 해제"->{toggleFavorite(true,f.id,f.name);renderDrive(driveItems)};"이름 변경"->renameDrive(f);"현재 폴더에 복사"->task("복사 중"){api.copyFile(f.id,"${f.name} 복사본",remotePath.last().first);val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list)}};"상위 폴더로 이동"->task("이동 중"){api.move(f.id,remotePath.last().first,remotePath[remotePath.lastIndex-1].first);val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list)}};"휴지통으로 이동"->confirmDriveTrash(f);"정보"->showInfo(f.name,f.mime,f.size,f.modified)}}.show()}
    private fun renameDrive(f:DriveApi.DriveFile){val edit=EditText(this).apply{setText(f.name);selectAll()};AlertDialog.Builder(this).setTitle("이름 변경").setView(edit).setNegativeButton("취소",null).setPositiveButton("변경"){_,_->val name=edit.text.toString().trim();if(name.isNotEmpty())task("이름 변경 중"){api.rename(f.id,name);val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list)}}}.show()}
    private fun confirmDriveTrash(f:DriveApi.DriveFile){AlertDialog.Builder(this).setTitle("휴지통으로 이동").setMessage(f.name).setNegativeButton("취소",null).setPositiveButton("이동"){_,_->task("휴지통 이동 중"){api.trash(f.id);val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list)}}}.show()}
    private fun showInfo(name:String,mime:String,size:Long,modified:Long){AlertDialog.Builder(this).setTitle(name).setMessage("형식: $mime\n크기: ${bytes(size)}\n수정: ${date(modified)}").setPositiveButton("확인",null).show()}
    private fun previewDrive(f:DriveApi.DriveFile){if(f.size>20L*1024*1024||f.mime.startsWith("video/")){showInfo(f.name,f.mime,f.size,f.modified);return};task("미리보기 준비 중"){val file=File(cacheDir,"preview-${f.id}-${f.name.replace(Regex("[^A-Za-z0-9._-]"),"_")}");file.outputStream().use{api.download(f.id,it){n->update("${bytes(n)} 받는 중")}};val uri=FileProvider.getUriForFile(this,"$packageName.files",file);runOnUiThread{openUri(uri,f.mime)}}}
    private fun newFolder(){val edit=EditText(this).apply{hint="폴더 이름"};AlertDialog.Builder(this).setTitle("Google Drive 새 폴더").setView(edit).setNegativeButton("취소",null).setPositiveButton("만들기"){_,_->val name=edit.text.toString().trim();if(name.isNotEmpty())task("폴더 만드는 중"){api.createFolder(name,remotePath.last().first);val list=api.listFolder(remotePath.last().first);runOnUiThread{renderDrive(list);state.text="폴더 생성 완료"}}}.show()}
    private fun storagePrefs()=getSharedPreferences("storage_access",MODE_PRIVATE)
    private fun restoreSavedStorage():Boolean{
        val value=storagePrefs().getString("tree_uri",null)?:return false
        val uri=try{Uri.parse(value)}catch(_:Exception){storagePrefs().edit().clear().apply();return false}
        val granted=contentResolver.persistedUriPermissions.any{it.uri==uri&&it.isReadPermission}
        val dir=try{if(granted)DocumentFile.fromTreeUri(this,uri) else null}catch(_:Exception){null}
        if(dir==null||try{!dir.exists()}catch(_:Exception){true}){storagePrefs().edit().clear().apply();return false}
        localPath.clear();localPath.add(dir);return true
    }
    private fun openSavedStorage(){
        if(localPath.isEmpty()&&!restoreSavedStorage()){chooseFolder();return}
        if(wideLayout())showDualPane()else showLocal()
    }
    private fun chooseFolder(){
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        if(Build.VERSION.SDK_INT>=26)try{intent.putExtra("android.provider.extra.INITIAL_URI",Uri.parse("content://com.android.externalstorage.documents/root/primary"))}catch(_:Exception){}
        launch(intent,70)
    }
    private fun pickFiles(){launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),71)}
    private fun pickFilesForDrive(){launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),72)}
    private fun launch(intent:Intent,code:Int){try{startActivityForResult(intent,code)}catch(e:Exception){state.text="파일 선택기를 열 수 없습니다: ${e.message}"}}
    private fun showLocal(){val dir=localPath.last();task("파일 불러오는 중"){val list=dir.listFiles().toList();runOnUiThread{renderLocal(list);state.text="${list.size}개 항목 · ${localSort.label}"}}}
    private fun renderLocal(list:List<DocumentFile>){localItems=list;mode="local";val dir=localPath.last();title.text=dir.name?:"저장소";subtitle.text=localPath.joinToString("  ›  "){it.name?:"폴더"};actions.removeAllViews();body.removeAllViews()
        if(selectionMode){actions.addView(button("선택 종료"){selectionMode=false;selectedLocal.clear();renderLocal(localItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("모두"){selectedLocal.addAll(localItems.map{it.uri.toString()});renderLocal(localItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("Drive 업로드"){bulkLocal("upload")},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("삭제"){bulkLocal("delete")})}
        else{actions.addView(button("저장소 변경"){chooseFolder()},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("새로고침"){showLocal()},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("검색"){searchDialog(false)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("정렬 · ${localSort.label}"){chooseSort(false)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("선택"){selectionMode=true;renderLocal(localItems)},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});if(localClipboard!=null)actions.addView(button("여기에 붙여넣기"){pasteLocal()},LinearLayout.LayoutParams(-2,dp(42)).apply{rightMargin=dp(6)});actions.addView(button("대기열"){showQueue()})}
        val visible=sortedLocal(list).filter{matches(it.name.orEmpty(),it.type.orEmpty())};body.addView(text("LOCAL  ·  ${visible.size}개  ·  ${localSort.label}${if(searchText.isNotBlank()||typeFilter!="전체")" · 필터 적용" else ""}",11f,muted).apply{letterSpacing=.06f;setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(12),0,dp(9))});visible.forEach{f->val name=f.name?:"파일";val checked=selectedLocal.contains(f.uri.toString());entryRow((if(checked)"✓ " else if(isFavorite(false,f.uri.toString()))"★ " else "")+name,if(f.isDirectory)"폴더" else fileBadge(name),if(f.isDirectory)"수정 ${date(f.lastModified())}" else "${bytes(f.length())}  ·  수정 ${date(f.lastModified())}",f.isDirectory,if(selectionMode)null else ({localActions(f)})){if(selectionMode){if(!selectedLocal.add(f.uri.toString()))selectedLocal.remove(f.uri.toString());renderLocal(localItems)}else if(f.isDirectory){localPath.add(f);showLocal()}else localActions(f)}};if(visible.isEmpty())body.addView(text("표시할 파일이 없습니다.",16f,muted))
    }
    private fun localActions(uri:Uri,name:String,mime:String){DocumentFile.fromSingleUri(this,uri)?.let{localActions(it)}?:openUri(uri,mime)}
    private fun localActions(f:DocumentFile){val name=f.name?:"파일";touchRecent(false,f.uri.toString(),name);val options=mutableListOf<String>();if(f.isFile)options.addAll(listOf("열기","Google Drive 업로드"));else options.add("열기");options.add(if(isFavorite(false,f.uri.toString()))"즐겨찾기 해제" else "즐겨찾기 추가");options.addAll(listOf("이름 변경","복사 준비","이동 준비","삭제","정보"));AlertDialog.Builder(this).setTitle(name).setItems(options.toTypedArray()){_,i->when(options[i]){"열기"->if(f.isDirectory){localPath.add(f);showLocal()}else openUri(f.uri,f.type);"Google Drive 업로드"->uploadFiles(listOf(f.uri));"즐겨찾기 추가","즐겨찾기 해제"->{toggleFavorite(false,f.uri.toString(),name);renderLocal(localItems)};"이름 변경"->renameLocal(f);"복사 준비"->{localClipboard=f to false;state.text="대상 폴더에서 '여기에 붙여넣기'를 누르세요"};"이동 준비"->{localClipboard=f to true;state.text="대상 폴더에서 '여기에 붙여넣기'를 누르세요"};"삭제"->confirmLocalDelete(listOf(f));"정보"->showInfo(name,f.type?:if(f.isDirectory)"folder" else "unknown",f.length(),f.lastModified())}}.show()}
    private fun renameLocal(f:DocumentFile){val edit=EditText(this).apply{setText(f.name);selectAll()};AlertDialog.Builder(this).setTitle("이름 변경").setView(edit).setNegativeButton("취소",null).setPositiveButton("변경"){_,_->if(!f.renameTo(edit.text.toString().trim()))state.text="이름 변경 실패" else showLocal()}.show()}
    private fun confirmLocalDelete(files:List<DocumentFile>){AlertDialog.Builder(this).setTitle("${files.size}개 항목 삭제").setMessage("이 작업은 되돌릴 수 없습니다.").setNegativeButton("취소",null).setPositiveButton("삭제"){_,_->task("삭제 중"){files.forEach{if(!it.delete())throw java.io.IOException("삭제 실패: ${it.name}")};val list=localPath.last().listFiles().toList();runOnUiThread{selectionMode=false;selectedLocal.clear();renderLocal(list)}}}.show()}
    private fun bulkLocal(action:String){val files=localItems.filter{it.uri.toString() in selectedLocal};if(files.isEmpty()){state.text="선택한 항목이 없습니다";return};if(action=="upload"){uploadFiles(files.filter{it.isFile}.map{it.uri});selectionMode=false;selectedLocal.clear()}else confirmLocalDelete(files)}
    private fun pasteLocal(){val pair=localClipboard?:return;val source=pair.first;val move=pair.second;val target=localPath.last();task(if(move)"이동 중" else "복사 중"){copyLocal(source,target);if(move&&!source.delete())throw java.io.IOException("원본 삭제 실패");val list=target.listFiles().toList();runOnUiThread{localClipboard=null;renderLocal(list);state.text=if(move)"이동 완료" else "복사 완료"}}}
    private fun copyLocal(source:DocumentFile,target:DocumentFile){if(source.isDirectory){val dir=target.createDirectory(source.name?:"폴더")?:throw java.io.IOException("폴더 생성 실패");source.listFiles().forEach{copyLocal(it,dir)}}else{val out=target.createFile(source.type?:"application/octet-stream",source.name?:"파일")?:throw java.io.IOException("파일 생성 실패");(contentResolver.openInputStream(source.uri)?:throw java.io.IOException("원본 열기 실패")).use{input->(contentResolver.openOutputStream(out.uri)?:throw java.io.IOException("대상 열기 실패")).use{input.copyTo(it)}}}}
    private fun uploadFiles(uris:List<Uri>){if(!api.connected){AlertDialog.Builder(this).setMessage("먼저 홈의 Google Drive에서 계정을 연결하세요.").setPositiveButton("확인",null).show();return}
        AlertDialog.Builder(this).setTitle("${uris.size}개 파일 업로드").setMessage("대상: ${remotePath.joinToString(" / "){it.second}}\n전송은 백그라운드 대기열에서 진행됩니다.").setNegativeButton("취소",null).setPositiveButton("대기열 추가"){_,_->uris.forEach{u->try{contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)}catch(_:Exception){};val info=contentResolver.query(u,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{c->if(c.moveToFirst())Pair(c.getString(0)?:"파일",if(c.isNull(1))-1L else c.getLong(1)) else null}?:Pair("파일",-1L);TransferManager.enqueueUpload(this,u.toString(),info.first,contentResolver.getType(u)?:"application/octet-stream",remotePath.last().first,info.second)};showQueue()}.show()
    }
    private fun download(f:DriveApi.DriveFile){TransferManager.enqueueDownload(this,f.id,f.name,f.mime,f.size);state.text="다운로드 대기열 추가: ${f.name}"}
    private fun downloads(){mode="downloads";title.text="다운로드";subtitle.text="이 앱에서 받은 파일";actions.removeAllViews();body.removeAllViews();val list=File(getExternalFilesDir(null),"Downloads").listFiles()?.sortedByDescending{it.lastModified()}.orEmpty();body.addView(text("DOWNLOADED  ·  ${list.size}개",11f,muted).apply{letterSpacing=.06f;setTypeface(null,Typeface.BOLD);setPadding(dp(4),dp(12),0,dp(9))});list.forEach{f->entryRow(f.name,fileBadge(f.name),"${bytes(f.length())}  ·  ${date(f.lastModified())}",false){val uri=FileProvider.getUriForFile(this,"$packageName.files",f);if(f.extension.equals("apk",true))installApk(uri)else{val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())?:"application/octet-stream";openUri(uri,mime)}}};if(list.isEmpty())body.addView(text("아직 다운로드한 파일이 없습니다.",16f,muted))}
    private fun openUri(u:Uri,mime:String?){if(mime=="application/vnd.android.package-archive"){installApk(u);return};if(mime?.startsWith("video/")==true){openLocalVideo(u);return};try{val intent=Intent(Intent.ACTION_VIEW).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);if(mime==null)intent.data=u else intent.setDataAndType(u,mime);startActivity(intent)}catch(e:ActivityNotFoundException){AlertDialog.Builder(this).setMessage("파일은 저장되어 있습니다. 이 파일을 열 수 있는 앱이 설치되어 있지 않습니다.").setPositiveButton("확인",null).show()}}
    private fun updatePrefs()=getSharedPreferences("p4_update",0)
    private fun showUpdateCenter(){
        mode="update";title.text="업데이트";caption("");renderUpdateCenter()
        if(!updatePageChecking)checkAppUpdate(showLatest=false)
    }
    private fun renderUpdateCenter(){
        if(mode!="update")return
        actions.removeAllViews();body.removeAllViews()
        actions.addView(button(if(updatePageChecking)"확인 중…" else "GitHub 확인",primary=true,compact=true){checkAppUpdate(showLatest=false)},LinearLayout.LayoutParams(-2,dp(if(carLayout())42 else 40)))
        section("설치된 버전")
        body.addView(text("P4 Files v${BuildConfig.VERSION_NAME}  ·  ${BuildConfig.VERSION_CODE}",if(carLayout())26f else 20f).apply{setTypeface(null,Typeface.BOLD);setPadding(dp(4),0,0,dp(8))})
        section("GitHub 공개 버전")
        body.addView(text(updatePageMessage,if(carLayout())20f else 16f,muted).apply{setPadding(dp(4),0,dp(4),dp(12))})
        updateLatest?.let{info->
            val card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(14),dp(18),dp(14));background=panel(surface)}
            card.addView(text("v${info.versionName}  ·  ${info.versionCode}",if(carLayout())22f else 18f).apply{setTypeface(null,Typeface.BOLD)})
            card.addView(text("${bytes(info.size)}  ·  최소 Android ${info.minimumSdk}",if(carLayout())16f else 13f,muted).apply{setPadding(0,dp(5),0,0)})
            if(info.notes.isNotBlank())card.addView(text(info.notes,if(carLayout())16f else 13f,muted).apply{setPadding(0,dp(8),0,0);maxLines=3;ellipsize=TextUtils.TruncateAt.END})
            body.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
        }
        section("자동 업데이트")
        body.addView(text("앱 실행 시 GitHub를 확인하고 새 APK를 검증해 업데이트 가상 폴더에 저장합니다. 설치는 차량 Android 시스템의 승인 화면에서 확인해야 합니다.",if(carLayout())17f else 13f,muted).apply{setPadding(dp(4),0,dp(4),0)})
    }
    private fun checkAppUpdate(showLatest:Boolean=true){
        if(!updateRunning.compareAndSet(false,true)){
            updatePageChecking=true;updatePageMessage="다른 업데이트 확인 작업이 진행 중입니다.";state.text=updatePageMessage
            if(mode=="update")renderUpdateCenter()
            return
        }
        updatePageChecking=true;updatePageMessage="GitHub 공개 릴리스를 확인하고 있습니다.";if(mode=="update")renderUpdateCenter()
        state.text="GitHub 업데이트 확인 중…"
        updateWorker.execute{try{
            val info=appUpdater.check()
            val installed=appUpdater.installedVersionCode()
            updateLatest=info
            if(info.versionCode<=installed){
                updatePrefs().edit().putLong("last_auto_check",System.currentTimeMillis()).apply()
                val message=if(info.versionCode<installed)
                    "GitHub 공개본(v${info.versionName} · ${info.versionCode})이 설치본(v${BuildConfig.VERSION_NAME} · ${installed})보다 오래됐습니다. 새 버전을 같은 서명 키로 GitHub Release에 올려야 업데이트할 수 있습니다."
                else "GitHub 공개본과 설치본이 같습니다. 새 업데이트가 아직 공개되지 않았습니다."
                updatePageMessage=message;updatePageChecking=false
                runOnUiThread{if(!isFinishing&&!isDestroyed){state.text=message;if(mode=="update")renderUpdateCenter() else if(showLatest)AlertDialog.Builder(this).setTitle("업데이트 없음").setMessage(message).setPositiveButton("확인",null).show()}}
            }else{
                updatePageMessage="GitHub v${info.versionName}을 다운로드하고 있습니다.";updatePageChecking=true
                runOnUiThread{if(!isFinishing&&!isDestroyed){state.text=updatePageMessage;if(mode=="update")renderUpdateCenter()}}
                val file=appUpdater.download(info){done,total->if(total>0)runOnUiThread{if(!isFinishing&&!isDestroyed)state.text="GitHub 업데이트 ${done*100/total}% · 가상 업데이트 폴더에 저장 중"}}
                updatePrefs().edit().putLong("last_auto_check",System.currentTimeMillis()).apply()
                val sourceUri=UpdateDocumentsProvider.documentUri(this,file)
                updatePageMessage="v${info.versionName} 다운로드와 서명 검증을 마쳤습니다. Android 설치 승인이 필요합니다.";updatePageChecking=false
                runOnUiThread{if(!isFinishing&&!isDestroyed){state.text=updatePageMessage;if(mode=="update")renderUpdateCenter();installVerifiedUpdate(info,sourceUri)}}
            }
        }catch(e:Exception){
            updatePageChecking=false;updatePageMessage="GitHub 확인 실패: ${e.message?:e.javaClass.simpleName}"
            runOnUiThread{if(!isFinishing&&!isDestroyed){state.text=updatePageMessage;if(mode=="update")renderUpdateCenter() else if(showLatest)AlertDialog.Builder(this).setTitle("GitHub 업데이트 확인·다운로드 실패").setMessage(e.message?:e.javaClass.simpleName).setPositiveButton("확인",null).show()}}
        }
        finally{updateRunning.set(false)}}
    }
    private fun checkAutomaticAppUpdate(){
        if(isFinishing||isDestroyed)return
        val prefs=updatePrefs();val now=System.currentTimeMillis();if(now-prefs.getLong("last_auto_check",0L)<24L*60*60*1000)return
        if(!updateRunning.compareAndSet(false,true)){handler.postDelayed({checkAutomaticAppUpdate()},60_000);return}
        updateWorker.execute{try{
            val info=appUpdater.check()
            val installed=appUpdater.installedVersionCode();updateLatest=info
            if(info.versionCode>installed){
                val file=appUpdater.download(info){_,_->}
                prefs.edit().putLong("last_auto_check",System.currentTimeMillis()).apply()
                updatePageMessage="v${info.versionName} 다운로드와 서명 검증을 마쳤습니다. Android 설치 승인이 필요합니다.";updatePageChecking=false
                runOnUiThread{if(!isFinishing&&!isDestroyed){if(mode=="update")renderUpdateCenter();showDownloadedUpdate(info,file)}}
            }else{
                prefs.edit().putLong("last_auto_check",System.currentTimeMillis()).apply()
                updatePageMessage=if(info.versionCode<installed)
                    "GitHub 공개본(v${info.versionName} · ${info.versionCode})이 설치본(v${BuildConfig.VERSION_NAME} · ${installed})보다 오래됐습니다. 새 버전을 같은 서명 키로 GitHub Release에 올려야 업데이트할 수 있습니다."
                else "GitHub 공개본과 설치본이 같습니다. 새 업데이트가 아직 공개되지 않았습니다."
                updatePageChecking=false
                runOnUiThread{if(!isFinishing&&!isDestroyed&&mode=="update"){state.text=updatePageMessage;renderUpdateCenter()}}
            }
        }catch(e:Exception){
            Log.w("P4Update","Automatic update check failed: ${e.message?:e.javaClass.simpleName}",e)
            updatePageChecking=false;updatePageMessage="GitHub 확인 실패: ${e.message?:e.javaClass.simpleName}"
            runOnUiThread{if(!isFinishing&&!isDestroyed&&mode=="update"){state.text=updatePageMessage;renderUpdateCenter()}}
        }
        finally{updateRunning.set(false)}}
    }
    private fun publishToPublicDownloads(source:Uri,name:String,size:Long,sha256:String):Uri{
        if(Build.VERSION.SDK_INT>=29){
            val values=android.content.ContentValues().apply{put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,name);put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"application/vnd.android.package-archive");put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS);put(android.provider.MediaStore.MediaColumns.IS_PENDING,1)}
            val uri=contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:throw java.io.IOException("공용 Download 파일을 만들 수 없습니다")
            try{(contentResolver.openOutputStream(uri)?:throw java.io.IOException("공용 Download 파일을 열 수 없습니다")).use{out->(contentResolver.openInputStream(source)?:throw java.io.IOException("검증된 APK를 열 수 없습니다")).use{it.copyTo(out)}};values.clear();values.put(android.provider.MediaStore.MediaColumns.IS_PENDING,0);contentResolver.update(uri,values,null,null);if(!verifyStoredApk(uri,size,sha256))throw java.io.IOException("공용 Download APK 검증 실패");return uri}catch(e:Exception){contentResolver.delete(uri,null,null);throw e}
        }
        throw java.io.IOException("이 Android 버전에서는 공용 Download 저장을 지원하지 않습니다")
    }
    private fun showDownloadedUpdate(info:UpdateInfo,file:File){
        val name=file.name
        val sourceUri=UpdateDocumentsProvider.documentUri(this,file)
        state.text="P4 Files v${info.versionName} 다운로드 및 서명 검증 완료"
        AlertDialog.Builder(this).setTitle("P4 Files v${info.versionName} 업데이트 준비 완료").setMessage("$name · ${bytes(info.size)}\n패키지, 버전, SHA-256, 설치 서명을 확인했습니다.\nP4 Files 업데이트 저장소에 자동으로 등록했습니다. 안전하게 주차한 뒤 시스템 설치 화면에서 설치를 승인하세요.").setNegativeButton("나중에",null).setNeutralButton("저장 위치 선택"){_,_->chooseUpdateLocation(sourceUri,name)}.setPositiveButton("설치 화면 열기"){_,_->installVerifiedUpdate(info,sourceUri)}.show()
    }
    private fun installVerifiedUpdate(info:UpdateInfo,sourceUri:Uri){
        if(sourceUri.authority!=UpdateDocumentsProvider.AUTHORITY){
            AlertDialog.Builder(this).setTitle("업데이트 저장소 확인 실패").setMessage("P4 Files 업데이트 저장소의 APK를 다시 준비해 주세요.").setPositiveButton("확인",null).show()
            return
        }
        state.text="업데이트 APK 재검증 중"
        updateWorker.execute{
            try{
                if(!verifyStoredApk(sourceUri,info.size,info.sha256))throw java.io.IOException("가상 저장소 APK의 크기 또는 SHA-256이 다릅니다.")
                runOnUiThread{
                    if(isFinishing||isDestroyed)return@runOnUiThread
                    val prefs=updatePrefs()
                    val name="P4-Files-v${info.versionName}.apk"
                    prefs.edit().putString("pending_update_source_uri",sourceUri.toString()).putLong("pending_version",info.versionCode).putString("pending_signer",info.signingCertificateSha256).putString("pending_name",name).putLong("pending_size",info.size).putString("pending_sha",info.sha256).apply()
                    if(Build.VERSION.SDK_INT>=26&&!packageManager.canRequestPackageInstalls()){
                        AlertDialog.Builder(this).setTitle("시스템 설치 권한 필요").setMessage("Android 시스템이 설치를 승인해야 합니다. 안전하게 주차한 상태에서 설치 출처 권한을 허용해 주세요. 차량 설정에서 허용할 수 없으면 검증된 APK를 순정 Download 또는 USB에 저장할 수 있습니다.").setNegativeButton("취소"){_,_->clearPendingUpdate()}.setNeutralButton("순정 Download에 저장"){_,_->clearPendingUpdate();saveUpdateToPublicDownloads(sourceUri,name,info.size,info.sha256)}.setPositiveButton("설정 열기"){_,_->try{prefs.edit().putBoolean("update_settings_opened",true).apply();startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))}catch(_:Exception){clearPendingUpdate();saveUpdateToPublicDownloads(sourceUri,name,info.size,info.sha256)}}.show()
                    }else launchUpdateInstaller(sourceUri,info.versionCode,info.signingCertificateSha256,name)
                }
            }catch(e:Exception){
                runOnUiThread{if(!isFinishing&&!isDestroyed)AlertDialog.Builder(this).setTitle("업데이트 APK 재검증 실패").setMessage(e.message?:e.javaClass.simpleName).setPositiveButton("확인",null).show()}
            }
        }
    }
    private fun openUpdateDocumentPicker(){
        updatePrefs().edit().putBoolean("update_picker_opened",true).apply()
        try{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/vnd.android.package-archive").addCategory(Intent.CATEGORY_OPENABLE),78)}
        catch(e:Exception){AlertDialog.Builder(this).setCancelable(false).setTitle("업데이트 저장소를 열 수 없음").setMessage("시스템 파일 선택기가 P4 Files 업데이트 저장소를 열지 못했습니다. APK를 Download에 저장해 순정 파일 앱에서 설치할 수 있습니다.\n\n${e.message?:e.javaClass.simpleName}").setNegativeButton("닫기"){_,_->clearPendingUpdate()}.setPositiveButton("Download 저장"){_,_->val p=updatePrefs();val source=p.getString("pending_update_source_uri",null)?.let(Uri::parse);val name=p.getString("pending_name","P4-Files-update.apk").orEmpty();val size=p.getLong("pending_size",0L);val sha=p.getString("pending_sha","").orEmpty();clearPendingUpdate();if(source!=null)saveUpdateToPublicDownloads(source,name,size,sha)}.show()}
    }
    private fun launchUpdateInstaller(uri:Uri,versionCode:Long,signer:String,name:String){
        val prefs=updatePrefs()
        prefs.edit().putLong("pending_version",versionCode).putString("pending_signer",signer).putString("pending_name",name).putLong("pending_install_started",System.currentTimeMillis()).apply()
        try{
            startActivityForResult(Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,true).apply{clipData=android.content.ClipData.newRawUri("APK",uri)},77)
            prefs.edit().remove("pending_update_uri").remove("pending_update_source_uri").remove("update_settings_opened").remove("update_picker_opened").apply()
        }catch(e:Exception){
            val source=prefs.getString("pending_update_source_uri",null)?.let(Uri::parse)?:prefs.getString("pending_update_uri",null)?.let(Uri::parse)
            val size=prefs.getLong("pending_size",0L);val sha=prefs.getString("pending_sha","").orEmpty()
            prefs.edit().remove("pending_update_uri").remove("update_settings_opened").remove("update_picker_opened").apply()
            AlertDialog.Builder(this).setTitle("시스템 설치 화면을 열 수 없음").setMessage("차량 정책이 설치 요청을 거부했습니다. P4 Files 업데이트 저장소에서 직접 APK를 선택하거나 Download에 저장할 수 있습니다.\n\n${e.message?:e.javaClass.simpleName}").setNegativeButton("닫기"){_,_->clearPendingUpdate()}.setNeutralButton("P4 폴더에서 선택"){_,_->openUpdateDocumentPicker()}.setPositiveButton("Download 저장"){_,_->clearPendingUpdate();if(source!=null)saveUpdateToPublicDownloads(source,name,size,sha)}.show()
        }
    }
    private fun saveUpdateToPublicDownloads(source:Uri,name:String,size:Long,sha:String){
        updateWorker.execute{try{publishToPublicDownloads(source,name,size,sha);runOnUiThread{if(!isFinishing){state.text="검증된 APK를 Download에 저장했습니다";openSystemDownloads()}}}catch(e:Exception){runOnUiThread{if(!isFinishing)AlertDialog.Builder(this).setTitle("Download 저장 실패").setMessage(e.message?:e.javaClass.simpleName).setPositiveButton("확인",null).show()}}}
    }
    private fun clearPendingUpdate(){updatePrefs().edit().remove("pending_update_uri").remove("pending_update_source_uri").remove("update_settings_opened").remove("update_picker_opened").remove("pending_version").remove("pending_signer").remove("pending_name").remove("pending_size").remove("pending_sha").remove("pending_install_started").apply()}
    private fun verifyPendingUpdateInstall(resultCode:Int?=null){
        val prefs=updatePrefs();val expected=prefs.getLong("pending_version",0L);if(expected<=0)return
        val actual=runCatching{appUpdater.installedVersionCode()}.getOrDefault(0L);val expectedSigner=prefs.getString("pending_signer","").orEmpty();val actualSigner=runCatching{appUpdater.installedSignerSha256()}.getOrDefault("")
        if(actual==expected&&actualSigner.equals(expectedSigner,true)){val name=prefs.getString("pending_name","").orEmpty();clearPendingUpdate();state.text="P4 Files 업데이트 설치 확인 완료";Toast.makeText(this,"P4 Files ${name.removePrefix("P4-Files-").removeSuffix(".apk")} 설치 확인 완료",Toast.LENGTH_LONG).show()}
        else if(resultCode!=null||System.currentTimeMillis()-prefs.getLong("pending_install_started",0L)>60_000){clearPendingUpdate();AlertDialog.Builder(this).setTitle("업데이트 설치 확인 실패").setMessage("새 버전이 설치된 것을 확인하지 못했습니다. 설치가 취소됐거나 차량 정책이 차단했을 수 있습니다. 다시 확인하거나 APK를 순정 파일 앱에서 설치하세요.").setPositiveButton("확인",null).show()}
    }
    private fun resumePendingUpdateInstall(){
        val prefs=updatePrefs();val waiting=prefs.getString("pending_update_uri",null)
        if(waiting!=null){
            val source=prefs.getString("pending_update_source_uri",null)?.let(Uri::parse)?:Uri.parse(waiting)
            if(Build.VERSION.SDK_INT<26||packageManager.canRequestPackageInstalls())launchUpdateInstaller(Uri.parse(waiting),prefs.getLong("pending_version",0L),prefs.getString("pending_signer","").orEmpty(),prefs.getString("pending_name","P4-Files-update.apk").orEmpty())
            else if(prefs.getBoolean("update_settings_opened",false)){prefs.edit().remove("update_settings_opened").apply();state.text="설치 출처 허용이 아직 꺼져 있습니다";val name=prefs.getString("pending_name","P4-Files-update.apk").orEmpty();val size=prefs.getLong("pending_size",0L);val sha=prefs.getString("pending_sha","").orEmpty();AlertDialog.Builder(this).setTitle("설치 권한이 허용되지 않음").setMessage("차량 설정에서 출처 설치를 켜지 못했습니다. APK를 Download나 USB에 저장해 순정 파일 앱에서 설치할 수 있습니다.").setNegativeButton("취소"){_,_->clearPendingUpdate()}.setPositiveButton("Download에 저장"){_,_->clearPendingUpdate();saveUpdateToPublicDownloads(source,name,size,sha)}.show()}
            return
        }
        if(prefs.getBoolean("update_picker_opened",false))return
        if(prefs.getBoolean("update_settings_opened",false)){
            if(Build.VERSION.SDK_INT<26||packageManager.canRequestPackageInstalls()){
                prefs.edit().remove("update_settings_opened").apply()
                val source=prefs.getString("pending_update_source_uri",null)?.let(Uri::parse)
                if(source!=null)launchUpdateInstaller(source,prefs.getLong("pending_version",0L),prefs.getString("pending_signer","").orEmpty(),prefs.getString("pending_name","P4-Files-update.apk").orEmpty()) else openUpdateDocumentPicker()
            }
            else{prefs.edit().remove("update_settings_opened").apply();val source=prefs.getString("pending_update_source_uri",null)?.let(Uri::parse);val name=prefs.getString("pending_name","P4-Files-update.apk").orEmpty();val size=prefs.getLong("pending_size",0L);val sha=prefs.getString("pending_sha","").orEmpty();AlertDialog.Builder(this).setTitle("설치 권한이 허용되지 않음").setMessage("차량 설정에서 출처 설치를 켜지 못했습니다. APK를 Download나 USB에 저장해 순정 파일 앱에서 설치할 수 있습니다.").setNegativeButton("취소"){_,_->clearPendingUpdate()}.setPositiveButton("Download에 저장"){_,_->clearPendingUpdate();if(source!=null)saveUpdateToPublicDownloads(source,name,size,sha)}.show()}
            return
        }
        verifyPendingUpdateInstall()
    }
    private fun saveUpdateToSelectedStorage(source:Uri,name:String){
        val targetDir=localPath.lastOrNull()?:return chooseUpdateLocation(source,name)
        task("USB에 업데이트 저장 중"){
            val target=targetDir.createFile("application/vnd.android.package-archive",name)?:throw java.io.IOException("선택한 저장소에 APK를 만들 수 없습니다")
            (contentResolver.openInputStream(source)?:throw java.io.IOException("다운로드한 APK를 열 수 없습니다")).use{input->(contentResolver.openOutputStream(target.uri)?:throw java.io.IOException("USB APK 파일을 열 수 없습니다")).use{output->input.copyTo(output)}}
            if(!verifyStoredApk(target.uri,sourceSize(source),uriSha256(source)))throw java.io.IOException("USB 저장 검증 실패")
            runOnUiThread{pendingInstallUri=null;state.text="${targetDir.name}/$name 저장 완료";AlertDialog.Builder(this).setTitle("USB 저장 완료").setMessage("$name\n\n차량 순정 파일 앱에서 USB의 APK를 열어 설치하세요.").setPositiveButton("확인",null).show()}
        }
    }
    private fun sourceSize(uri:Uri):Long=contentResolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{if(it.moveToFirst()&&!it.isNull(0))it.getLong(0) else -1L}?:-1L
    private fun sha256File(file:File):String=file.inputStream().use{sha256(it)}
    private fun uriSha256(uri:Uri):String=(contentResolver.openInputStream(uri)?:throw java.io.IOException("APK를 열 수 없습니다")).use{sha256(it)}
    private fun sha256(input:java.io.InputStream):String{val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(256*1024);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)};return digest.digest().joinToString(""){"%02x".format(it)} }
    private fun verifyStoredApk(uri:Uri,expectedSize:Long,expectedSha256:String):Boolean{val actualSize=sourceSize(uri);if(expectedSize<=0L||actualSize!=expectedSize)return false;return uriSha256(uri).equals(expectedSha256,true)}
    private fun chooseUpdateLocation(source:Uri,name:String){pendingUpdateSource=source;pendingUpdateName=name;startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE,name),76)}
    private fun openSystemDownloads(){
        val intents=listOf(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS),Intent(Intent.ACTION_VIEW,android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download")).setType("vnd.android.document/directory").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        for(intent in intents)try{startActivity(intent);return}catch(_:Exception){}
        AlertDialog.Builder(this).setTitle("순정 파일 앱을 열 수 없음").setMessage("차량의 기본 파일 앱을 직접 열고 Download 폴더에서 P4-Files APK를 선택하세요.").setPositiveButton("확인",null).show()
    }
    private fun installApk(uri:Uri){
        if(Build.VERSION.SDK_INT>=26&&!packageManager.canRequestPackageInstalls()){
            pendingInstallUri=uri
            AlertDialog.Builder(this).setTitle("차량 설치 권한 제한").setMessage("P4 Files가 설치 권한 설정을 열 수 없는 차량일 수 있습니다. APK는 공용 Download 폴더에 저장되어 있으니 순정 파일 앱에서 선택하세요.").setNegativeButton("닫기",null).setNeutralButton("설정 열기"){_,_->try{startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))}catch(_:Exception){openSystemDownloads()}}.setPositiveButton("순정 Download 열기"){_,_->openSystemDownloads()}.show();return
        }
        pendingInstallUri=null
        try{startActivity(Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,false).apply{clipData=android.content.ClipData.newRawUri("APK",uri)})}
        catch(e:Exception){AlertDialog.Builder(this).setTitle("APK 설치 실행 실패").setMessage("차량 패키지 설치기 또는 차량 정책이 설치 요청을 처리하지 못했습니다.\n\n${e.message?:e.javaClass.simpleName}").setPositiveButton("확인",null).show()}
    }
    override fun onResume(){super.onResume();val prefs=updatePrefs();if(prefs.getString("pending_update_uri",null)!=null||prefs.getBoolean("update_settings_opened",false)||prefs.getBoolean("update_picker_opened",false)){resumePendingUpdateInstall();return};val uri=pendingInstallUri;if(uri!=null&&(Build.VERSION.SDK_INT<26||packageManager.canRequestPackageInstalls())){pendingInstallUri=null;installApk(uri);return};verifyPendingUpdateInstall()}
    private fun back(){if(busy)return;when{mode=="drive" && remotePath.size>1->{remotePath.removeAt(remotePath.lastIndex);showDrive()};mode=="local" && localPath.size>1->{localPath.removeAt(localPath.lastIndex);showLocal()};mode=="dual"&&localPath.size>1->{localPath.removeAt(localPath.lastIndex);showDualPane()};mode=="dual"&&remotePath.size>1->{remotePath.removeAt(remotePath.lastIndex);showDualPane()};mode=="dual"->showDashcam();mode!="dashcam"->showDashcam();else->finish()}}
    @Deprecated("Legacy activity navigation") override fun onBackPressed(){back()}
    override fun onActivityResult(r:Int,c:Int,d:Intent?){super.onActivityResult(r,c,d)
        if(r==77){verifyPendingUpdateInstall(c);return}
        if(r==78){
            val uri=if(c==RESULT_OK)d?.data else null
            if(uri==null){clearPendingUpdate();state.text="업데이트 저장소 선택 취소";return}
            val prefs=updatePrefs();val size=prefs.getLong("pending_size",0L);val sha=prefs.getString("pending_sha","").orEmpty()
            task("선택한 업데이트 확인 중"){
                try{
                    if(uri.authority!=UpdateDocumentsProvider.AUTHORITY)throw java.io.IOException("P4 Files 업데이트 저장소에서 APK를 선택하세요.")
                    if(!verifyStoredApk(uri,size,sha))throw java.io.IOException("선택한 APK가 다운로드 검증본과 다릅니다.")
                    runOnUiThread{launchUpdateInstaller(uri,prefs.getLong("pending_version",0L),prefs.getString("pending_signer","").orEmpty(),prefs.getString("pending_name","P4-Files-update.apk").orEmpty())}
                }catch(e:Exception){
                    runOnUiThread{val p=updatePrefs();val source=p.getString("pending_update_source_uri",null)?.let(Uri::parse);val name=p.getString("pending_name","P4-Files-update.apk").orEmpty();val expectedSize=p.getLong("pending_size",0L);val expectedSha=p.getString("pending_sha","").orEmpty();AlertDialog.Builder(this).setCancelable(false).setTitle("업데이트 APK 확인 실패").setMessage("${e.message?:e.javaClass.simpleName}\n\n검증된 APK를 Download에 저장해 순정 파일 앱에서 설치할 수 있습니다.").setNegativeButton("닫기"){_,_->clearPendingUpdate()}.setPositiveButton("Download 저장"){_,_->clearPendingUpdate();if(source!=null)saveUpdateToPublicDownloads(source,name,expectedSize,expectedSha)}.show()}
                }
            }
            return
        }
        if(c!=RESULT_OK||d==null){if(r==76){pendingUpdateSource=null;pendingUpdateName=null;state.text="업데이트 저장 취소"};return}
        when(r){70->{val u=d.data?:return;try{contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}catch(_:SecurityException){};val dir=DocumentFile.fromTreeUri(this,u)?:return;storagePrefs().edit().putString("tree_uri",u.toString()).apply();localPath.clear();localPath.add(dir);if(wideLayout())showDualPane()else showLocal()}
            71,72->{val uris=d.clipData?.let{clip->(0 until clip.itemCount).map{clip.getItemAt(it).uri}}?:listOfNotNull(d.data);if(r==72||mode=="drive"||uris.size>1)uploadFiles(uris)else uris.firstOrNull()?.let{localActions(it,"선택한 파일",contentResolver.getType(it)?:"application/octet-stream")}}
            73->{
                val f=pendingDownload?:return
                val uri=d.data?:return
                pendingDownload=null
                try { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                catch (_:SecurityException) { /* Some providers only grant temporary access. */ }
                TransferManager.enqueueDownloadToUri(this,f.id,uri.toString(),f.name,f.mime,f.size)
                showQueue()
            }
            75->{val f=pendingDashcam?:return;val uri=d.data?:return;pendingDashcam=null;task("대시캠 저장 중"){dashcamApi.withFileList("save-to-selected-location"){(contentResolver.openOutputStream(uri)?:throw java.io.IOException("저장 파일을 열 수 없습니다.")).use{out->dashcamApi.download(f,out){n->update("${bytes(n)} 저장 중 · ${f.name}")}}};update("대시캠 저장 완료: ${f.name}")}}
            76->{val source=pendingUpdateSource?:return;val name=pendingUpdateName?:"P4-Files-update.apk";val target=d.data?:return;pendingUpdateSource=null;pendingUpdateName=null;task("선택 위치에 업데이트 저장 중"){val expectedSize=sourceSize(source);val expectedSha=uriSha256(source);(contentResolver.openInputStream(source)?:throw java.io.IOException("다운로드한 APK를 열 수 없습니다.")).use{input->(contentResolver.openOutputStream(target)?:throw java.io.IOException("선택한 위치를 열 수 없습니다.")).use{output->input.copyTo(output)}};if(!verifyStoredApk(target,expectedSize,expectedSha))throw java.io.IOException("선택 위치 저장 검증 실패");runOnUiThread{pendingInstallUri=null;state.text="$name 저장 완료";AlertDialog.Builder(this).setTitle("업데이트 저장 완료").setMessage("$name\n\n차량 순정 파일 앱에서 저장한 APK를 열어 설치하세요.").setPositiveButton("확인",null).show()}}}
        }
    }
    override fun onDestroy(){dashcamPlaybackDialog?.dismiss();dashcamPlaybackDialog=null;dashcamPlaybackLease?.close();dashcamPlaybackLease=null;cancelled.set(true);vehicleAuthCancel?.set(true);vehicleAuthDialog?.dismiss();handler.removeCallbacks(queueRefresh);worker.shutdownNow();updateWorker.shutdownNow();thumbWorker.shutdownNow();dashcamThumbs.evictAll();super.onDestroy()}
}
