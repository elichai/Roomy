package dev.roomy;

import android.graphics.*;
import android.os.CancellationSignal;
import android.view.View;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static dev.roomy.ScanService.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, manifest=Config.NONE, qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Screenshots {
    MainActivity activity;
    @Test public void viewerReadsFile() throws Exception {
        File root=Scans.BASE;
        root.mkdirs();
        File file=File.createTempFile("Sample #", ".txt",root);
        try {
            java.nio.file.Files.write(file.toPath(),new byte[]{42,24});
            ViewerProvider provider=new ViewerProvider();
            android.net.Uri uri=ViewerProvider.uri(file.getName());
            try(android.database.Cursor cursor=provider.query(uri,null,null,null,null)) {
                Assert.assertTrue(cursor.moveToFirst());
                Assert.assertEquals(file.getName(),cursor.getString(0));
                Assert.assertEquals(2,cursor.getLong(1));
            }
            try(InputStream stream=new android.os.ParcelFileDescriptor.AutoCloseInputStream(provider.openFile(uri,"r"))) {
                Assert.assertEquals(42,stream.read());
                Assert.assertEquals(24,stream.read());
                Assert.assertEquals(-1,stream.read());
            }
        } finally { file.delete(); }
    }
    void capture(String file) throws Exception {
        new File("screenshots").mkdirs();
        View view=activity.body;
        int w=780,h=1688;
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        view.layout(0,0,w,h);
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        try(FileOutputStream stream=new FileOutputStream("screenshots/"+file+".png")){
            bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
    }
    @Test public void fileLinks() throws Exception {
        // Robolectric starts with an empty platform MIME registry.
        Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("pdf","application/pdf");
        Tree t=new Tree();
        String folder="Download/2026";
        String file="Café #1 + 50%.PDF";
        t.file(t.folder(folder),file,77,0);
        Tree.Node n=t.files.get(0);
        Tree.Node live=new Preview().copy(t).files.get(0);
        Assert.assertEquals(n.path(),live.path());
        android.content.Intent intent=MainActivity.viewerIntent(live);
        Assert.assertEquals(android.content.Intent.ACTION_VIEW,intent.getAction());
        Assert.assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,intent.getFlags());
        Assert.assertEquals("application/pdf",intent.getType());
        Assert.assertEquals("*/*",ViewerProvider.type("README"));
        File root=java.nio.file.Files.createTempDirectory("viewer").toFile();
        File sample=new File(root,n.path());
        sample.getParentFile().mkdirs();
        sample.createNewFile();
        try {
            Assert.assertEquals(sample.getCanonicalFile(),ViewerProvider.resolve(root,intent.getData()));
            Assert.assertThrows(FileNotFoundException.class,()->new ViewerProvider().openFile(intent.getData(),"rw"));
            for(String invalid:new String[]{"../escape","Download","/etc/hosts","missing","Download/../Download/2026/"+file})
                Assert.assertThrows(FileNotFoundException.class,()->ViewerProvider.resolve(root,ViewerProvider.uri(invalid)));
        } finally {
            sample.delete();
            sample.getParentFile().delete();
            sample.getParentFile().getParentFile().delete();
            root.delete();
        }
    }
    void capturePanel(Tree.Node n,String name,int width) throws Exception {
        android.app.Dialog d=activity.fileDetails(n,true);
        d.show();
        View panel=d.getWindow().getDecorView();
        panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1450,View.MeasureSpec.AT_MOST));
        panel.layout(0,0,width,panel.getMeasuredHeight());
        Bitmap bitmap=Bitmap.createBitmap(width,panel.getMeasuredHeight(),Bitmap.Config.ARGB_8888);
        panel.draw(new Canvas(bitmap));
        try(FileOutputStream out=new FileOutputStream("screenshots/"+name+".png")){
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        d.dismiss();
    }
    @Test public void foregroundAndStop() {
        storage.token=new CancellationSignal();
        storage.message="Reading folders…";
        CancellationSignal token=storage.token;
        ScanService service=Robolectric.buildService(ScanService.class).create().get();
        service.onStartCommand(new android.content.Intent(),0,1);
        Assert.assertFalse(token.isCanceled());
        service.onStartCommand(new android.content.Intent("stop"),0,2);
        Assert.assertTrue(token.isCanceled());
        Assert.assertNull(storage.token);
    }
    @Test public void screens() throws Exception {
        activity=Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.capacity=128000000000L;
        activity.free=34500000000L;
        activity.filesAllowed=activity.usageAllowed=true;
        Tree t=new Tree();
        String[] dirs={"DCIM","Download","Movies","Pictures","Music","Documents","Podcasts","Books"};
        int[] counts={218,127,85,61,45,24,13,9};
        Preview preview=new Preview();
        for(int i=0;i<dirs.length;i++){
            Tree.Node dir=t.folder(dirs[i]);
            for(int j=0;j<counts[i];j++)
                t.file(dir,"VID_"+(1000+j)+".mp4",75500000L+j*123456L,1700000000L);
            if(i==4){
                storage.token=new CancellationSignal();
                storage.preview=preview.copy(t);
                storage.message="Deep scan  ·  "+t.files.size()+" files  ·  "+MainActivity.size(t.root.bytes);
                activity.render();
                android.widget.ListView original=activity.list;
                activity.updates.accept(storage);
                Assert.assertSame(original,activity.list);
                capture("scanning");
                activity.select(1);
                capture("ranking");
                storage.stop();
            }
        }
        // Include different file types in the ranked list and detail panel.
        t.file(t.folder("Download"),"Project archive.zip",1350000000,1700000000L);
        t.file(t.folder("Music"),"Live at the park.flac",328000000,1700000000L);
        t.file(t.folder("Documents"),"Field guide.pdf",151000000,1700000000L);
        t.file(t.folder("DCIM"),"Sunrise.mp4",1800000000,1700000000L);
        t.finish();
        storage.elapsed=1280;
        storage.result=activity.tree=t;
        activity.dir=t.root;
        storage.lastFull=storage.full=true;
        activity.select(0);
        capture("map");
        activity.select(1);
        capture("files");
        capturePanel(t.files.get(0),"file-details",732);
        Tree longPath=new Tree();
        longPath.file(longPath.folder("Download/Projects/Photography/Edited/September/For review"),
            "September_coastal_walk_final_high_resolution_2026.mp4",1234000000L,1700000000L);
        capturePanel(longPath.files.get(0),"file-narrow",592);
        apps.elapsed=740;
        apps.attempted=true;
        apps.result=new Tree();
        for(String name:new String[]{"Video editor","Music","Photos","Messenger","Maps","Files","Calendar","Recorder"}){
            Tree.Node n=new Tree.Node(null,name,false);
            n.pkg="test."+name;
            n.bytes=6300000000L/(apps.result.files.size()+1);
            n.cache=n.bytes/5;
            apps.result.files.add(n);
        }
        activity.select(2);
        capture("apps");
        Tree review=new Tree();
        Tree.Node download=review.folder("Download/Projects");
        for(int i=0;i<7;i++) review.file(download,"installer"+i+".APK",57142857,1);
        for(int i=0;i<18;i++) review.file(download,"project"+i+".zip",61111111,1);
        review.file(review.folder("Movies"),"Trip.mp4",900000000,1750000000L);
        review.file(review.folder("Movies"),"Concert.mp4",700000000,1750000000L);
        review.file(review.root,"archive",500000000,1750000000L);
        for(int i=0;i<150;i++) review.file(review.root,"backup-"+i+".bin",490000000-i*3000000,1750000000L);
        review.file(review.folder("Movies"),"Hike.mp4",420000000,1750000000L);
        review.finish();
        storage.result=review;
        storage.full=storage.lastFull=false;
        activity.select(3);
        capture("review");
        View card=((android.view.ViewGroup)activity.list.getChildAt(0)).findViewWithTag("VIDEO");
        Assert.assertTrue(card.performClick());
        Assert.assertEquals(3,activity.adapter.getCount());
        capture("review-videos");
        activity.onBackPressed();
        Assert.assertEquals(review.files.size(),activity.adapter.getCount());
        capture("review");
        Assert.assertTrue(activity.list.findViewWithTag("LARGE").performClick());
        Assert.assertEquals(151,activity.adapter.getCount());
        capture("review-large");
        scrollToEnd();
        Assert.assertEquals("backup-149.bin",activity.adapter.getItem(150).name);
        activity.onBackPressed();
        capture("review");
        activity.list.scrollListBy(activity.dp(640));
        capture("review-ranked");
        scrollToEnd();
        Assert.assertEquals(review.files.size(),activity.list.getLastVisiblePosition());
    }
    void scrollToEnd() {
        Assert.assertTrue(activity.list.canScrollVertically(1));
        for(int i=0;i<100 && activity.list.canScrollVertically(1);i++)
            activity.list.scrollListBy(700);
        Assert.assertFalse(activity.list.canScrollVertically(1));
        Assert.assertEquals(activity.adapter.getCount(),activity.list.getLastVisiblePosition());
    }
}
