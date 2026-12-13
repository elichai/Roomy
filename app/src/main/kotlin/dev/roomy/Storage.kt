package dev.roomy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable internal fun Brand() {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Canvas(Modifier.size(26.dp)) {
            val s=size.width
            drawRect(Pine,size=Size(.43f*s,s))
            drawCircle(Orange,.23f*s,Offset(.77f*s,.23f*s))
            drawRect(Leaf,Offset(.54f*s,.55f*s),Size(.46f*s,.45f*s))
        }
        Text("Roomy",Modifier.padding(start=6.dp),color=Pine,fontSize=24.sp,fontWeight=FontWeight.Black,letterSpacing=(-1).sp)
    }
}

@Composable internal fun Capacity(access: Access) {
    Column(margin.padding(bottom=18.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Heading(size(access.free)+" free",Modifier.weight(1f),28)
            Text("of "+size(access.capacity),color=Sub,fontSize=13.sp,fontFamily=FontFamily.Monospace)
        }
        Canvas(Modifier.fillMaxWidth().padding(vertical=8.dp).height(16.dp)) {
            val step=size.width/48
            val used=48*(1-access.free.toFloat()/access.capacity.coerceAtLeast(1))
            repeat(48) { i ->
                val color=if(i>=used) Line else if(i+1>=used) Orange else Pine
                drawRect(color,Offset(step*i,0f),Size((step-1.5.dp.toPx()).coerceAtLeast(0f),size.height))
            }
        }
        Text(size(access.capacity-access.free)+" used on internal storage",color=Sub,fontSize=13.sp)
    }
}

