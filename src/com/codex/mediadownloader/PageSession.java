package com.codex.mediadownloader;

import android.content.*;
import android.os.*;
import java.io.File;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** One lease for one job. Calls on the transfer worker, never on Android's main thread. */
final class PageSession implements AutoCloseable, ServiceConnection {
    private static final Semaphore SLOT=new Semaphore(1,true);
    private static final int CONNECTED=4;
    private final Context app;
    private final BlockingQueue<Reply> replies=new ArrayBlockingQueue<>(2);
    private final CountDownLatch death=new CountDownLatch(1);
    private final AtomicBoolean closed=new AtomicBoolean(), released=new AtomicBoolean();
    private final AtomicBoolean cleanupOnDeath=new AtomicBoolean();
    private final Messenger callback=new Messenger(new Handler(Looper.getMainLooper(),m->{
        if (m.sendingUid==android.os.Process.myUid()) offer(m.what,m.getData());
        return true;
    }));
    private final long deadline;
    final PageLoad load;
    private volatile IBinder remote;
    private boolean bound;
    private volatile boolean cleared;
    private int requests;

    private static final class Reply {
        final int what;
        final Bundle data;
        Reply(int what,Bundle data) { this.what=what; this.data=data; }
    }

    private PageSession(Context app,PageTarget target,long deadline) {
        this.app=app.getApplicationContext(); this.deadline=deadline; this.load=new PageLoad(target);
    }
    static boolean idle() { return SLOT.availablePermits()==1; }
    boolean cleaned() { return cleared; }
    int requests() { return requests; }
    List<String> observed() { return load.observed(); }
    long remaining() { return deadline-SystemClock.elapsedRealtime(); }

    private void offer(int what,Bundle data) {
        if (closed.get() || !replies.offer(new Reply(what,data))) PageWire.discard(data);
    }

    @Override public void onServiceConnected(ComponentName n,IBinder binder) {
        if (closed.get()) return;
        try {
            remote=binder;
            binder.linkToDeath(()->{
                death.countDown();
                offer(PageWire.ERROR,null);
                if (cleanupOnDeath.compareAndSet(true,false))
                    new Thread(this::release,"page-cleanup").start();
            },0);
            offer(CONNECTED,null);
        } catch (RemoteException failed) { death.countDown(); offer(PageWire.ERROR,null); }
    }
    @Override public void onNullBinding(ComponentName n) { offer(PageWire.ERROR,null); }
    @Override public void onServiceDisconnected(ComponentName n) { offer(PageWire.ERROR,null); }
    @Override public void onBindingDied(ComponentName n) { offer(PageWire.ERROR,null); }

    private Bundle receive(int expected) throws Exception {
        Reply r=replies.poll(Math.max(0,remaining()),TimeUnit.MILLISECONDS);
        if (r!=null && r.what==PageWire.ERROR && r.data!=null && r.data.containsKey("small")) {
            throw new PageWire.Rejected(PageWire.Failure.valueOf(PageWire.read(r.data)));
        }
        if (r==null || r.what!=expected || Thread.currentThread().isInterrupted()) {
            if (r!=null) PageWire.discard(r.data);
            throw BrowserPost.invalid();
        }
        return r.data;
    }

    private Bundle send(int command,Bundle data) throws Exception {
        if (closed.get() || remaining()<=0 || Thread.currentThread().isInterrupted()) throw BrowserPost.invalid();
        Message request=Message.obtain(null,command);
        request.replyTo=callback; request.setData(data);
        new Messenger(remote).send(request);
        return receive(command);
    }

    static PageSession open(Context context,PageTarget target,String html,String policy,String agent,long deadline)
            throws Exception {
        return open(context,target,html,policy,agent,deadline,true);
    }

