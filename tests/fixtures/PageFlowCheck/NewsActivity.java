package com.instagram.android;

import android.app.*;
import android.media.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;

/** Controlled two-post feed for the test emulator. No account, network or real social app. */
public final class NewsActivity extends Activity {
    static final String TAG="FeedFlow";
    private String code;
    private VideoView player;
    private boolean started;
    private boolean touched;
    private AudioManager sound;
    private AudioFocusRequest focus;

    private TextView text(String value,int sp,int color) {
        TextView line=new TextView(this);
        line.setText(value);line.setTextColor(color);line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(30,0,30,0);line.setTextSize(sp);
        return line;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        code=getIntent().getStringExtra("code");
        if(code==null||!code.matches("DQAtest[0-9]{4}")){finish();return;}
        ScrollView list=new ScrollView(this);
        list.setBackgroundColor(0xff11141a);
        list.setPadding(0,Math.round(getResources().getDisplayMetrics().density*64),0,0);
        list.setFocusableInTouchMode(true);list.requestFocus();
        list.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        int height=getResources().getDisplayMetrics().heightPixels;
        list.addView(body);
        setContentView(list);
        int h=height*91/100;
        body.addView(post("Studio album",h,true),-1,h);
        body.addView(post("Second post",h,false),-1,h);
        list.postDelayed(()->{if(!touched)list.scrollTo(0,0);},400);
        list.setOnTouchListener((v,m)->{ touched=true;return false; });
        list.setOnScrollChangeListener((v,x,y,oldX,oldY)->{
            if(touched && y>h*0.52 && !started) {
                started=true; Log.i(TAG,"second post in view scroll="+y);
                play();
            }
        });
        Log.i(TAG,"feed "+code);
    }
    private LinearLayout post(String name,int h,boolean first) {
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        TextView header=text(name,21,Color.WHITE);
        header.setId(R.id.row_feed_profile_header);
        card.addView(header,-1,h/9);
        FrameLayout media=new FrameLayout(this);media.setId(R.id.media_group);
        media.setContentDescription(first?"Photo 1 of 3":"Video");
        media.setBackgroundColor(first?0xff1144aa:0xff00452a);
        if(first) {
            TextView title=text("Cobalt",40,Color.WHITE);
            title.setGravity(Gravity.CENTER);media.addView(title,-1,-1);
            TextView count=text("1 / 3",14,Color.WHITE);
            count.setBackgroundColor(0x44000000);
            media.addView(count,new FrameLayout.LayoutParams(-2,80,Gravity.RIGHT|Gravity.TOP));
        } else {
            player=new VideoView(this);player.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
            player.setFocusable(false); player.setFocusableInTouchMode(false);
            media.addView(player,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        }
        card.addView(media,-1,h*57/100);
        Button share=new Button(this);
        share.setText("Share");share.setId(R.id.row_feed_button_share);
        share.setContentDescription("Send post. "+name);
        share.setOnClickListener(v->{
            Log.i(TAG,"share "+(first?code:"other"));
            Button copy=new Button(this);copy.setText("Copy link");
            AlertDialog sheet=new AlertDialog.Builder(this).setView(copy).create();
            copy.setOnClickListener(c->{
                String id=first?code:"DQAtest9999";
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Post",
                    "https://www.instagram.com/p/"+id+"/"));
                Log.i(TAG,"copy "+id);sheet.dismiss();
            });
            sheet.show();
        });
        card.addView(share,260,h/12);
        TextView note=text(first?"Three photographs  ·  "+code:"Moving picture  ·  local test",16,0xffcfdaeb);
        card.addView(note,-1,h/9);
        return card;
    }
    private void play() {
        try {
            sound=getSystemService(AudioManager.class);
            focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setOnAudioFocusChangeListener(status->Log.i(TAG,"audio focus changed "+status)).build();
            Log.i(TAG,"audio focus="+sound.requestAudioFocus(focus));
            File file=new File(getCacheDir(),"loop.mp4");
            try(InputStream in=getAssets().open("other.mp4");FileOutputStream out=new FileOutputStream(file)){
                byte[] buffer=new byte[16384];int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            player.setOnPreparedListener(m->{
                m.setLooping(true);player.start(); Log.i(TAG,"playing");
                player.postDelayed(new Runnable(){@Override public void run() {
                    if(!hasWindowFocus())return;
                    Log.i(TAG,"playback "+player.isPlaying()+" at "+player.getCurrentPosition());
                    player.postDelayed(this,650);
                }},350);
            });
            player.setVideoURI(Uri.fromFile(file));
        } catch(Exception e){Log.e(TAG,"playback failed",e);}
    }
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);Log.i(TAG,"window focus "+has);
    }
    @Override protected void onPause(){
        super.onPause();
        Log.i(TAG,"activity paused");
        if(sound!=null&&focus!=null)sound.abandonAudioFocusRequest(focus);
    }
}
