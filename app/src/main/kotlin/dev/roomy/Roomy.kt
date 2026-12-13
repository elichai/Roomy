package dev.roomy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

internal val Pine = Color(0xff133d34)
internal val Ink = Color(0xff182e28)
internal val Sub = Color(0xff59665d)
internal val Paper = Color(0xfff7f5ec)
internal val Soft = Color(0xffe2e9d9)
internal val Ivory = Color(0xfffffef8)
internal val Orange = Color(0xffff8650)
internal val Leaf = Color(0xffb5ce86)
internal val Sky = Color(0xffa4c9c6)
internal val Gold = Color(0xffedc366)
internal val Line = Color(0xffdcded1)
internal val tiles = listOf(Pine,Orange,Leaf,Sky,Gold,Color(0xffd6bbaa),Line)
internal val shape = RoundedCornerShape(8.dp)
internal val margin = Modifier.padding(horizontal=20.dp)
internal fun date(file: DiskFile) = if (file.modified == 0L) "Unknown date"
    else DateFormat.getDateInstance().format(Date(file.modified * 1000))

@Composable internal fun Heading(title: String, modifier: Modifier = Modifier, sp: Int = 30) {
    Text(title,modifier,color=Ink,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,
        fontSize=sp.sp,lineHeight=(sp+6).sp,letterSpacing=(-0.7).sp)
}

@Composable internal fun Action(text: String, primary: Boolean=false, modifier: Modifier=Modifier, click: () -> Unit) {
    Button(onClick=click,modifier=modifier,shape=shape,contentPadding=PaddingValues(13.dp,10.dp),
        colors=ButtonDefaults.buttonColors(if(primary) Pine else Soft,if(primary) Ivory else Pine)) {
        Text(text,fontSize=14.sp,fontWeight=FontWeight.Bold)
    }
}

