package dev.roomy;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import static dev.roomy.ScanService.*;
import java.util.function.Consumer;
import dev.roomy.Tree.Node;

public class MainActivity extends Activity {
    static final int INK=0xff1d2035, SUB=0xff64677b, BG=0xfff6f7fb, PURPLE=0xff5543bf,
            SOFT=0xffe8e5ff, WHITE=Color.WHITE;
    static final int[] COLORS={0xff6051cc,0xff94e1c4,0xffffba8e,0xffa8ccff,0xfff6df86,0xffd1bdff,0xffdee1ed};
    LinearLayout body;
    ListView list;
    Tree tree;
    Node dir;
    int tab, filter;
    boolean filesAllowed, usageAllowed;
    boolean returningFromSettings;
    Job visible;
    TextView live;
    Tiles liveMap;
    Rows adapter;
    long capacity, free;

    final Consumer<Job> updates=job->{
        if(job!=visible) return;
        if(job.preview!=null && live!=null) {
            Tree partial=job.preview;
            live.setText(job.message);
            if(tab==0) liveMap.update(partial.root.children,partial.root.bytes);
            adapter.items=tab==0?partial.root.children:partial.files;
            adapter.notifyDataSetChanged();
            return;
        }
        int pos=list.getFirstVisiblePosition();
        int y=list.getChildCount()==0?0:list.getChildAt(0).getTop();
        render();
        if(pos>0 || y<0) list.setSelectionFromTop(pos,y);
    };
    void start(Job job,boolean full) {
        job.start(this,full);
        if(full && Build.VERSION.SDK_INT>=33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0 &&
                !getPreferences(0).getBoolean("asked",false)) {
            getPreferences(0).edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},42);
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        body=vertical();
        body.setBackgroundColor(BG);
        body.setOnApplyWindowInsetsListener((v,w)->{
            Insets i=w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);
            return w;
        });
        setContentView(body);
        int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(light,light);
    }
    void space() {
        StatFs fs=new StatFs(Environment.getDataDirectory().getPath());
        capacity=fs.getTotalBytes();
        free=fs.getAvailableBytes();
    }
    boolean usage() {
        return getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())
            ==AppOpsManager.MODE_ALLOWED;
    }
    @Override protected void onResume() {
        super.onResume();
        space();
        ScanService.listener=updates;
        try { filesAllowed=Environment.isExternalStorageManager(); }
        catch(IndexOutOfBoundsException noVolume) { filesAllowed=false; }
        usageAllowed=usage();
        if(!filesAllowed) {
            storage.reset(); tree=null; dir=null;
        } else if(!storage.attempted) start(storage,false);
        if(!usageAllowed) apps.reset();
        else if(tab==2 && (!apps.attempted || returningFromSettings)) start(apps,false);
        returningFromSettings=false;
        int position=list==null?0:list.getFirstVisiblePosition();
        int offset=list==null || list.getChildCount()==0?0:list.getChildAt(0).getTop();
        render();
        if(position>0 || offset<0) list.setSelectionFromTop(position,offset);
    }
    @Override protected void onStop() {
        if(ScanService.listener==updates) ScanService.listener=null;
        super.onStop();
    }
    @Override public void onBackPressed() {
        if(tab==REVIEW && category!=null) select(REVIEW);
        else if(tab!=0) select(0);
        else if(dir!=null && dir.parent!=null) open(dir.parent);
        else super.onBackPressed();
    }
    void select(int t) {
        tab=t; filter=0; category=null;
        if(t==2 && usageAllowed && !apps.attempted) start(apps,false);
        render();
    }
    void open(Node n) { dir=n; render(); }
    void launch(String action,String pkg,String fallback) {
        returningFromSettings=Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action);
        try { startActivity(new Intent(action,Uri.parse("package:"+pkg))); }
        catch(ActivityNotFoundException | SecurityException e) {
            try { startActivity(new Intent(fallback)); }
            catch(RuntimeException ignored) { toast("Open Android Settings to continue."); }
        }
    }
    void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    LinearLayout vertical() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    LinearLayout line() {
        LinearLayout l=new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    void stretch(LinearLayout l,View v) { l.addView(v,new LinearLayout.LayoutParams(0,-2,1)); }
    void gap(LinearLayout l,int h) { l.addView(new Space(this),dp(h),dp(h)); }
    GradientDrawable round(int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.create(Typeface.DEFAULT,bold?700:400,false));
        t.setGravity(Gravity.CENTER_VERTICAL); return t;
    }
    TextView button(String s,boolean primary,Runnable click) {
        TextView t=label(s,14,primary?WHITE:PURPLE,true);
        t.setBackground(round(primary?PURPLE:SOFT,24));
        t.setGravity(Gravity.CENTER); t.setMinHeight(dp(44));
        t.setPadding(dp(16),dp(6),dp(16),dp(6)); t.setOnClickListener(v->click.run()); return t;
    }
    static String size(long n) {
        double v=n; int i=0;
        while(v>=1000 && i<4) { v/=1000; i++; }
        return String.format(Locale.US,i==0 || v>=100?"%.0f %s":"%.1f %s",v,new String[]{"B","KB","MB","GB","TB"}[i]);
    }
    void render() {
        if(storage.result!=tree) {
            String path=dir==null?"":dir.path();
            tree=storage.result;
            dir=tree==null?null:tree.folders.getOrDefault(path,tree.root);
            space();
        }
        body.removeAllViews();
        live=null; liveMap=null;
        visible=tab==2?apps:storage;

        LinearLayout top=line();
        top.setPadding(dp(20),dp(12),dp(16),dp(10));
        top.addView(new Glyph(0,PURPLE),dp(26),dp(26)); gap(top,9);
        stretch(top,label("Roomy",23,INK,true));
        boolean allowed=tab==2?usageAllowed:filesAllowed;
        if(allowed) {
            if(tab==REVIEW && storage.token==null && tree!=null) {
                top.addView(label(storage.lastFull?"Deep scan":"Quick scan",14,SUB,false));
            } else if(tab!=2 && storage.token==null) {
                top.addView(button(storage.full?"Quick scan":"Deep scan",false,()->{
                    start(storage,!storage.full); render();
                }));
                gap(top,6);
            }
            if(visible.token!=null) top.addView(button("Stop",false,()->{
                visible.stop();
                render();
            }));
            else {
                Glyph refresh=new Glyph(3,INK);
                refresh.setContentDescription("Refresh scan");
                refresh.setOnClickListener(v->{start(visible,visible.full);render();});
                top.addView(refresh,dp(44),dp(44));
            }
        }
        body.addView(top);
        list=new ListView(this);
        list.setDivider(null); list.setVerticalScrollBarEnabled(false);
        LinearLayout head=vertical();
        head.setPadding(dp(20),dp(8),dp(20),dp(12));
        list.addHeaderView(head,null,false);
        body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=line(); nav.setBackgroundColor(WHITE);
        nav.setPadding(0,dp(8),0,dp(8));
        for(int i:new int[]{0,REVIEW,1,2}) {
            int k=i,c=i==tab?PURPLE:SUB;
            LinearLayout item=vertical(); item.setGravity(Gravity.CENTER);
            View icon=i==REVIEW?mark(4,c):new Glyph(i,c);
            if(i==tab) icon.setBackground(round(SOFT,18));
            item.addView(icon,dp(60),dp(32));
            TextView caption=label(new String[]{"Map","Large files","Apps","Review"}[i],12,c,true);
            caption.setGravity(Gravity.CENTER);
            item.addView(caption);
            item.setOnClickListener(v->{if(tab==0 && k==0 && tree!=null) dir=tree.root; select(k);});
            stretch(nav,item);
        }
        body.addView(nav);
        if(tab==0) {
            LinearLayout meter=line();
            stretch(meter,label(size(free)+" free",27,INK,true));
            meter.addView(label("of "+size(capacity),15,SUB,false));
            head.addView(meter); gap(head,10);
            View bar=new View(this) {
                protected void onDraw(Canvas canvas) {
                    Paint p=new Paint(1); p.setColor(0xffe1e3ee);
                    canvas.drawRoundRect(0,0,getWidth(),getHeight(),dp(6),dp(6),p);
                    p.setColor(PURPLE);
                    canvas.drawRoundRect(0,0,getWidth()*(1-free/(float)capacity),getHeight(),dp(6),dp(6),p);
                }
            };
            head.addView(bar,-1,dp(10)); gap(head,6);
            head.addView(label(size(capacity-free)+" used on internal storage",13,SUB,false));
            gap(head,22);
        }
        List<Node> rows=Collections.emptyList();
        if(!allowed) access(head);
        else if(visible.preview!=null) {
            Tree partial=visible.preview;
            live=label(visible.message,15,PURPLE,true);
            GradientDrawable dot=round(PURPLE,6);
            dot.setSize(dp(9),dp(9));
            live.setCompoundDrawablesWithIntrinsicBounds(dot,null,null,null);
            live.setCompoundDrawablePadding(dp(8));
            head.addView(live);
            gap(head,10);
            if(tab==0) {
                rows=partial.root.children;
                liveMap=new Tiles(rows,partial.root.bytes);
                head.addView(liveMap,-1,dp(222));
            } else {
                head.addView(label(tab==2?"Largest apps so far":"Largest so far",22,INK,true));
                rows=partial.files;
            }
            gap(head,8);
            head.addView(label(tab==2?"Live preview  ·  App settings unlock after scanning":"Live preview  ·  Tap a file to open it",13,SUB,false));
        }
        else if(visible.token!=null || !visible.message.isEmpty() || visible.result==null) {
            gap(head,24);
            if(visible.token!=null) head.addView(new ProgressBar(this),dp(44),dp(44));
            gap(head,12);
            TextView status=label(visible.message.isEmpty()?"Scan stopped":visible.message,18,INK,true);
            head.addView(status);
            if(visible.token==null) {
                gap(head,12);
                head.addView(button("Scan again",true,()->{start(visible,visible.full);render();}));
            }
        } else if(tab==REVIEW) {
            rows=reviewPage(head,visible.result);
        } else {
            Tree result=visible.result;
            if(tab==0) {
                LinearLayout title=line();
                if(dir.parent!=null) { title.addView(button("↑ Up",false,()->open(dir.parent)));gap(title,10); }
                TextView name=label(dir.name,21,INK,true);
                name.setMaxLines(2); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                stretch(title,name);title.addView(label(size(dir.bytes),17,PURPLE,true));
                head.addView(title);
                rows=dir.children;
                if(dir.bytes>0) {
                    gap(head,10);
                    head.addView(new Tiles(rows,dir.bytes),-1,dp(222));
                }
            } else {
                head.addView(label(tab==1?"Large files":"Apps",28,INK,true)); gap(head,12);
                String[] options=tab==2?new String[]{"Total size","Cache"}:new String[]{"All","Videos","Downloads","1y+ old"};
                LinearLayout chips=line();
                for(int i=0;i<options.length;i++) {
                    int k=i;
                    chips.addView(button(options[i],filter==i,()->{filter=k;render();})); gap(chips,6);
                }
                HorizontalScrollView scroll=new HorizontalScrollView(this);
                scroll.setHorizontalScrollBarEnabled(false);scroll.addView(chips);head.addView(scroll);
                rows=result.files;
                if(filter!=0) rows=filtered(result);
            }
            gap(head,10);
            String info=tab==2?rows.size()+" entries":
                (tab==0?dir.files:rows.size())+" files  ·  "+(storage.lastFull?"Deep scan":"File index");
            info+=String.format(Locale.US,"  ·  %.2f s",visible.elapsed/1000.0);
            if(result.skipped>0) info+="  ·  "+result.skipped+" skipped";
            head.addView(label(info,13,SUB,false));
            if(tab==0) head.addView(label(storage.lastFull?"Readable shared files only":"Indexed files only. Deep scan includes hidden files.",12,SUB,false));
            if(rows.isEmpty()) {gap(head,25);head.addView(label("No results here",18,SUB,true));}
        }
        adapter=new Rows(rows);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,pos,id)->inspect(adapter.getItem(pos-1)));
    }

    private Tree.Category category;
    private static final int REVIEW=3;
    private static final int[] REVIEW_COLORS={0xff98e6c6,0xffffb98e,0xffb1cfff,0xffe2d4ff};

    List<Node> reviewPage(LinearLayout head,Tree result) {
        if(category!=null) {
            Tree.Group group=result.review.get(category);
            head.addView(button("‹  Review files",false,()->select(REVIEW)));
            gap(head,16);
            head.addView(label(category.title,26,INK,true));
            head.addView(label(category.reason+"  ·  "+size(group.bytes),15,SUB,false));
            if(group.items.isEmpty()) head.addView(label("No files left in this group.",16,INK,false));
            return group.items;
        }
        List<Tree.Group> groups=new ArrayList<>(result.review.values());
        groups.removeIf(group->group.items.isEmpty());
        groups.sort((a,b)->Long.compare(b.bytes,a.bytes));
        int count=0;
        long total=0;
        for(Tree.Group group:groups) {
            count+=group.items.size();
            total+=group.bytes;
        }
        head.addView(label("Review files",30,INK,true)); gap(head,12);
        LinearLayout summary=vertical();
        summary.setBackground(round(PURPLE,22));
        summary.setPadding(dp(18),dp(14),dp(18),dp(16));
        if(count==0) {
            summary.addView(label("No files match",21,WHITE,true));
            summary.addView(label("Checked for APKs, old downloads and files of 500 MB or more.",15,WHITE,false));
        } else {
            LinearLayout amount=line();
            amount.addView(label(size(total),32,WHITE,true));gap(amount,10);
            stretch(amount,label("across "+count+(count==1?" file":" files"),16,WHITE,false));
            summary.addView(amount);gap(summary,10);
            LinearLayout strip=line();
            for(Tree.Group group:groups) {
                View bar=new View(this);
                bar.setBackground(round(REVIEW_COLORS[group.category.ordinal()],4));
                if(strip.getChildCount()>0) gap(strip,4);
                strip.addView(bar,new LinearLayout.LayoutParams(0,dp(9),group.bytes/(float)total));
            }
            summary.addView(strip);gap(summary,12);
            summary.addView(label("Open files to decide what to keep.",15,WHITE,false));
        }
        head.addView(summary);gap(head,20);
        if(count>0) {
            head.addView(label("By category",18,INK,true));gap(head,10);
            LinearLayout card=vertical();card.setBackground(round(WHITE,20));
            for(Tree.Group group:groups) {
                int kind=group.category.ordinal();
                LinearLayout row=line();
                row.setPadding(dp(12),dp(13),dp(12),dp(13));
                View icon=mark(kind,INK);
                icon.setBackground(round(REVIEW_COLORS[kind],13));
                row.addView(icon,dp(42),dp(42));gap(row,12);
                LinearLayout labels=vertical();
                labels.addView(label(group.category.title,16,INK,true));
                int n=group.items.size();
                labels.addView(label(n+(n==1?" file":" files")+"  ·  "+group.category.reason,13,SUB,false));
                stretch(row,labels);
                row.addView(label(size(group.bytes),15,INK,true));gap(row,8);
                row.addView(label("›",23,SUB,false));
                row.setTag(group.category.name());
                row.setOnClickListener(v->{category=group.category;render();});
                if(card.getChildCount()>0) {
                    View rule=new View(this);rule.setBackgroundColor(BG);card.addView(rule,-1,dp(1));
                }
                card.addView(row);
            }
            head.addView(card);gap(head,16);
        }
        LinearLayout cache=line();
        cache.setPadding(dp(14),dp(12),dp(14),dp(12));cache.setBackground(round(SOFT,16));
        cache.addView(new Glyph(2,PURPLE),dp(24),dp(24));gap(cache,12);
        stretch(cache,label("Review app caches",16,PURPLE,true));cache.addView(label("›",22,PURPLE,true));
        cache.setOnClickListener(v->{select(2);filter=1;render();});
        head.addView(cache);gap(head,12);
        LinearLayout scan=line();
        stretch(scan,label(storage.lastFull?"Deep scan complete":"Indexed files only",14,SUB,false));
        if(!storage.lastFull) scan.addView(button("Run deep scan",false,()->{start(storage,true);render();}));
        head.addView(scan);
        if(result.skipped>0) head.addView(label(result.skipped+" skipped",13,SUB,false));
        return Collections.emptyList();
    }

    View mark(int k,int shade){
        return new View(this){
            protected void onDraw(Canvas c){
                c.save(); c.translate(getWidth()/2,getHeight()/2); c.scale(getResources().getDisplayMetrics().density,getResources().getDisplayMetrics().density);
                Paint p=new Paint(1);p.setColor(shade);p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);
                if(k==0){
                    c.drawRoundRect(-11,-8,11,8,3,3,p);
                    Path tri=new Path();tri.moveTo(-2,-3);tri.lineTo(3,0);tri.lineTo(-2,3);tri.close();
                    p.setStyle(Paint.Style.FILL);c.drawPath(tri,p);
                }else if(k==1){
                    c.drawLine(0,-10,0,3,p);c.drawLine(-5,-2,0,3,p);c.drawLine(5,-2,0,3,p);
                    c.drawLine(-9,4,-9,9,p);c.drawLine(-9,9,9,9,p);c.drawLine(9,4,9,9,p);
                }else if(k==2){
                    c.drawRoundRect(-9,-9,9,9,2,2,p);c.drawLine(-9,-3,9,-3,p);c.drawLine(-2,2,2,2,p);
                }else if(k==3){
                    c.drawRoundRect(-10,-8,10,8,3,3,p);c.drawLine(-5,0,5,0,p);c.drawLine(0,-5,0,5,p);
                }else{
                    c.drawCircle(0,0,9,p);c.drawLine(-4,0,-1,3,p);c.drawLine(-1,3,5,-3,p);
                }
                c.restore();
            }
        };
    }
    void access(LinearLayout head) {
        boolean a=tab==2;
        LinearLayout card=vertical();
        card.setBackground(round(WHITE,24));card.setPadding(dp(20),dp(24),dp(20),dp(24));
        card.addView(new Glyph(a?2:0,PURPLE),dp(48),dp(48));gap(card,12);
        card.addView(label(a?"Compare app sizes":"Map your files",24,INK,true));gap(card,8);
        card.addView(label(a?"Enable usage access for Roomy to measure apps, data and cache. Open an app’s settings to manage it.":
            "Allow all files access for Roomy to measure shared folders and find large files. Your data stays on this device. Nothing is deleted automatically.",16,SUB,false));
        gap(card,20);
        card.addView(button(a?"Enable usage access":"Allow file access",true,()->launch(
            a?Settings.ACTION_USAGE_ACCESS_SETTINGS:Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            getPackageName(),a?Settings.ACTION_USAGE_ACCESS_SETTINGS:Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)));
        head.addView(card);
    }
    List<Node> filtered(Tree t) {
        ArrayList<Node> out=new ArrayList<>();
        if(tab==2) {
            out.addAll(t.files);
            out.sort((a,b)->Long.compare(b.cache,a.cache));
        } else return filter==1?t.videos:filter==2?t.downloads:t.old;
        return out;
    }
    class Rows extends BaseAdapter {
        List<Node> items;
        Rows(List<Node> nodes){items=nodes;}
        public int getCount(){return items.size();}
        public Node getItem(int i){return items.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View view,ViewGroup parent) {
            Row r=view==null?new Row():(Row)view;
            Node n=getItem(i);
            int color=COLORS[Math.min(i,6)];
            r.icon.kind=n.pkg!=null?2:n.children!=null?4:1;
            r.icon.color=i==0?WHITE:INK;
            r.icon.setBackground(round(color,12));r.icon.invalidate();
            r.title.setText(n.name);
            r.amount.setText(size(tab==2 && filter==1?n.cache:n.bytes));
            String detail;
            if(n.pkg!=null) {
                detail=filter==1?"Cache  ·  "+size(n.bytes)+" total":size(n.cache)+" cache";
                if(n.files>1) detail+="  ·  "+n.files+" shared";
            } else if(n.children!=null) detail=n.files+" files";
            else if(tab==REVIEW && n.previewPath==null) detail=date(n)+"  ·  "+(n.parent==tree.root?"Shared storage":n.parent.path());
            else if(tab==1 || tab==REVIEW) detail=n.previewPath!=null?(n.previewPath.isEmpty()?"Shared storage":n.previewPath):n.parent==tree.root?"Shared storage":n.parent.path();
            else detail=date(n);
            r.detail.setText(detail);
            return r;
        }
    }
    String date(Node n) {
        return n.modified==0?"Unknown date":java.text.DateFormat.getDateInstance().format(new Date(n.modified*1000));
    }
    class Row extends LinearLayout {
        TextView title,detail,amount;
        Glyph icon;
        Row() {
            super(MainActivity.this);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(20),dp(11),dp(20),dp(11));
            icon=new Glyph(1,INK);addView(icon,dp(42),dp(42));gap(this,12);
            LinearLayout labels=vertical();
            title=label("",16,INK,true);detail=label("",13,SUB,false);
            for(TextView t:new TextView[]{title,detail}) {
                t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);labels.addView(t);
            }
            stretch(this,labels);gap(this,10);
            amount=label("",15,INK,true);addView(amount);
        }
    }
    void inspect(Node n) {
        if(visible.token!=null && (n.children!=null || n.pkg!=null)) return;
        if(n.children!=null) {open(n);return;}
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(n.name).setNegativeButton("Close",null);
        if(n.pkg!=null) {
            dialog.setMessage(n.pkg+(n.files>1?"\nTotals include "+n.files+" packages sharing this UID. Settings opens this package only.":"")
                +"\n\nTotal    "+size(n.bytes)+"\nApp    "+size(n.code)+"\nData excluding cache    "+size(Math.max(0,n.data-n.cache))
                +"\nCache    "+size(n.cache)+"\n\nClearing app data may remove accounts and saved work.")
                .setPositiveButton("App settings",(d,b)->launch(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,n.pkg,Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        } else {
            fileDetails(n,visible.token==null).show();
            return;
        }
        dialog.show();
    }

    Dialog fileDetails(Node n,boolean allowDelete) {
        Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=vertical();
        panel.setPadding(dp(22),dp(18),dp(22),dp(12));
        LinearLayout heading=line();
        Glyph icon=new Glyph(1,PURPLE);
        icon.setBackground(round(SOFT,14));
        heading.addView(icon,dp(48),dp(48)); gap(heading,12);
        stretch(heading,label("File details",16,SUB,true));
        TextView close=button("×",false,dialog::dismiss);
        close.setTextSize(24); close.setPadding(0,0,0,0);
        close.setContentDescription("Close");
        close.setBackgroundColor(Color.TRANSPARENT);
        heading.addView(close,dp(48),dp(48));
        panel.addView(heading); gap(panel,14);
        panel.addView(label(n.name,21,INK,true)); gap(panel,5);
        panel.addView(label(size(n.bytes)+"   ·   Modified "+date(n),14,SUB,false));
        gap(panel,18);
        String parent=new File(n.path()).getParent();
        String folder=parent==null?"Shared storage":"Shared storage  ›  "+parent.replace("/","  ›  ");
        TextView path=label(folder,14,INK,false);
        path.setTextIsSelectable(true);
        path.setBackground(round(BG,12));
        path.setPadding(dp(14),dp(12),dp(14),dp(12));
        panel.addView(path); gap(panel,20);
        LinearLayout actions=line();
        TextView copy=button("Copy path",false,()->{
            getSystemService(ClipboardManager.class).setPrimaryClip(
                ClipData.newPlainText("File",new File(Scans.BASE,n.path()).getPath()));
            if(Build.VERSION.SDK_INT<33) toast("File path copied");
        });
        TextView open=button("Open",true,()->{});
        open.setOnClickListener(v->viewFile(n,dialog,open));
        for(TextView t:new TextView[]{copy,open}) {
            t.setMinHeight(dp(50));
            t.setPadding(dp(6),dp(6),dp(6),dp(6));
        }
        stretch(actions,copy); gap(actions,12); stretch(actions,open);
        panel.addView(actions); gap(panel,10);
        if(allowDelete) {
            TextView remove=button("Delete file…",false,()->{
                dialog.dismiss();
                new AlertDialog.Builder(this).setTitle("Permanently delete file?")
                    .setMessage(n.path()+"\n\n"+size(n.bytes)+" · This cannot be undone.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Delete permanently",(a,i)->delete(n)).show();
            });
            remove.setBackgroundColor(Color.TRANSPARENT);
            remove.setTextColor(0xffad293a);
            remove.setMinHeight(dp(48));
            panel.addView(remove);
        }
        ScrollView scroll=new ScrollView(this);
        scroll.addView(panel);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(true);
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(round(WHITE,24));
        window.setGravity(Gravity.BOTTOM);
        int width=Math.min(dp(500),getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp(24));
        window.setLayout(width,ViewGroup.LayoutParams.WRAP_CONTENT);
        WindowManager.LayoutParams params=window.getAttributes();
        params.y=dp(12);
        window.setAttributes(params);
        return dialog;
    }

    static Intent viewerIntent(Node n) {
        return new Intent(Intent.ACTION_VIEW)
            .setDataAndType(ViewerProvider.uri(n.path()),ViewerProvider.type(n.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    void viewFile(Node n,Dialog dialog,TextView open) {
        open.setEnabled(false);
        Intent intent=viewerIntent(n);
        new Thread(()->{
            try {
                ViewerProvider.resolve(Scans.BASE,intent.getData());
            } catch(FileNotFoundException e) {
                runOnUiThread(()->{
                    open.setEnabled(true);
                    if(dialog.isShowing()) toast("File missing or inaccessible. Refresh the scan.");
                });
                return;
            }
            runOnUiThread(()->{
                open.setEnabled(true);
                if(!dialog.isShowing() || isFinishing() || isDestroyed()) return;
                try {
                    startActivity(intent);
                    dialog.dismiss();
                } catch(ActivityNotFoundException e) {
                    toast("No installed app can open this file type.");
                } catch(SecurityException e) {
                    toast("Android blocked access to this file.");
                }
            });
        },"Roomy-open").start();
    }
    void delete(Node n) {
        Tree original=tree;
        workers.execute(()->{
            try {
                File f=Scans.checked(n);
                if(!f.delete()) throw new IOException();
                try {
                    android.media.MediaScannerConnection.scanFile(this,new String[]{f.getPath()},null,null);
                } catch(RuntimeException ignored) { /* Android can reconcile its index later. */ }
                runOnUiThread(()->{
                    if(isDestroyed()) return;
                    if(tree==original) tree.remove(n);
                    else start(storage,storage.full);
                    space();render();toast("File deleted");
                });
            } catch(Exception e) {
                runOnUiThread(()->toast("Could not delete. Check file access and refresh the scan."));
            }
        });
    }
    class Tiles extends View {
        final List<Node> items=new ArrayList<>();
        RectF[] boxes;
        long total;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Node other;
        Tiles(List<Node> nodes,long bytes) {
            super(MainActivity.this);
            update(nodes,bytes);
            setContentDescription("Storage map. Items are listed below in size order.");
            setOnTouchListener((v,e)->{
                if(e.getAction()==MotionEvent.ACTION_UP)
                    for(int i=0;i<boxes.length;i++) if(boxes[i]!=null && boxes[i].contains(e.getX(),e.getY())) {
                        if(items.get(i)==other) list.smoothScrollToPositionFromTop(i+1,0);
                        else inspect(items.get(i));
                        break;
                    }
                return true;
            });
        }
        void update(List<Node> nodes,long bytes) {
            items.clear();
            other=null;
            total=bytes;
            long left=bytes;
            for(Node n:nodes) {
                if(n.bytes==0) break;
                if(items.size()>=6 || n.bytes<bytes*.045) {
                    other=new Node(null,"Other",false);
                    other.bytes=left;items.add(other);break;
                }
                items.add(n);left-=n.bytes;
            }
            boxes=new RectF[items.size()];
            setVisibility(bytes>0?VISIBLE:GONE);
            invalidate();
        }
        protected void onDraw(Canvas c) {
            if(items.isEmpty()) return;
            drawPart(c,0,items.size(),total,0,0,getWidth(),getHeight());
        }
        void drawPart(Canvas c,int start,int end,long bytes,float x,float y,float w,float h) {
            if(end-start>1) {
                int mid=Tree.split(items,start,end,bytes);
                long a=0;
                for(int i=start;i<mid;i++) a+=items.get(i).bytes;
                float f=a/(float)bytes;
                boolean wide=w>=h;
                float dx=wide?w*f:0,dy=wide?0:h*f;
                drawPart(c,start,mid,a,x,y,wide?dx:w,wide?h:dy);
                drawPart(c,mid,end,bytes-a,x+dx,y+dy,w-dx,h-dy);
                return;
            }
            Node n=items.get(start);
            RectF r=boxes[start]=new RectF(x,y,x+w,y+h);
            r.inset(dp(2),dp(2));
            if(r.isEmpty()) return;
            p.setColor(COLORS[start]);c.drawRoundRect(r,dp(13),dp(13),p);
            if(w<dp(48)||h<dp(26))return;
            c.save();c.clipRect(r);
            p.setColor(start==0?WHITE:INK);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(dp(w>dp(135)?17:13));
            float pad=dp(9);
            String name=n.name;
            if(p.measureText(name)>w-2*pad) name=name.substring(0,p.breakText(name,true,w-2*pad-p.measureText("…"),null))+"…";
            c.drawText(name,x+pad,y+Math.min(dp(29),h/2+dp(5)),p);
            if(h>dp(53)) {
                p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(12));
                String amount=size(n.bytes);
                if(p.measureText(amount)<w-2*pad)c.drawText(amount,x+pad,y+dp(47),p);
            }
            c.restore();
        }
    }
    class Glyph extends View {
        int kind,color;
        final Paint p=new Paint(1);
        Glyph(int type,int tint) {super(MainActivity.this);kind=type;color=tint;}
        protected void onDraw(Canvas c) {
            c.save();
            c.translate(getWidth()/2f,getHeight()/2f);c.scale(dp(22)/24f,dp(22)/24f);c.translate(-12,-12);
            p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);
            Path path=new Path();
            switch(kind) {
                case 0:
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(1,2,12,22,2,2,p);c.drawRoundRect(14,2,23,14,2,2,p);c.drawRoundRect(14,16,23,22,2,2,p);break;
                case 1:
                    path.moveTo(5,2);path.lineTo(14,2);path.lineTo(20,8);path.lineTo(20,22);path.lineTo(5,22);path.close();
                    path.moveTo(14,2);path.lineTo(14,8);path.lineTo(20,8);c.drawPath(path,p);
                    c.drawLine(9,13,16,13,p);c.drawLine(9,17,14,17,p);break;
                case 2:
                    for(int x=2;x<=13;x+=11) for(int y=2;y<=13;y+=11)c.drawRoundRect(x,y,x+8,y+8,2,2,p);break;
                case 3:
                    c.drawArc(4,4,20,20,-40,285,false,p);
                    c.drawLine(14,7,19,7,p);c.drawLine(19,2,19,7,p);break;
                default:
                    path.moveTo(2,5);path.lineTo(9,5);path.lineTo(12,8);path.lineTo(22,8);path.lineTo(22,20);path.lineTo(2,20);path.close();c.drawPath(path,p);
            }
            c.restore();
        }
    }
}
