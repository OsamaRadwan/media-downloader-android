package com.codex.mediadownloader;

import android.content.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import static com.codex.mediadownloader.PageCheck.require;

/**
 * Private emulator only. This package has no INTERNET permission. Route only its own traffic to
 * a disposable interface. No other app is included. No packets are read, recorded or forwarded.
 */
public final class PageVpn extends VpnService {
    public static final class Prepare extends android.app.Activity {
        @Override protected void onCreate(Bundle saved) {
            super.onCreate(saved);
            if (saved!=null) return;
            Intent prompt=VpnService.prepare(this);
            if (prompt==null) finish(); else startActivityForResult(prompt,1);
        }
        @Override protected void onActivityResult(int request,int result,Intent data) {
            super.onActivityResult(request,result,data);
            finish();
        }
    }
    static final class Check implements AutoCloseable, ServiceConnection {
        final Context app;
        final ConnectivityManager cm;
        final CountDownLatch bound=new CountDownLatch(1);
        ParcelFileDescriptor fd;
        Network active;

        Check(Context app) {
            this.app=app;
            cm=app.getSystemService(ConnectivityManager.class);
        }

        @Override public void onServiceConnected(ComponentName n,IBinder b) {
            fd=((Local)b).descriptor;
            bound.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName n) { }
        @Override public void onNullBinding(ComponentName n) { bound.countDown(); }
        boolean vpn(Network n) {
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            return caps!=null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        }
        void verify() {
            require(active!=null && vpn(active) && active.equals(cm.getActiveNetwork()) &&
                cm.getBoundNetworkForProcess()==null,"unexpected test network");
        }
        @Override public void close() throws Exception {
            try { if (fd!=null) fd.close(); }
            finally { app.unbindService(this); }
        }
    }
    private static final class Local extends Binder {
        final ParcelFileDescriptor descriptor;
        Local(ParcelFileDescriptor fd) {descriptor=fd;}
    }

    @Override public IBinder onBind(Intent intent) {
        if (!"offline.test".equals(intent.getAction())) return super.onBind(intent);
        try {
            require(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"),"emulator only");
            return new Local(new Builder().setSession("Offline Android checks")
                .addAllowedApplication(getPackageName()).addAddress("192.0.2.2",32)
                .addRoute("0.0.0.0",0).establish());
        } catch (Exception e) { return null; }
    }

    static Check attach(Context app) throws Exception {
        require(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"),"emulator only");
        require(app.getPackageName().equals("com.codex.mediadownloader.pagecheck") &&
            app.checkSelfPermission(android.Manifest.permission.INTERNET)!=0,"wrong package");
        Check state=new Check(app);
        for(Network n:state.cm.getAllNetworks()) require(!state.vpn(n),"another VPN is active");
        Intent permission=VpnService.prepare(app);
        if (permission!=null) {
            app.startActivity(new Intent(app,Prepare.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            long deadline=SystemClock.elapsedRealtime()+60000;
            while (SystemClock.elapsedRealtime()<deadline && VpnService.prepare(app)!=null) SystemClock.sleep(300);
            require(VpnService.prepare(app)==null,"no emulator permission");
        }
        require(app.bindService(new Intent(app,PageVpn.class).setAction("offline.test"),state,
            Context.BIND_AUTO_CREATE),"no test binding");
        try {
            require(state.bound.await(6,TimeUnit.SECONDS) && state.fd!=null,"no interface");
            for (int i=0;i<50;i++) {
                state.active=state.cm.getActiveNetwork();
                if (state.vpn(state.active)) break;
                SystemClock.sleep(100);
            }
            state.verify();
            return state;
        } catch (Exception|AssertionError error) { state.close();throw error; }
    }
}