@Composable internal fun Roomy(
    access: Access, files: ScanState, apps: ScanState,
    start: (Mode) -> Unit, settings: (Boolean,String?) -> Unit,
    open: (DiskFile, () -> Unit) -> Unit, delete: (DiskFile) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(Tab.MAP) }
    var path by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    var fileFilter by rememberSaveable { mutableIntStateOf(0) }
    var cache by rememberSaveable { mutableStateOf(false) }
    var details by remember { mutableStateOf<Entry?>(null) }
    var tuning by remember { mutableStateOf(false) }
    val isApps = tab == Tab.APPS
    val allowed = if(isApps) access.apps else access.files
    val state = if(isApps) apps else files
    val task = if(isApps) Scanning.apps else Scanning.storage
    val result = state.result
    val tree = result?.tree
    val mode = result?.mode ?: if(isApps) Mode.APPS else Mode.QUICK
    val busy = state.running != null
    val preview = state.preview
    val dir = tree?.folders?.get(path) ?: tree?.root
    val context = LocalContext.current
    val lists = Tab.entries.map { rememberLazyListState() }
    val list = lists[tab.ordinal]
    val scope = rememberCoroutineScope()
    fun top() = scope.launch { list.scrollToItem(0) }
    fun navigate(dest: Tab) {
        if(tab == dest) {
            if(dest == Tab.MAP) path = ""
            if(dest == Tab.REVIEW) category = null
            top()
        }
        tab = dest
    }
    fun back() {
        when {
            tab == Tab.REVIEW && category != null -> { category=null; top() }
            tab != Tab.MAP -> tab = Tab.MAP
            else -> { path = dir?.parent?.path.orEmpty(); top() }
        }
    }
    fun inspect(entry: Entry) {
        when(entry) {
            is Folder -> if(!busy) { path=entry.path; top() }
            is DiskFile -> details=entry
            is AppSize -> if(!busy) details=entry
        }
    }
    BackHandler(tab != Tab.MAP || path.isNotEmpty()) { back() }
    LaunchedEffect(isApps,allowed,files.running == Mode.BENCH) {
        if(files.running != Mode.BENCH && isApps && allowed && apps.result == null && !Scanning.apps.attempted) start(Mode.APPS)
    }
    LaunchedEffect(access.apps,access.files) {
        if(!allowed) details=null
        if(!access.files) tuning=false
    }
    MaterialTheme(colorScheme=lightColorScheme(primary=Pine,onPrimary=Ivory,background=Paper,
        surface=Ivory,onSurface=Ink,secondaryContainer=Soft,outline=Sub)) {
        Scaffold(containerColor=Paper,topBar={
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start=20.dp,end=8.dp).heightIn(min=64.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Brand()
                Spacer(Modifier.weight(1f))
                if(allowed) {
                    if(isApps && files.running == Mode.BENCH) Action("Stop benchmark") { Scanning.storage.stop() }
                    else if(busy) Action("Stop") { task.stop() }
                    else {
                        if(!isApps) {
                            Action(if(mode == Mode.DEEP) "Quick scan" else "Deep scan") {
                                start(if(mode == Mode.DEEP) Mode.QUICK else Mode.DEEP)
                            }
                            IconButton(onClick={ tuning=true }) {
                                Icon(Icons.Default.Settings,"Scan workers",tint=Pine)
                            }
                        }
                        IconButton(onClick={ start(mode) }) { Icon(Icons.Default.Refresh,"Refresh",tint=Ink) }
                    }
                }
            }
        },bottomBar={
            Row(Modifier.fillMaxWidth().background(Pine).navigationBarsPadding()) {
                Tab.entries.forEach { dest ->
                    val tint=if(dest==tab) Orange else Color(0xffd9e3d5)
                    Column(Modifier.weight(1f).testTag("nav-${dest.name}").clickable { navigate(dest) }.padding(vertical=10.dp),
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        when(dest) {
                            Tab.REVIEW -> Icon(Icons.Default.CheckCircle,null,tint=tint)
                            Tab.FILES -> Icon(Icons.AutoMirrored.Filled.List,null,tint=tint)
                            Tab.MAP, Tab.APPS -> Canvas(Modifier.size(24.dp)) {
                                val u=size.width/24
                                if(dest==Tab.MAP) {
                                    drawRect(tint,Offset(2*u,2*u),Size(10*u,20*u))
                                    drawRect(tint,Offset(14*u,2*u),Size(8*u,12*u))
                                    drawRect(tint,Offset(14*u,16*u),Size(8*u,6*u))
                                } else for(x in listOf(3,14)) for(y in listOf(3,14))
                                    drawRoundRect(tint,Offset(x*u,y*u),Size(7*u,7*u),CornerRadius(u),Stroke(2*u))
                            }
                        }
                        Text(dest.title,color=tint,fontSize=12.sp,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }) { insets ->
            key(result?.revision) {
                LazyColumn(Modifier.padding(insets).fillMaxSize(),state=list,contentPadding=PaddingValues(vertical=10.dp)) {
                    if(tab==Tab.MAP) item { Capacity(access) }
                    when {
                        !allowed -> item { AccessCard(isApps) { settings(isApps,null) } }
                        isApps && files.running == Mode.BENCH -> item { Text(files.message, margin) }
                        busy -> {
                            item {
                                Column(margin) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth(),color=Pine,trackColor=Soft)
                                    Text(state.message,Modifier.padding(vertical=10.dp),fontWeight=FontWeight.Bold)
                                    if(state.running != Mode.BENCH && tab!=Tab.MAP) Text("Top 100 preview  ·  Full list after scanning",color=Sub,fontSize=13.sp)
                                }
                            }
                            if(preview!=null) {
                                if(tab==Tab.MAP) item { Treemap(preview.topLevel,preview.bytes,::inspect) {} }
                                entries(if(tab==Tab.MAP) preview.topLevel else preview.rows,tab,false,::inspect)
                            }
                        }
                        result==null || state.error!=null -> item {
                            Column(margin) {
                                Text(state.message)
                                Action("Scan again",true) { start(mode) }
                            }
                        }
                        tab==Tab.MAP && dir!=null -> {
                            item {
                                Row(margin.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    if(dir.parent!=null) IconButton(onClick={back()}) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Up") }
                                    Text(dir.name,Modifier.weight(1f),fontSize=20.sp,fontWeight=FontWeight.Bold,
                                        maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Measure(dir.bytes)
                                }
                                Treemap(dir.children,dir.bytes,::inspect,{details=it}) { index ->
                                    scope.launch { list.animateScrollToItem(index+2) }
                                }
                                if(dir.children.any { it is Folder })
                                    Text("Long press a folder to delete it",margin,color=Sub,fontSize=13.sp)
                                ScanInfo(result,dir.count)
                            }
                            entries(dir.children,tab,false,::inspect) { details=it }
                        }
                        tab==Tab.REVIEW && tree!=null -> {
                            val group = category?.let { tree.groups[it] }
                            if(group==null) {
                                item { Review(result,{ category=it; top() },{
                                    cache=true
                                    tab=Tab.APPS
                                    scope.launch { lists[Tab.APPS.ordinal].scrollToItem(0) }
                                },{ start(Mode.DEEP) }) }
                                entries(tree.files,tab,false,::inspect)
                            } else {
                                item {
                                    Column(margin) {
                                        Action("‹  Review files") { back() }
                                        Heading(group.category.title,sp=27)
                                        val count=group.matches.size
                                Text("$count "+(if(count==1) "file" else "files")+"  ·  ${size(group.bytes)} total",color=Sub)
                                    }
                                }
                                entries(group.matches,tab,false,::inspect)
                                if(group.smaller.isNotEmpty()) {
                                    item { Text("Under 500 MB  ·  Excluded from review total",
                                        Modifier.fillMaxWidth().background(Soft).padding(16.dp),fontSize=13.sp) }
                                    entries(group.smaller,tab,false,::inspect)
                                }
                            }
                        }
                        else -> {
                            val rows = if(isApps) {
                                val packages = result.apps?.rows.orEmpty()
                                if(cache) packages.sortedByDescending { it.cache } else packages
                            } else when(fileFilter) {
                                1 -> tree?.videos
                                2 -> tree?.downloads
                                3 -> tree?.old
                                else -> tree?.files
                            }.orEmpty()
                            item {
                                Heading(tab.title, margin)
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(20.dp,8.dp),
                                    horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    val filters=if(isApps) listOf("Total size","Cache") else listOf("All","Videos","Downloads","1y+ old")
                                    filters.forEachIndexed { i,text ->
                                        Action(text,if(isApps) cache==(i==1) else fileFilter==i) {
                                            if(isApps) cache=i==1 else fileFilter=i
                                            top()
                                        }
                                    }
                                }
                                ScanInfo(result,rows.size)
                                if(rows.isEmpty()) Text("No results here",margin)
                            }
                            entries(rows,tab,isApps && cache,::inspect)
                        }
                    }
                }
            }
        }
        if(files.report != null && access.files) BenchmarkDialog(context, files.report,
            { Scanning.storage.dismissReport() }, null)
        if(tuning) WorkerDialog(context, { tuning=false }, if(apps.running != null) null else ({
            tuning=false
            top()
            start(Mode.BENCH)
        })) {
            tuning=false
            start(Mode.DEEP)
        }
        DeletionStatus()
        when(val entry=details) {
            is Folder -> if(!busy && allowed && tree?.folders?.get(entry.path) === entry)
                ConfirmFolder(entry) { details=null }
            is DiskFile -> FileDialog(entry,!busy && allowed,{ details=null },open,delete)
            is AppSize -> AppDialog(entry,{ details=null }) { settings(true,entry.pkg) }
            else -> Unit
        }
    }
}