    static PageSession open(Context context,PageTarget target,String html,String policy,String agent,long deadline,
                            boolean records) throws Exception {
        if (Looper.myLooper()==Looper.getMainLooper() || PageHost.isPageProcess(context) ||
            NetworkRouteStore.usesProxy() || (html==null ? target.post==null || target.story ||
            !agent.isEmpty() || !policy.isEmpty() : html.isEmpty())) throw BrowserPost.invalid();
        PageSession session=new PageSession(context,target,deadline);
        if (!SLOT.tryAcquire(Math.max(0,Math.min(4000,session.remaining())),TimeUnit.MILLISECONDS))
            throw BrowserPost.invalid();
        try {
            if (!wipe(session.app) || session.remaining()<=0) throw BrowserPost.invalid();
            Intent intent=new Intent(session.app,PageHost.class);
            session.bound=session.app.bindService(intent,session,Context.BIND_AUTO_CREATE);
            if (!session.bound) throw BrowserPost.invalid();
            session.receive(CONNECTED);
            Bundle data=PageWire.settings(target);
            data.putLong("deadline",deadline); data.putString("agent",agent);
            data.putString("policy",policy);
            data.putBoolean("navigate",html==null);
            data.putBoolean("records",records);
            try (SharedMemory memory=html==null?null:PageWire.put(data,html)) { session.send(PageWire.OPEN,data); }
            return session;
        } catch(Exception | LinkageError failure) {
            session.close();
            if (failure instanceof PageWire.Rejected) ((PageWire.Rejected)failure).cleaned=session.cleaned();
            throw failure;
        }
    }

    JSONObject sample(JSONObject action) throws Exception {
        Bundle request=new Bundle();
        if (action!=null) request.putString("action",action.toString());
        JSONObject answer=new JSONObject(PageWire.read(send(PageWire.SAMPLE,request)));
        requests=answer.getInt("observations");
        JSONArray events=answer.getJSONArray("requests");
        if (events.length()>160) throw BrowserPost.invalid();
        JSONObject frame=answer.getJSONObject("frame");
        if (action==null) load.sample(frame,events,SystemClock.elapsedRealtime());
        return frame;
    }

    private static File[] owned(Context app) {
        String name="webview_"+PageHost.SUFFIX;
        return new File[]{new File(app.getDataDir(),"app_"+name),new File(app.getCacheDir(),name)};
    }

    static boolean empty(Context app) {
        for (File dir:owned(app)) if (!Files.notExists(dir.toPath(),LinkOption.NOFOLLOW_LINKS)) return false;
        return true;
    }

    private static boolean wipe(Context app) {
        try {
            for (File dir:owned(app)) {
                Path root=dir.toPath();
                if (Files.notExists(root,LinkOption.NOFOLLOW_LINKS)) continue;
                // Android may expose the app root through /data/user/0 or /data/data.
                // Only the fixed, package-private child may be removed. Never traverse links.
                if (Files.isSymbolicLink(root) || !dir.getCanonicalFile().equals(
                    new File(dir.getParentFile().getCanonicalFile(),dir.getName()))) return false;
                Files.walkFileTree(root,new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attr) throws java.io.IOException {
                        Files.delete(file); return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult postVisitDirectory(Path path,java.io.IOException error)
                            throws java.io.IOException {
                        if (error!=null) throw error;
                        Files.delete(path); return FileVisitResult.CONTINUE;
                    }
                });
            }
            return empty(app);
        } catch(Exception refused) {
            android.util.Log.w("MediaDownloader","Temporary page cleanup failed "+refused.getClass().getSimpleName());
            return false;
        }
    }

    private void release() {
        if (!released.compareAndSet(false,true)) return;
        try { cleared=wipe(app); } finally { SLOT.release(); }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false,true)) return;
        if (bound) try { app.unbindService(this); } catch (RuntimeException ignored) { }
        Reply r; while((r=replies.poll())!=null) PageWire.discard(r.data);
        load.clear();
        boolean interrupted=Thread.interrupted();
        try {
            long end=SystemClock.elapsedRealtime()+2000;
            while (remote!=null && death.getCount()>0 && SystemClock.elapsedRealtime()<end) {
                try { death.await(Math.max(1,end-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS); }
                catch(InterruptedException cancelled) { interrupted=true; }
            }
            if (remote==null || death.getCount()==0 || !remote.isBinderAlive()) release();
            else {
                // No unbounded waiting worker. Never share the slot while a late child is still alive.
                cleanupOnDeath.set(true);
                if (death.getCount()==0 && cleanupOnDeath.compareAndSet(true,false)) release();
            }
        } finally { if (interrupted) Thread.currentThread().interrupt(); }
    }
}