internal data class Tile(val entry: Entry?, val bytes: Long)
internal fun tilesFor(rows: List<Entry>, total: Long): List<Tile> = buildList {
    var left=total
    for (entry in rows) {
        if(entry.bytes<=0) break
        if(size>=6 || entry.bytes<total*.045 || (size>=3 && left-entry.bytes in 1 until (total*.04).toLong())) {
            add(Tile(null,left))
            break
        }
        add(Tile(entry,entry.bytes))
        left-=entry.bytes
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.entryAction(entry: Entry?, hold: ((Folder)->Unit)?, tap: ()->Unit): Modifier =
    if (entry is Folder && hold != null && entry.path.isNotEmpty())
        combinedClickable(onClick=tap,onLongClickLabel="Delete folder…",onLongClick={hold(entry)})
    else clickable(onClick=tap)

@Composable internal fun Treemap(rows: List<Entry>,total: Long,inspect: (Entry)->Unit,hold: ((Folder)->Unit)?=null,other: (Int)->Unit) {
    if(total<=0 || rows.isEmpty()) return
    val cells=tilesFor(rows,total)
    Layout(modifier=margin.fillMaxWidth().height(234.dp).padding(vertical=6.dp),content={
        cells.forEachIndexed { i,cell ->
            val ink=if(i==0) Ivory else Ink
            Column(Modifier.padding(2.dp).clip(RoundedCornerShape(5.dp)).background(tiles[i])
                .entryAction(cell.entry,hold) { cell.entry?.let(inspect) ?: other(i) }.padding(7.dp),
                verticalArrangement=Arrangement.SpaceBetween) {
                Text(cell.entry?.name ?: "Other",fontSize=if(i<2) 16.sp else 13.sp,lineHeight=17.sp,
                    color=ink,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(size(cell.bytes),color=ink,fontFamily=FontFamily.Monospace,fontSize=12.sp,
                    lineHeight=14.sp,maxLines=1,overflow=TextOverflow.Clip)
            }
        }
    }) { children,constraints ->
        val places=ArrayList<Pair<IntOffset,androidx.compose.ui.layout.Placeable>>()
        fun split(start: Int,end: Int,bytes: Long,x: Int,y: Int,w: Int,h: Int) {
            if(end-start==1) {
                places.add(IntOffset(x,y) to children[start].measure(Constraints.fixed(w,h)))
                return
            }
            var mid=start
            var a=0L
            do { a+=cells[mid++].bytes } while(mid<end-1 && a<bytes/2)
            val wide=w>=h
            val part=((if(wide) w else h)*a.toDouble()/bytes).toInt()
            val dx=if(wide) part else 0
            val dy=if(wide) 0 else part
            split(start,mid,a,x,y,if(wide) dx else w,if(wide) h else dy)
            split(mid,end,bytes-a,x+dx,y+dy,w-dx,h-dy)
        }
        if(cells.isNotEmpty()) split(0,cells.size,total,0,0,constraints.maxWidth,constraints.maxHeight)
        layout(constraints.maxWidth,constraints.maxHeight) {
            places.forEach { (offset,child) -> child.place(offset) }
        }
    }
}

private val groupColors=listOf(Orange,Leaf,Sky,Gold)

@Composable internal fun Review(result: Result,open: (Category)->Unit,cache: ()->Unit,deep: ()->Unit) {
    val tree=checkNotNull(result.tree)
    val groups=tree.groups.values.filter { it.matches.isNotEmpty() }.sortedByDescending { it.bytes }
    val total=groups.sumOf { it.bytes }
    val count=groups.sumOf { it.matches.size }
    Column(margin,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Heading("Review files")
        Column(Modifier.fillMaxWidth().background(Pine,shape).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(count==0) {
                Text("No files match",color=Ivory,fontWeight=FontWeight.Bold)
                Text("Checked for APKs, old downloads and files of 500 MB or more.",color=Ivory)
            } else {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(size(total),color=Ivory,fontWeight=FontWeight.Bold,fontSize=32.sp)
                    Text("  across $count files",color=Ivory)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    groups.forEach { group ->
                        Spacer(Modifier.height(9.dp).weight(group.bytes.toFloat()/total)
                            .background(groupColors[group.category.ordinal]))
                    }
                }
                Text("Open files to decide what to keep.",color=Ivory,fontSize=15.sp)
            }
        }
        if(groups.isNotEmpty()) {
            Text("By category",fontWeight=FontWeight.Bold,color=Pine,fontSize=18.sp)
            Column(Modifier.background(Ivory,shape)) {
                groups.forEachIndexed { i,g ->
                    if(i>0) HorizontalDivider(color=Line)
                    val c=g.category
                    Row(Modifier.fillMaxWidth().testTag(c.name).clickable { open(c) }.padding(12.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        val icon=when(c) {
                            Category.VIDEO -> Icons.Default.PlayArrow
                            Category.LARGE -> Icons.AutoMirrored.Filled.List
                            Category.DOWNLOAD -> Icons.Default.KeyboardArrowDown
                            Category.APK -> Icons.Default.Add
                        }
                        Icon(icon,null,Modifier.background(groupColors[c.ordinal],shape).padding(9.dp),tint=Ink)
                        Column(Modifier.weight(1f)) {
                            Text(c.title,color=Ink,fontWeight=FontWeight.Bold)
                            val n=g.matches.size
                            Text("$n "+(if(n==1) "file" else "files")+"  ·  "+c.reason,fontSize=13.sp,color=Sub,lineHeight=17.sp)
                        }
                        Measure(g.bytes)
                        Text("›",fontSize=22.sp,color=Sub)
                    }
                }
            }
        }
        Action("Review app caches",modifier=Modifier.fillMaxWidth(),click=cache)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(if(result.mode==Mode.DEEP) "Deep scan  ·  ${result.workers} workers" else "Indexed files only",
                Modifier.weight(1f),color=Sub,fontSize=14.sp)
            if(result.mode!=Mode.DEEP) Action("Run deep scan",click=deep)
        }
        if(tree.skipped>0) Text("${tree.skipped} skipped",color=Sub)
        if(tree.files.isNotEmpty()) {
            Heading("Large files",sp=24)
            Text("All ${tree.files.size} scanned files  ·  Largest first",color=Sub,fontSize=14.sp)
        }
    }
}