@Composable private fun ScanInfo(result: Result,count: Int) {
    val skipped = result.tree?.skipped ?: result.apps?.skipped ?: 0
    val info = when(result.mode) {
        Mode.BENCH -> "Benchmark"
        Mode.QUICK -> "$count indexed files"
        Mode.DEEP -> "$count files  ·  ${result.workers} workers"
        Mode.APPS -> "$count entries"
    }
    Text(info+"  ·  "+seconds(result.elapsed)+if(skipped>0) "  ·  $skipped skipped" else "",
        margin.padding(vertical=8.dp),color=Sub,fontSize=13.sp)
}

@Composable private fun AccessCard(apps: Boolean, grant: () -> Unit) {
    Column(margin.background(Ivory,shape).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Heading(if(apps) "Compare app sizes" else "Map your files",sp=25)
        Text(if(apps) "Enable usage access to compare installed apps, data and cache."
            else "Allow all files access to measure shared folders and find large files. Scans stay on this phone. Nothing is deleted automatically.")
        Action(if(apps) "Enable usage access" else "Allow file access",true,click=grant)
    }
}

@Composable internal fun Measure(bytes: Long) {
    Text(size(bytes),color=Pine,fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,fontSize=14.sp)
}

private fun LazyListScope.entries(rows: List<Entry>, tab: Tab, cache: Boolean, inspect: (Entry)->Unit, hold: ((Folder)->Unit)?=null) {
    items(rows.size,contentType={ "entry" }) { i ->
        val entry=rows[i]
        val badge=when(entry) {
            is DiskFile -> entry.name.substringAfterLast('.', "FILE").take(4).uppercase()
            is Folder -> ""
            is AppSize -> entry.name.take(2)
        }
        val color=when {
            tab==Tab.MAP -> tiles[i.coerceAtMost(6)]
            entry is AppSize -> tiles[1+Math.floorMod(entry.pkg.hashCode(),5)]
            else -> when(badge) {
                "MP4","MOV","AVI","MKV","WEBM" -> Orange
                "JPG","JPEG","PNG","HEIC" -> Sky
                "ZIP","RAR","7Z","GZ" -> Gold
                "MP3","FLAC","WAV" -> Leaf
                else -> Line
            }
        }
        Row(Modifier.fillMaxWidth().entryAction(entry,hold) { inspect(entry) }.padding(20.dp,10.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).background(color,shape),contentAlignment=Alignment.Center) {
                val tint=if(color==Pine) Ivory else Ink
                if(entry is Folder) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=tint)
                else Text(badge,color=tint,fontSize=if(badge.length>3) 11.sp else 14.sp,
                    fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Bold,maxLines=1)
            }
            Column(Modifier.weight(1f)) {
                Text(entry.name,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold,color=Ink)
                val detail=when(entry) {
                    is Folder -> "${entry.count} files"
                    is AppSize -> (if(cache) "${size(entry.bytes)} total" else "${size(entry.cache)} cache") +
                        if(entry.packages>1) "  ·  ${entry.packages} shared" else ""
                    is DiskFile -> {
                        val parent=entry.directory.ifEmpty { "Shared storage" }
                        when(tab) {
                            Tab.REVIEW -> date(entry)+"  ·  "+parent
                            Tab.MAP -> date(entry)
                            else -> parent
                        }
                    }
                }
                Text(detail,color=Sub,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Measure(if(cache && entry is AppSize) entry.cache else entry.bytes)
        }
    }
}
